/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PathSafetyTest {
    private fun tempDir(): File = Files.createTempDirectory("newestpipe-path-test").toFile().also {
        it.deleteOnExit()
    }

    @Test
    fun `detects files inside the library directory`() {
        val root = tempDir()
        val downloads = File(root, "downloads").apply { mkdirs() }
        val file = File(downloads, "video.mp4").apply { writeText("x") }
        assertTrue(PathSafety.isInside(downloads, file.absolutePath))
        assertTrue(PathSafety.isInside(downloads, "../downloads/video.mp4".let { File(downloads, it).path }))
        assertFalse(PathSafety.isInside(downloads, downloads.absolutePath))
        assertFalse(PathSafety.isInside(downloads, File(root, "other/video.mp4").absolutePath))
        assertFalse(PathSafety.isInside(downloads, File(root, "downloads-evil/video.mp4").absolutePath))
        assertFalse(PathSafety.isInside(downloads, File(root, "../etc/passwd").absolutePath))
        assertFalse(PathSafety.isInside(downloads, ""))
        assertFalse(PathSafety.isInside(downloads, "/etc/passwd"))
    }

    @Test
    fun `rejects symlinks escaping the directory`() {
        val root = tempDir()
        val downloads = File(root, "downloads").apply { mkdirs() }
        val outside = File(root, "secret.txt").apply { writeText("secret") }
        val link = File(downloads, "escape.mp4")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        assertFalse(PathSafety.isInside(downloads, link.absolutePath))
    }

    @Test
    fun `url validator only accepts http and https urls`() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            YtDlpUrlValidator.sanitize("  https://www.youtube.com/watch?v=dQw4w9WgXcQ  "),
        )
        assertEquals("http://example.com/a", YtDlpUrlValidator.sanitize("http://example.com/a"))
        assertNull(YtDlpUrlValidator.sanitize(null))
        assertNull(YtDlpUrlValidator.sanitize(""))
        assertNull(YtDlpUrlValidator.sanitize("   "))
        assertNull(YtDlpUrlValidator.sanitize("--batch-file=/etc/passwd"))
        assertNull(YtDlpUrlValidator.sanitize("-f"))
        assertNull(YtDlpUrlValidator.sanitize("file:///etc/passwd"))
        assertNull(YtDlpUrlValidator.sanitize("javascript:alert(1)"))
        assertNull(YtDlpUrlValidator.sanitize("ftp://example.com/file"))
        assertNull(YtDlpUrlValidator.sanitize("https://"))
        assertNull(YtDlpUrlValidator.sanitize("https:///path"))
        assertNull(YtDlpUrlValidator.sanitize("https://user:pass@example.com/"))
        assertNull(YtDlpUrlValidator.sanitize("https://example.com/a b"))
        assertNull(YtDlpUrlValidator.sanitize("https://example.com/\n--exec"))
        assertNull(YtDlpUrlValidator.sanitize("https://example.com/" + "a".repeat(3000)))
    }
}
