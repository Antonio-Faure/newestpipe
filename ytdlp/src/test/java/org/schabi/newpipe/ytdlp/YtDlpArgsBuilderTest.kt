/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpArgsBuilderTest {
    private val token = YtDlpPoToken(
        visitorData = "VISITOR",
        playerRequestToken = "PLAYER",
        streamingDataToken = "GVS",
    )

    private fun config(
        profile: YtDlpClientProfile = YtDlpClientProfile.STEALTH,
        attempt: Int = 0,
        poToken: YtDlpPoToken? = null,
        cookiesFile: String? = null,
        hasAuthCookies: Boolean = false,
        cacheDir: String? = null,
        sleepRequestsSeconds: Double = 1.0,
    ) = YtDlpRequestConfig(
        outputTemplate = "/data/library/%(title).120B [%(id)s].%(ext)s",
        format = YtDlpFormat.VIDEO_BEST,
        profile = profile,
        attempt = attempt,
        poToken = poToken,
        cookiesFile = cookiesFile,
        hasAuthCookies = hasAuthCookies,
        cacheDir = cacheDir,
        sleepRequestsSeconds = sleepRequestsSeconds,
    )

    private fun List<YtDlpOption>.valuesOf(name: String): List<String?> =
        filter { it.name == name }.map { it.value }

    @Test
    fun `base options disable inner retry loops and enforce a single playlist-free request`() {
        val options = YtDlpArgsBuilder.buildConfig(
            config(profile = YtDlpClientProfile.TV, sleepRequestsSeconds = 1.5),
        )
        assertTrue(options.any { it.name == "--no-playlist" })
        assertEquals(listOf("1"), options.valuesOf("--retries"))
        assertEquals(listOf("1"), options.valuesOf("--fragment-retries"))
        assertEquals(listOf("1"), options.valuesOf("--extractor-retries"))
        assertEquals(listOf("1.5"), options.valuesOf("--sleep-requests"))
        assertEquals(listOf(YtDlpFormat.VIDEO_BEST.selector), options.valuesOf("-f"))
        assertEquals(listOf("mp4"), options.valuesOf("--merge-output-format"))
        assertEquals(
            listOf("/data/library/%(title).120B [%(id)s].%(ext)s"),
            options.valuesOf("-o"),
        )
        assertEquals(
            listOf(YtDlpOutputParser.META_TEMPLATE, YtDlpOutputParser.FILE_TEMPLATE),
            options.valuesOf("--print"),
        )
        assertTrue(options.valuesOf("--extractor-args").isNotEmpty())
        assertTrue(options.any { it.name == "--write-info-json" })
        assertTrue(options.any { it.name == "--write-description" })
    }

    @Test
    fun `audio-only downloads do not request mp4 merging`() {
        val options = YtDlpArgsBuilder.buildConfig(
            config().copy(format = YtDlpFormat.AUDIO_BEST),
        )
        assertEquals(listOf(YtDlpFormat.AUDIO_BEST.selector), options.valuesOf("-f"))
        assertTrue(options.none { it.name == "--merge-output-format" })
    }

    @Test
    fun `zero sleep requests omits the option`() {
        val options = YtDlpArgsBuilder.buildConfig(config(sleepRequestsSeconds = 0.0))
        assertTrue(options.none { it.name == "--sleep-requests" })
    }

    @Test
    fun `cookies and cache dir are passed when configured and library auto no-cache is avoided`() {
        val options = YtDlpArgsBuilder.buildConfig(
            config(cookiesFile = "/files/cookies.txt", cacheDir = "/files/cache"),
        )
        assertEquals(listOf("/files/cookies.txt"), options.valuesOf("--cookies"))
        assertEquals(listOf("/files/cache"), options.valuesOf("--cache-dir"))
        val none = YtDlpArgsBuilder.buildConfig(config())
        assertTrue(none.none { it.name == "--cookies" })
        assertTrue(none.none { it.name == "--cache-dir" })
    }

    @Test
    fun `stealth profile first attempt defers to yt-dlp defaults`() {
        assertNull(YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.STEALTH)))
        assertNull(
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.STEALTH, poToken = token),
            ),
        )
    }

    @Test
    fun `stealth profile rotates clients across recovery attempts`() {
        assertEquals(
            "youtube:player_client=visionos;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.STEALTH, attempt = 1)),
        )
        assertEquals(
            "youtube:player_client=tv_samsung;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.STEALTH, attempt = 2)),
        )
        assertEquals(
            "youtube:player_client=tv;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.STEALTH, attempt = 3)),
        )
        // Attempt 4 tries web_safari when a WebView PoToken is available.
        assertEquals(
            "youtube:player_client=web_safari;visitor_data=VISITOR;" +
                "po_token=web_safari.gvs+GVS,web_safari.player+PLAYER;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.STEALTH, attempt = 4, poToken = token),
            ),
        )
        // Without PoToken, PoToken-only clients are skipped in favour of ios_producer.
        assertEquals(
            "youtube:player_client=ios_producer;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.STEALTH, attempt = 4)),
        )
        assertEquals(
            "youtube:player_client=mweb;visitor_data=VISITOR;po_token=mweb.gvs+GVS,mweb.player+PLAYER;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.STEALTH, attempt = 5, poToken = token),
            ),
        )
        assertEquals(
            "youtube:player_client=ios_producer;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.STEALTH, attempt = 6)),
        )
    }

    @Test
    fun `attempt beyond the chain falls back to yt-dlp defaults`() {
        val step = YtDlpClientProfile.STEALTH.stepForAttempt(attempt = 7, hasWebPoToken = true)
        assertNotNull(step)
        assertNull(step?.playerClient)
        assertEquals(
            null,
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.STEALTH, attempt = 7)),
        )
    }

    @Test
    fun `mweb uses GVS PoToken and skips when token unavailable`() {
        assertEquals(
            "youtube:player_client=mweb;visitor_data=VISITOR;po_token=mweb.gvs+GVS,mweb.player+PLAYER;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.MWEB, poToken = token),
            ),
        )
        assertNull(
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.MWEB)),
        )
        // MWEB only emits the GVS token when the player token is missing.
        val gvsOnly = token.copy(playerRequestToken = "")
        assertEquals(
            "youtube:player_client=mweb;visitor_data=VISITOR;po_token=mweb.gvs+GVS;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.MWEB, poToken = gvsOnly),
            ),
        )
    }

    @Test
    fun `PoToken is not sent for clients that do not use it`() {
        assertEquals(
            "youtube:player_client=visionos;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.VISIONOS, poToken = token),
            ),
        )
    }

    @Test
    fun `logged-in cookies let yt-dlp pick authenticated defaults`() {
        assertNull(
            YtDlpArgsBuilder.buildExtractorArgs(
                config(
                    profile = YtDlpClientProfile.STEALTH,
                    poToken = token,
                    hasAuthCookies = true,
                ),
            ),
        )
        // An explicit profile choice is still honoured.
        assertEquals(
            "youtube:player_client=web_safari;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.WEB_SAFARI, hasAuthCookies = true),
            ),
        )
    }

    @Test
    fun `auto profile leaves client selection to yt-dlp`() {
        assertNull(
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.AUTO, poToken = token),
            ),
        )
    }

    @Test
    fun `fixed profiles select their own client`() {
        assertEquals(
            "youtube:player_client=web_safari;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.WEB_SAFARI)),
        )
        assertEquals(
            "youtube:player_client=web_safari;visitor_data=VISITOR;" +
                "po_token=web_safari.gvs+GVS,web_safari.player+PLAYER;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(
                config(profile = YtDlpClientProfile.WEB_SAFARI, poToken = token),
            ),
        )
        assertEquals(
            "youtube:player_client=visionos;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.VISIONOS)),
        )
        assertEquals(
            "youtube:player_client=android_vr;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.ANDROID_VR)),
        )
        assertEquals(
            "youtube:player_client=ios_producer;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.IOS_PRODUCER)),
        )
        assertEquals(
            "youtube:player_client=tv_samsung;fetch_pot=never",
            YtDlpArgsBuilder.buildExtractorArgs(config(profile = YtDlpClientProfile.TV)),
        )
        assertEquals(YtDlpClientProfile.STEALTH, YtDlpClientProfile.fromKey("unknown"))
        assertEquals(YtDlpClientProfile.MWEB, YtDlpClientProfile.fromKey("mweb"))
        assertEquals(YtDlpClientProfile.VISIONOS, YtDlpClientProfile.fromKey("visionos"))
        assertFalse(YtDlpClientProfile.STEALTH.steps.all { it.playerClient == null })
        assertFalse(YtDlpClientProfile.STEALTH.prefetchesWebPoToken)
        assertTrue(YtDlpClientProfile.STEALTH.steps.any { it.requiresWebPoToken })
        assertTrue(YtDlpClientProfile.WEB_SAFARI.prefetchesWebPoToken)
    }
}
