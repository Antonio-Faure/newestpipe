/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Downloads thumbnails/avatars next to the offline library so items look right without a network. */
object ThumbnailFetcher {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_THUMBNAIL_BYTES = 2L * 1024L * 1024L
    private const val MAX_CHANNEL_PAGE_BYTES = 2L * 1024L * 1024L
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/131.0 Mobile Safari/537.36"
    private val OG_IMAGE_REGEX =
        Regex("<meta[^>]+property=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)[\"']")
    private val CHANNEL_AVATAR_REGEX =
        Regex("https://yt3\\.googleusercontent\\.com/[^\"'\\\\ ]+")

    fun download(context: Context, itemId: String, url: String?): String? {
        if (url.isNullOrBlank() || !url.startsWith("http://") && !url.startsWith("https://")) {
            return null
        }
        val safeName = itemId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        if (safeName.isEmpty()) return null
        val target = File(YtDlpStorage.thumbnailsDir(context), "$safeName.jpg")
        if (target.exists() && target.length() > 0L) return target.absolutePath
        return downloadImage(url, target)
    }

    /**
     * Downloads the channel avatar for [channelUrl] (the channel page's `og:image`) next to the
     * offline library, so the downloaded video detail page can show the same channel logo as
     * streaming.
     */
    fun downloadChannelAvatar(context: Context, itemId: String, channelUrl: String?): String? {
        if (channelUrl.isNullOrBlank() || !channelUrl.startsWith("http")) return null
        val safeName = itemId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        if (safeName.isEmpty()) return null
        val target = File(YtDlpStorage.thumbnailsDir(context), "${safeName}_avatar.jpg")
        if (target.exists() && target.length() > 0L) return target.absolutePath

        val page = fetchText(channelUrl, MAX_CHANNEL_PAGE_BYTES) ?: return null
        val imageUrl = OG_IMAGE_REGEX.find(page)?.groupValues?.get(1)
            ?: CHANNEL_AVATAR_REGEX.findAll(page)
                .map { it.value }
                .firstOrNull { !it.contains("=s68-") && !it.contains("=s88-") }
            ?: return null
        return downloadImage(imageUrl.replace("&amp;", "&"), target)
    }

    private fun fetchText(url: String, maxBytes: Long): String? = runCatching {
        val connection = openConnection(url)
        try {
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                val output = StringBuilder()
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return null
                    output.append(String(buffer, 0, read, Charsets.UTF_8))
                }
                output.toString()
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun downloadImage(url: String, target: File): String? = runCatching {
        val connection = openConnection(url)
        try {
            if (connection.responseCode in 200..299) {
                val temp = File(target.parentFile, "${target.name}.tmp")
                connection.inputStream.use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_THUMBNAIL_BYTES) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (temp.length() > 0L && temp.renameTo(target)) {
                    target.absolutePath
                } else {
                    temp.delete()
                    null
                }
            } else {
                null
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun openConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
}
