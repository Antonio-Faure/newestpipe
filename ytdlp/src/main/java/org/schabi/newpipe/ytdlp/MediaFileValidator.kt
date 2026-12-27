/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File

/**
 * Validates a downloaded media file by opening it with Android's MediaExtractor. A truncated or
 * corrupted container usually fails to open or exposes no audio/video track, which lets the
 * service retry a fresh download instead of indexing a broken file.
 */
object MediaFileValidator {
    data class Result(
        val valid: Boolean,
        val reason: String? = null,
        val trackCount: Int = 0,
    )

    fun validate(file: File): Result {
        if (!file.isFile) return Result(false, "file missing")
        if (file.length() <= 0L) return Result(false, "empty file")
        return validateSource { extractor -> extractor.setDataSource(file.absolutePath) }
    }

    /** Validates a downloaded file stored either in the private library or in shared storage. */
    fun validate(context: Context, path: String): Result = if (OfflineMediaExporter.isSharedContentUri(path)) {
        validateSource { extractor ->
            extractor.setDataSource(context.applicationContext, Uri.parse(path), null)
        }
    } else {
        validate(File(path))
    }

    private fun validateSource(open: (MediaExtractor) -> Unit): Result {
        var extractor: MediaExtractor? = null
        return try {
            extractor = MediaExtractor()
            open(extractor)
            val trackCount = extractor.trackCount
            if (trackCount <= 0) {
                Result(false, "no media track")
            } else {
                var hasMediaTrack = false
                for (index in 0 until trackCount) {
                    val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    if (!mime.isNullOrBlank() &&
                        (mime.startsWith("audio/") || mime.startsWith("video/"))
                    ) {
                        hasMediaTrack = true
                    }
                }
                if (hasMediaTrack) {
                    Result(true, null, trackCount)
                } else {
                    Result(false, "no audio/video track")
                }
            }
        } catch (error: Exception) {
            Result(false, error.message ?: error.javaClass.simpleName)
        } finally {
            runCatching { extractor?.release() }
        }
    }
}
