/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

/** Preference keys and defaults shared between the app and the yt-dlp module. */
object YtDlpPrefs {
    const val KEY_ENABLED = "yt_dlp_enabled"
    const val KEY_DOWNLOAD_BEFORE_WATCH = "yt_dlp_download_before_watch"
    const val KEY_MIN_DELAY_SECONDS = "yt_dlp_min_delay_seconds"
    const val KEY_BASE_BACKOFF_SECONDS = "yt_dlp_base_backoff_seconds"
    const val KEY_MAX_BACKOFF_SECONDS = "yt_dlp_max_backoff_seconds"
    const val KEY_MAX_RETRIES = "yt_dlp_max_retries"
    const val KEY_UPDATE_CHANNEL = "yt_dlp_update_channel"

    const val DEFAULT_ENABLED = true
    const val DEFAULT_DOWNLOAD_BEFORE_WATCH = false
    const val DEFAULT_MIN_DELAY_SECONDS = 2
    const val DEFAULT_BASE_BACKOFF_SECONDS = 30
    const val DEFAULT_MAX_BACKOFF_SECONDS = 1800
    const val DEFAULT_MAX_RETRIES = 3

    const val CHANNEL_STABLE = "stable"
    const val CHANNEL_NIGHTLY = "nightly"
    const val DEFAULT_UPDATE_CHANNEL = CHANNEL_STABLE
}

/**
 * Pacing rules applied to the yt-dlp queue.
 *
 * @property minDelayMillis minimum delay between two yt-dlp invocations
 * @property baseBackoffMillis delay after the first bot-check/rate-limit error
 * @property maxBackoffMillis cap for the exponential backoff
 * @property maxRetries maximum number of automatic retries per task
 */
data class QueuePolicy(
    val minDelayMillis: Long = 2_000L,
    val baseBackoffMillis: Long = 30_000L,
    val maxBackoffMillis: Long = 1_800_000L,
    val maxRetries: Int = 3,
) {
    init {
        require(minDelayMillis >= 0L) { "minDelayMillis must be >= 0" }
        require(baseBackoffMillis > 0L) { "baseBackoffMillis must be > 0" }
        require(maxBackoffMillis >= baseBackoffMillis) {
            "maxBackoffMillis must be >= baseBackoffMillis"
        }
        require(maxRetries >= 0) { "maxRetries must be >= 0" }
    }

    /**
     * Exponential backoff for bot-check / rate-limit errors. A jitter in `0.0..1.0` multiplies
     * the delay by up to `+25%`, without ever exceeding [maxBackoffMillis].
     */
    fun botBackoffMillis(consecutiveBlocks: Int, jitter: Double = 0.0): Long {
        val exponent = (consecutiveBlocks.coerceAtLeast(1) - 1).coerceAtMost(20)
        val raw = shiftCapped(baseBackoffMillis, exponent, maxBackoffMillis)
        return applyJitter(raw, jitter, maxBackoffMillis)
    }

    /** Exponential backoff for transient network errors, kept shorter than bot backoff. */
    fun networkBackoffMillis(failedAttempts: Int, jitter: Double = 0.0): Long {
        val exponent = (failedAttempts.coerceAtLeast(1) - 1).coerceAtMost(10)
        val raw = shiftCapped(NETWORK_BASE_MILLIS, exponent, NETWORK_MAX_MILLIS)
        return applyJitter(raw, jitter, NETWORK_MAX_MILLIS)
    }

    private fun applyJitter(raw: Long, jitter: Double, cap: Long): Long {
        val safeJitter = jitter.coerceIn(0.0, 1.0)
        val withJitter = (raw * (1.0 + MAX_JITTER_FRACTION * safeJitter)).toLong()
        return withJitter.coerceAtMost(cap)
    }

    private fun shiftCapped(base: Long, exponent: Int, cap: Long): Long {
        var value = base
        repeat(exponent) {
            if (value >= cap / 2) return cap
            value *= 2
        }
        return value.coerceAtMost(cap)
    }

    companion object {
        const val NETWORK_BASE_MILLIS = 5_000L
        const val NETWORK_MAX_MILLIS = 60_000L
        const val MAX_JITTER_FRACTION = 0.25

        fun fromSeconds(
            minDelaySeconds: Int,
            baseBackoffSeconds: Int,
            maxBackoffSeconds: Int,
            maxRetries: Int,
        ): QueuePolicy {
            val base = baseBackoffSeconds.coerceAtLeast(1) * 1_000L
            val max = maxBackoffSeconds.coerceAtLeast(baseBackoffSeconds.coerceAtLeast(1)) * 1_000L
            return QueuePolicy(
                minDelayMillis = minDelaySeconds.coerceAtLeast(0) * 1_000L,
                baseBackoffMillis = base,
                maxBackoffMillis = max,
                maxRetries = maxRetries.coerceAtLeast(0),
            )
        }
    }
}
