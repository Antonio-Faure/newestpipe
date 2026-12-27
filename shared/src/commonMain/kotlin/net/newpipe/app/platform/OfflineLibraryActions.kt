/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.platform

/** A downloaded media item shown in the offline library. */
data class OfflineMediaItemUi(
    val id: String,
    val title: String,
    val uploader: String? = null,
    val durationSeconds: Long = 0L,
    val sizeBytes: Long = 0L,
    val isAudio: Boolean = false,
    val thumbnailModel: String? = null,
    val addedAtMillis: Long = 0L,
    val filePath: String = "",
    val description: String? = null,
)

enum class PendingStatus {
    QUEUED,
    RESOLVING,
    DOWNLOADING,
    FAILED,
}

/** A task currently handled by the controlled yt-dlp queue. */
data class PendingDownloadUi(
    val id: String,
    val url: String,
    val title: String? = null,
    val uploader: String? = null,
    val thumbnailModel: String? = null,
    val formatKey: String = "",
    val status: PendingStatus = PendingStatus.QUEUED,
    val progress: Int = 0,
    val errorMessage: String? = null,
    val retryAtMillis: Long? = null,
    val attempts: Int = 0,
)

data class OfflineLibrarySnapshot(
    val items: List<OfflineMediaItemUi> = emptyList(),
    val pending: List<PendingDownloadUi> = emptyList(),
    val totalBytes: Long = 0L,
    val ytDlpVersion: String? = null,
    val available: Boolean = true,
    val nowMillis: Long = 0L,
    val downloadFolder: String? = null,
)

data class OfflineActionResult(
    val success: Boolean,
    val message: String? = null,
)

/** Format keys shared with the Android yt-dlp module. */
object OfflineFormatKeys {
    const val VIDEO_BEST = "video_best"
    const val VIDEO_720 = "video_720"
    const val VIDEO_480 = "video_480"
    const val AUDIO_BEST = "audio_best"

    val all = listOf(VIDEO_BEST, VIDEO_720, VIDEO_480, AUDIO_BEST)
}

/** Platform-specific actions backing the offline library screen. */
interface OfflineLibraryActions {
    val isAvailable: Boolean

    suspend fun snapshot(): OfflineLibrarySnapshot

    suspend fun enqueue(url: String, formatKey: String): OfflineActionResult

    suspend fun cancel(taskId: String)

    suspend fun retry(taskId: String)

    suspend fun dismissTask(taskId: String)

    suspend fun deleteItem(itemId: String)

    suspend fun updateYtDlp(): OfflineActionResult

    fun play(itemId: String)

    /** Opens the yt-dlp settings screen (engine, download-before-watch, stealth, pacing). */
    fun openYtDlpSettings()
}
