package org.schabi.newpipe.util

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.ocpsoft.prettytime.PrettyTime
import org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager

class LocalizationTest {
    @Test(expected = NullPointerException::class)
    fun `relativeTime() must fail without initializing pretty time`() {
        Localization.relativeTime(OffsetDateTime.of(2021, 1, 6, 0, 0, 0, 0, ZoneOffset.UTC))
    }

    @Test
    fun `relativeTime() with a OffsetDateTime must work`() {
        val prettyTime = PrettyTime(LocalDate.of(2021, 1, 1), ZoneOffset.UTC)
        prettyTime.locale = Locale.ENGLISH
        Localization.initPrettyTime(prettyTime)

        val offset = OffsetDateTime.of(2021, 1, 6, 0, 0, 0, 0, ZoneOffset.UTC)
        val actual = Localization.relativeTime(offset)

        assertEquals("5 days from now", actual)
    }

    @Test
    fun `extractor localization keeps original metadata and parses time ago strings`() {
        val localization = Localization.getExtractorLocalization()
        assertEquals("fil", localization.localizationCode)
        val parser = TimeAgoPatternsManager.getTimeAgoParserFor(localization)
        assertNotNull(parser)
        for (text in listOf(
            "17 taon ang nakalipas",
            "9 oras ang nakalipas",
            "1 araw ang nakalipas",
            "1 linggo ang nakalipas",
            "1 buwan ang nakalipas",
            "1 minuto ang nakalipas"
        )) {
            assertNotNull(parser?.parse(text))
        }
    }
}
