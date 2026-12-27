/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForkVersionTest {
    @Test
    fun parsesNewestPipeTags() {
        assertEquals(114_001, ForkVersion.versionCodeFromTag("v0.1.14-newestpipe.1"))
        assertEquals("0.1.14-newestpipe.1", ForkVersion.versionNameFromTag("v0.1.14-newestpipe.1"))
        assertEquals(113_001, ForkVersion.versionCodeFromTag("v0.1.13-newestpipe.1"))
        assertEquals(200_012, ForkVersion.versionCodeFromTag("v0.2.0-newestpipe.12"))
        assertEquals(2_903_000, ForkVersion.versionCodeFromTag("v0.29.3"))
        assertNull(ForkVersion.versionCodeFromTag("nightly"))
        assertNull(ForkVersion.versionCodeFromTag(null))
    }

    @Test
    fun versionCodesAreMonotonic() {
        val codes = listOf(
            "v0.1.13-newestpipe.1",
            "v0.1.14-newestpipe.1",
            "v0.1.15-newestpipe.1",
            "v0.2.0-newestpipe.1"
        ).map { requireNotNull(ForkVersion.versionCodeFromTag(it)) }
        assertEquals(codes.sorted(), codes)
    }
}
