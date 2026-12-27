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

class NetscapeCookiesTest {
    @Test
    fun `parses cookie headers and ignores invalid pairs`() {
        val cookies = NetscapeCookies.parseCookieHeader(
            " VISITOR_INFO1_LIVE=abc123; GOOGLE_ABUSE_EXEMPTION=ID=xyz:FF=1; broken; =empty; PREF=f2=8000000 ",
        )
        assertEquals(
            listOf(
                NetscapeCookies.Cookie("VISITOR_INFO1_LIVE", "abc123"),
                NetscapeCookies.Cookie("GOOGLE_ABUSE_EXEMPTION", "ID=xyz:FF=1"),
                NetscapeCookies.Cookie("PREF", "f2=8000000"),
            ),
            cookies,
        )
        assertTrue(NetscapeCookies.parseCookieHeader(null).isEmpty())
        assertTrue(NetscapeCookies.parseCookieHeader(";;").isEmpty())
    }

    @Test
    fun `formats Netscape file`() {
        val content = NetscapeCookies.toNetscape(
            listOf(
                NetscapeCookies.Cookie("VISITOR_INFO1_LIVE", "abc"),
                NetscapeCookies.Cookie("PREF", "f2=8000000"),
            ),
            nowSeconds = 1_000L,
        )
        val lines = content.lines()
        assertEquals(NetscapeCookies.HEADER, lines[0])
        assertEquals(
            ".youtube.com\tTRUE\t/\tTRUE\t4102444800\tVISITOR_INFO1_LIVE\tabc",
            lines[2],
        )
        assertEquals(
            ".youtube.com\tTRUE\t/\tTRUE\t4102444800\tPREF\tf2=8000000",
            lines[3],
        )
        assertTrue(NetscapeCookies.isValidNetscapeFile(content))
    }

    @Test
    fun `detects invalid Netscape files`() {
        assertFalse(NetscapeCookies.isValidNetscapeFile(""))
        assertFalse(NetscapeCookies.isValidNetscapeFile("just some text\n# comment"))
        assertTrue(
            NetscapeCookies.isValidNetscapeFile(
                "${NetscapeCookies.HEADER}\n.youtube.com\tTRUE\t/\tTRUE\t0\tA\tB\n",
            ),
        )
    }

    @Test
    fun `merges NewPipe cookies into user file without overwriting explicit cookies`() {
        val userFile = "${NetscapeCookies.HEADER}\n" +
            ".youtube.com\tTRUE\t/\tTRUE\t0\tPREF\tcustom=1\n"
        val merged = NetscapeCookies.mergeIntoUserFile(
            userContent = userFile,
            extraCookies = listOf(
                NetscapeCookies.Cookie("PREF", "f2=8000000"),
                NetscapeCookies.Cookie("VISITOR_INFO1_LIVE", "abc"),
            ),
        )
        assertTrue(merged.contains("\tPREF\tcustom=1"))
        assertFalse(merged.contains("\tPREF\tf2=8000000"))
        assertTrue(merged.contains("\tVISITOR_INFO1_LIVE\tabc"))
        // PREF from the user file + the added VISITOR_INFO1_LIVE cookie.
        assertEquals(2, merged.lines().count { it.startsWith(".youtube.com") })
    }

    @Test
    fun `falls back to generated file when user content is invalid`() {
        val merged = NetscapeCookies.mergeIntoUserFile(
            userContent = "not a cookie file",
            extraCookies = listOf(NetscapeCookies.Cookie("A", "B")),
        )
        assertTrue(NetscapeCookies.isValidNetscapeFile(merged))
        assertTrue(merged.contains("\tA\tB"))
    }

    @Test
    fun `newPipeCookies adds restricted mode cookie when enabled`() {
        val enabled = NetscapeCookies.newPipeCookies("A=1; PREF=x", restrictedModeEnabled = true)
        assertEquals(listOf("A", "PREF"), enabled.map { it.name })
        assertEquals("x", enabled.first { it.name == "PREF" }.value)

        val disabled = NetscapeCookies.newPipeCookies("A=1", restrictedModeEnabled = false)
        assertEquals(listOf("A"), disabled.map { it.name })

        val added = NetscapeCookies.newPipeCookies(null, restrictedModeEnabled = true)
        assertEquals(listOf("PREF"), added.map { it.name })
        assertEquals("f2=8000000", added[0].value)
    }

    @Test
    fun `detects logged-in YouTube cookies`() {
        val header = NetscapeCookies.HEADER
        val loginOnly = "$header\n.youtube.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tabc\n"
        assertFalse(NetscapeCookies.hasYouTubeAuth(loginOnly))
        val full = "$header\n" +
            ".youtube.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tabc\n" +
            "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\tSAPISID\tdef\n"
        assertTrue(NetscapeCookies.isValidNetscapeFile(full))
        assertTrue(NetscapeCookies.hasYouTubeAuth(full))
        assertTrue(
            NetscapeCookies.hasYouTubeAuth(
                "$header\n.youtube.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tabc\n" +
                    ".youtube.com\tTRUE\t/\tTRUE\t0\t__Secure-3PAPISID\tdef\n",
            ),
        )
        assertFalse(NetscapeCookies.hasYouTubeAuth(null))
        assertFalse(NetscapeCookies.hasYouTubeAuth("$header\n.youtube.com\tTRUE\t/\tTRUE\t0\tSAPISID\tdef\n"))
    }

    @Test
    fun `HttpOnly cookies are recognized in user files and deduplicated on merge`() {
        val userFile = "${NetscapeCookies.HEADER}\n" +
            "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\tVISITOR_INFO1_LIVE\tuserValue\n"
        assertTrue(NetscapeCookies.isValidNetscapeFile(userFile))
        val merged = NetscapeCookies.mergeIntoUserFile(
            userContent = userFile,
            extraCookies = listOf(
                NetscapeCookies.Cookie("VISITOR_INFO1_LIVE", "newPipeValue"),
                NetscapeCookies.Cookie("PREF", "f2=8000000"),
            ),
        )
        assertFalse(merged.contains("newPipeValue"))
        assertTrue(merged.contains("userValue"))
        assertTrue(merged.contains("\tPREF\tf2=8000000"))
    }

    @Test
    fun `builds Cookie header from YouTube entries only`() {
        val content = "${NetscapeCookies.HEADER}\n" +
            ".youtube.com\tTRUE\t/\tTRUE\t0\tVISITOR_INFO1_LIVE\tabc\n" +
            "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tlogin\n" +
            "www.youtube.com\tFALSE\t/\tFALSE\t0\tPREF\tf2=8000000\n" +
            ".google.com\tTRUE\t/\tTRUE\t0\tNID\tignored\n" +
            ".notyoutube.com\tTRUE\t/\tTRUE\t0\tBAD\tnope\n"
        assertEquals(
            "VISITOR_INFO1_LIVE=abc; LOGIN_INFO=login; PREF=f2=8000000",
            NetscapeCookies.youtubeCookieHeader(content),
        )
        assertNull(NetscapeCookies.youtubeCookieHeader(null))
        assertNull(NetscapeCookies.youtubeCookieHeader("${NetscapeCookies.HEADER}\n.google.com\tTRUE\t/\tTRUE\t0\tNID\tabc\n"))
    }

    @Test
    fun `extracts YouTube video ids from common URL shapes`() {
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.extractVideoId("https://m.youtube.com/watch?feature=share&v=dQw4w9WgXcQ&t=10"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.extractVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.extractVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.extractVideoId("https://www.youtube.com/live/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.extractVideoId("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeUrl.extractVideoId("https://vimeo.com/123456"))
        assertNull(YouTubeUrl.extractVideoId("https://www.youtube.com/watch?v=short"))
        assertNull(YouTubeUrl.extractVideoId("not a url"))
    }

    @Test
    fun `detects YouTube hosts`() {
        assertTrue(YouTubeUrl.isYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(YouTubeUrl.isYouTubeUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(YouTubeUrl.isYouTubeUrl("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(YouTubeUrl.isYouTubeUrl("https://vimeo.com/123"))
        assertFalse(YouTubeUrl.isYouTubeUrl("not a url"))
        assertTrue(YouTubeUrl.isValidVideoId("dQw4w9WgXcQ"))
        assertFalse(YouTubeUrl.isValidVideoId("too-short"))
    }
}
