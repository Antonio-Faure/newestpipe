/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

/** Intent extras and broadcast actions shared between the module and the app. */
object YtDlpExtras {
    const val MAIN_ACTIVITY_CLASS = "org.schabi.newpipe.MainActivity"
    const val EXTRA_FILE_PATH = "ytdlp_file_path"
    const val EXTRA_TITLE = "ytdlp_title"
    const val EXTRA_ITEM_ID = "ytdlp_item_id"
    const val EXTRA_OPEN_DETAIL_ONLY = "ytdlp_open_detail_only"

    const val ACTION_QUEUE_CHANGED = "org.schabi.newpipe.ytdlp.action.QUEUE_CHANGED"
    const val ACTION_TASK_FINISHED = "org.schabi.newpipe.ytdlp.action.TASK_FINISHED"
    const val EXTRA_TASK_ID = "ytdlp_task_id"
    const val EXTRA_PLAY_WHEN_READY = "ytdlp_play_when_ready"
    const val EXTRA_SUCCESS = "ytdlp_success"
    const val EXTRA_ERROR_MESSAGE = "ytdlp_error_message"
}
