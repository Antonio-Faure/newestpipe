/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Minimal metadata extracted from a GitHub release payload for yt-dlp updates. */
data class YtDlpReleaseInfo(
    val tagName: String,
    val name: String,
    val binaryUrl: String,
    val checksumsUrl: String,
)

/** Pure parsers used by the verified yt-dlp updater (unit-testable on the JVM). */
object VerifiedUpdateParsing {
    const val BINARY_ASSET = "yt-dlp"
    const val CHECKSUMS_ASSET = "SHA2-256SUMS"
    private const val SHA256_HEX_LENGTH = 64

    /**
     * Parses the GitHub release JSON and returns the download URLs for the `yt-dlp` asset and its
     * `SHA2-256SUMS` checksum file. Returns `null` if any required field is missing.
     */
    fun parseRelease(jsonContent: String): YtDlpReleaseInfo? {
        val root = runCatching {
            Json.parseToJsonElement(jsonContent) as? JsonObject
        }.getOrNull() ?: return null
        val tagName = (root["tag_name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: return null
        val name = (root["name"] as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() } ?: tagName
        val assets = root["assets"] as? JsonArray ?: return null
        var binaryUrl: String? = null
        var checksumsUrl: String? = null
        for (element in assets) {
            val asset = element as? JsonObject ?: continue
            val assetName = (asset["name"] as? JsonPrimitive)?.contentOrNull ?: continue
            val url = (asset["browser_download_url"] as? JsonPrimitive)?.contentOrNull ?: continue
            when (assetName) {
                BINARY_ASSET -> binaryUrl = url
                CHECKSUMS_ASSET -> checksumsUrl = url
            }
        }
        if (binaryUrl == null || checksumsUrl == null) return null
        return YtDlpReleaseInfo(
            tagName = tagName,
            name = name,
            binaryUrl = binaryUrl,
            checksumsUrl = checksumsUrl,
        )
    }

    /**
     * Finds the SHA-256 of [fileName] in a `SHA2-256SUMS` file (`<hex>  <file>` or `<hex> *<file>`).
     */
    fun findChecksum(checksumsContent: String, fileName: String): String? {
        checksumsContent.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val parts = line.split(Regex("\\s+"), limit = 2)
            if (parts.size != 2) return@forEach
            val hash = parts[0].lowercase()
            val listedName = parts[1].trim().removePrefix("*")
            if (listedName == fileName && hash.length == SHA256_HEX_LENGTH &&
                hash.all { it in '0'..'9' || it in 'a'..'f' }
            ) {
                return hash
            }
        }
        return null
    }

    /**
     * Extracts the release tag from a GitHub release asset download URL such as
     * `https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp`.
     */
    fun versionFromDownloadUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return Regex("/releases/download/([^/?#]+)/").find(url)?.groupValues?.get(1)
            ?.takeIf { it.isNotBlank() }
    }

    fun sha256Hex(content: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content)
        val builder = StringBuilder(digest.size * 2)
        digest.forEach { byte ->
            builder.append("%02x".format(byte))
        }
        return builder.toString()
    }

    /** Constant-time-ish comparison of a file's SHA-256 against an expected lowercase hex hash. */
    fun matchesSha256(content: ByteArray, expectedHex: String?): Boolean {
        if (expectedHex.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            sha256Hex(content).toByteArray(Charsets.UTF_8),
            expectedHex.trim().lowercase().toByteArray(Charsets.UTF_8),
        )
    }
}
