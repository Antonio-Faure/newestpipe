/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

/**
 * Moves finished downloads out of the app-private staging directory into a dedicated, visible
 * folder: `Download/NewestPipe` on Android 10+ (MediaStore.Downloads). The media file and the
 * `.info.json` / `.description` metadata files are copied and referenced through their
 * MediaStore `content://` URIs, so no duplicate copy is kept in private storage.
 *
 * On Android 9 and older, downloads simply stay in the app-private library folder.
 */
object OfflineMediaExporter {
    const val SHARED_FOLDER_NAME = "NewestPipe"
    const val SHARED_RELATIVE_PATH = "Download/$SHARED_FOLDER_NAME"
    private const val RELATIVE_PATH_WITH_SLASH = "$SHARED_RELATIVE_PATH/"
    private const val MIME_JSON = "application/json"
    private const val MIME_TEXT = "text/plain"

    data class PublishResult(
        val mediaUri: String? = null,
        val metadataUris: List<String> = emptyList(),
    ) {
        val sharedUris: List<String>
            get() = listOfNotNull(mediaUri) + metadataUris
    }

    /**
     * Publishes [mediaFile] and its sibling metadata files to `Download/NewestPipe`.
     * Returns an empty result when the platform is too old or publishing failed: in that case the
     * staged files are left untouched and the library falls back to the private file path.
     */
    fun publish(
        context: Context,
        mediaFile: File,
        mimeType: String,
        videoId: String?,
    ): PublishResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return PublishResult()
        val resolver = context.applicationContext.contentResolver
        val mediaName = mediaFile.name
        val stem = mediaName.substringBeforeLast('.', mediaName)
        val siblings = listOf(
            File(mediaFile.parentFile, stem + YtDlpOutputParser.INFO_JSON_SUFFIX) to MIME_JSON,
            File(mediaFile.parentFile, stem + YtDlpOutputParser.DESCRIPTION_SUFFIX) to MIME_TEXT,
        ).filter { it.first.isFile }
        val insertedUris = mutableListOf<Uri>()

        return try {
            val names = listOf(mediaName) + siblings.map { it.first.name }
            names.forEach { name -> deleteExisting(resolver, name) }

            val mediaUri = insertFile(resolver, mediaFile, mediaName, mimeType)
            insertedUris += mediaUri
            val metadataUris = siblings.map { (file, mime) ->
                insertFile(resolver, file, file.name, mime).also { insertedUris += it }
            }

            // Everything has been copied to the shared folder: clean up the staged files.
            mediaFile.delete()
            siblings.forEach { (file, _) -> file.delete() }
            PublishResult(
                mediaUri = mediaUri.toString(),
                metadataUris = metadataUris.map { it.toString() },
            )
        } catch (error: Exception) {
            // Roll back partial entries and keep the staged files so the download is not lost.
            insertedUris.forEach { uri -> runCatching { resolver.delete(uri, null, null) } }
            PublishResult()
        }
    }

    /** Returns whether [uri] is a content URI pointing at shared storage managed by MediaStore. */
    fun isSharedContentUri(uri: String): Boolean {
        if (!uri.startsWith("content://")) return false
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return false
        return parsed.scheme == "content" && parsed.authority == MediaStore.AUTHORITY
    }

    fun exists(context: Context, uri: String): Boolean {
        if (!isSharedContentUri(uri)) return false
        return try {
            val resolver = context.applicationContext.contentResolver
            val cursor = resolver.query(
                Uri.parse(uri),
                arrayOf(MediaStore.MediaColumns._ID),
                null,
                null,
                null,
            )
            if (cursor == null) {
                // Provider temporarily unavailable: do not drop the library entry.
                true
            } else {
                cursor.use { it.moveToFirst() }
            }
        } catch (error: Exception) {
            // Never delete an index entry because of a transient provider error.
            true
        }
    }

    /** Deletes the shared media file (and any published metadata files) if present. */
    fun deleteShared(context: Context, mediaPath: String, metadataUris: List<String> = emptyList()) {
        val resolver = context.applicationContext.contentResolver
        val uris = buildList {
            if (isSharedContentUri(mediaPath)) add(mediaPath)
            metadataUris.filterTo(this) { isSharedContentUri(it) }
        }
        uris.forEach { uri ->
            runCatching { resolver.delete(Uri.parse(uri), null, null) }
        }
    }

    /** Human-readable location of the shared download folder for UI summaries. */
    fun sharedFolderLabel(): String =
        "${Environment.DIRECTORY_DOWNLOADS}/$SHARED_FOLDER_NAME"

    private fun insertFile(
        resolver: android.content.ContentResolver,
        source: File,
        displayName: String,
        mimeType: String,
    ): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_PATH_WITH_SLASH)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values)
            ?: throw IOException("Unable to create $displayName in $SHARED_RELATIVE_PATH")
        try {
            val output = resolver.openOutputStream(uri)
                ?: throw IOException("Unable to open $displayName for writing")
            output.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            }
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return uri
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    private fun deleteExisting(resolver: android.content.ContentResolver, displayName: String) {
        runCatching {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val projection = arrayOf(MediaStore.Downloads._ID)
            val selection =
                "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ?"
            resolver.query(
                collection,
                projection,
                selection,
                arrayOf(RELATIVE_PATH_WITH_SLASH, displayName),
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    resolver.delete(ContentUris.withAppendedId(collection, id), null, null)
                }
            }
        }
    }
}
