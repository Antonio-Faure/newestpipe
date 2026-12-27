/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Foreground service running the controlled yt-dlp queue.
 *
 * There is exactly one worker thread, so only one yt-dlp process runs at a time. After a bot
 * check or rate-limit error the whole queue waits for an exponentially growing backoff before
 * retrying, instead of hammering YouTube in a loop.
 */
class YtDlpDownloadService : Service() {
    private val workerLock = Any()
    private var worker: Thread? = null
    private var autoUpdateChecked = false

    @Volatile
    private var isForeground = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> intent.getStringExtra(YtDlpExtras.EXTRA_TASK_ID)?.let(::cancelTask)
        }

        ensureForeground(buildWaitingNotification(getString(R.string.ytdlp_notif_preparing)))
        synchronized(workerLock) {
            if (worker == null) {
                val thread = Thread({ runLoop() }, WORKER_THREAD_NAME)
                worker = thread
                thread.start()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        worker?.interrupt()
        worker = null
        super.onDestroy()
    }

    private fun ensureForeground(notification: Notification) {
        if (!isForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    FOREGROUND_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(FOREGROUND_NOTIFICATION_ID, notification)
            }
            isForeground = true
        } else {
            NotificationManagerCompat.from(this).notify(FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun runLoop() {
        try {
            if (!autoUpdateChecked) {
                autoUpdateChecked = true
                runCatching { YtDlpStorage.reconcileLibrary(this) }
                runCatching { YtDlpDownloads.autoUpdateIfDue(this) }
            }
            while (true) {
                val now = System.currentTimeMillis()
                val state = YtDlpStorage.mutateQueue(this) { it.recoverInterrupted(now) }
                val runnable = state.nextRunnable(now)
                if (runnable == null) {
                    val wakeUp = state.nextWakeUpMillis(now)
                    if (wakeUp == null) break
                    updateWaitingNotification(state, wakeUp)
                    val sleep = wakeUp - System.currentTimeMillis()
                    if (sleep > 0L) {
                        try {
                            Thread.sleep(minOf(sleep, 1_000L))
                        } catch (interrupted: InterruptedException) {
                            Thread.currentThread().interrupt()
                            break
                        }
                    }
                    continue
                }
                processTask(runnable)
            }
        } finally {
            finishLoop()
        }
    }

    private fun finishLoop() {
        var shouldStop = false
        synchronized(workerLock) {
            worker = null
            val now = System.currentTimeMillis()
            val state = YtDlpStorage.readQueue(this)
            if (state.nextWakeUpMillis(now) != null) {
                val thread = Thread({ runLoop() }, WORKER_THREAD_NAME)
                worker = thread
                thread.start()
            } else {
                shouldStop = true
            }
        }
        if (shouldStop) {
            stopForegroundCompat()
            stopSelf()
        }
    }

    private fun stopForegroundCompat() {
        if (isForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
    }

    private fun processTask(task: DownloadTask) {
        val now = System.currentTimeMillis()
        YtDlpStorage.mutateQueue(this) { it.markResolving(task.id, now) }
        ensureForeground(
            buildProgressNotification(
                title = task.title ?: task.url,
                progress = 0,
                indeterminate = true,
                cancelTaskId = task.id,
            ),
        )
        notifyQueueChanged()

        var metadata = DownloadMetadata(
            videoId = task.videoId,
            title = task.title,
            uploader = task.uploader,
            thumbnailUrl = task.thumbnailUrl,
            durationSeconds = task.durationSeconds,
        )
        var lastProgressUpdate = 0L

        try {
            val format = YtDlpFormat.fromKey(task.formatKey)
            val requestConfig = buildRequestConfig(task, format)
            val completed = YtDlpEngine.execute(
                context = this,
                task = task,
                requestConfig = requestConfig,
                onMetadata = { parsed ->
                    metadata = parsed
                    val time = System.currentTimeMillis()
                    YtDlpStorage.mutateQueue(this) { it.markDownloading(task.id, time, parsed) }
                    ensureForeground(
                        buildProgressNotification(
                            title = parsed.title ?: task.title ?: task.url,
                            progress = 0,
                            indeterminate = false,
                            cancelTaskId = task.id,
                        ),
                    )
                    notifyQueueChanged()
                },
                onProgress = { progress, _, _ ->
                    val time = System.currentTimeMillis()
                    if (progress in 0f..100f && time - lastProgressUpdate >= PROGRESS_UPDATE_INTERVAL_MS) {
                        lastProgressUpdate = time
                        val clamped = progress.coerceIn(0f, 100f)
                        YtDlpStorage.mutateQueue(this) { state ->
                            val current = state.find(task.id)
                            if (current?.status == TaskStatus.RESOLVING) {
                                state.markDownloading(task.id, time).updateProgress(task.id, clamped, time)
                            } else {
                                state.updateProgress(task.id, clamped, time)
                            }
                        }
                        ensureForeground(
                            buildProgressNotification(
                                title = metadata.title ?: task.title ?: task.url,
                                progress = clamped.toInt(),
                                indeterminate = false,
                                cancelTaskId = task.id,
                            ),
                        )
                    }
                },
            )
            onTaskCompleted(task, format, completed)
        } catch (canceled: YoutubeDL.CanceledException) {
            val time = System.currentTimeMillis()
            YtDlpStorage.mutateQueue(this) { state ->
                val current = state.find(task.id)
                if (current == null || current.isTerminal()) {
                    state
                } else {
                    state.cancelTask(task.id, time)
                }
            }
            notifyQueueChanged()
            broadcastTaskFinished(task, success = false, item = null)
        } catch (error: Throwable) {
            onTaskFailed(task, error)
        }
    }

    private fun buildRequestConfig(task: DownloadTask, format: YtDlpFormat): YtDlpRequestConfig {
        val profile = YtDlpStorage.clientProfile(this)
        val videoId = task.videoId ?: YouTubeUrl.extractVideoId(task.url)
        val currentStep = profile.steps[task.attempts.coerceIn(0, profile.steps.lastIndex)]
        val preparedCookies = runCatching { YtDlpCookieStore.prepareCookies(this) }.getOrNull()
        val authDefaultsApply =
            preparedCookies?.hasAuthCookies == true && profile == YtDlpClientProfile.STEALTH
        val wantsWebPoToken = YtDlpStorage.useWebPoToken(this) && videoId != null &&
            !authDefaultsApply &&
            (profile.prefetchesWebPoToken || currentStep?.requiresWebPoToken == true)
        val poToken = if (wantsWebPoToken) obtainPoToken(videoId) else null
        val cacheDir = if (YtDlpStorage.useCache(this)) {
            YtDlpStorage.cacheDir(this).absolutePath
        } else {
            null
        }
        val outputTemplate = File(
            YtDlpStorage.downloadsDir(this),
            "%(title).120B [%(id)s].%(ext)s",
        ).absolutePath
        return YtDlpRequestConfig(
            outputTemplate = outputTemplate,
            format = format,
            profile = profile,
            attempt = task.attempts,
            poToken = poToken,
            cookiesFile = preparedCookies?.filePath,
            hasAuthCookies = preparedCookies?.hasAuthCookies == true,
            cacheDir = cacheDir,
            sleepRequestsSeconds = YtDlpStorage.sleepRequestsSeconds(this),
        )
    }

    private fun obtainPoToken(videoId: String): YtDlpPoToken? {
        val source = YtDlpStealth.poTokenSource ?: return null
        return runCatching { source.obtain(videoId) }.getOrNull()
    }

    private fun onTaskCompleted(task: DownloadTask, format: YtDlpFormat, completed: CompletedDownload) {
        val mediaFile = File(completed.filePath)
        val validation = MediaFileValidator.validate(mediaFile)
        if (!validation.valid) {
            // Never index a truncated or corrupted file: remove it (and partial files) so the
            // retry downloads a fresh copy, then let the queue backoff handle the retry.
            val videoId = completed.videoId ?: task.videoId ?: YouTubeUrl.extractVideoId(task.url)
            mediaFile.delete()
            OfflineLibrarySidecars.deleteFor(completed.filePath)
            OfflineLibraryMaintenance.deletePartialFiles(YtDlpStorage.downloadsDir(this), videoId)
            throw IOException(
                "Downloaded media failed validation (${validation.reason ?: "unreadable"})",
            )
        }
        val now = System.currentTimeMillis()
        val itemId = completed.videoId ?: task.videoId ?: task.id
        val title = completed.title ?: task.title ?: File(completed.filePath).nameWithoutExtension
        val mimeType = MimeTypes.forPath(completed.filePath, format.audioOnly)
        // Move the finished media + title/description metadata to Download/NewestPipe on
        // Android 10+. If publishing fails, the staged file stays in the private library.
        val published = runCatching {
            OfflineMediaExporter.publish(
                context = this,
                mediaFile = mediaFile,
                mimeType = mimeType,
                videoId = completed.videoId ?: task.videoId ?: YouTubeUrl.extractVideoId(task.url),
            )
        }.getOrDefault(OfflineMediaExporter.PublishResult())
        val finalPath = published.mediaUri ?: completed.filePath
        val thumbnailPath = ThumbnailFetcher.download(this, itemId, completed.thumbnailUrl)
        val uploaderAvatarPath = ThumbnailFetcher.downloadChannelAvatar(
            this,
            itemId,
            completed.uploaderUrl,
        )
        val item = OfflineMediaItem(
            id = itemId,
            taskId = task.id,
            url = task.url,
            videoId = completed.videoId ?: task.videoId,
            title = title,
            uploader = completed.uploader ?: task.uploader,
            thumbnailUrl = completed.thumbnailUrl ?: task.thumbnailUrl,
            thumbnailPath = thumbnailPath,
            durationSeconds = if (completed.durationSeconds > 0L) {
                completed.durationSeconds
            } else {
                task.durationSeconds
            },
            filePath = finalPath,
            mimeType = mimeType,
            sizeBytes = completed.sizeBytes,
            isAudio = format.audioOnly,
            formatKey = format.key,
            addedAtMillis = now,
            description = completed.description,
            viewCount = completed.viewCount,
            likeCount = completed.likeCount,
            dislikeCount = completed.dislikeCount,
            uploaderUrl = completed.uploaderUrl,
            uploaderAvatarPath = uploaderAvatarPath,
            uploaderSubscriberCount = completed.uploaderSubscriberCount,
            uploaderVerified = completed.uploaderVerified,
            sharedUris = published.metadataUris,
        )
        YtDlpStorage.addLibraryItem(this, item)
        YtDlpStorage.mutateQueue(this) {
            it.markCompleted(
                task.id,
                now,
                completed.copy(filePath = finalPath),
                YtDlpStorage.policy(this),
            )
        }
        notifyQueueChanged()
        broadcastTaskFinished(task, success = true, item = item)
        showCompletedNotification(item)
    }

    private fun onTaskFailed(task: DownloadTask, error: Throwable) {
        val now = System.currentTimeMillis()
        val message = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        Log.w(TAG, "yt-dlp task ${task.id} failed: $message")
        val kind = YtDlpErrorClassifier.classify(message)
        if (YtDlpErrorClassifier.isBotProtection(kind)) {
            // A rejected session/PoToken should not be reused for the next attempt.
            runCatching { YtDlpStealth.poTokenSource?.invalidate() }
        }
        val policy = YtDlpStorage.policy(this)
        val updatedState = YtDlpStorage.mutateQueue(this) { state ->
            val current = state.find(task.id)
            if (current == null || current.isTerminal()) {
                return@mutateQueue state
            }
            if (YtDlpErrorClassifier.isRetryable(kind)) {
                state.markRetryableFailure(
                    id = task.id,
                    nowMillis = now,
                    kind = kind,
                    message = message,
                    policy = policy,
                    jitter = Random.nextDouble(),
                )
            } else {
                state.markFailed(task.id, now, kind, message)
            }
        }
        val updatedTask = updatedState.find(task.id)
        if (updatedTask?.status == TaskStatus.FAILED) {
            broadcastTaskFinished(task, success = false, item = null)
            showFailureNotification(updatedTask, message)
        } else {
            updateWaitingNotification(
                updatedState,
                updatedTask?.retryAtMillis ?: updatedState.nextAllowedAtMillis,
            )
        }
        notifyQueueChanged()
    }

    private fun cancelTask(taskId: String) {
        val now = System.currentTimeMillis()
        val state = YtDlpStorage.mutateQueue(this) { it.cancelTask(taskId, now) }
        val task = state.find(taskId)
        if (task?.status == TaskStatus.CANCELLED) {
            YtDlpEngine.cancelProcess(taskId)
            notifyQueueChanged()
            broadcastTaskFinished(task.copy(playWhenReady = false), success = false, item = null)
        }
    }

    private fun broadcastTaskFinished(task: DownloadTask, success: Boolean, item: OfflineMediaItem?) {
        val intent = Intent(YtDlpExtras.ACTION_TASK_FINISHED).apply {
            setPackage(packageName)
            putExtra(YtDlpExtras.EXTRA_TASK_ID, task.id)
            putExtra(YtDlpExtras.EXTRA_PLAY_WHEN_READY, task.playWhenReady)
            putExtra(YtDlpExtras.EXTRA_SUCCESS, success)
            item?.let {
                putExtra(YtDlpExtras.EXTRA_ITEM_ID, it.id)
                putExtra(YtDlpExtras.EXTRA_FILE_PATH, it.filePath)
                putExtra(YtDlpExtras.EXTRA_TITLE, it.title)
            }
        }
        sendBroadcast(intent)
    }

    private fun notifyQueueChanged() {
        sendBroadcast(Intent(YtDlpExtras.ACTION_QUEUE_CHANGED).setPackage(packageName))
    }

    // region Notifications

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val ongoing = NotificationChannel(
            ONGOING_CHANNEL_ID,
            getString(R.string.ytdlp_notif_channel_ongoing_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.ytdlp_notif_channel_ongoing_description)
            setShowBadge(false)
        }
        val done = NotificationChannel(
            DONE_CHANNEL_ID,
            getString(R.string.ytdlp_notif_channel_done_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = getString(R.string.ytdlp_notif_channel_done_description)
        }
        manager.createNotificationChannels(listOf(ongoing, done))
    }

    private fun buildWaitingNotification(text: String): Notification =
        NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.ytdlp_notif_queue_title))
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .build()

    private fun buildProgressNotification(
        title: String,
        progress: Int,
        indeterminate: Boolean,
        cancelTaskId: String?,
    ): Notification {
        val builder = NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(
                if (indeterminate) {
                    getString(R.string.ytdlp_notif_resolving)
                } else {
                    getString(R.string.ytdlp_notif_downloading, progress)
                },
            )
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
        if (indeterminate) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, progress, false)
        }
        if (cancelTaskId != null) {
            val cancelIntent = Intent(this, YtDlpDownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(YtDlpExtras.EXTRA_TASK_ID, cancelTaskId)
            }
            val pending = PendingIntent.getService(
                this,
                cancelTaskId.hashCode(),
                cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.ytdlp_notif_cancel),
                pending,
            )
        }
        return builder.build()
    }

    private fun updateWaitingNotification(state: QueueState, wakeUpMillis: Long) {
        val nextTask = state.tasks
            .filter { it.status == TaskStatus.QUEUED }
            .minByOrNull { maxOf(it.retryAtMillis ?: 0L, state.nextAllowedAtMillis) }
        val now = System.currentTimeMillis()
        val text = if (wakeUpMillis > now + 1_000L) {
            getString(
                R.string.ytdlp_notif_waiting_until,
                formatTime(wakeUpMillis),
                state.queuedCount,
            )
        } else {
            getString(R.string.ytdlp_notif_preparing)
        }
        val title = nextTask?.title ?: nextTask?.url ?: getString(R.string.ytdlp_notif_queue_title)
        val notification = NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .build()
        ensureForeground(notification)
    }

    private fun showCompletedNotification(item: OfflineMediaItem) {
        val completedText = item.uploader?.takeIf { it.isNotBlank() }?.let { uploader ->
            "$uploader — ${getString(R.string.ytdlp_notif_completed)}"
        } ?: getString(R.string.ytdlp_notif_completed)
        val builder = NotificationCompat.Builder(this, DONE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(item.title)
            .setContentText(completedText)
            .setAutoCancel(true)
            .setContentIntent(detailPendingIntent(item))
            .addAction(
                android.R.drawable.ic_media_play,
                getString(R.string.ytdlp_notif_play),
                playerPendingIntent(item),
            )
        NotificationManagerCompat.from(this)
            .notify(COMPLETED_NOTIFICATION_BASE_ID + item.id.hashCode(), builder.build())
    }

    private fun showFailureNotification(task: DownloadTask, message: String) {
        val builder = NotificationCompat.Builder(this, DONE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(getString(R.string.ytdlp_notif_failed_title))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
        NotificationManagerCompat.from(this)
            .notify(FAILED_NOTIFICATION_BASE_ID + task.id.hashCode(), builder.build())
    }

    private fun openAppIntent(): PendingIntent {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: Intent()
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun detailPendingIntent(item: OfflineMediaItem): PendingIntent {
        val intent = offlineItemIntent(item).apply {
            putExtra(YtDlpExtras.EXTRA_OPEN_DETAIL_ONLY, true)
        }
        return PendingIntent.getActivity(
            this,
            item.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun playerPendingIntent(item: OfflineMediaItem): PendingIntent {
        val intent = offlineItemIntent(item)
        return PendingIntent.getActivity(
            this,
            item.id.hashCode() xor 1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun offlineItemIntent(item: OfflineMediaItem): Intent = Intent().apply {
        setClassName(packageName, YtDlpExtras.MAIN_ACTIVITY_CLASS)
        putExtra(YtDlpExtras.EXTRA_ITEM_ID, item.id)
        putExtra(YtDlpExtras.EXTRA_FILE_PATH, item.filePath)
        putExtra(YtDlpExtras.EXTRA_TITLE, item.title)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

    // endregion

    companion object {
        private const val TAG = "YtDlpDownloadService"
        private const val WORKER_THREAD_NAME = "ytdlp-queue-worker"
        private const val ONGOING_CHANNEL_ID = "ytdlp_downloads"
        private const val DONE_CHANNEL_ID = "ytdlp_downloads_done"
        private const val FOREGROUND_NOTIFICATION_ID = 2100
        private const val COMPLETED_NOTIFICATION_BASE_ID = 2200
        private const val FAILED_NOTIFICATION_BASE_ID = 2300
        private const val PROGRESS_UPDATE_INTERVAL_MS = 500L
        private const val ACTION_START = "org.schabi.newpipe.ytdlp.action.START"
        private const val ACTION_CANCEL = "org.schabi.newpipe.ytdlp.action.CANCEL"

        fun start(context: Context) {
            val intent = Intent(context, YtDlpDownloadService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }

        fun requestCancel(context: Context, taskId: String) {
            val intent = Intent(context, YtDlpDownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(YtDlpExtras.EXTRA_TASK_ID, taskId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
