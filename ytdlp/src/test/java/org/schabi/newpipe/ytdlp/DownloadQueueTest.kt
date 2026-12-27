/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueTest {
    private val policy = QueuePolicy(
        minDelayMillis = 2_000L,
        baseBackoffMillis = 30_000L,
        maxBackoffMillis = 300_000L,
        maxRetries = 2,
    )

    private fun task(
        id: String,
        createdAt: Long = 1_000L,
        url: String = "https://www.youtube.com/watch?v=$id",
        playWhenReady: Boolean = false,
    ) = DownloadTask(
        id = id,
        url = url,
        createdAtMillis = createdAt,
        playWhenReady = playWhenReady,
    )

    @Test
    fun `nextRunnable picks the oldest task and never runs two at once`() {
        val state = QueueState()
            .enqueue(task("b", createdAt = 2_000L))
            .enqueue(task("a", createdAt = 1_000L))

        val next = state.nextRunnable(nowMillis = 1_000L)
        assertEquals("a", next?.id)

        val running = state.markResolving("a", 1_000L)
        assertNull(running.nextRunnable(nowMillis = 10_000L))
        assertTrue(running.hasActiveTask)
    }

    @Test
    fun `successful download resets backoff and enforces a minimal delay`() {
        var state = QueueState()
            .enqueue(task("a"))
            .enqueue(task("b", createdAt = 2_000L))
        state = state
            .markResolving("a", 1_000L)
            .markDownloading("a", 1_100L, DownloadMetadata(title = "Video A"))
            .updateProgress("a", 42f, 1_200L)
            .markRetryableFailure(
                id = "a",
                nowMillis = 1_300L,
                kind = YtDlpErrorKind.BOT_CHECK,
                message = "Sign in to confirm you're not a bot",
                policy = policy,
            )
        assertEquals(1, state.consecutiveBlocks)
        assertTrue(state.nextAllowedAtMillis > 1_300L)

        state = state
            .markResolving("a", 40_000L)
            .markCompleted(
                id = "a",
                nowMillis = 50_000L,
                completed = CompletedDownload(
                    filePath = "/tmp/a.mp4",
                    sizeBytes = 123L,
                    videoId = "a",
                    title = "Video A",
                    uploader = "Uploader",
                    thumbnailUrl = null,
                    durationSeconds = 10L,
                ),
                policy = policy,
            )

        assertEquals(0, state.consecutiveBlocks)
        assertEquals(52_000L, state.nextAllowedAtMillis)
        val completed = state.find("a")
        assertEquals(TaskStatus.COMPLETED, completed?.status)
        assertEquals("/tmp/a.mp4", completed?.localFilePath)
        assertEquals("Video A", completed?.title)
        assertEquals("a", completed?.videoId)
        // "b" is now runnable, but not before nextAllowedAtMillis.
        assertNull(state.nextRunnable(51_999L))
        assertEquals("b", state.nextRunnable(52_000L)?.id)
    }

    @Test
    fun `bot check pauses the whole queue and retries with growing backoff`() {
        val base = QueueState()
            .enqueue(task("a"))
            .enqueue(task("b", createdAt = 2_000L))
            .markResolving("a", 1_000L)

        val first = base.markRetryableFailure(
            id = "a",
            nowMillis = 1_000L,
            kind = YtDlpErrorKind.BOT_CHECK,
            message = "HTTP Error 403: Forbidden (youtube)",
            policy = policy,
        )
        assertEquals(1, first.consecutiveBlocks)
        assertEquals(31_000L, first.nextAllowedAtMillis)
        assertEquals(TaskStatus.QUEUED, first.find("a")?.status)
        assertEquals(1, first.find("a")?.attempts)
        assertEquals(31_000L, first.find("a")?.retryAtMillis)
        assertNull(first.nextRunnable(30_999L))
        assertEquals("a", first.nextRunnable(31_000L)?.id)

        val second = first
            .markResolving("a", 31_000L)
            .markRetryableFailure(
                id = "a",
                nowMillis = 31_000L,
                kind = YtDlpErrorKind.BOT_CHECK,
                message = "Sign in to confirm you're not a bot",
                policy = policy,
            )
        assertEquals(2, second.consecutiveBlocks)
        // Backoff doubled: 31_000 + 60_000
        assertEquals(91_000L, second.nextAllowedAtMillis)

        val third = second
            .markResolving("a", 91_000L)
            .markRetryableFailure(
                id = "a",
                nowMillis = 91_000L,
                kind = YtDlpErrorKind.BOT_CHECK,
                message = "Sign in to confirm you're not a bot",
                policy = policy,
            )
        // maxRetries = 2, so the third failure is permanent.
        assertEquals(TaskStatus.FAILED, third.find("a")?.status)
        assertEquals(3, third.find("a")?.attempts)
        // The other task can still run: only the failed task is terminal.
        assertEquals("b", third.nextRunnable(91_000L)?.id)
    }

    @Test
    fun `network failure delays only the failing task`() {
        val state = QueueState()
            .enqueue(task("a"))
            .enqueue(task("b", createdAt = 2_000L))
            .markResolving("a", 1_000L)
            .markRetryableFailure(
                id = "a",
                nowMillis = 1_000L,
                kind = YtDlpErrorKind.NETWORK,
                message = "Read timed out",
                policy = policy,
            )

        assertEquals(0, state.consecutiveBlocks)
        assertEquals(0L, state.nextAllowedAtMillis)
        assertEquals(6_000L, state.find("a")?.retryAtMillis)
        assertEquals("b", state.nextRunnable(1_000L)?.id)
        assertNull(state.nextRunnable(2_000L)?.id?.let { if (it == "a") it else null })
    }

    @Test
    fun `permanent errors are not retried`() {
        val state = QueueState()
            .enqueue(task("a"))
            .markResolving("a", 1_000L)
            .markFailed("a", 1_000L, YtDlpErrorKind.UNSUPPORTED, "Unsupported URL")
        assertEquals(TaskStatus.FAILED, state.find("a")?.status)
        assertEquals(0, state.find("a")?.attempts)
        assertFalse(YtDlpErrorClassifier.isRetryable(YtDlpErrorKind.UNSUPPORTED))
    }

    @Test
    fun `cancel and retry reset the task state`() {
        var state = QueueState().enqueue(task("a")).markResolving("a", 1_000L)
        state = state.cancelTask("a", 1_100L)
        assertEquals(TaskStatus.CANCELLED, state.find("a")?.status)
        assertEquals(0f, state.find("a")?.progress)

        state = state.retryTask("a", 1_200L)
        assertEquals(TaskStatus.QUEUED, state.find("a")?.status)
        assertEquals(0, state.find("a")?.attempts)
        assertNull(state.find("a")?.errorKind)
        assertEquals("a", state.nextRunnable(1_200L)?.id)
    }

    @Test
    fun `retry after failure keeps playWhenReady flag`() {
        val state = QueueState()
            .enqueue(task("a", playWhenReady = true))
            .markFailed("a", 1_000L, YtDlpErrorKind.BOT_CHECK, "blocked")
            .retryTask("a", 2_000L)
        assertTrue(state.find("a")?.playWhenReady == true)
    }

    @Test
    fun `recoverInterrupted requeues tasks left running by a killed process`() {
        val state = QueueState()
            .enqueue(task("a"))
            .enqueue(task("b", createdAt = 2_000L))
            .markResolving("a", 1_000L)
            .markDownloading("a", 1_100L)
            .updateProgress("a", 75f, 1_200L)
        val recovered = state.recoverInterrupted(nowMillis = 5_000L)
        assertEquals(TaskStatus.QUEUED, recovered.find("a")?.status)
        assertEquals(0f, recovered.find("a")?.progress)
        assertNull(recovered.activeTask)
        assertEquals("a", recovered.nextRunnable(5_000L)?.id)
    }

    @Test
    fun `nextWakeUpMillis returns the earliest time work becomes runnable`() {
        assertNull(QueueState().nextWakeUpMillis(1_000L))
        val state = QueueState()
            .enqueue(task("a"))
            .enqueue(task("b", createdAt = 2_000L))
            .markResolving("a", 1_000L)
            .markRetryableFailure("a", 1_000L, YtDlpErrorKind.BOT_CHECK, "blocked", policy)
        assertEquals(31_000L, state.nextWakeUpMillis(1_000L))
        assertEquals(31_000L, state.nextWakeUpMillis(30_000L))
        // A task already runnable now returns "now".
        var ready = QueueState().enqueue(task("a"))
        assertEquals(1_000L, ready.nextWakeUpMillis(1_000L))
        // nextRunnable returns it directly.
        assertNotNull(ready.nextRunnable(1_000L))
        ready = ready.markCompleted(
            "a",
            5_000L,
            CompletedDownload("/tmp/a.mp4", 1L, "a", "A", null, null, 0L),
            policy,
        )
        assertNull(ready.nextWakeUpMillis(5_000L))
    }

    @Test
    fun `enqueue ignores duplicate ids and clearFinished removes terminal tasks`() {
        val state = QueueState()
            .enqueue(task("a"))
            .enqueue(task("a", createdAt = 9_000L))
            .enqueue(task("b", createdAt = 2_000L))
            .markFailed("a", 1_000L, YtDlpErrorKind.UNKNOWN, "boom")
            .clearFinished()
        assertEquals(listOf("b"), state.tasks.map { it.id })
    }
}
