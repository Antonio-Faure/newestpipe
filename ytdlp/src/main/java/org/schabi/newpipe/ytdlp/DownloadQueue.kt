/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import kotlinx.serialization.Serializable

/**
 * Persistent state of the controlled yt-dlp queue.
 *
 * Only one task may be active (`RESOLVING` or `DOWNLOADING`) at a time. Bot-check errors put the
 * whole queue on hold through [nextAllowedAtMillis] and increase [consecutiveBlocks], so the
 * backoff grows until a request succeeds.
 */
@Serializable
data class QueueState(
    val tasks: List<DownloadTask> = emptyList(),
    val nextAllowedAtMillis: Long = 0L,
    val consecutiveBlocks: Int = 0,
) {
    val activeTask: DownloadTask?
        get() = tasks.firstOrNull {
            it.status == TaskStatus.RESOLVING || it.status == TaskStatus.DOWNLOADING
        }

    val hasActiveTask: Boolean
        get() = activeTask != null

    fun find(id: String): DownloadTask? = tasks.firstOrNull { it.id == id }

    /**
     * Returns the next task to execute or `null` when the queue is empty, a task is already
     * running, or the queue is waiting for its next allowed time.
     */
    fun nextRunnable(nowMillis: Long): DownloadTask? {
        if (hasActiveTask) return null
        if (nowMillis < nextAllowedAtMillis) return null
        return tasks
            .asSequence()
            .filter { it.status == TaskStatus.QUEUED }
            .filter { it.retryAtMillis == null || it.retryAtMillis <= nowMillis }
            .minByOrNull { it.createdAtMillis }
    }

    /**
     * Returns the earliest timestamp at which a queued task could become runnable, or `null` if
     * there is no queued task left.
     */
    fun nextWakeUpMillis(nowMillis: Long): Long? {
        val queued = tasks.filter { it.status == TaskStatus.QUEUED }
        if (queued.isEmpty()) return null
        val readyTimes = queued.map { maxOf(nextAllowedAtMillis, it.retryAtMillis ?: 0L) }
        return readyTimes.filter { it > nowMillis }.minOrNull() ?: nowMillis
    }

    val queuedCount: Int
        get() = tasks.count { it.status == TaskStatus.QUEUED }

    val activeCount: Int
        get() = tasks.count { it.status == TaskStatus.RESOLVING || it.status == TaskStatus.DOWNLOADING }

    fun withTask(id: String, transform: (DownloadTask) -> DownloadTask): QueueState {
        if (tasks.none { it.id == id }) return this
        return copy(tasks = tasks.map { if (it.id == id) transform(it) else it })
    }
}

fun QueueState.enqueue(task: DownloadTask): QueueState {
    if (tasks.any { it.id == task.id }) return this
    return copy(tasks = tasks + task)
}

fun QueueState.markResolving(id: String, nowMillis: Long): QueueState =
    withTask(id) { task ->
        task.copy(
            status = TaskStatus.RESOLVING,
            progress = 0f,
            errorKind = null,
            errorMessage = null,
            retryAtMillis = null,
            updatedAtMillis = nowMillis,
        )
    }

fun QueueState.markDownloading(
    id: String,
    nowMillis: Long,
    metadata: DownloadMetadata = DownloadMetadata(),
): QueueState = withTask(id) { task ->
    task.copy(
        status = TaskStatus.DOWNLOADING,
        videoId = metadata.videoId ?: task.videoId,
        title = metadata.title ?: task.title,
        uploader = metadata.uploader ?: task.uploader,
        thumbnailUrl = metadata.thumbnailUrl ?: task.thumbnailUrl,
        durationSeconds = if (metadata.durationSeconds > 0L) {
            metadata.durationSeconds
        } else {
            task.durationSeconds
        },
        updatedAtMillis = nowMillis,
    )
}

fun QueueState.updateProgress(id: String, progress: Float, nowMillis: Long): QueueState =
    withTask(id) { task ->
        if (task.status != TaskStatus.DOWNLOADING) {
            task
        } else {
            task.copy(
                progress = progress.coerceIn(0f, 100f),
                updatedAtMillis = nowMillis,
            )
        }
    }

fun QueueState.markCompleted(
    id: String,
    nowMillis: Long,
    completed: CompletedDownload,
    policy: QueuePolicy,
): QueueState {
    val updated = withTask(id) { task ->
        task.copy(
            status = TaskStatus.COMPLETED,
            progress = 100f,
            videoId = completed.videoId ?: task.videoId,
            title = completed.title ?: task.title,
            uploader = completed.uploader ?: task.uploader,
            thumbnailUrl = completed.thumbnailUrl ?: task.thumbnailUrl,
            durationSeconds = if (completed.durationSeconds > 0L) {
                completed.durationSeconds
            } else {
                task.durationSeconds
            },
            localFilePath = completed.filePath,
            sizeBytes = completed.sizeBytes,
            errorKind = null,
            errorMessage = null,
            retryAtMillis = null,
            updatedAtMillis = nowMillis,
        )
    }
    return updated.copy(
        consecutiveBlocks = 0,
        nextAllowedAtMillis = nowMillis + policy.minDelayMillis,
    )
}

fun QueueState.markFailed(
    id: String,
    nowMillis: Long,
    kind: YtDlpErrorKind,
    message: String?,
): QueueState = withTask(id) { task ->
    task.copy(
        status = TaskStatus.FAILED,
        errorKind = kind,
        errorMessage = message,
        retryAtMillis = null,
        updatedAtMillis = nowMillis,
    )
}

/**
 * Handles a failed attempt: either puts the queue on backoff (bot check / rate limit), retries
 * the task later (network/unknown error), or marks it as definitively failed once retries are
 * exhausted.
 */
fun QueueState.markRetryableFailure(
    id: String,
    nowMillis: Long,
    kind: YtDlpErrorKind,
    message: String?,
    policy: QueuePolicy,
    jitter: Double = 0.0,
): QueueState {
    val task = find(id) ?: return this
    val retriesUsed = task.attempts + 1
    if (retriesUsed > policy.maxRetries) {
        return withTask(id) { current ->
            current.copy(
                status = TaskStatus.FAILED,
                attempts = retriesUsed,
                errorKind = kind,
                errorMessage = message,
                retryAtMillis = null,
                updatedAtMillis = nowMillis,
            )
        }
    }

    return if (YtDlpErrorClassifier.isBotProtection(kind)) {
        val blocks = consecutiveBlocks + 1
        val retryAt = nowMillis + policy.botBackoffMillis(blocks, jitter)
        withTask(id) { current ->
            current.copy(
                status = TaskStatus.QUEUED,
                attempts = retriesUsed,
                progress = 0f,
                errorKind = kind,
                errorMessage = message,
                retryAtMillis = retryAt,
                updatedAtMillis = nowMillis,
            )
        }.copy(
            consecutiveBlocks = blocks,
            nextAllowedAtMillis = maxOf(nextAllowedAtMillis, retryAt),
        )
    } else {
        val retryAt = nowMillis + policy.networkBackoffMillis(retriesUsed, jitter)
        withTask(id) { current ->
            current.copy(
                status = TaskStatus.QUEUED,
                attempts = retriesUsed,
                progress = 0f,
                errorKind = kind,
                errorMessage = message,
                retryAtMillis = retryAt,
                updatedAtMillis = nowMillis,
            )
        }
    }
}

fun QueueState.cancelTask(id: String, nowMillis: Long): QueueState =
    withTask(id) { task ->
        if (task.isTerminal()) {
            task
        } else {
            task.copy(
                status = TaskStatus.CANCELLED,
                progress = 0f,
                retryAtMillis = null,
                updatedAtMillis = nowMillis,
            )
        }
    }

fun QueueState.retryTask(id: String, nowMillis: Long): QueueState =
    withTask(id) { task ->
        if (task.status != TaskStatus.FAILED && task.status != TaskStatus.CANCELLED) {
            task
        } else {
            task.copy(
                status = TaskStatus.QUEUED,
                progress = 0f,
                attempts = 0,
                errorKind = null,
                errorMessage = null,
                retryAtMillis = null,
                updatedAtMillis = nowMillis,
            )
        }
    }

fun QueueState.removeTask(id: String): QueueState =
    copy(tasks = tasks.filterNot { it.id == id })

fun QueueState.clearFinished(): QueueState =
    copy(tasks = tasks.filterNot { it.isTerminal() })

/** Re-queues tasks left in an active state by a killed process. */
fun QueueState.recoverInterrupted(nowMillis: Long): QueueState = copy(
    tasks = tasks.map { task ->
        if (task.status == TaskStatus.RESOLVING || task.status == TaskStatus.DOWNLOADING) {
            task.copy(
                status = TaskStatus.QUEUED,
                progress = 0f,
                retryAtMillis = null,
                updatedAtMillis = nowMillis,
            )
        } else {
            task
        }
    },
)

fun DownloadTask.isTerminal(): Boolean =
    status == TaskStatus.COMPLETED || status == TaskStatus.FAILED || status == TaskStatus.CANCELLED
