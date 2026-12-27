/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import java.io.File
import java.util.Locale
import kotlinx.serialization.json.Json

internal val YtDlpJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** File-backed queue state with atomic writes. */
class QueueStore(private val file: File, private val json: Json = YtDlpJson) {
    fun load(): QueueState {
        if (!file.exists()) return QueueState()
        return runCatching {
            json.decodeFromString(QueueState.serializer(), file.readText())
        }.getOrElse {
            // Never crash the download service because of a corrupted state file: move it aside
            // and start from a clean queue.
            runCatching { file.renameTo(File(file.parentFile, "${file.name}.corrupt")) }
            QueueState()
        }
    }

    fun save(state: QueueState) {
        writeAtomically(json.encodeToString(QueueState.serializer(), state))
    }

    private fun writeAtomically(content: String) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(content)
        if (!temp.renameTo(file)) {
            file.writeText(content)
            temp.delete()
        }
    }
}

/** File-backed offline library index with atomic writes. */
class OfflineLibraryStore(private val file: File, private val json: Json = YtDlpJson) {
    fun load(): OfflineLibraryState {
        if (!file.exists()) return OfflineLibraryState()
        return runCatching {
            json.decodeFromString(OfflineLibraryState.serializer(), file.readText())
        }.getOrElse { OfflineLibraryState() }
    }

    fun save(state: OfflineLibraryState) {
        file.parentFile?.mkdirs()
        val content = json.encodeToString(OfflineLibraryState.serializer(), state)
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(content)
        if (!temp.renameTo(file)) {
            file.writeText(content)
            temp.delete()
        }
    }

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
        val existing = state.items.filter { File(it.filePath).exists() }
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
