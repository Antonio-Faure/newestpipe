/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoresTest {
    private fun tempDir(): File = Files.createTempDirectory("newestpipe-test").toFile().also {
        it.deleteOnExit()
    }

    private fun item(
        id: String,
        title: String = "Title $id",
        uploader: String = "Uploader",
        size: Long = 100L,
        addedAt: Long = 1_000L,
        audio: Boolean = false,
    ) = OfflineMediaItem(
        id = id,
        url = "https://www.youtube.com/watch?v=$id",
        videoId = id,
        title = title,
        uploader = uploader,
        filePath = "/tmp/$id.mp4",
        sizeBytes = size,
        isAudio = audio,
        addedAtMillis = addedAt,
    )

    @Test
    fun `queue store round-trips and survives corrupted files`() {
        val file = File(tempDir(), "queue.json")
        val store = QueueStore(file)
        assertEquals(QueueState(), store.load())

        val state = QueueState()
            .enqueue(DownloadTask(id = "a", url = "https://youtu.be/a", createdAtMillis = 10L))
            .copy(consecutiveBlocks = 2, nextAllowedAtMillis = 99L)
        store.save(state)
        val loaded = store.load()
        assertEquals(1, loaded.tasks.size)
        assertEquals("https://youtu.be/a", loaded.tasks[0].url)
        assertEquals(2, loaded.consecutiveBlocks)
        assertEquals(99L, loaded.nextAllowedAtMillis)

        // A corrupted main file is quarantined and the last valid backup is restored.
        file.writeText("{not json")
        val recovered = store.load()
        assertEquals(1, recovered.tasks.size)
        assertEquals("https://youtu.be/a", recovered.tasks[0].url)
        assertEquals(2, recovered.consecutiveBlocks)
        assertTrue(File(file.parentFile, "queue.json.corrupt").exists())
        // The restored main file is valid again.
        assertEquals(1, store.load().tasks.size)

        // If both the main file and its backup are corrupted, an empty state is returned.
        file.writeText("{not json")
        File(file.parentFile, "queue.json.bak").writeText("also broken")
        assertEquals(QueueState(), store.load())
    }

    @Test
    fun `library store recovers from backup when its index is corrupted`() {
        val dir = tempDir()
        val store = OfflineLibraryStore(File(dir, "library_index.json"))
        val first = File(dir, "a.mp4").apply { writeText("a") }
        val second = File(dir, "b.mp4").apply { writeText("b") }
        store.addItem(item("a").copy(filePath = first.absolutePath))
        store.addItem(item("b").copy(filePath = second.absolutePath))

        File(dir, "library_index.json").writeText("{broken")
        val recovered = store.load()
        assertEquals(setOf("a", "b"), recovered.items.map { it.id }.toSet())
        assertTrue(File(dir, "library_index.json.corrupt").exists())
    }

    @Test
    fun `sidecars round-trip and are ignored when media is missing`() {
        val dir = tempDir()
        val media = File(dir, "video [abc].mp4").apply { writeText("x") }
        val mediaItem = item("abc").copy(filePath = media.absolutePath)
        assertTrue(OfflineLibrarySidecars.write(mediaItem))
        assertTrue(OfflineLibrarySidecars.sidecarFileFor(media.absolutePath).exists())

        assertEquals(listOf("abc"), OfflineLibrarySidecars.readAll(dir).map { it.id })

        val orphanMedia = File(dir, "gone.mp4")
        assertTrue(OfflineLibrarySidecars.write(item("gone").copy(filePath = orphanMedia.absolutePath)))
        assertEquals(listOf("abc"), OfflineLibrarySidecars.readAll(dir).map { it.id })

        OfflineLibrarySidecars.deleteFor(media.absolutePath)
        assertFalse(OfflineLibrarySidecars.sidecarFileFor(media.absolutePath).exists())
    }

    @Test
    fun `reconcile restores index from sidecars and cleans missing and stale files`() {
        val dir = tempDir()
        val mediaA = File(dir, "Video A [aaa].mp4").apply { writeText("a") }
        val mediaB = File(dir, "Video B [bbb].mp4").apply { writeText("b") }
        val itemA = item("aaa", addedAt = 10L).copy(filePath = mediaA.absolutePath)
        val itemB = item("bbb", addedAt = 20L).copy(filePath = mediaB.absolutePath)
        // Sidecars exist for both files, but the index only knows about a missing entry.
        assertTrue(OfflineLibrarySidecars.write(itemA))
        assertTrue(OfflineLibrarySidecars.write(itemB))
        val store = OfflineLibraryStore(File(dir, "library_index.json"))
        val missingMedia = File(dir, "missing.mp4")
        store.addItem(item("old").copy(filePath = missingMedia.absolutePath))

        // Stale partials (older than 7 days) are removed; fresh ones are kept.
        val stalePart = File(dir, "Video A [aaa].mp4.part").apply {
            writeText("partial")
            setLastModified(1_000L)
        }
        val now = 10L * 24L * 60L * 60L * 1000L
        val freshPart = File(dir, "Video B [bbb].mp4.part").apply {
            writeText("partial")
            setLastModified(now - 1_000L)
        }

        val result = OfflineLibraryMaintenance.reconcile(dir, store, now)
        assertEquals(1, result.removedMissing)
        assertEquals(2, result.restoredFromSidecars)
        assertEquals(1, result.removedStalePartials)
        assertEquals(setOf("aaa", "bbb"), result.state.items.map { it.id }.toSet())
        assertFalse(stalePart.exists())
        assertTrue(freshPart.exists())
        // The missing entry's orphan sidecar was also removed.
        assertEquals(setOf("aaa", "bbb"), store.load().items.map { it.id }.toSet())
    }

    @Test
    fun `reconcile removes orphan sidecars and deletes partials for a video id`() {
        val dir = tempDir()
        val media = File(dir, "Video [xyz].mp4").apply { writeText("x") }
        OfflineLibrarySidecars.write(item("xyz").copy(filePath = media.absolutePath))
        val orphanSidecar = File(dir, "gone.mp4.meta.json").apply { writeText("{}") }
        val store = OfflineLibraryStore(File(dir, "library_index.json"))
        val result = OfflineLibraryMaintenance.reconcile(dir, store, nowMillis = 10_000L)
        assertFalse(orphanSidecar.exists())
        assertEquals(1, result.removedOrphanSidecars)

        val partXyz = File(dir, "Video [xyz].mp4.part").apply { writeText("p") }
        val partOther = File(dir, "Other [other].mp4.part").apply { writeText("p") }
        assertEquals(1, OfflineLibraryMaintenance.deletePartialFiles(dir, "xyz"))
        assertFalse(partXyz.exists())
        assertTrue(partOther.exists())
        assertEquals(0, OfflineLibraryMaintenance.deletePartialFiles(dir, null))
    }

    @Test
    fun `library store adds deduplicates and removes items`() {
        val file = File(tempDir(), "index.json")
        val store = OfflineLibraryStore(file)
        store.addItem(item("a", title = "First"))
        store.addItem(item("b", title = "Second"))
        store.addItem(item("a", title = "First updated"))
        val state = store.load()
        assertEquals(2, state.items.size)
        assertEquals("First updated", state.items.first { it.id == "a" }.title)
        assertNotNull(store.findByUrl("https://www.youtube.com/watch?v=b"))
        assertNotNull(store.findByVideoId("b"))

        store.removeItem("a")
        assertNull(store.findByUrl("https://www.youtube.com/watch?v=a"))
        assertEquals(1, store.load().items.size)
    }

    @Test
    fun `pruneMissing removes entries whose file disappeared`() {
        val dir = tempDir()
        val existing = File(dir, "present.mp4").apply { writeText("x") }
        val store = OfflineLibraryStore(File(dir, "index.json"))
        store.addItem(item("a").copy(filePath = existing.absolutePath, videoId = "a"))
        store.addItem(item("b").copy(filePath = File(dir, "gone.mp4").absolutePath, videoId = "b"))
        val pruned = store.pruneMissing()
        assertEquals(listOf("a"), pruned.items.map { it.id })
        assertEquals(1, store.load().items.size)
    }

    @Test
    fun `query filters by type and search and sorts`() {
        val items = listOf(
            item("a", title = "Zebra music", uploader = "Chan A", size = 10L, addedAt = 100L, audio = true),
            item("b", title = "Alpha clip", uploader = "Chan B", size = 30L, addedAt = 300L),
            item("c", title = "Beta clip", uploader = "Chan A", size = 20L, addedAt = 200L),
        )

        assertEquals(listOf("b", "c", "a"), OfflineLibraryQuery.query(items).map { it.id })
        assertEquals(listOf("b", "c"), OfflineLibraryQuery.query(items, filter = OfflineFilter.VIDEO).map { it.id })
        assertEquals(listOf("a"), OfflineLibraryQuery.query(items, filter = OfflineFilter.AUDIO).map { it.id })
        assertEquals(listOf("b", "c"), OfflineLibraryQuery.query(items, search = "clip", sort = OfflineSort.TITLE).map { it.id })
        assertEquals(listOf("a"), OfflineLibraryQuery.query(items, search = "chan a", filter = OfflineFilter.AUDIO).map { it.id })
        assertEquals(listOf("b", "c", "a"), OfflineLibraryQuery.query(items, sort = OfflineSort.SIZE).map { it.id })
        assertEquals(60L, OfflineLibraryQuery.totalBytes(items))
    }

    @Test
    fun `mime types are derived from the extension and media kind`() {
        assertEquals("video/mp4", MimeTypes.forPath("/x/video.mp4", audioOnly = false))
        assertEquals("audio/mp4", MimeTypes.forPath("/x/audio.m4a", audioOnly = true))
        assertEquals("audio/webm", MimeTypes.forPath("/x/audio.webm", audioOnly = true))
        assertEquals("video/webm", MimeTypes.forPath("/x/video.webm", audioOnly = false))
        assertEquals("audio/mpeg", MimeTypes.forPath("/x/song.mp3", audioOnly = true))
        assertEquals("video/*", MimeTypes.forPath("/x/file.unknownext", audioOnly = false))
    }

    @Test
    fun `output parser reads metadata and file path lines`() {
        val metadata = YtDlpOutputParser.parseMetadataLine(
            "${YtDlpOutputParser.META_PREFIX}abc123\tMy title\tChannel name\t125.4\thttps://i.ytimg.com/x.jpg",
        )
        assertNotNull(metadata)
        assertEquals("abc123", metadata?.videoId)
        assertEquals("My title", metadata?.title)
        assertEquals("Channel name", metadata?.uploader)
        assertEquals(125L, metadata?.durationSeconds)
        assertEquals("https://i.ytimg.com/x.jpg", metadata?.thumbnailUrl)

        val missing = YtDlpOutputParser.parseMetadataLine(
            "${YtDlpOutputParser.META_PREFIX}dQw4w9WgXcQ\tTitle\tNA\tNA\tNA",
        )
        assertNull(missing?.uploader)
        assertEquals(0L, missing?.durationSeconds)
        assertNull(missing?.thumbnailUrl)

        assertNull(YtDlpOutputParser.parseMetadataLine("[download]  12.3% of 1.00MiB at 1.00MiB/s ETA 00:01"))
        assertEquals(
            "/storage/emulated/0/video.mp4",
            YtDlpOutputParser.parseFilePathLine("${YtDlpOutputParser.FILE_PREFIX}/storage/emulated/0/video.mp4"),
        )
        assertNull(YtDlpOutputParser.parseFilePathLine("random line"))
        assertFalse(YtDlpOutputParser.META_TEMPLATE.startsWith("after_move"))
    }

    @Test
    fun `info json parser extracts title and full multi-line description`() {
        val description = "Line 1\nLine 2\twith a tab"
        val json = """
            {
              "id": "abc123",
              "title": "My title",
              "uploader": "Channel",
              "duration": 125.4,
              "thumbnail": "https://i.ytimg.com/x.jpg",
              "description": "Line 1\nLine 2\twith a tab"
            }
        """.trimIndent()
        val metadata = YtDlpOutputParser.parseInfoJson(json)
        assertNotNull(metadata)
        assertEquals("abc123", metadata?.videoId)
        assertEquals("My title", metadata?.title)
        assertEquals("Channel", metadata?.uploader)
        assertEquals(125L, metadata?.durationSeconds)
        assertEquals(description, metadata?.description)

        val merged = YtDlpOutputParser.mergeMetadata(
            metadata,
            DownloadMetadata(title = "Fallback title", uploader = "Fallback channel"),
        )
        assertEquals("My title", merged.title)
        assertEquals("Channel", merged.uploader)
        assertEquals(description, merged.description)
        assertNull(YtDlpOutputParser.parseInfoJson("not json"))
    }

    @Test
    fun `managed sidecars persist shared-storage items and reconcile with media callback`() {
        val dir = tempDir()
        val uri = "content://media/external/downloads/42"
        val shared = item("shared").copy(
            filePath = uri,
            description = "Saved description",
            sharedUris = listOf("content://media/external/downloads/43"),
        )
        assertTrue(OfflineLibrarySidecars.write(shared, dir))
        val restored = OfflineLibrarySidecars.readAll(dir) { it == uri }
        assertEquals(listOf("shared"), restored.map { it.id })
        assertEquals("Saved description", restored.first().description)
        assertEquals(emptyList<OfflineMediaItem>(), OfflineLibrarySidecars.readAll(dir) { false })

        val store = OfflineLibraryStore(File(dir, "index.json"))
        val result = OfflineLibraryMaintenance.reconcile(
            dir,
            store,
            nowMillis = 10_000L,
            mediaExists = { it == uri },
        )
        assertEquals(1, result.restoredFromSidecars)
        assertEquals(uri, result.state.items.single().filePath)
    }
}

class ErrorClassifierTest {
    @Test
    fun `classifies bot checks and rate limits`() {
        assertEquals(
            YtDlpErrorKind.BOT_CHECK,
            YtDlpErrorClassifier.classify("ERROR: [youtube] abc: Sign in to confirm you're not a bot."),
        )
        assertEquals(
            YtDlpErrorKind.BOT_CHECK,
            YtDlpErrorClassifier.classify("ERROR: unable to download video data: HTTP Error 403: Forbidden (googlevideo.com)"),
        )
        assertEquals(
            YtDlpErrorKind.RATE_LIMITED,
            YtDlpErrorClassifier.classify("ERROR: HTTP Error 429: Too Many Requests"),
        )
        assertTrue(YtDlpErrorClassifier.isBotProtection(YtDlpErrorKind.BOT_CHECK))
        assertTrue(YtDlpErrorClassifier.isBotProtection(YtDlpErrorKind.RATE_LIMITED))
    }

    @Test
    fun `classifies network errors and permanent errors`() {
        assertEquals(YtDlpErrorKind.NETWORK, YtDlpErrorClassifier.classify("ERROR: Read timed out"))
        assertEquals(
            YtDlpErrorKind.NETWORK,
            YtDlpErrorClassifier.classify("ERROR: Unable to download webpage: connection refused"),
        )
        assertEquals(YtDlpErrorKind.UNSUPPORTED, YtDlpErrorClassifier.classify("ERROR: Unsupported URL"))
        assertEquals(YtDlpErrorKind.LOGIN_REQUIRED, YtDlpErrorClassifier.classify("ERROR: This video is private"))
        assertEquals(YtDlpErrorKind.STORAGE, YtDlpErrorClassifier.classify("OSError: [Errno 28] No space left on device"))
        assertEquals(YtDlpErrorKind.UNKNOWN, YtDlpErrorClassifier.classify(null))
        assertTrue(YtDlpErrorClassifier.isRetryable(YtDlpErrorKind.NETWORK))
        assertFalse(YtDlpErrorClassifier.isRetryable(YtDlpErrorKind.LOGIN_REQUIRED))
        assertFalse(YtDlpErrorClassifier.isRetryable(YtDlpErrorKind.STORAGE))
    }

    @Test
    fun `YouTube format and PoToken failures are retried as bot checks`() {
        assertEquals(
            YtDlpErrorKind.BOT_CHECK,
            YtDlpErrorClassifier.classify(
                "ERROR: [youtube] dQw4w9WgXcQ: Requested format is not available.",
            ),
        )
        assertEquals(
            YtDlpErrorKind.BOT_CHECK,
            YtDlpErrorClassifier.classify(
                "ERROR: [youtube] dQw4w9WgXcQ: Only images are available for download.",
            ),
        )
        assertEquals(
            YtDlpErrorKind.BOT_CHECK,
            YtDlpErrorClassifier.classify(
                "ERROR: [youtube] dQw4w9WgXcQ: Unable to extract player response; PO Token required",
            ),
        )
        // The same format error on a non-YouTube extractor is not treated as a bot check.
        assertEquals(
            YtDlpErrorKind.UNSUPPORTED,
            YtDlpErrorClassifier.classify("ERROR: [vimeo] 123: Requested format is not available"),
        )
        assertEquals(
            YtDlpErrorKind.LOGIN_REQUIRED,
            YtDlpErrorClassifier.classify("ERROR: Sign in to confirm your age"),
        )
    }

    @Test
    fun `format selectors merge up to 720p with progressive fallback`() {
        assertTrue(YtDlpFormat.VIDEO_BEST.selector.contains("bestvideo[height<=720]"))
        assertTrue(YtDlpFormat.VIDEO_BEST.selector.contains("bestaudio"))
        assertTrue(YtDlpFormat.VIDEO_BEST.selector.contains("acodec!=none"))
        assertTrue(YtDlpFormat.VIDEO_720.selector.contains("height<=720"))
        assertTrue(YtDlpFormat.VIDEO_480.selector.contains("height<=480"))
        assertTrue(YtDlpFormat.AUDIO_BEST.audioOnly)
        assertEquals(YtDlpFormat.AUDIO_BEST, YtDlpFormat.fromKey("audio_best"))
        assertEquals(YtDlpFormat.VIDEO_BEST, YtDlpFormat.fromKey("does_not_exist"))
    }
}
