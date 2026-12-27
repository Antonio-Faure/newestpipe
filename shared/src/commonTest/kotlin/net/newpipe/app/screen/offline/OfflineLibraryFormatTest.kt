/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.offline

import kotlin.test.Test
import kotlin.test.assertEquals

class OfflineLibraryFormatTest {
    @Test
    fun `formats bytes with binary units`() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1 KB", formatBytes(1024))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("2 MB", formatBytes(2L * 1024 * 1024))
        assertEquals("1.5 GB", formatBytes(1536L * 1024 * 1024))
    }

    @Test
    fun `formats durations`() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:05", formatDuration(5))
        assertEquals("1:02", formatDuration(62))
        assertEquals("1:00:00", formatDuration(3600))
        assertEquals("2:03:04", formatDuration(7384))
        assertEquals("0:00", formatDuration(-10))
    }

    @Test
    fun `computes retry countdown in seconds`() {
        assertEquals(0L, retryRemainingSeconds(1000L, null))
        assertEquals(0L, retryRemainingSeconds(1000L, 500L))
        assertEquals(1L, retryRemainingSeconds(1000L, 1001L))
        assertEquals(5L, retryRemainingSeconds(1000L, 6000L))
        assertEquals(6L, retryRemainingSeconds(1000L, 6001L))
    }

    @Test
    fun `clamps progress percentage`() {
        assertEquals(0, formatProgressPercent(-5))
        assertEquals(42, formatProgressPercent(42))
        assertEquals(100, formatProgressPercent(150))
    }

    @Test
    fun `validates http and https urls`() {
        assertEquals(true, isSupportedHttpUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(true, isSupportedHttpUrl("http://example.com/a"))
        assertEquals(false, isSupportedHttpUrl(""))
        assertEquals(false, isSupportedHttpUrl("   "))
        assertEquals(false, isSupportedHttpUrl("--batch-file=/etc/passwd"))
        assertEquals(false, isSupportedHttpUrl("file:///etc/passwd"))
        assertEquals(false, isSupportedHttpUrl("javascript:alert(1)"))
        assertEquals(false, isSupportedHttpUrl("https://"))
        assertEquals(false, isSupportedHttpUrl("https://user:pass@example.com/"))
        assertEquals(false, isSupportedHttpUrl("https://example.com/a b"))
        assertEquals(false, isSupportedHttpUrl("https://example.com/\n--exec"))
    }
}
