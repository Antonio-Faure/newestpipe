/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Test

class QueuePolicyTest {
    private val policy = QueuePolicy(
        minDelayMillis = 2_000L,
        baseBackoffMillis = 30_000L,
        maxBackoffMillis = 300_000L,
        maxRetries = 3,
    )

    @Test
    fun `bot backoff grows exponentially and is capped`() {
        assertEquals(30_000L, policy.botBackoffMillis(1))
        assertEquals(60_000L, policy.botBackoffMillis(2))
        assertEquals(120_000L, policy.botBackoffMillis(3))
        assertEquals(240_000L, policy.botBackoffMillis(4))
        assertEquals(300_000L, policy.botBackoffMillis(5))
        assertEquals(300_000L, policy.botBackoffMillis(50))
    }

    @Test
    fun `jitter never exceeds the configured cap`() {
        assertEquals(30_000L, policy.botBackoffMillis(1, jitter = 0.0))
        assertEquals(37_500L, policy.botBackoffMillis(1, jitter = 1.0))
        assertEquals(300_000L, policy.botBackoffMillis(5, jitter = 1.0))
    }

    @Test
    fun `network backoff stays shorter than bot backoff`() {
        assertEquals(5_000L, policy.networkBackoffMillis(1))
        assertEquals(10_000L, policy.networkBackoffMillis(2))
        assertEquals(20_000L, policy.networkBackoffMillis(3))
        assertEquals(60_000L, policy.networkBackoffMillis(10))
    }

    @Test
    fun `fromSeconds converts preference values`() {
        val built = QueuePolicy.fromSeconds(
            minDelaySeconds = 3,
            baseBackoffSeconds = 45,
            maxBackoffSeconds = 600,
            maxRetries = 2,
        )
        assertEquals(3_000L, built.minDelayMillis)
        assertEquals(45_000L, built.baseBackoffMillis)
        assertEquals(600_000L, built.maxBackoffMillis)
        assertEquals(2, built.maxRetries)
    }

    @Test
    fun `fromSeconds repairs max backoff smaller than base`() {
        val built = QueuePolicy.fromSeconds(0, 60, 10, 0)
        assertEquals(60_000L, built.baseBackoffMillis)
        assertEquals(60_000L, built.maxBackoffMillis)
        assertEquals(0L, built.minDelayMillis)
    }
}
