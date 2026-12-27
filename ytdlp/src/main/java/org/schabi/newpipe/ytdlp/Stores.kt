/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import java.io.File
import java.util.Locale
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

internal val YtDlpJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Shared logic for the small JSON state files: atomic write (temp + rename) and a `.bak` copy of
 * the last valid content. When the main file is corrupted, the backup is restored automatically
 * and the corrupted file is kept as `.corrupt` for diagnostics.
 */
internal object JsonFileHelper {
    fun <T> load(file: File, serializer: KSerializer<T>, empty: () -> T): T {
        val backupFile = backupFile(file)
        if (!file.exists()) {
            return decode(backupFile, serializer) ?: empty()
        }
        val parsed = decode(file, serializer)
        if (parsed != null) return parsed

        // Main file is corrupt: keep a copy for debugging, then try the backup.
        runCatching {
            file.copyTo(File(file.parentFile, "${file.name}.corrupt"), overwrite = true)
        }
        val fromBackup = decode(backupFile, serializer)
        if (fromBackup != null) {
            runCatching {
                val temp = tempFile(file)
                temp.writeText(YtDlpJson.encodeToString(serializer, fromBackup))
                if (!temp.renameTo(file)) {
                    file.writeText(YtDlpJson.encodeToString(serializer, fromBackup))
                    temp.delete()
                }
            }
            return fromBackup
        }
        return empty()
    }

    fun <T> save(file: File, serializer: KSerializer<T>, value: T) {
        val content = YtDlpJson.encodeToString(serializer, value)
        file.parentFile?.mkdirs()
        val temp = tempFile(file)
        temp.writeText(content)
        if (!temp.renameTo(file)) {
            file.writeText(content)
            temp.delete()
        }
        // Mirror the successfully written state into the backup file.
        runCatching { file.copyTo(backupFile(file), overwrite = true) }
    }

    private fun <T> decode(file: File, serializer: KSerializer<T>): T? {
        if (!file.exists() || file.length() == 0L) return null
        return runCatching {
            YtDlpJson.decodeFromString(serializer, file.readText())
        }.getOrNull()
    }

    private fun backupFile(file: File): File = File(file.parentFile, "${file.name}.bak")

    private fun tempFile(file: File): File = File(file.parentFile, "${file.name}.tmp")
}

/** File-backed queue state with atomic writes, backup recovery and corrupt-file quarantine. */
class QueueStore(private val file: File, private val json: Json = YtDlpJson) {
    private val serializer = QueueState.serializer()

    fun load(): QueueState = JsonFileHelper.load(file, serializer) { QueueState() }

    fun save(state: QueueState) = JsonFileHelper.save(file, serializer, state)
}

/**
 * File-backed offline library index with atomic writes and `.bak` recovery. If both the index
 * and its backup are lost or corrupted, [OfflineLibraryMaintenance.reconcile] can rebuild the
 * library from the per-file metadata sidecars.
 */
class OfflineLibraryStore(private val file: File, private val json: Json = YtDlpJson) {
    private val serializer = OfflineLibraryState.serializer()

    fun load(): OfflineLibraryState =
        JsonFileHelper.load(file, serializer) { OfflineLibraryState() }

    fun save(state: OfflineLibraryState) = JsonFileHelper.save(file, serializer, state)

    fun addItem(item: OfflineMediaItem): OfflineLibraryState {
        val state = load()
        val updatedItems = state.items.filterNot { existing ->
            existing.id == item.id || (item.videoId != null && existing.videoId == item.videoId)
        } + item
        val updated = state.copy(items = updatedItems)
        save(updated)
        return updated
    }

    fun removeItem(id: String): OfflineLibraryState {
        val state = load()
        val updated = state.copy(items = state.items.filterNot { it.id == id })
        save(updated)
        return updated
    }

    fun findByUrl(url: String): OfflineMediaItem? =
        load().items.firstOrNull { it.url == url }

    fun findByVideoId(videoId: String): OfflineMediaItem? =
        load().items.firstOrNull { it.videoId == videoId }

    /** Removes index entries whose backing file disappeared (e.g. cleared by the user). */
    fun pruneMissing(): OfflineLibraryState {
        val state = load()
        val existing = state.items.filter { File(it.filePath).isFile }
        if (existing.size != state.items.size) {
            val updated = state.copy(items = existing)
            save(updated)
            return updated
        }
        return state
    }
}

/** Pure filtering/sorting helpers for the offline library screen. */
object OfflineLibraryQuery {
    fun query(
        items: List<OfflineMediaItem>,
        search: String = "",
        filter: OfflineFilter = OfflineFilter.ALL,
        sort: OfflineSort = OfflineSort.RECENT,
    ): List<OfflineMediaItem> {
        val needle = search.trim().lowercase(Locale.ROOT)
        val filtered = items.asSequence()
            .filter { item ->
                when (filter) {
                    OfflineFilter.ALL -> true
                    OfflineFilter.VIDEO -> !item.isAudio
                    OfflineFilter.AUDIO -> item.isAudio
                }
            }
            .filter { item ->
                needle.isEmpty() ||
                    item.title.lowercase(Locale.ROOT).contains(needle) ||
                    item.uploader.orEmpty().lowercase(Locale.ROOT).contains(needle)
            }
            .toList()

        return when (sort) {
            OfflineSort.RECENT -> filtered.sortedByDescending { it.addedAtMillis }
            OfflineSort.TITLE -> filtered.sortedBy { it.title.lowercase(Locale.ROOT) }
            OfflineSort.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }
    }

    fun totalBytes(items: List<OfflineMediaItem>): Long = items.sumOf { it.sizeBytes.coerceAtLeast(0L) }
}

/** Returns the MIME type for a downloaded file path. */
object MimeTypes {
    fun forPath(path: String, audioOnly: Boolean): String {
        val extension = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (extension) {
            "mp4", "m4v" -> if (audioOnly) "audio/mp4" else "video/mp4"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "webm" -> if (audioOnly) "audio/webm" else "video/webm"
            "mkv" -> if (audioOnly) "audio/x-matroska" else "video/x-matroska"
            "opus", "ogg", "oga" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "3gp" -> "video/3gpp"
            else -> if (audioOnly) "audio/*" else "video/*"
        }
    }
}
