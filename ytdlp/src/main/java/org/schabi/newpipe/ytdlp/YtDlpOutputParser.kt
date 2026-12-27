/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Parses the machine-readable lines printed by yt-dlp during a download. */
object YtDlpOutputParser {
    const val META_PREFIX = "@@NEWESTPIPE_META@@"
    const val FILE_PREFIX = "@@NEWESTPIPE_FILE@@"
    const val META_TEMPLATE =
        "before_dl:$META_PREFIX%(id)s\t%(title)s\t%(uploader)s\t%(duration)s\t%(thumbnail)s"
    const val FILE_TEMPLATE = "after_move:$FILE_PREFIX%(filepath)s"
    const val INFO_JSON_SUFFIX = ".info.json"
    const val DESCRIPTION_SUFFIX = ".description"
    private const val MISSING = "NA"

    fun parseMetadataLine(rawLine: String?): DownloadMetadata? {
        val line = rawLine?.trim() ?: return null
        if (!line.startsWith(META_PREFIX)) return null
        val payload = line.removePrefix(META_PREFIX)
        val fields = payload.split('\t', limit = 5)
        val videoId = fields.getOrNull(0).normalizeField()
        val title = fields.getOrNull(1).normalizeField()
        val uploader = fields.getOrNull(2).normalizeField()
        val duration = fields.getOrNull(3).normalizeField()?.toDoubleOrNull()?.toLong() ?: 0L
        val thumbnail = fields.getOrNull(4).normalizeField()
        return DownloadMetadata(
            videoId = videoId,
            title = title,
            uploader = uploader,
            thumbnailUrl = thumbnail,
            durationSeconds = duration.coerceAtLeast(0L),
        )
    }

    fun parseFilePathLine(rawLine: String?): String? {
        val line = rawLine?.trim() ?: return null
        if (!line.startsWith(FILE_PREFIX)) return null
        return line.removePrefix(FILE_PREFIX).trim().normalizeField()
    }

    /**
     * Parses the `.info.json` file written by `yt-dlp --write-info-json`. It contains the full
     * title, description and other metadata that cannot be safely passed on a tab-separated print
     * line (descriptions may contain tabs and newlines).
     */
    fun parseInfoJson(content: String): DownloadMetadata? {
        val root = runCatching {
            Json.parseToJsonElement(content) as? JsonObject
        }.getOrNull() ?: return null
        val metadata = DownloadMetadata(
            videoId = root.stringOrNull("id"),
            title = root.stringOrNull("title"),
            uploader = root.stringOrNull("uploader") ?: root.stringOrNull("channel"),
            thumbnailUrl = root.stringOrNull("thumbnail"),
            durationSeconds = root.doubleOrNull("duration")?.toLong()?.coerceAtLeast(0L) ?: 0L,
            description = root.stringOrNull("description"),
            viewCount = root.longOrNull("view_count") ?: -1L,
            likeCount = root.longOrNull("like_count") ?: -1L,
            dislikeCount = root.longOrNull("dislike_count") ?: -1L,
            uploaderUrl = root.stringOrNull("uploader_url") ?: root.stringOrNull("channel_url"),
            uploaderSubscriberCount = root.longOrNull("channel_follower_count") ?: -1L,
            uploaderVerified = root.booleanOrNull("channel_is_verified") ?: false,
        )
        return metadata.takeIf {
            it.videoId != null || it.title != null || it.description != null ||
                it.uploader != null || it.viewCount >= 0L || it.likeCount >= 0L
        }
    }

    /** Prefers non-null/richer fields from [primary] and falls back to [fallback]. */
    fun mergeMetadata(primary: DownloadMetadata?, fallback: DownloadMetadata): DownloadMetadata {
        if (primary == null) return fallback
        return DownloadMetadata(
            videoId = primary.videoId ?: fallback.videoId,
            title = primary.title ?: fallback.title,
            uploader = primary.uploader ?: fallback.uploader,
            thumbnailUrl = primary.thumbnailUrl ?: fallback.thumbnailUrl,
            durationSeconds = if (primary.durationSeconds > 0L) {
                primary.durationSeconds
            } else {
                fallback.durationSeconds
            },
            description = primary.description?.takeIf { it.isNotBlank() } ?: fallback.description,
            viewCount = if (primary.viewCount >= 0L) primary.viewCount else fallback.viewCount,
            likeCount = if (primary.likeCount >= 0L) primary.likeCount else fallback.likeCount,
            dislikeCount = if (primary.dislikeCount >= 0L) {
                primary.dislikeCount
            } else {
                fallback.dislikeCount
            },
            uploaderUrl = primary.uploaderUrl ?: fallback.uploaderUrl,
            uploaderSubscriberCount = if (primary.uploaderSubscriberCount >= 0L) {
                primary.uploaderSubscriberCount
            } else {
                fallback.uploaderSubscriberCount
            },
            uploaderVerified = primary.uploaderVerified || fallback.uploaderVerified,
        )
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive.isString) {
            return primitive.contentOrNull?.takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun JsonObject.doubleOrNull(key: String): Double? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.toDoubleOrNull()
    }

    private fun JsonObject.longOrNull(key: String): Long? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.toDoubleOrNull()?.toLong()
    }

    private fun JsonObject.booleanOrNull(key: String): Boolean? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return when (primitive.contentOrNull?.lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }

    private fun String?.normalizeField(): String? {
        val value = this?.trim() ?: return null
        return value.takeUnless { it.isEmpty() || it == MISSING || it == "None" }
    }
}
