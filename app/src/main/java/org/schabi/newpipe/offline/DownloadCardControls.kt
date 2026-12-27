/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.offline

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.util.ThemeHelper
import org.schabi.newpipe.ytdlp.DownloadUiState
import org.schabi.newpipe.ytdlp.YtDlpDownloads
import org.schabi.newpipe.ytdlp.YtDlpExtras
import org.schabi.newpipe.ytdlp.YtDlpFormat
import org.schabi.newpipe.ytdlp.YtDlpStorage

/**
 * Binds the download status check and action button shown on the right side of video cards
 * (feed, channel, search and playlists).
 */
object DownloadCardControls {
    /** Picks the highest-resolution thumbnail URL from an extractor image list. */
    @JvmStatic
    fun thumbnailUrl(images: List<Image>?): String? = images
        ?.filter { !it.url.isNullOrBlank() }
        ?.maxByOrNull { image ->
            val width = if (image.width > 0) image.width else 0
            val height = if (image.height > 0) image.height else 0
            width.toLong() * height
        }
        ?.url

    @JvmOverloads
    fun bind(
        context: Context,
        controls: View,
        icon: ImageView,
        progress: ProgressBar,
        button: ImageView,
        url: String?,
        title: String? = null,
        uploader: String? = null,
        thumbnailUrl: String? = null,
        durationSeconds: Long = 0L,
        videoId: String? = null
    ) {
        val appContext = context.applicationContext
        if (url.isNullOrBlank() || !url.startsWith("http") ||
            !YtDlpStorage.isEnabled(appContext)
        ) {
            controls.visibility = View.GONE
            return
        }
        controls.visibility = View.VISIBLE
        button.setOnClickListener {
            handleClick(
                context,
                icon,
                progress,
                button,
                url,
                title,
                uploader,
                thumbnailUrl,
                durationSeconds,
                videoId
            )
        }
        button.setOnLongClickListener {
            handleLongClick(context, url)
            true
        }
        render(context, icon, progress, button, url)
    }

    private fun render(
        context: Context,
        icon: ImageView,
        progress: ProgressBar,
        button: ImageView,
        url: String
    ) {
        val status = YtDlpDownloads.downloadStatus(context.applicationContext, url)
        val actionTint = ThemeHelper.resolveColorFromAttr(
            context,
            android.R.attr.textColorPrimary
        )
        button.imageTintList = ColorStateList.valueOf(actionTint)
        icon.visibility = View.VISIBLE
        progress.visibility = View.GONE
        when (status.state) {
            DownloadUiState.DOWNLOADED -> {
                icon.setImageResource(R.drawable.ic_download_check_circle)
                icon.imageTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.download_status_downloaded)
                )
                icon.contentDescription = context.getString(R.string.ytdlp_status_downloaded)
                button.setImageResource(R.drawable.ic_delete)
                button.contentDescription = context.getString(R.string.ytdlp_action_delete)
            }

            DownloadUiState.QUEUED, DownloadUiState.DOWNLOADING -> {
                icon.visibility = View.GONE
                progress.visibility = View.VISIBLE
                icon.contentDescription = if (status.state == DownloadUiState.QUEUED) {
                    context.getString(R.string.ytdlp_status_queued)
                } else {
                    context.getString(R.string.ytdlp_status_downloading, status.progress)
                }
                button.setImageResource(R.drawable.ic_close)
                button.contentDescription = context.getString(R.string.ytdlp_action_cancel)
            }

            DownloadUiState.FAILED -> {
                icon.setImageResource(R.drawable.ic_download_check_circle)
                icon.imageTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.download_status_not_downloaded)
                )
                icon.contentDescription = context.getString(R.string.ytdlp_status_failed)
                button.setImageResource(R.drawable.ic_refresh)
                button.contentDescription = context.getString(R.string.ytdlp_action_retry)
            }

            DownloadUiState.NOT_DOWNLOADED -> {
                icon.setImageResource(R.drawable.ic_download_check_circle)
                icon.imageTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.download_status_not_downloaded)
                )
                icon.contentDescription = context.getString(R.string.ytdlp_status_not_downloaded)
                button.setImageResource(R.drawable.ic_file_download)
                button.contentDescription = context.getString(R.string.download)
            }
        }
    }

    @Suppress("LongParameterList")
    private fun handleClick(
        context: Context,
        icon: ImageView,
        progress: ProgressBar,
        button: ImageView,
        url: String,
        title: String?,
        uploader: String?,
        thumbnailUrl: String?,
        durationSeconds: Long,
        videoId: String?
    ) {
        val appContext = context.applicationContext
        val status = YtDlpDownloads.downloadStatus(appContext, url)
        when (status.state) {
            DownloadUiState.DOWNLOADED -> confirmDelete(
                context,
                icon,
                progress,
                button,
                url,
                status.itemId
            )

            DownloadUiState.QUEUED, DownloadUiState.DOWNLOADING -> {
                status.taskId?.let { taskId ->
                    YtDlpDownloads.cancel(appContext, taskId)
                    Toast.makeText(context, R.string.ytdlp_download_cancelled, Toast.LENGTH_SHORT)
                        .show()
                }
                refresh(context, icon, progress, button, url)
            }

            DownloadUiState.FAILED -> {
                status.taskId?.let { taskId ->
                    if (YtDlpDownloads.retry(appContext, taskId)) {
                        Toast.makeText(
                            context,
                            R.string.ytdlp_download_queued_short,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                refresh(context, icon, progress, button, url)
            }

            DownloadUiState.NOT_DOWNLOADED -> {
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
                val existingItemId = result.existingItemId
                if (result.taskId != null) {
                    Toast.makeText(
                        context,
                        R.string.ytdlp_download_queued_short,
                        Toast.LENGTH_SHORT
                    ).show()
                } else if (existingItemId != null) {
                    OfflinePlayback.launch(appContext, existingItemId)
                } else {
                    val error = result.errorMessage ?: context.getString(R.string.general_error)
                    Toast.makeText(
                        context,
                        context.getString(R.string.ytdlp_download_failed, error),
                        Toast.LENGTH_LONG
                    ).show()
                }
                refresh(context, icon, progress, button, url)
            }
        }
    }

    private fun confirmDelete(
        context: Context,
        icon: ImageView,
        progress: ProgressBar,
        button: ImageView,
        url: String,
        itemId: String?
    ) {
        val appContext = context.applicationContext
        val activity = context as? Activity
        if (itemId == null || activity == null || activity.isFinishing) {
            if (itemId != null) {
                YtDlpDownloads.deleteItem(appContext, itemId)
                Toast.makeText(context, R.string.ytdlp_deleted, Toast.LENGTH_SHORT).show()
                notifyQueueChanged(appContext)
            }
            refresh(context, icon, progress, button, url)
            return
        }
        val status = YtDlpDownloads.downloadStatus(appContext, url)
        val title = status.itemId?.let { id ->
            YtDlpDownloads.findItemById(appContext, id)?.title
        }.orEmpty()
        AlertDialog.Builder(activity)
            .setTitle(R.string.ytdlp_delete_title)
            .setMessage(activity.getString(R.string.ytdlp_delete_message, title))
            .setPositiveButton(R.string.ytdlp_playback_delete) { _, _ ->
                YtDlpDownloads.deleteItem(appContext, itemId)
                Toast.makeText(context, R.string.ytdlp_deleted, Toast.LENGTH_SHORT).show()
                notifyQueueChanged(appContext)
                refresh(context, icon, progress, button, url)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun handleLongClick(context: Context, url: String) {
        val status = YtDlpDownloads.downloadStatus(context.applicationContext, url)
        if (status.state == DownloadUiState.DOWNLOADED) {
            status.itemId?.let { OfflinePlayback.launch(context.applicationContext, it) }
        }
    }

    private fun refresh(
        context: Context,
        icon: ImageView,
        progress: ProgressBar,
        button: ImageView,
        url: String
    ) {
        notifyQueueChanged(context.applicationContext)
        render(context, icon, progress, button, url)
    }

    private fun notifyQueueChanged(context: Context) {
        runCatching {
            context.sendBroadcast(
                Intent(YtDlpExtras.ACTION_QUEUE_CHANGED).setPackage(context.packageName)
            )
        }
    }
}
