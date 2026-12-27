/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import java.io.File

/**
 * Small JSON metadata sidecar written next to each downloaded media file. If the library index
 * is lost or corrupted, the library can be rebuilt from these sidecars.
 */
object OfflineLibrarySidecars {
    const val SUFFIX = ".meta.json"

    fun sidecarFileFor(mediaFilePath: String): File = File(mediaFilePath + SUFFIX)

    fun write(item: OfflineMediaItem): Boolean = runCatching {
        val file = sidecarFileFor(item.filePath)
        val content = YtDlpJson.encodeToString(OfflineMediaItem.serializer(), item)
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(content)
        if (!temp.renameTo(file)) {
            file.writeText(content)
            temp.delete()
        }
        true
    }.getOrDefault(false)

    fun deleteFor(mediaFilePath: String) {
        runCatching { sidecarFileFor(mediaFilePath).delete() }
    }

    fun decode(content: String): OfflineMediaItem? = runCatching {
        YtDlpJson.decodeFromString(OfflineMediaItem.serializer(), content)
    }.getOrNull()

    /** Reads valid sidecars whose media file still exists inside [downloadsDir]. */
    fun readAll(downloadsDir: File): List<OfflineMediaItem> {
        val files = downloadsDir.listFiles() ?: return emptyList()
        return files.asSequence()
            .filter { it.isFile && it.name.endsWith(SUFFIX) }
            .mapNotNull { sidecar ->
                val item = runCatching { decode(sidecar.readText()) }.getOrNull()
                    ?: return@mapNotNull null
                if (item.filePath.isBlank() ||
                    !PathSafety.isInside(downloadsDir, item.filePath) ||
                    !File(item.filePath).isFile
                ) {
                    null
                } else {
                    item
                }
            }
            .distinctBy { it.id }
            .toList()
    }
}

/** Library reconciliation and partial-download cleanup helpers. */
object OfflineLibraryMaintenance {
    const val STALE_PARTIAL_AGE_MS = 7L * 24L * 60L * 60L * 1000L

    data class ReconcileResult(
        val state: OfflineLibraryState,
        val removedMissing: Int,
        val restoredFromSidecars: Int,
        val removedStalePartials: Int,
        val removedOrphanSidecars: Int,
    )

    /**
     * Reconciles the index with what is actually on disk:
     * - removes index entries whose media file disappeared;
     * - restores missing entries from the `.meta.json` sidecars (index lost/corrupted);
     * - deletes sidecars whose media file no longer exists;
     * - deletes stale `.part` / `.ytdl` / `.tmp` files older than [stalePartialAgeMs].
     */
    fun reconcile(
        downloadsDir: File,
        store: OfflineLibraryStore,
        nowMillis: Long,
        stalePartialAgeMs: Long = STALE_PARTIAL_AGE_MS,
    ): ReconcileResult {
        val state = store.load()
        val existing = state.items.filter { item ->
            PathSafety.isInside(downloadsDir, item.filePath) && File(item.filePath).isFile
        }
        val removedMissing = state.items.size - existing.size
        val existingIds = existing.map { it.id }.toSet()
        val restored = OfflineLibrarySidecars.readAll(downloadsDir)
            .filter { it.id !in existingIds }
        val merged = (existing + restored)
            .distinctBy { it.id }
            .sortedByDescending { it.addedAtMillis }

        val files = downloadsDir.listFiles().orEmpty()
        var removedOrphanSidecars = 0
        files.asSequence()
            .filter { it.isFile && it.name.endsWith(OfflineLibrarySidecars.SUFFIX) }
            .forEach { sidecar ->
                val mediaPath = sidecar.absolutePath.removeSuffix(OfflineLibrarySidecars.SUFFIX)
                if (!PathSafety.isInside(downloadsDir, mediaPath) || !File(mediaPath).isFile) {
                    if (sidecar.delete()) removedOrphanSidecars++
                }
            }

        var removedStalePartials = 0
        files.asSequence()
            .filter { it.isFile && isPartialFile(it.name) }
            .forEach { partial ->
                if (nowMillis - partial.lastModified() > stalePartialAgeMs) {
                    if (partial.delete()) removedStalePartials++
                }
            }

        val updated = state.copy(items = merged)
        if (updated != state) store.save(updated)
        return ReconcileResult(
            state = updated,
            removedMissing = removedMissing,
            restoredFromSidecars = restored.size,
            removedStalePartials = removedStalePartials,
            removedOrphanSidecars = removedOrphanSidecars,
        )
    }

    fun isPartialFile(name: String): Boolean =
        name.endsWith(".part") || name.endsWith(".ytdl") || name.endsWith(".tmp")

    /** Deletes partial downloads matching a video id (used before a clean manual retry). */
    fun deletePartialFiles(downloadsDir: File, videoId: String?): Int {
        if (videoId.isNullOrBlank()) return 0
        val marker = "[$videoId]"
        var deleted = 0
        downloadsDir.listFiles().orEmpty()
            .filter { it.isFile && isPartialFile(it.name) && it.name.contains(marker) }
            .forEach { if (it.delete()) deleted++ }
        return deleted
    }
}
