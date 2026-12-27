/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.platform

import org.koin.core.annotation.Singleton

@Singleton(binds = [OfflineLibraryActions::class])
class IOSOfflineLibraryActions : OfflineLibraryActions {
    override val isAvailable = false

    override suspend fun snapshot(): OfflineLibrarySnapshot =
        OfflineLibrarySnapshot(available = false)

    override suspend fun enqueue(url: String, formatKey: String): OfflineActionResult =
        OfflineActionResult(success = false)

    override suspend fun cancel(taskId: String) = Unit

    override suspend fun retry(taskId: String) = Unit

    override suspend fun dismissTask(taskId: String) = Unit

    override suspend fun deleteItem(itemId: String) = Unit

    override suspend fun updateYtDlp(): OfflineActionResult = OfflineActionResult(success = false)

    override fun play(itemId: String) = Unit

    override fun openYtDlpSettings() = Unit
}
