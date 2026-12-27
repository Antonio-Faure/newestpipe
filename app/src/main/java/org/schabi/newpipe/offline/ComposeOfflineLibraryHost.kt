/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.offline

import android.content.Context
import android.content.Intent
import kotlin.math.roundToInt
import net.newpipe.app.platform.OfflineActionResult
import net.newpipe.app.platform.OfflineLibraryHost
import net.newpipe.app.platform.OfflineLibrarySnapshot
import net.newpipe.app.platform.OfflineMediaItemUi
import net.newpipe.app.platform.PendingDownloadUi
import net.newpipe.app.platform.PendingStatus
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.ytdlp.TaskStatus
import org.schabi.newpipe.ytdlp.YtDlpDownloads
import org.schabi.newpipe.ytdlp.YtDlpExtras
import org.schabi.newpipe.ytdlp.YtDlpFormat
import org.schabi.newpipe.ytdlp.ytDlpDefaultPrefs
import org.schabi.newpipe.ytdlp.ytDlpUpdateChannel

/**
 * App-side implementation of the offline library host, loaded reflectively by the shared module.
 * It bridges the Compose offline library screen to the yt-dlp module and the offline player.
 */
class ComposeOfflineLibraryHost(context: Context) : OfflineLibraryHost {
    private val appContext = context.applicationContext

    override fun snapshot(): OfflineLibrarySnapshot {
        val snapshot = YtDlpDownloads.snapshot(appContext)
        val pending = snapshot.tasks
            .filter { task ->
                task.status == TaskStatus.QUEUED ||
                    task.status == TaskStatus.RESOLVING ||
                    task.status == TaskStatus.DOWNLOADING ||
                    task.status == TaskStatus.FAILED
            }
            .map { task ->
                PendingDownloadUi(
                    id = task.id,
                    url = task.url,
                    title = task.title,
                    formatKey = task.formatKey,
                    status = when (task.status) {
                        TaskStatus.QUEUED -> PendingStatus.QUEUED
                        TaskStatus.RESOLVING -> PendingStatus.RESOLVING
                        TaskStatus.DOWNLOADING -> PendingStatus.DOWNLOADING
                        else -> PendingStatus.FAILED
                    },
                    progress = task.progress.roundToInt().coerceIn(0, 100),
                    errorMessage = task.errorMessage,
                    retryAtMillis = task.retryAtMillis,
                    attempts = task.attempts
                )
            }
        return OfflineLibrarySnapshot(
            items = snapshot.items.map { item ->
                OfflineMediaItemUi(
                    id = item.id,
                    title = item.title,
                    uploader = item.uploader,
                    durationSeconds = item.durationSeconds,
                    sizeBytes = item.sizeBytes,
                    isAudio = item.isAudio,
                    thumbnailModel = item.thumbnailPath?.let { "file://$it" } ?: item.thumbnailUrl,
                    addedAtMillis = item.addedAtMillis,
                    filePath = item.filePath
                )
            },
            pending = pending,
            totalBytes = snapshot.items.sumOf { it.sizeBytes.coerceAtLeast(0L) },
            ytDlpVersion = snapshot.ytDlpVersion,
            available = true,
            nowMillis = System.currentTimeMillis()
        )
    }

    override fun enqueue(url: String, formatKey: String): OfflineActionResult {
        val result = YtDlpDownloads.enqueue(
            context = appContext,
            url = url,
            format = YtDlpFormat.fromKey(formatKey)
        )
        val existingItemId = result.existingItemId
        if (existingItemId != null) {
            play(existingItemId)
            return OfflineActionResult(success = true)
        }
        return if (result.taskId != null) {
            OfflineActionResult(success = true)
        } else {
            OfflineActionResult(success = false, message = result.errorMessage)
        }
    }

    override fun cancel(taskId: String) {
        YtDlpDownloads.cancel(appContext, taskId)
    }

    override fun retry(taskId: String) {
        YtDlpDownloads.retry(appContext, taskId)
    }

    override fun dismissTask(taskId: String) {
        YtDlpDownloads.removeTask(appContext, taskId)
    }

    override fun deleteItem(itemId: String) {
        YtDlpDownloads.deleteItem(appContext, itemId)
    }

    override fun updateYtDlp(): OfflineActionResult {
        val channel = appContext.ytDlpDefaultPrefs().ytDlpUpdateChannel()
        val result = YtDlpDownloads.updateBinary(appContext, channel)
        return OfflineActionResult(
            success = result.errorMessage == null,
            message = result.errorMessage
        )
    }

    override fun play(itemId: String) {
        val item = YtDlpDownloads.findItemById(appContext, itemId) ?: return
        OfflinePlayerActivity.launch(
            context = appContext,
            filePath = item.filePath,
            title = item.title,
            itemId = item.id
        )
    }

    override fun openYtDlpSettings() {
        NavigationHelper.openYtDlpSettings(appContext)
    }

    companion object {
        /** Launches the offline player for an already downloaded item. */
        fun playItem(context: Context, itemId: String, title: String, filePath: String) {
            val intent = Intent(context, OfflinePlayerActivity::class.java).apply {
                putExtra(YtDlpExtras.EXTRA_FILE_PATH, filePath)
                putExtra(YtDlpExtras.EXTRA_TITLE, title)
                putExtra(YtDlpExtras.EXTRA_ITEM_ID, itemId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
