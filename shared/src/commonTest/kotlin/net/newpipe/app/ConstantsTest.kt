/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app

import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ConstantsTest {
    @Test
    fun testAboutLinksHaveUniqueUrls() {
        val links = listOf(
            Constants.URL_FAQ,
            Constants.URL_GITHUB,
            Constants.URL_WEBSITE,
            Constants.URL_PRIVACY,
        )
        assertTrue(links.all { it.startsWith("https://") })
        assertNotEquals(Constants.URL_GITHUB, Constants.URL_WEBSITE)
        assertNotEquals(Constants.URL_FAQ, Constants.URL_PRIVACY)
        assertNotEquals(Constants.URL_FAQ, Constants.URL_GITHUB)
    }
}
