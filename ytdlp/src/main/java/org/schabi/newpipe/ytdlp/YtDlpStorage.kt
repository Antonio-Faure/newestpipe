/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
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

    /**
     * Location shown to the user for finished downloads. On Android 10+ files are moved to the
     * shared `Download/NewestPipe` folder; older versions keep them in the app-private folder.
     */
    fun downloadFolderLabel(context: Context): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            OfflineMediaExporter.SHARED_RELATIVE_PATH
        } else {
            downloadsDir(context).absolutePath
        }

    private fun stateDir(context: Context): File =
        File(context.applicationContext.filesDir, "ytdlp").apply { mkdirs() }

    fun queueFile(context: Context): File = File(stateDir(context), "queue.json")

    fun indexFile(context: Context): File = File(stateDir(context), "library_index.json")

    private fun legacyIndexFile(context: Context): File = File(libraryDir(context), "index.json")

    fun queueStore(context: Context): QueueStore = QueueStore(queueFile(context))

    fun libraryStore(context: Context): OfflineLibraryStore {
        val target = indexFile(context)
        if (!target.exists()) {
            // Migrate the index from the old external location (which was tamperable).
            val legacy = legacyIndexFile(context)
            if (legacy.exists() && legacy.isFile) {
                runCatching {
                    legacy.copyTo(target, overwrite = true)
                    legacy.delete()
                }
            }
        }
        return OfflineLibraryStore(target)
    }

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

    fun clientProfile(context: Context): YtDlpClientProfile = YtDlpClientProfile.fromKey(
        prefs(context).getString(
            YtDlpPrefs.KEY_CLIENT_PROFILE,
            YtDlpPrefs.DEFAULT_CLIENT_PROFILE,
        ),
    )

    fun sleepRequestsSeconds(context: Context): Double =
        prefs(context).getString(
            YtDlpPrefs.KEY_SLEEP_REQUESTS_SECONDS,
            YtDlpPrefs.DEFAULT_SLEEP_REQUESTS_SECONDS,
        )?.toDoubleOrNull() ?: YtDlpPrefs.DEFAULT_SLEEP_REQUESTS_SECONDS.toDouble()

    fun useWebPoToken(context: Context): Boolean = prefs(context).getBoolean(
        YtDlpPrefs.KEY_USE_WEB_PO_TOKEN,
        YtDlpPrefs.DEFAULT_USE_WEB_PO_TOKEN,
    )

    fun useCache(context: Context): Boolean = prefs(context).getBoolean(
        YtDlpPrefs.KEY_USE_CACHE,
        YtDlpPrefs.DEFAULT_USE_CACHE,
    )

    fun autoUpdate(context: Context): Boolean = prefs(context).getBoolean(
        YtDlpPrefs.KEY_AUTO_UPDATE,
        YtDlpPrefs.DEFAULT_AUTO_UPDATE,
    )

    fun cacheDir(context: Context): File =
        File(File(context.applicationContext.filesDir, "ytdlp"), "cache").apply { mkdirs() }

    fun lastUpdateCheckMillis(context: Context): Long =
        prefs(context).getLong(YtDlpPrefs.KEY_LAST_UPDATE_CHECK, 0L)

    fun markUpdateChecked(context: Context, nowMillis: Long) {
        prefs(context).edit().putLong(YtDlpPrefs.KEY_LAST_UPDATE_CHECK, nowMillis).apply()
    }

    fun installedYtDlpVersion(context: Context): String? =
        prefs(context).getString(YtDlpPrefs.KEY_INSTALLED_YTDLP_VERSION, null)
            ?.takeIf { it.isNotBlank() }

    fun installedYtDlpName(context: Context): String? =
        prefs(context).getString(YtDlpPrefs.KEY_INSTALLED_YTDLP_NAME, null)
            ?.takeIf { it.isNotBlank() }

    fun setInstalledYtDlpVersion(context: Context, tag: String, name: String) {
        prefs(context).edit()
            .putString(YtDlpPrefs.KEY_INSTALLED_YTDLP_VERSION, tag)
            .putString(YtDlpPrefs.KEY_INSTALLED_YTDLP_NAME, name)
            .apply()
    }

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
            val insidePrivateLibrary = PathSafety.isInside(downloadsDir(context), item.filePath)
            val sharedContent = OfflineMediaExporter.isSharedContentUri(item.filePath)
            require(insidePrivateLibrary || sharedContent) {
                "Offline item path must be inside the downloads directory or shared storage"
            }
            val store = libraryStore(context)
            val state = store.load()
            val deduplicated = state.items.filterNot { existing ->
                existing.id == item.id || (item.videoId != null && existing.videoId == item.videoId)
            }
            store.save(state.copy(items = deduplicated + item))
            OfflineLibrarySidecars.write(item, downloadsDir(context))
            item
        }

    /** Replaces an existing library item (same id) and refreshes its sidecar. */
    fun updateLibraryItem(context: Context, item: OfflineMediaItem): OfflineMediaItem =
        synchronized(lock) {
            val store = libraryStore(context)
            val state = store.load()
            if (state.items.none { it.id == item.id }) return@synchronized item
            store.save(
                state.copy(items = state.items.map { if (it.id == item.id) item else it }),
            )
            OfflineLibrarySidecars.write(item, downloadsDir(context))
            item
        }

    /**
     * Deletes an offline item media (private file or shared MediaStore URI), its metadata files,
     * sidecar and thumbnail, and removes it from the index.
     */
    fun deleteLibraryItem(context: Context, itemId: String): Boolean = synchronized(lock) {
        val store = libraryStore(context)
        val state = store.load()
        val item = state.items.firstOrNull { it.id == itemId } ?: return@synchronized false
        if (OfflineMediaExporter.isSharedContentUri(item.filePath)) {
            OfflineMediaExporter.deleteShared(context, item.filePath, item.sharedUris)
            OfflineLibrarySidecars.deleteManaged(downloadsDir(context), item.id)
        } else if (PathSafety.isInside(downloadsDir(context), item.filePath)) {
            val file = File(item.filePath)
            if (file.exists()) file.delete()
            OfflineLibrarySidecars.deleteFor(item.filePath)
            OfflineMediaExporter.deleteShared(context, "", item.sharedUris)
        }
        item.thumbnailPath?.let { thumb ->
            if (PathSafety.isInside(thumbnailsDir(context), thumb)) {
                val thumbFile = File(thumb)
                if (thumbFile.exists()) thumbFile.delete()
            }
        }
        store.save(state.copy(items = state.items.filterNot { it.id == itemId }))
        true
    }

    /** Reconciles index, sidecars and partial files with the downloads directory. */
    fun reconcileLibrary(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): OfflineLibraryMaintenance.ReconcileResult = synchronized(lock) {
        val appContext = context.applicationContext
        OfflineLibraryMaintenance.reconcile(
            downloadsDir = downloadsDir(appContext),
            store = libraryStore(appContext),
            nowMillis = nowMillis,
            mediaExists = { path ->
                if (OfflineMediaExporter.isSharedContentUri(path)) {
                    OfflineMediaExporter.exists(appContext, path)
                } else {
                    File(path).isFile
                }
            },
        )
    }

    fun findLibraryItemByUrl(context: Context, url: String): OfflineMediaItem? =
        synchronized(lock) { libraryStore(context).findByUrl(url) }

    /**
     * Finds a downloaded item by exact URL or by YouTube video id, so `youtu.be/...`,
     * `youtube.com/watch?v=...` and shared links all resolve to the same download.
     */
    fun findLibraryItemByUrlOrVideoId(context: Context, url: String, videoId: String?): OfflineMediaItem? =
        synchronized(lock) {
            val items = libraryStore(context).load().items
            items.firstOrNull { it.url == url }
                ?: videoId?.let { id -> items.firstOrNull { it.videoId == id } }
        }
}

/** Reads the yt-dlp related preference values (used by the settings screen). */
fun SharedPreferences.ytDlpUpdateChannel(): String = getString(
    YtDlpPrefs.KEY_UPDATE_CHANNEL,
    YtDlpPrefs.DEFAULT_UPDATE_CHANNEL,
) ?: YtDlpPrefs.DEFAULT_UPDATE_CHANNEL

/** Convenience accessor for the default shared preferences used by NewPipe settings screens. */
fun Context.ytDlpDefaultPrefs(): SharedPreferences =
    PreferenceManager.getDefaultSharedPreferences(applicationContext)
