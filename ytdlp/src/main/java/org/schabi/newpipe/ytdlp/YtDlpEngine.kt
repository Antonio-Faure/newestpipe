/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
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
                val appContext = context.applicationContext
                YoutubeDL.getInstance().init(appContext)
                FFmpeg.getInstance().init(appContext)
                initialized = true
            }
        }
    }

    fun version(context: Context): String? {
        val appContext = context.applicationContext
        return YtDlpStorage.installedYtDlpVersion(appContext)
            ?: runCatching {
                YoutubeDL.getInstance().versionName(appContext)?.takeIf { it.isNotBlank() }
                    ?: YoutubeDL.getInstance().version(appContext)?.takeIf { it.isNotBlank() }
            }.getOrNull()
    }

    /**
     * Downloads and verifies (SHA-256 from SHA2-256SUMS) a newer yt-dlp binary, then installs it
     * next to the bundled Python runtime. The initial call may also initialize Python.
     */
    fun updateBinary(context: Context, channel: String): UpdateBinaryResult =
        VerifiedYtDlpUpdater.update(context, channel)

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
        requestConfig: YtDlpRequestConfig,
        onMetadata: (DownloadMetadata) -> Unit,
        onProgress: (Float, Long, String) -> Unit,
    ): CompletedDownload {
        ensureInitialized(context)
        val downloadsDir = YtDlpStorage.downloadsDir(context)
        val request = YoutubeDLRequest(task.url)
        YtDlpArgsBuilder.buildConfig(requestConfig).forEach { option ->
            val value = option.value
            if (value == null) {
                request.addOption(option.name)
            } else {
                request.addOption(option.name, value)
            }
        }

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
        val printedMetadata = stdoutMetadata ?: streamedMetadata ?: DownloadMetadata()

        val printedPath = listOfNotNull(streamedFilePath, stdoutFilePath)
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && File(it).exists() }
        val filePath = printedPath
            ?: findNewestDownloadedFile(downloadsDir, printedMetadata.videoId)
            ?: throw YoutubeDLException(
                "Downloaded file not found in ${downloadsDir.absolutePath}",
            )
        if (!PathSafety.isInside(downloadsDir, filePath)) {
            throw YoutubeDLException("Downloaded file is outside the offline library directory")
        }
        val file = File(filePath).canonicalFile
        if (!file.isFile) {
            throw YoutubeDLException("Downloaded file is not a regular file")
        }
        val infoMetadata = readInfoJson(file, printedMetadata.videoId)
        val metadata = YtDlpOutputParser.mergeMetadata(infoMetadata, printedMetadata)
        return CompletedDownload(
            filePath = file.absolutePath,
            sizeBytes = file.length(),
            videoId = metadata.videoId,
            title = metadata.title,
            uploader = metadata.uploader,
            thumbnailUrl = metadata.thumbnailUrl,
            durationSeconds = metadata.durationSeconds,
            description = metadata.description,
            viewCount = metadata.viewCount,
            likeCount = metadata.likeCount,
            dislikeCount = metadata.dislikeCount,
            uploaderUrl = metadata.uploaderUrl,
            uploaderSubscriberCount = metadata.uploaderSubscriberCount,
            uploaderVerified = metadata.uploaderVerified,
        )
    }

    /** Reads the `.info.json` sidecar written next to [mediaFile], when present. */
    private fun readInfoJson(mediaFile: File, videoId: String?): DownloadMetadata? {
        val directory = mediaFile.parentFile ?: return null
        val stem = mediaFile.name.substringBeforeLast('.', mediaFile.name)
        val expected = File(directory, stem + YtDlpOutputParser.INFO_JSON_SUFFIX)
        val infoFile = expected.takeIf { it.isFile }
            ?: directory.listFiles()
                ?.filter { file ->
                    file.isFile &&
                        file.name.endsWith(YtDlpOutputParser.INFO_JSON_SUFFIX) &&
                        (videoId == null || file.name.contains("[$videoId]"))
                }
                ?.maxByOrNull { it.lastModified() }
            ?: return null
        return runCatching {
            YtDlpOutputParser.parseInfoJson(infoFile.readText())
        }.getOrNull()
    }

    private fun findNewestDownloadedFile(directory: File, videoId: String?): String? {
        val candidates = directory.listFiles()
            ?.filter { file ->
                file.isFile &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(".tmp") &&
                    !file.name.endsWith(".ytdl") &&
                    !file.name.endsWith(YtDlpOutputParser.INFO_JSON_SUFFIX) &&
                    !file.name.endsWith(YtDlpOutputParser.DESCRIPTION_SUFFIX) &&
                    (videoId == null || file.name.contains("[$videoId]"))
            }
            ?: return null
        return candidates.maxByOrNull { it.lastModified() }?.absolutePath
    }
}
