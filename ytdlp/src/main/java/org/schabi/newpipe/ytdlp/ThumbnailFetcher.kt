/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Downloads a thumbnail next to the offline library so items look right without a network. */
object ThumbnailFetcher {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_THUMBNAIL_BYTES = 2L * 1024L * 1024L
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android) NewestPipe"

    fun download(context: Context, itemId: String, url: String?): String? {
        if (url.isNullOrBlank() || !url.startsWith("http://") && !url.startsWith("https://")) {
            return null
        }
        val safeName = itemId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        if (safeName.isEmpty()) return null
        val target = File(YtDlpStorage.thumbnailsDir(context), "$safeName.jpg")
        if (target.exists() && target.length() > 0L) return target.absolutePath

        return runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
            }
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
    }
}
