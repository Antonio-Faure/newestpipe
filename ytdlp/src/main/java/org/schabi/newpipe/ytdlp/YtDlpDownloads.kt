/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import android.content.Intent
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Public entry point used by the app for everything related to yt-dlp downloads and the offline
 * library.
 */
object YtDlpDownloads {
    /**
     * Enqueues [url] in the controlled yt-dlp queue. If the URL is already available offline or
     * already queued, no duplicate task is created and the existing id is returned.
     */
    @JvmStatic
    @JvmOverloads
    fun enqueue(
        context: Context,
        url: String,
        format: YtDlpFormat = YtDlpFormat.VIDEO_BEST,
        playWhenReady: Boolean = false,
        title: String? = null,
        uploader: String? = null,
        thumbnailUrl: String? = null,
        durationSeconds: Long = 0L,
        videoId: String? = null,
    ): EnqueueResult {
        val trimmedUrl = YtDlpUrlValidator.sanitize(url)
            ?: return EnqueueResult(
                taskId = null,
                errorMessage = "Only http(s) URLs are supported",
            )
        val existingItem = findItemByUrl(context, trimmedUrl)
        if (existingItem != null) {
            return EnqueueResult(taskId = null, existingItemId = existingItem.id)
        }

        val now = System.currentTimeMillis()
        val newTask = DownloadTask(
            id = UUID.randomUUID().toString(),
            url = trimmedUrl,
            formatKey = format.key,
            videoId = videoId?.takeIf { it.isNotBlank() },
            title = title?.takeIf { it.isNotBlank() },
            uploader = uploader?.takeIf { it.isNotBlank() },
            thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() },
            durationSeconds = durationSeconds.coerceAtLeast(0L),
            createdAtMillis = now,
            playWhenReady = playWhenReady,
        )
        val updated = YtDlpStorage.mutateQueue(context) { state ->
            val active = state.tasks.firstOrNull { it.url == trimmedUrl && !it.isTerminal() }
            if (active != null) {
                val merged = active.copy(
                    videoId = active.videoId ?: newTask.videoId,
                    title = active.title ?: newTask.title,
                    uploader = active.uploader ?: newTask.uploader,
                    thumbnailUrl = active.thumbnailUrl ?: newTask.thumbnailUrl,
                    durationSeconds = if (active.durationSeconds > 0L) {
                        active.durationSeconds
                    } else {
                        newTask.durationSeconds
                    },
                    playWhenReady = active.playWhenReady || playWhenReady,
                    updatedAtMillis = now,
                )
                if (merged != active) state.withTask(active.id) { merged } else state
            } else {
                state.enqueue(newTask)
            }
        }
        val task = updated.tasks.firstOrNull { it.url == trimmedUrl && !it.isTerminal() }
        notifyQueueChanged(context)
        YtDlpDownloadService.start(context)
        return EnqueueResult(taskId = task?.id)
    }

    @JvmStatic
    fun cancel(context: Context, taskId: String) {
        YtDlpDownloadService.requestCancel(context, taskId)
    }

    @JvmStatic
    fun retry(context: Context, taskId: String): Boolean {
        val now = System.currentTimeMillis()
        val before = YtDlpStorage.readQueue(context).find(taskId)
        if (before != null && (before.status == TaskStatus.FAILED || before.status == TaskStatus.CANCELLED)) {
            // A retry starts from a clean slate: drop partial files left by the failed attempt so
            // yt-dlp does not resume a potentially corrupted .part file.
            val videoId = before.videoId ?: YouTubeUrl.extractVideoId(before.url)
            runCatching {
                OfflineLibraryMaintenance.deletePartialFiles(
                    YtDlpStorage.downloadsDir(context),
                    videoId,
                )
            }
        }
        val updated = YtDlpStorage.mutateQueue(context) { it.retryTask(taskId, now) }
        val task = updated.find(taskId)
        if (task?.status == TaskStatus.QUEUED) {
            notifyQueueChanged(context)
            YtDlpDownloadService.start(context)
            return true
        }
        return false
    }

    /** Removes a finished (failed, cancelled or completed) task from the persisted queue. */
    fun removeTask(context: Context, taskId: String): Boolean {
        var removed = false
        YtDlpStorage.mutateQueue(context) { state ->
            val task = state.find(taskId)
            if (task != null && task.isTerminal()) {
                removed = true
                state.removeTask(taskId)
            } else {
                state
            }
        }
        return removed
    }

    @JvmStatic
    fun deleteItem(context: Context, itemId: String): Boolean =
        YtDlpStorage.deleteLibraryItem(context, itemId)

    /**
     * Deletes an offline item (file + index) and enqueues a fresh download with the same URL and
     * format. Used when playback detects a corrupted file.
     */
    @JvmStatic
    @JvmOverloads
    fun redownload(context: Context, itemId: String, playWhenReady: Boolean = true): EnqueueResult {
        val item = findItemById(context, itemId)
            ?: return EnqueueResult(taskId = null, errorMessage = "Item not found")
        deleteItem(context, itemId)
        return enqueue(context, item.url, YtDlpFormat.fromKey(item.formatKey), playWhenReady)
    }

    @JvmStatic
    fun findItemByUrl(context: Context, url: String): OfflineMediaItem? {
        val trimmed = url.trim()
        return YtDlpStorage.findLibraryItemByUrlOrVideoId(
            context.applicationContext,
            trimmed,
            YouTubeUrl.extractVideoId(trimmed),
        )
    }

    @JvmStatic
    fun findItemById(context: Context, itemId: String): OfflineMediaItem? =
        YtDlpStorage.readLibrary(context).items.firstOrNull { it.id == itemId }

    /**
     * Returns the current download status of [url]: downloaded (green check), queued or actively
     * downloading (loading), failed, or not downloaded (red check).
     */
    @JvmStatic
    fun downloadStatus(context: Context, url: String?): DownloadStatus {
        val appContext = context.applicationContext
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty() || !trimmed.startsWith("http")) return DownloadStatus()
        val videoId = YouTubeUrl.extractVideoId(trimmed)
        val item = YtDlpStorage.findLibraryItemByUrlOrVideoId(appContext, trimmed, videoId)
        if (item != null) {
            return DownloadStatus(
                state = DownloadUiState.DOWNLOADED,
                progress = 100,
                itemId = item.id,
            )
        }
        val tasks = YtDlpStorage.readQueue(appContext).tasks
            .filter { task ->
                task.url == trimmed ||
                    (videoId != null && (task.videoId == videoId ||
                        YouTubeUrl.extractVideoId(task.url) == videoId))
            }
            .sortedByDescending { it.updatedAtMillis }
        val active = tasks.firstOrNull {
            it.status == TaskStatus.RESOLVING || it.status == TaskStatus.DOWNLOADING
        } ?: tasks.firstOrNull { it.status == TaskStatus.QUEUED }
        if (active != null) {
            return DownloadStatus(
                state = if (active.status == TaskStatus.QUEUED) {
                    DownloadUiState.QUEUED
                } else {
                    DownloadUiState.DOWNLOADING
                },
                progress = active.progress.roundToInt().coerceIn(0, 100),
                taskId = active.id,
                errorMessage = active.errorMessage,
            )
        }
        val failed = tasks.firstOrNull { it.status == TaskStatus.FAILED }
        if (failed != null) {
            return DownloadStatus(
                state = DownloadUiState.FAILED,
                taskId = failed.id,
                errorMessage = failed.errorMessage,
            )
        }
        return DownloadStatus()
    }

    @JvmStatic
    fun downloadFolderLabel(context: Context): String =
        YtDlpStorage.downloadFolderLabel(context.applicationContext)

    private fun notifyQueueChanged(context: Context) {
        runCatching {
            context.applicationContext.sendBroadcast(
                Intent(YtDlpExtras.ACTION_QUEUE_CHANGED).setPackage(context.packageName)
            )
        }
    }

    fun snapshot(context: Context): YtDlpSnapshot {
        ensureReconciled(context)
        val library = YtDlpStorage.readLibrary(context).items
            .sortedByDescending { it.addedAtMillis }
        val queue = YtDlpStorage.readQueue(context).tasks
            .filter { it.status != TaskStatus.COMPLETED }
            .sortedBy { it.createdAtMillis }
        return YtDlpSnapshot(
            items = library,
            tasks = queue,
            ytDlpVersion = YtDlpEngine.version(context),
        )
    }

    fun version(context: Context): String? = YtDlpEngine.version(context)

    fun updateBinary(context: Context, channel: String): UpdateBinaryResult =
        try {
            YtDlpEngine.updateBinary(context, channel)
        } catch (error: Throwable) {
            UpdateBinaryResult(
                updated = false,
                versionName = YtDlpEngine.version(context),
                errorMessage = error.message ?: error.javaClass.simpleName,
            )
        }

    /**
     * Updates the yt-dlp binary at most once per day when automatic updates are enabled. The
     * bundled binary in youtubedl-android may be several months old, while YouTube extraction
     * fixes land in yt-dlp almost every week.
     */
    /**
     * Runs the library reconciliation at most once per minute per process (restores missing
     * index entries from sidecars, removes missing entries and stale partial files).
     */
    @JvmStatic
    @Synchronized
    fun ensureReconciled(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastReconcileAtMillis < RECONCILE_INTERVAL_MS) return
        lastReconcileAtMillis = now
        runCatching { YtDlpStorage.reconcileLibrary(context.applicationContext, now) }
    }

    @Synchronized
    fun autoUpdateIfDue(context: Context) {
        val appContext = context.applicationContext
        if (!YtDlpStorage.isEnabled(appContext) || !YtDlpStorage.autoUpdate(appContext)) return
        val now = System.currentTimeMillis()
        if (now - YtDlpStorage.lastUpdateCheckMillis(appContext) < AUTO_UPDATE_INTERVAL_MS) return
        // Record the attempt first so a broken network does not trigger an update on every task.
        YtDlpStorage.markUpdateChecked(appContext, now)
        val channel = appContext.ytDlpDefaultPrefs().ytDlpUpdateChannel()
        runCatching { YtDlpEngine.updateBinary(appContext, channel) }
    }

    /** Warms up the Python runtime and updates yt-dlp in the background (best effort). */
    fun preload(context: Context) {
        if (!YtDlpStorage.isEnabled(context)) return
        val appContext = context.applicationContext
        Thread({
            runCatching { ensureReconciled(appContext) }
            runCatching { OfflineMetadataEnricher.enrichMissingMetadata(appContext) }
            runCatching { YtDlpEngine.ensureInitialized(appContext) }
            runCatching { autoUpdateIfDue(appContext) }
        }, "ytdlp-preload").start()
    }

    private const val AUTO_UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val RECONCILE_INTERVAL_MS = 60L * 1000L

    @Volatile
    private var lastReconcileAtMillis = 0L
}
