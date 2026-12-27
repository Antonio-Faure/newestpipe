/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads, verifies and installs yt-dlp updates.
 *
 * Unlike youtubedl-android's bundled updater, the downloaded asset must match the SHA-256 listed
 * in the release's `SHA2-256SUMS` file before it is written next to the Python runtime and
 * executed. A corrupted or tampered download is rejected and the previous binary is kept.
 */
object VerifiedYtDlpUpdater {
    private const val STABLE_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    private const val NIGHTLY_API =
        "https://api.github.com/repos/yt-dlp/yt-dlp-nightly-builds/releases/latest"
    private const val MAX_METADATA_BYTES = 2L * 1024L * 1024L
    private const val MAX_CHECKSUMS_BYTES = 1L * 1024L * 1024L
    private const val MAX_BINARY_BYTES = 20L * 1024L * 1024L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val USER_AGENT = "NewestPipe-ytdlp-updater"

    fun update(context: Context, channel: String): UpdateBinaryResult {
        val appContext = context.applicationContext
        val installed = YtDlpStorage.installedYtDlpVersion(appContext)
        return try {
            val apiUrl = if (channel == YtDlpPrefs.CHANNEL_NIGHTLY) NIGHTLY_API else STABLE_API
            val metadata = downloadText(apiUrl, MAX_METADATA_BYTES)
            val release = VerifiedUpdateParsing.parseRelease(metadata)
                ?: return UpdateBinaryResult(
                    updated = false,
                    versionName = installed,
                    errorMessage = "Invalid GitHub release metadata",
                )
            if (release.tagName == installed) {
                return UpdateBinaryResult(updated = false, versionName = installed)
            }
            val checksums = downloadText(release.checksumsUrl, MAX_CHECKSUMS_BYTES)
            val expectedHash = VerifiedUpdateParsing.findChecksum(
                checksums,
                VerifiedUpdateParsing.BINARY_ASSET,
            ) ?: return UpdateBinaryResult(
                updated = false,
                versionName = installed,
                errorMessage = "Checksum for yt-dlp not found in SHA2-256SUMS",
            )
            val binary = downloadBytes(release.binaryUrl, MAX_BINARY_BYTES)
            if (!VerifiedUpdateParsing.matchesSha256(binary, expectedHash)) {
                return UpdateBinaryResult(
                    updated = false,
                    versionName = installed,
                    errorMessage = "yt-dlp binary SHA-256 mismatch",
                )
            }
            // Make sure the Python runtime and the target directory are ready before installing.
            YtDlpEngine.ensureInitialized(appContext)
            installBinary(appContext, binary)
            YtDlpStorage.setInstalledYtDlpVersion(appContext, release.tagName, release.name)
            UpdateBinaryResult(updated = true, versionName = release.tagName)
        } catch (error: Exception) {
            UpdateBinaryResult(
                updated = false,
                versionName = installed,
                errorMessage = error.message ?: error.javaClass.simpleName,
            )
        }
    }

    private fun installBinary(context: Context, binary: ByteArray) {
        val directory = File(
            File(context.noBackupFilesDir, "youtubedl-android"),
            "yt-dlp",
        )
        if (!directory.exists()) directory.mkdirs()
        val target = File(directory, "yt-dlp")
        val temp = File(directory, "yt-dlp.tmp")
        temp.writeBytes(binary)
        if (!temp.renameTo(target)) {
            target.writeBytes(binary)
            temp.delete()
        }
    }

    private fun downloadText(url: String, maxBytes: Long): String =
        String(downloadBytes(url, maxBytes), Charsets.UTF_8)

    @Throws(IOException::class)
    private fun downloadBytes(url: String, maxBytes: Long): ByteArray {
        var currentUrl = url
        var redirects = 0
        while (true) {
            val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Redirect without Location header")
                    redirects++
                    if (redirects > MAX_REDIRECTS) throw IOException("Too many redirects")
                    currentUrl = URL(URL(currentUrl), location).toString()
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("HTTP $code while downloading yt-dlp update")
                }
                val declaredLength = connection.contentLengthLong
                if (declaredLength > maxBytes) {
                    throw IOException("Download too large ($declaredLength bytes)")
                }
                connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) throw IOException("Download exceeded size limit")
                        output.write(buffer, 0, read)
                    }
                    return output.toByteArray()
                }
            } finally {
                connection.disconnect()
            }
        }
    }
}
