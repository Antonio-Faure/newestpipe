/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

/** High-level download state of a stream URL, used by the detail and player UIs. */
enum class DownloadUiState {
    NOT_DOWNLOADED,
    QUEUED,
    DOWNLOADING,
    DOWNLOADED,
    FAILED,
}

/** Snapshot of the yt-dlp queue/library state for one stream URL. */
data class DownloadStatus(
    val state: DownloadUiState = DownloadUiState.NOT_DOWNLOADED,
    val progress: Int = 0,
    val taskId: String? = null,
    val itemId: String? = null,
    val errorMessage: String? = null,
)
