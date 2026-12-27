/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.InputStream

/**
 * Fills missing metadata (views, likes, channel URL/avatar/followers) for items downloaded by
 * older NewestPipe versions, using the `.info.json` file published next to the media in
 * `Download/NewestPipe` (or in the private library). Runs on a background thread only.
 */
object OfflineMetadataEnricher {
    private const val MAX_INFO_JSON_BYTES = 8L * 1024L * 1024L

    fun enrichMissingMetadata(context: Context): Int {
        val appContext = context.applicationContext
        val library = YtDlpStorage.readLibrary(appContext).items
        var updatedCount = 0
        for (item in library) {
            if (!needsEnrichment(item)) continue
            val metadata = runCatching { readInfoJson(appContext, item) }.getOrNull()
            val existingAvatar = item.uploaderAvatarPath?.takeIf { File(it).isFile }
            val channelUrl = metadata?.uploaderUrl ?: item.uploaderUrl
            val avatarPath = existingAvatar ?: if (channelUrl != null) {
                ThumbnailFetcher.downloadChannelAvatar(appContext, item.id, channelUrl)
            } else {
                null
            }
            val updated = item.copy(
                description = item.description?.takeIf { it.isNotBlank() }
                    ?: metadata?.description,
                viewCount = if (item.viewCount >= 0L) item.viewCount else metadata?.viewCount ?: -1L,
                likeCount = if (item.likeCount >= 0L) item.likeCount else metadata?.likeCount ?: -1L,
                dislikeCount = if (item.dislikeCount >= 0L) {
                    item.dislikeCount
                } else {
                    metadata?.dislikeCount ?: -1L
                },
                uploaderUrl = item.uploaderUrl ?: metadata?.uploaderUrl,
                uploaderAvatarPath = avatarPath,
                uploaderSubscriberCount = if (item.uploaderSubscriberCount >= 0L) {
                    item.uploaderSubscriberCount
                } else {
                    metadata?.uploaderSubscriberCount ?: -1L
                },
                uploaderVerified = item.uploaderVerified || metadata?.uploaderVerified == true,
            )
            if (updated != item) {
                YtDlpStorage.updateLibraryItem(appContext, updated)
                updatedCount++
            }
        }
        return updatedCount
    }

    private fun needsEnrichment(item: OfflineMediaItem): Boolean {
        val avatarMissing = item.uploaderAvatarPath.isNullOrBlank() ||
            !File(item.uploaderAvatarPath!!).isFile
        return item.viewCount < 0L ||
            item.likeCount < 0L ||
            item.uploaderSubscriberCount < 0L ||
            item.uploaderUrl.isNullOrBlank() ||
            avatarMissing
    }

    private fun readInfoJson(context: Context, item: OfflineMediaItem): DownloadMetadata? {
        val content = if (item.filePath.startsWith("content://")) {
            readSharedInfoJson(context, item.filePath)
        } else {
            readPrivateInfoJson(item.filePath)
        } ?: return null
        return YtDlpOutputParser.parseInfoJson(content)
    }

    private fun readPrivateInfoJson(mediaPath: String): String? {
        val mediaFile = File(mediaPath)
        val parent = mediaFile.parentFile ?: return null
        val stem = mediaFile.name.substringBeforeLast('.', mediaFile.name)
        val infoFile = File(parent, stem + YtDlpOutputParser.INFO_JSON_SUFFIX)
        if (!infoFile.isFile) return null
        return infoFile.inputStream().use { input ->
            String(readLimited(input, MAX_INFO_JSON_BYTES), Charsets.UTF_8)
        }
    }

    private fun readSharedInfoJson(context: Context, mediaUri: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        val uri = Uri.parse(mediaUri)
        var displayName: String? = null
        var relativePath: String? = null
        runCatching {
            resolver.query(
                uri,
                arrayOf(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    displayName = cursor.getString(0)
                    relativePath = cursor.getString(1)
                }
            }
        }
        val name = displayName ?: return null
        val folder = relativePath ?: return null
        val stem = name.substringBeforeLast('.', name)
        val infoName = stem + YtDlpOutputParser.INFO_JSON_SUFFIX
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        return runCatching {
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND " +
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(folder, infoName),
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val infoUri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                resolver.openInputStream(infoUri)?.use { input ->
                    String(readLimited(input, MAX_INFO_JSON_BYTES), Charsets.UTF_8)
                }
            }
        }.getOrNull()
    }

    private fun readLimited(input: InputStream, maxBytes: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
