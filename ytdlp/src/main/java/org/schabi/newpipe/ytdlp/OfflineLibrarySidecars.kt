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
    private const val MANAGED_SIDECAR_DIR = ".sidecars"

    fun sidecarFileFor(mediaFilePath: String): File = File(mediaFilePath + SUFFIX)

    /** Sidecar location for items published to shared storage (no sibling file on disk). */
    fun managedSidecarFile(downloadsDir: File, itemId: String): File {
        val dir = File(downloadsDir, MANAGED_SIDECAR_DIR).apply { mkdirs() }
        val safeId = itemId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)
        return File(dir, "$safeId$SUFFIX")
    }

    private fun isContentPath(path: String): Boolean = path.startsWith("content://")

    fun write(item: OfflineMediaItem, downloadsDir: File? = null): Boolean = runCatching {
        val file = if (isContentPath(item.filePath)) {
            val dir = downloadsDir ?: return false
            managedSidecarFile(dir, item.id)
        } else {
            sidecarFileFor(item.filePath)
        }
        writeSidecar(file, item)
    }.getOrDefault(false)

    private fun writeSidecar(file: File, item: OfflineMediaItem): Boolean {
        val content = YtDlpJson.encodeToString(OfflineMediaItem.serializer(), item)
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(content)
        if (!temp.renameTo(file)) {
            file.writeText(content)
            temp.delete()
        }
        return true
    }

    fun deleteFor(mediaFilePath: String) {
        runCatching { sidecarFileFor(mediaFilePath).delete() }
    }

    fun deleteManaged(downloadsDir: File, itemId: String) {
        runCatching { managedSidecarFile(downloadsDir, itemId).delete() }
    }

    fun decode(content: String): OfflineMediaItem? = runCatching {
        YtDlpJson.decodeFromString(OfflineMediaItem.serializer(), content)
    }.getOrNull()

    /** Reads valid sidecars whose media file still exists inside [downloadsDir] or in storage. */
    fun readAll(
        downloadsDir: File,
        mediaExists: (String) -> Boolean = { File(it).isFile },
    ): List<OfflineMediaItem> {
        val files = downloadsDir.listFiles() ?: return emptyList()
        val legacy = files.asSequence()
            .filter { it.isFile && it.name.endsWith(SUFFIX) }
            .mapNotNull { sidecar ->
                val item = runCatching { decode(sidecar.readText()) }.getOrNull()
                    ?: return@mapNotNull null
                if (item.filePath.isBlank() ||
                    isContentPath(item.filePath) ||
                    !PathSafety.isInside(downloadsDir, item.filePath) ||
                    !mediaExists(item.filePath)
                ) {
                    null
                } else {
                    item
                }
            }
        val managed = File(downloadsDir, MANAGED_SIDECAR_DIR).listFiles().orEmpty().asSequence()
            .filter { it.isFile && it.name.endsWith(SUFFIX) }
            .mapNotNull { sidecar ->
                val item = runCatching { decode(sidecar.readText()) }.getOrNull()
                    ?: return@mapNotNull null
                if (!isContentPath(item.filePath) || !mediaExists(item.filePath)) {
                    null
                } else {
                    item
                }
            }
        return (legacy + managed).distinctBy { it.id }.toList()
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
        mediaExists: (String) -> Boolean = { File(it).isFile },
    ): ReconcileResult {
        val state = store.load()
        val existing = state.items.filter { item ->
            val path = item.filePath
            if (path.startsWith("content://")) {
                mediaExists(path)
            } else {
                PathSafety.isInside(downloadsDir, path) && mediaExists(path)
            }
        }
        val removedMissing = state.items.size - existing.size
        val existingIds = existing.map { it.id }.toSet()
        val restored = OfflineLibrarySidecars.readAll(downloadsDir, mediaExists)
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
                if (!PathSafety.isInside(downloadsDir, mediaPath) || !mediaExists(mediaPath)) {
                    if (sidecar.delete()) removedOrphanSidecars++
                }
            }
        File(downloadsDir, ".sidecars").listFiles().orEmpty().asSequence()
            .filter { it.isFile && it.name.endsWith(OfflineLibrarySidecars.SUFFIX) }
            .forEach { sidecar ->
                val item = runCatching { OfflineLibrarySidecars.decode(sidecar.readText()) }.getOrNull()
                if (item == null || !item.filePath.startsWith("content://") ||
                    !mediaExists(item.filePath)
                ) {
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
