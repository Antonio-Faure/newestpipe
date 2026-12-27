/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.platform

import android.content.Context

/**
 * Hooks into the app-side yt-dlp storage, download service and offline player.
 * Implemented on the app side so this shared module stays independent from the yt-dlp module.
 */
interface OfflineLibraryHost {
    fun snapshot(): OfflineLibrarySnapshot

    fun enqueue(url: String, formatKey: String): OfflineActionResult

    fun cancel(taskId: String)

    fun retry(taskId: String)

    fun dismissTask(taskId: String)

    fun deleteItem(itemId: String)

    fun updateYtDlp(): OfflineActionResult

    fun play(itemId: String)

    fun openYtDlpSettings()
}

internal fun offlineLibraryHost(context: Context): OfflineLibraryHost? =
    loadHost(context, "org.schabi.newpipe.offline.ComposeOfflineLibraryHost")
