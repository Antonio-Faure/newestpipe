/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import kotlinx.serialization.Serializable

/** yt-dlp format presets exposed in the app. */
enum class YtDlpFormat(
    val key: String,
    val selector: String,
    val audioOnly: Boolean = false,
) {
    /**
     * Best video capped at 720p, merging separate video and audio streams with the bundled
     * ffmpeg when needed. Prefers H.264/AAC MP4 tracks for maximum player compatibility, then
     * falls back to progressive streams on services that only expose muxed formats.
     */
    VIDEO_BEST(
        key = "video_best",
        selector = "bestvideo[height<=720][ext=mp4][vcodec^=avc1]+bestaudio[ext=m4a]/" +
            "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/" +
            "bestvideo[height<=720]+bestaudio/" +
            "best[height<=720][ext=mp4][vcodec!=none][acodec!=none]/" +
            "best[height<=720][vcodec!=none][acodec!=none]/" +
            "best[ext=mp4]/best",
    ),
    VIDEO_720(
        key = "video_720",
        selector = "bestvideo[height<=720][ext=mp4][vcodec^=avc1]+bestaudio[ext=m4a]/" +
            "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/" +
            "bestvideo[height<=720]+bestaudio/" +
            "best[height<=720][ext=mp4][vcodec!=none][acodec!=none]/" +
            "best[height<=720][vcodec!=none][acodec!=none]/" +
            "best[ext=mp4]/best",
    ),
    VIDEO_480(
        key = "video_480",
        selector = "bestvideo[height<=480][ext=mp4][vcodec^=avc1]+bestaudio[ext=m4a]/" +
            "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/" +
            "bestvideo[height<=480]+bestaudio/" +
            "best[height<=480][ext=mp4][vcodec!=none][acodec!=none]/" +
            "best[height<=480][vcodec!=none][acodec!=none]/" +
            "best[ext=mp4]/best",
    ),
    AUDIO_BEST(
        key = "audio_best",
        selector = "bestaudio[ext=m4a]/bestaudio",
        audioOnly = true,
    );

    companion object {
        fun fromKey(key: String): YtDlpFormat = entries.firstOrNull { it.key == key } ?: VIDEO_BEST
    }
}

/** Severity/type of a yt-dlp failure, used to decide whether and how to retry. */
@Serializable
enum class YtDlpErrorKind {
    BOT_CHECK,
    RATE_LIMITED,
    NETWORK,
    UNSUPPORTED,
    LOGIN_REQUIRED,
    STORAGE,
    UNKNOWN,
}

@Serializable
enum class TaskStatus {
    QUEUED,
    RESOLVING,
    DOWNLOADING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

/** A single yt-dlp download task persisted in the controlled queue. */
@Serializable
data class DownloadTask(
    val id: String,
    val url: String,
    val formatKey: String = YtDlpFormat.VIDEO_BEST.key,
    val videoId: String? = null,
    val title: String? = null,
    val uploader: String? = null,
    val thumbnailUrl: String? = null,
    val durationSeconds: Long = 0L,
    val status: TaskStatus = TaskStatus.QUEUED,
    val progress: Float = 0f,
    val attempts: Int = 0,
    val errorKind: YtDlpErrorKind? = null,
    val errorMessage: String? = null,
    val retryAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long = createdAtMillis,
    val playWhenReady: Boolean = false,
    val localFilePath: String? = null,
    val sizeBytes: Long = 0L,
)

/** Result of one yt-dlp invocation, ready to be indexed in the offline library. */
data class CompletedDownload(
    val filePath: String,
    val sizeBytes: Long,
    val videoId: String?,
    val title: String?,
    val uploader: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val description: String? = null,
    val viewCount: Long = -1L,
    val likeCount: Long = -1L,
    val dislikeCount: Long = -1L,
    val uploaderUrl: String? = null,
    val uploaderSubscriberCount: Long = -1L,
    val uploaderVerified: Boolean = false,
)

/** Metadata parsed from yt-dlp's `before_dl` print line or its `.info.json` sidecar. */
data class DownloadMetadata(
    val videoId: String? = null,
    val title: String? = null,
    val uploader: String? = null,
    val thumbnailUrl: String? = null,
    val durationSeconds: Long = 0L,
    val description: String? = null,
    val viewCount: Long = -1L,
    val likeCount: Long = -1L,
    val dislikeCount: Long = -1L,
    val uploaderUrl: String? = null,
    val uploaderSubscriberCount: Long = -1L,
    val uploaderVerified: Boolean = false,
)

/** A finished offline library item backed by a file on disk or a MediaStore URI. */
@Serializable
data class OfflineMediaItem(
    val id: String,
    val taskId: String? = null,
    val url: String,
    val videoId: String? = null,
    val title: String,
    val uploader: String? = null,
    val thumbnailUrl: String? = null,
    val thumbnailPath: String? = null,
    val durationSeconds: Long = 0L,
    val filePath: String,
    val mimeType: String = "video/mp4",
    val sizeBytes: Long = 0L,
    val isAudio: Boolean = false,
    val formatKey: String = "",
    val addedAtMillis: Long,
    val description: String? = null,
    val viewCount: Long = -1L,
    val likeCount: Long = -1L,
    val dislikeCount: Long = -1L,
    val uploaderUrl: String? = null,
    val uploaderAvatarPath: String? = null,
    val uploaderSubscriberCount: Long = -1L,
    val uploaderVerified: Boolean = false,
    /** Additional files published alongside the media in the shared Downloads folder. */
    val sharedUris: List<String> = emptyList(),
)

@Serializable
data class OfflineLibraryState(
    val items: List<OfflineMediaItem> = emptyList(),
)

enum class OfflineFilter {
    ALL,
    VIDEO,
    AUDIO,
}

enum class OfflineSort {
    RECENT,
    TITLE,
    SIZE,
}
