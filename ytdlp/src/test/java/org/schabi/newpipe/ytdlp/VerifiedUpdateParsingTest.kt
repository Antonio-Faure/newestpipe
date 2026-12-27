/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifiedUpdateParsingTest {
    private val releaseJson = """
        {
          "tag_name": "2026.12.12",
          "name": "yt-dlp 2026.12.12",
          "assets": [
            {"name": "yt-dlp", "browser_download_url": "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp"},
            {"name": "SHA2-256SUMS", "browser_download_url": "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/SHA2-256SUMS"},
            {"name": "yt-dlp.exe", "browser_download_url": "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp.exe"}
          ]
        }
    """.trimIndent()

    @Test
    fun `parses release metadata and asset urls`() {
        val release = VerifiedUpdateParsing.parseRelease(releaseJson)
        assertEquals("2026.12.12", release?.tagName)
        assertEquals("yt-dlp 2026.12.12", release?.name)
        assertEquals(
            "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp",
            release?.binaryUrl,
        )
        assertEquals(
            "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/SHA2-256SUMS",
            release?.checksumsUrl,
        )
    }

    @Test
    fun `rejects release missing binary or checksum assets`() {
        assertNull(VerifiedUpdateParsing.parseRelease("not json"))
        assertNull(VerifiedUpdateParsing.parseRelease("{}"))
        val missingSums = releaseJson.replace("SHA2-256SUMS", "OTHER")
        assertNull(VerifiedUpdateParsing.parseRelease(missingSums))
        val missingBinary = releaseJson.replace("\"name\": \"yt-dlp\"", "\"name\": \"yt-dlp-other\"")
        assertNull(VerifiedUpdateParsing.parseRelease(missingBinary))
    }

    @Test
    fun `finds yt-dlp checksum in SHA2-256SUMS`() {
        val hash = "a".repeat(64)
        val sums = buildString {
            appendLine("${"b".repeat(64)}  yt-dlp.exe")
            appendLine("${"c".repeat(64)}  yt-dlp_linux")
            appendLine("$hash  yt-dlp")
            appendLine("${"d".repeat(64)}  yt-dlp.tar.gz")
        }
        assertEquals(hash, VerifiedUpdateParsing.findChecksum(sums, "yt-dlp"))
        assertEquals(hash, VerifiedUpdateParsing.findChecksum("$hash *yt-dlp\r\n", "yt-dlp"))
        assertNull(VerifiedUpdateParsing.findChecksum(sums, "unknown"))
        assertNull(VerifiedUpdateParsing.findChecksum("not-a-hash  yt-dlp", "yt-dlp"))
        assertNull(VerifiedUpdateParsing.findChecksum("", "yt-dlp"))
    }

    @Test
    fun `extracts release version from asset download urls`() {
        assertEquals(
            "2026.12.12",
            VerifiedUpdateParsing.versionFromDownloadUrl(
                "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp",
            ),
        )
        assertEquals(
            "2026.12.22.232701",
            VerifiedUpdateParsing.versionFromDownloadUrl(
                "https://github.com/yt-dlp/yt-dlp-nightly-builds/releases/download/2026.12.22.232701/yt-dlp",
            ),
        )
        assertNull(VerifiedUpdateParsing.versionFromDownloadUrl(null))
        assertNull(VerifiedUpdateParsing.versionFromDownloadUrl("https://github.com/yt-dlp/yt-dlp"))
    }

    @Test
    fun `verifies sha256 of downloaded bytes`() {
        val content = "print('hello')".toByteArray()
        val hash = VerifiedUpdateParsing.sha256Hex(content)
        assertEquals(64, hash.length)
        assertTrue(VerifiedUpdateParsing.matchesSha256(content, hash))
        assertTrue(VerifiedUpdateParsing.matchesSha256(content, hash.uppercase()))
        assertFalse(VerifiedUpdateParsing.matchesSha256(content, "0".repeat(64)))
        assertFalse(VerifiedUpdateParsing.matchesSha256(content, null))
        assertFalse(VerifiedUpdateParsing.matchesSha256(content, "nothex"))
    }
}
