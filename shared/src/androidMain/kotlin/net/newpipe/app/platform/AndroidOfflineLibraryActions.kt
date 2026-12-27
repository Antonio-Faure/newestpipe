/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.platform

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Singleton

@Singleton(binds = [OfflineLibraryActions::class])
class AndroidOfflineLibraryActions(context: Context) : OfflineLibraryActions {
    private val host: OfflineLibraryHost? = offlineLibraryHost(context.applicationContext)

    override val isAvailable: Boolean
        get() = host != null

    override suspend fun snapshot(): OfflineLibrarySnapshot =
        if (host == null) {
            OfflineLibrarySnapshot(available = false)
        } else {
            withContext(Dispatchers.IO) { host.snapshot() }
        }

    override suspend fun enqueue(url: String, formatKey: String): OfflineActionResult =
        if (host == null) {
            OfflineActionResult(success = false)
        } else {
            withContext(Dispatchers.IO) { host.enqueue(url, formatKey) }
        }

    override suspend fun cancel(taskId: String) {
        host?.let { withContext(Dispatchers.IO) { it.cancel(taskId) } }
    }

    override suspend fun retry(taskId: String) {
        host?.let { withContext(Dispatchers.IO) { it.retry(taskId) } }
    }

    override suspend fun dismissTask(taskId: String) {
        host?.let { withContext(Dispatchers.IO) { it.dismissTask(taskId) } }
    }

    override suspend fun deleteItem(itemId: String) {
        host?.let { withContext(Dispatchers.IO) { it.deleteItem(itemId) } }
    }

    override suspend fun updateYtDlp(): OfflineActionResult =
        if (host == null) {
            OfflineActionResult(success = false)
        } else {
            withContext(Dispatchers.IO) { host.updateYtDlp() }
        }

    override fun play(itemId: String) {
        host?.play(itemId)
    }

    override fun openYtDlpSettings() {
        host?.openYtDlpSettings()
    }
}
