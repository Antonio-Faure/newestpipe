/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import java.io.File

/** Snapshot returned to the UI layer. */
data class YtDlpSnapshot(
    val items: List<OfflineMediaItem>,
    val tasks: List<DownloadTask>,
    val ytDlpVersion: String?,
)

data class UpdateBinaryResult(
    val updated: Boolean,
    val versionName: String?,
    val errorMessage: String? = null,
)

/** Result of enqueueing a URL. */
data class EnqueueResult(
    val taskId: String?,
    val existingItemId: String? = null,
    val errorMessage: String? = null,
)

/**
 * Storage layout and synchronized access to the queue and offline library files.
 *
 * All mutations go through the process-wide [lock] so the download service and the UI cannot
 * overwrite each other's changes.
 */
object YtDlpStorage {
    private val lock = Any()

    private fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    fun libraryDir(context: Context): File {
        val appContext = context.applicationContext
        val base = appContext.getExternalFilesDir("offline_library")
            ?: File(appContext.filesDir, "offline_library")
        return base.also { it.mkdirs() }
    }

    fun downloadsDir(context: Context): File = File(libraryDir(context), "downloads").also { it.mkdirs() }

    fun thumbnailsDir(context: Context): File = File(libraryDir(context), "thumbnails").also { it.mkdirs() }

    fun queueFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "ytdlp")
        dir.mkdirs()
        return File(dir, "queue.json")
    }

    fun indexFile(context: Context): File = File(libraryDir(context), "index.json")

    fun queueStore(context: Context): QueueStore = QueueStore(queueFile(context))

    fun libraryStore(context: Context): OfflineLibraryStore = OfflineLibraryStore(indexFile(context))

    @JvmStatic
    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(
        YtDlpPrefs.KEY_ENABLED,
        YtDlpPrefs.DEFAULT_ENABLED,
    )

    @JvmStatic
    fun isDownloadBeforeWatchEnabled(context: Context): Boolean = isEnabled(context) && prefs(context)
        .getBoolean(
            YtDlpPrefs.KEY_DOWNLOAD_BEFORE_WATCH,
            YtDlpPrefs.DEFAULT_DOWNLOAD_BEFORE_WATCH,
        )

    fun policy(context: Context): QueuePolicy {
        val preferences = prefs(context)
        val minDelay = preferences.intValue(
            YtDlpPrefs.KEY_MIN_DELAY_SECONDS,
            YtDlpPrefs.DEFAULT_MIN_DELAY_SECONDS,
        )
        val baseBackoff = preferences.intValue(
            YtDlpPrefs.KEY_BASE_BACKOFF_SECONDS,
            YtDlpPrefs.DEFAULT_BASE_BACKOFF_SECONDS,
        )
        val maxBackoff = preferences.intValue(
            YtDlpPrefs.KEY_MAX_BACKOFF_SECONDS,
            YtDlpPrefs.DEFAULT_MAX_BACKOFF_SECONDS,
        )
        val maxRetries = preferences.intValue(
            YtDlpPrefs.KEY_MAX_RETRIES,
            YtDlpPrefs.DEFAULT_MAX_RETRIES,
        )
        return QueuePolicy.fromSeconds(minDelay, baseBackoff, maxBackoff, maxRetries)
    }

    private fun SharedPreferences.intValue(key: String, defaultValue: Int): Int =
        getString(key, defaultValue.toString())?.toIntOrNull() ?: defaultValue

    fun readQueue(context: Context): QueueState = synchronized(lock) {
        queueStore(context).load()
    }

    fun mutateQueue(context: Context, transform: (QueueState) -> QueueState): QueueState =
        synchronized(lock) {
            val store = queueStore(context)
            val updated = transform(store.load())
            store.save(updated)
            updated
        }

    fun readLibrary(context: Context): OfflineLibraryState = synchronized(lock) {
        libraryStore(context).load()
    }

    fun mutateLibrary(
        context: Context,
        transform: (OfflineLibraryState) -> OfflineLibraryState,
    ): OfflineLibraryState = synchronized(lock) {
        val store = libraryStore(context)
        val updated = transform(store.load())
        store.save(updated)
        updated
    }

    /** Adds a completed download to the offline library and returns the stored item. */
    fun addLibraryItem(context: Context, item: OfflineMediaItem): OfflineMediaItem =
        synchronized(lock) {
            val store = libraryStore(context)
            val state = store.load()
            val deduplicated = state.items.filterNot { existing ->
                existing.id == item.id || (item.videoId != null && existing.videoId == item.videoId)
            }
            store.save(state.copy(items = deduplicated + item))
            item
        }

    /** Deletes an offline item file (and its thumbnail) and removes it from the index. */
    fun deleteLibraryItem(context: Context, itemId: String): Boolean = synchronized(lock) {
        val store = libraryStore(context)
        val state = store.load()
        val item = state.items.firstOrNull { it.id == itemId } ?: return@synchronized false
        val file = File(item.filePath)
        if (file.exists()) {
            file.delete()
        }
        item.thumbnailPath?.let { thumb ->
            val thumbFile = File(thumb)
            if (thumbFile.exists()) thumbFile.delete()
        }
        store.save(state.copy(items = state.items.filterNot { it.id == itemId }))
        true
    }

    fun findLibraryItemByUrl(context: Context, url: String): OfflineMediaItem? =
        synchronized(lock) { libraryStore(context).findByUrl(url) }
}

/** Reads the yt-dlp related preference values (used by the settings screen). */
fun SharedPreferences.ytDlpUpdateChannel(): String = getString(
    YtDlpPrefs.KEY_UPDATE_CHANNEL,
    YtDlpPrefs.DEFAULT_UPDATE_CHANNEL,
) ?: YtDlpPrefs.DEFAULT_UPDATE_CHANNEL

/** Convenience accessor for the default shared preferences used by NewPipe settings screens. */
fun Context.ytDlpDefaultPrefs(): SharedPreferences =
    PreferenceManager.getDefaultSharedPreferences(applicationContext)
