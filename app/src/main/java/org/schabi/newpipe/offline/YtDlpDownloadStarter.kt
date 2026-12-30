/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.offline

import android.content.Context
import android.widget.Toast
import org.schabi.newpipe.R
import org.schabi.newpipe.ytdlp.YtDlpDownloads
import org.schabi.newpipe.ytdlp.YtDlpFormat
import org.schabi.newpipe.ytdlp.YtDlpStorage

/**
 * Single entry point for all user-initiated downloads in NewestPipe. Every download (video
 * detail button, long-press menus, play queue menu and share/download intent) goes through the
 * yt-dlp queue and offline library; the legacy NewPipe download dialog is no longer used.
 */
object YtDlpDownloadStarter {
    @JvmStatic
    @JvmOverloads
    fun enqueue(
        context: Context,
        url: String?,
        title: String? = null,
        uploader: String? = null,
        thumbnailUrl: String? = null,
        durationSeconds: Long = 0L,
        videoId: String? = null
    ): Boolean {
        if (url.isNullOrBlank()) {
            return false
        }
        val appContext = context.applicationContext
        if (!YtDlpStorage.isEnabled(appContext)) {
            Toast.makeText(context, R.string.ytdlp_download_disabled, Toast.LENGTH_SHORT).show()
            return false
        }
        val result = YtDlpDownloads.enqueue(
            appContext,
            url,
            YtDlpFormat.VIDEO_BEST,
            false,
            title,
            uploader,
            thumbnailUrl,
            durationSeconds,
            videoId
        )
        return when {
            result.taskId != null -> {
                Toast.makeText(
                    context,
                    R.string.ytdlp_download_queued_short,
                    Toast.LENGTH_SHORT
                ).show()
                true
            }

            result.existingItemId != null -> {
                Toast.makeText(
                    context,
                    R.string.ytdlp_already_downloaded,
                    Toast.LENGTH_SHORT
                ).show()
                true
            }

            else -> {
                val error = result.errorMessage ?: context.getString(R.string.general_error)
                Toast.makeText(
                    context,
                    context.getString(R.string.ytdlp_download_failed, error),
                    Toast.LENGTH_LONG
                ).show()
                false
            }
        }
    }
}
