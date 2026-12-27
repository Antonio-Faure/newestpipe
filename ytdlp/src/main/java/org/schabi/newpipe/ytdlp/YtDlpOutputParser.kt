/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

/** Parses the machine-readable lines printed by yt-dlp during a download. */
object YtDlpOutputParser {
    const val META_PREFIX = "@@NEWESTPIPE_META@@"
    const val FILE_PREFIX = "@@NEWESTPIPE_FILE@@"
    const val META_TEMPLATE =
        "before_dl:$META_PREFIX%(id)s\t%(title)s\t%(uploader)s\t%(duration)s\t%(thumbnail)s"
    const val FILE_TEMPLATE = "after_move:$FILE_PREFIX%(filepath)s"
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

    private fun String?.normalizeField(): String? {
        val value = this?.trim() ?: return null
        return value.takeUnless { it.isEmpty() || it == MISSING || it == "None" }
    }
}
