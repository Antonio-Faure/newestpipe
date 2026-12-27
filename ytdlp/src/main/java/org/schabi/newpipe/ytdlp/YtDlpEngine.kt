/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/** Thin wrapper around the youtubedl-android library. All calls block and must run off the UI. */
object YtDlpEngine {
    private val initLock = Any()

    @Volatile
    private var initialized = false

    @Throws(YoutubeDLException::class)
    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(initLock) {
            if (!initialized) {
                YoutubeDL.getInstance().init(context.applicationContext)
                initialized = true
            }
        }
    }

    fun version(context: Context): String? = runCatching {
        YoutubeDL.getInstance().versionName(context.applicationContext)?.takeIf { it.isNotBlank() }
            ?: YoutubeDL.getInstance().version(context.applicationContext)?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /**
     * Updates the yt-dlp executable bundled by youtubedl-android. The initial call may also
     * initialize the Python runtime.
     */
    @Throws(YoutubeDLException::class)
    fun updateBinary(context: Context, channel: String): UpdateBinaryResult {
        ensureInitialized(context)
        val updateChannel = if (channel == YtDlpPrefs.CHANNEL_NIGHTLY) {
            YoutubeDL.UpdateChannel.NIGHTLY
        } else {
            YoutubeDL.UpdateChannel.STABLE
        }
        val status = YoutubeDL.getInstance().updateYoutubeDL(
            context.applicationContext,
            updateChannel,
        )
        return UpdateBinaryResult(
            updated = status == YoutubeDL.UpdateStatus.DONE,
            versionName = version(context),
        )
    }

    fun cancelProcess(taskId: String): Boolean = runCatching {
        YoutubeDL.getInstance().destroyProcessById(taskId)
    }.getOrDefault(false)

    /**
     * Runs a download for [task] in a single yt-dlp invocation. Metadata is printed before the
     * download starts and the final file path after the media has been moved in place, which
     * avoids a second yt-dlp request (fewer requests means fewer bot checks).
     */
    @Throws(YoutubeDLException::class, InterruptedException::class, YoutubeDL.CanceledException::class)
    fun execute(
        context: Context,
        task: DownloadTask,
        format: YtDlpFormat,
        onMetadata: (DownloadMetadata) -> Unit,
        onProgress: (Float, Long, String) -> Unit,
    ): CompletedDownload {
        ensureInitialized(context)
        val downloadsDir = YtDlpStorage.downloadsDir(context)
        val outputTemplate = File(downloadsDir, "%(title).120B [%(id)s].%(ext)s").absolutePath
        val request = YoutubeDLRequest(task.url)
            .addOption("--no-playlist")
            .addOption("--no-mtime")
            .addOption("--newline")
            .addOption("--progress")
            .addOption("--no-warnings")
            .addOption("--socket-timeout", "15")
            .addOption("--retries", "3")
            .addOption("--fragment-retries", "3")
            .addOption("--continue")
            .addOption("-f", format.selector)
            .addOption("-o", outputTemplate)
            .addOption("--print", YtDlpOutputParser.META_TEMPLATE)
            .addOption("--print", YtDlpOutputParser.FILE_TEMPLATE)

        var streamedMetadata: DownloadMetadata? = null
        var streamedFilePath: String? = null
        val callback: (Float, Long, String) -> Unit = { progress, eta, line ->
            YtDlpOutputParser.parseMetadataLine(line)?.let { metadata ->
                streamedMetadata = metadata
                onMetadata(metadata)
            }
            YtDlpOutputParser.parseFilePathLine(line)?.let { path ->
                streamedFilePath = path
            }
            onProgress(progress, eta, line)
        }

        val response = YoutubeDL.getInstance().execute(request, task.id, callback)

        val stdoutMetadata = response.out
            .lineSequence()
            .mapNotNull { YtDlpOutputParser.parseMetadataLine(it) }
            .lastOrNull()
        val stdoutFilePath = response.out
            .lineSequence()
            .mapNotNull { YtDlpOutputParser.parseFilePathLine(it) }
            .lastOrNull()
        val metadata = stdoutMetadata ?: streamedMetadata ?: DownloadMetadata()

        val printedPath = listOfNotNull(streamedFilePath, stdoutFilePath)
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && File(it).exists() }
        val filePath = printedPath
            ?: findNewestDownloadedFile(downloadsDir, metadata.videoId)
            ?: throw YoutubeDLException(
                "Downloaded file not found in ${downloadsDir.absolutePath}",
            )
        val file = File(filePath)
        return CompletedDownload(
            filePath = file.absolutePath,
            sizeBytes = file.length(),
            videoId = metadata.videoId,
            title = metadata.title,
            uploader = metadata.uploader,
            thumbnailUrl = metadata.thumbnailUrl,
            durationSeconds = metadata.durationSeconds,
        )
    }

    private fun findNewestDownloadedFile(directory: File, videoId: String?): String? {
        val candidates = directory.listFiles()
            ?.filter { file ->
                file.isFile &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(".tmp") &&
                    !file.name.endsWith(".ytdl") &&
                    (videoId == null || file.name.contains("[$videoId]"))
            }
            ?: return null
        return candidates.maxByOrNull { it.lastModified() }?.absolutePath
    }
}
