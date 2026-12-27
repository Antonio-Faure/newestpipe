/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import java.io.File
import java.io.IOException

/** Helpers to keep all file operations constrained to the app's offline library directories. */
object PathSafety {
    /**
     * Returns true when [filePath] resolves (symlinks included) to a file strictly inside
     * [directory].
     */
    fun isInside(directory: File, filePath: String): Boolean {
        if (filePath.isBlank()) return false
        return try {
            val canonicalDirectory = directory.canonicalFile
            val canonicalFile = File(filePath).canonicalFile
            canonicalFile != canonicalDirectory &&
                canonicalFile.path.startsWith(canonicalDirectory.path + File.separator)
        } catch (error: IOException) {
            false
        } catch (error: SecurityException) {
            false
        }
    }
}

/** Rejects anything that is not a well-formed http(s) URL (yt-dlp argument injection guard). */
object YtDlpUrlValidator {
    private const val MAX_URL_LENGTH = 2048

    fun sanitize(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return null
        if (trimmed.startsWith("-")) return null
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) return null
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        if (uri.userInfo != null) return null
        return trimmed
    }
}
