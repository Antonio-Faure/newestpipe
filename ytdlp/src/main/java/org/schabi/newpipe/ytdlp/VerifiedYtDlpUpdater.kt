/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads, verifies and installs yt-dlp updates.
 *
 * Unlike youtubedl-android's bundled updater, the downloaded asset must match the SHA-256 listed
 * in the release's `SHA2-256SUMS` file before it is written next to the Python runtime and
 * executed. A corrupted or tampered download is rejected and the previous binary is kept.
 *
 * The GitHub API is tried first; if it is unreachable (DNS/IPv6/VPN/rate-limit issues), the
 * updater falls back to GitHub's stable `releases/latest/download/...` URLs for the same assets.
 */
object VerifiedYtDlpUpdater {
    private const val STABLE_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    private const val NIGHTLY_API =
        "https://api.github.com/repos/yt-dlp/yt-dlp-nightly-builds/releases/latest"
    private const val STABLE_DOWNLOAD_BASE =
        "https://github.com/yt-dlp/yt-dlp/releases/latest/download"
    private const val NIGHTLY_DOWNLOAD_BASE =
        "https://github.com/yt-dlp/yt-dlp-nightly-builds/releases/latest/download"
    private const val MAX_METADATA_BYTES = 2L * 1024L * 1024L
    private const val MAX_CHECKSUMS_BYTES = 1L * 1024L * 1024L
    private const val MAX_BINARY_BYTES = 20L * 1024L * 1024L
    private const val CONNECT_TIMEOUT_MS = 15_000L
    private const val READ_TIMEOUT_MS = 30_000L
    private const val USER_AGENT = "NewestPipe-ytdlp-updater"

    private data class DownloadResult(val bytes: ByteArray, val finalUrl: String)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun update(context: Context, channel: String): UpdateBinaryResult {
        val appContext = context.applicationContext
        val installed = YtDlpStorage.installedYtDlpVersion(appContext)
        var lastError: String? = null

        val apiResult = runCatching { updateFromApi(appContext, channel, installed) }
        apiResult.getOrNull()?.let { return it }
        apiResult.exceptionOrNull()?.let { lastError = it.message ?: it.javaClass.simpleName }

        val directResult = runCatching { updateFromDirectDownload(appContext, channel, installed) }
        directResult.getOrNull()?.let { return it }
        directResult.exceptionOrNull()?.let { lastError = it.message ?: lastError ?: it.javaClass.simpleName }

        return UpdateBinaryResult(
            updated = false,
            versionName = installed,
            errorMessage = lastError ?: "Unable to contact GitHub",
        )
    }

    private fun updateFromApi(
        context: Context,
        channel: String,
        installed: String?,
    ): UpdateBinaryResult {
        val apiUrl = if (channel == YtDlpPrefs.CHANNEL_NIGHTLY) NIGHTLY_API else STABLE_API
        val metadata = downloadText(apiUrl, MAX_METADATA_BYTES)
        val release = VerifiedUpdateParsing.parseRelease(metadata)
            ?: throw IOException("Invalid GitHub release metadata")
        if (release.tagName == installed) {
            return UpdateBinaryResult(updated = false, versionName = installed)
        }
        val checksums = downloadText(release.checksumsUrl, MAX_CHECKSUMS_BYTES)
        val expectedHash = VerifiedUpdateParsing.findChecksum(
            checksums,
            VerifiedUpdateParsing.BINARY_ASSET,
        ) ?: throw IOException("Checksum for yt-dlp not found in SHA2-256SUMS")
        val binary = downloadBytes(release.binaryUrl, MAX_BINARY_BYTES)
        if (!VerifiedUpdateParsing.matchesSha256(binary.bytes, expectedHash)) {
            throw IOException("yt-dlp binary SHA-256 mismatch")
        }
        return installBinary(context, binary.bytes, release.tagName, release.name)
    }

    private fun updateFromDirectDownload(
        context: Context,
        channel: String,
        installed: String?,
    ): UpdateBinaryResult {
        val baseUrl = if (channel == YtDlpPrefs.CHANNEL_NIGHTLY) {
            NIGHTLY_DOWNLOAD_BASE
        } else {
            STABLE_DOWNLOAD_BASE
        }
        val checksums = downloadText(
            "$baseUrl/${VerifiedUpdateParsing.CHECKSUMS_ASSET}",
            MAX_CHECKSUMS_BYTES,
        )
        val expectedHash = VerifiedUpdateParsing.findChecksum(
            checksums,
            VerifiedUpdateParsing.BINARY_ASSET,
        ) ?: throw IOException("Checksum for yt-dlp not found in SHA2-256SUMS")
        val binary = downloadBytes(
            "$baseUrl/${VerifiedUpdateParsing.BINARY_ASSET}",
            MAX_BINARY_BYTES,
        )
        if (!VerifiedUpdateParsing.matchesSha256(binary.bytes, expectedHash)) {
            throw IOException("yt-dlp binary SHA-256 mismatch")
        }
        val version = VerifiedUpdateParsing.versionFromDownloadUrl(binary.finalUrl)
            ?: throw IOException("Could not determine yt-dlp version")
        if (version == installed) {
            return UpdateBinaryResult(updated = false, versionName = installed)
        }
        return installBinary(context, binary.bytes, version, version)
    }

    private fun installBinary(
        context: Context,
        binary: ByteArray,
        versionName: String,
        displayName: String,
    ): UpdateBinaryResult {
        // Make sure the Python runtime and the target directory are ready before installing.
        YtDlpEngine.ensureInitialized(context)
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
        YtDlpStorage.setInstalledYtDlpVersion(context, versionName, displayName)
        return UpdateBinaryResult(updated = true, versionName = versionName)
    }

    private fun downloadText(url: String, maxBytes: Long): String =
        String(downloadBytes(url, maxBytes).bytes, Charsets.UTF_8)

    @Throws(IOException::class)
    private fun downloadBytes(url: String, maxBytes: Long): DownloadResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/vnd.github+json")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} while downloading yt-dlp update")
            }
            val body = response.body
            val declaredLength = body.contentLength()
            if (declaredLength > maxBytes) {
                throw IOException("Download too large ($declaredLength bytes)")
            }
            val output = ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw IOException("Download exceeded size limit")
                    output.write(buffer, 0, read)
                }
            }
            return DownloadResult(output.toByteArray(), releaseDownloadUrl(response))
        }
    }

    /** Finds the `/releases/download/<tag>/...` URL in the redirect chain of a response. */
    private fun releaseDownloadUrl(response: okhttp3.Response): String {
        var current: okhttp3.Response? = response
        while (current != null) {
            val url = current.request.url.toString()
            if (VerifiedUpdateParsing.versionFromDownloadUrl(url) != null) {
                return url
            }
            current = current.priorResponse
        }
        return response.request.url.toString()
    }
}
