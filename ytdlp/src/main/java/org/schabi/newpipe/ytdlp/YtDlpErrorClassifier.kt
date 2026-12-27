/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

/** Classifies yt-dlp error output so the queue can react appropriately. */
object YtDlpErrorClassifier {
    private val botCheckMarkers = listOf(
        "sign in to confirm",
        "confirm you're not a bot",
        "confirm you’re not a bot",
        "not a bot",
        "bot check",
        "isn't a bot",
        "isn’t a bot",
    )

    private val rateLimitMarkers = listOf(
        "http error 429",
        "too many requests",
        "rate limit",
        "rate-limit",
    )

    private val networkMarkers = listOf(
        "timed out",
        "timeout",
        "connection refused",
        "connection reset",
        "connection aborted",
        "network is unreachable",
        "temporary failure in name resolution",
        "unable to download webpage",
        "failed to resolve",
        "remote end closed connection",
        "ssl:",
    )

    private val unsupportedMarkers = listOf(
        "unsupported url",
    )

    /**
     * Failures that usually mean YouTube rejected the current client/PoToken rather than the URL
     * being unsupported. Retrying with the next stealth client (and a fresh PoToken) can fix them.
     */
    private val formatOrTokenMarkers = listOf(
        "po_token",
        "po token",
        "missing formats",
        "only images are available",
        "requested format is not available",
        "no video formats found",
        "unable to extract",
    )

    private val loginMarkers = listOf(
        "login required",
        "sign in if you've been granted access",
        "members-only",
        "private video",
        "video is private",
        "confirm your age",
        "age-restricted",
        "age restricted",
        "this video is available to this channel's members",
    )

    private val storageMarkers = listOf(
        "no space left on device",
        "permission denied",
        "read-only file system",
        "unable to create directory",
    )

    fun classify(message: String?): YtDlpErrorKind {
        val text = message.orEmpty().lowercase()
        if (text.isBlank()) return YtDlpErrorKind.UNKNOWN

        return when {
            // Age-gated videos also say "Sign in to confirm…" but are a login problem, not a bot check.
            "confirm your age" in text || "age-restricted" in text || "age restricted" in text -> {
                YtDlpErrorKind.LOGIN_REQUIRED
            }

            botCheckMarkers.any { it in text } -> YtDlpErrorKind.BOT_CHECK
            // yt-dlp reports 403 on YouTube when a stream request is rejected by the anti-bot
            // layer. A bare 403 on another site is not treated as a bot check.
            "http error 403" in text && ("youtube" in text || "googlevideo" in text) -> {
                YtDlpErrorKind.BOT_CHECK
            }

            rateLimitMarkers.any { it in text } -> YtDlpErrorKind.RATE_LIMITED
            storageMarkers.any { it in text } -> YtDlpErrorKind.STORAGE
            loginMarkers.any { it in text } -> YtDlpErrorKind.LOGIN_REQUIRED
            formatOrTokenMarkers.any { it in text } -> {
                if ("youtube" in text || "googlevideo" in text) {
                    YtDlpErrorKind.BOT_CHECK
                } else {
                    YtDlpErrorKind.UNSUPPORTED
                }
            }

            unsupportedMarkers.any { it in text } -> YtDlpErrorKind.UNSUPPORTED
            networkMarkers.any { it in text } -> YtDlpErrorKind.NETWORK
            else -> YtDlpErrorKind.UNKNOWN
        }
    }

    /** Bot checks and rate limits pause the whole queue; network errors only retry the task. */
    fun isBotProtection(kind: YtDlpErrorKind): Boolean =
        kind == YtDlpErrorKind.BOT_CHECK || kind == YtDlpErrorKind.RATE_LIMITED

    fun isRetryable(kind: YtDlpErrorKind): Boolean = when (kind) {
        YtDlpErrorKind.BOT_CHECK,
        YtDlpErrorKind.RATE_LIMITED,
        YtDlpErrorKind.NETWORK,
        YtDlpErrorKind.UNKNOWN,
        -> true

        YtDlpErrorKind.UNSUPPORTED,
        YtDlpErrorKind.LOGIN_REQUIRED,
        YtDlpErrorKind.STORAGE,
        -> false
    }
}
