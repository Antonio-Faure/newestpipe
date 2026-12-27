/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.helper;

import static com.google.android.exoplayer2.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED;
import static com.google.android.exoplayer2.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.UnknownServiceException;

/**
 * Retry/backoff policy for transient network errors while playing a stream.
 *
 * <p>Stream URLs are cached for up to one hour, so retrying a failed googlevideo connection with
 * the same expired or unreachable host can fail forever. On each retry the cached stream info is
 * refreshed, with a short exponential-ish delay to let the network recover. The user is only
 * notified (once) when the silent retries are exhausted, and the player keeps retrying silently
 * afterwards until playback resumes.</p>
 */
public final class NetworkErrorRetryPolicy {
    /**
     * Number of network errors silently retried before notifying the user.
     */
    public static final int MAX_SILENT_RETRIES = 2;

    /**
     * Number of fresh stream resolutions retried after a YouTube HTTP 403 before falling back
     * to the yt-dlp download engine.
     */
    public static final int MAX_FORBIDDEN_RETRIES = 1;

    private static final long BASE_RETRY_DELAY_MILLIS = 1500L;
    private static final long MAX_RETRY_DELAY_MILLIS = 8000L;

    private NetworkErrorRetryPolicy() {
    }

    /**
     * @param errorCode an ExoPlayer {@code PlaybackException} error code
     * @return whether this error is a transient network connection error worth retrying
     */
    public static boolean isRetryableNetworkError(final int errorCode) {
        return errorCode == ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || errorCode == ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT;
    }

    /**
     * Checks the whole cause chain for DNS/connectivity failures (for example
     * {@link UnknownHostException} wrapped in a FailedMediaSource exception when the device has no
     * network or DNS is temporarily unavailable).
     *
     * @param error the exception to inspect
     * @return whether the failure comes from host resolution or a network connection problem
     */
    public static boolean isNetworkRelatedFailure(final Throwable error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof UnknownHostException
                    || cause instanceof ConnectException
                    || cause instanceof NoRouteToHostException
                    || cause instanceof SocketTimeoutException
                    || cause instanceof UnknownServiceException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    /**
     * @param consecutiveNetworkErrors number of consecutive network errors for the current stream
     * @return whether the retry should stay silent (no notification)
     */
    public static boolean isSilentRetry(final int consecutiveNetworkErrors) {
        return consecutiveNetworkErrors > 0
                && consecutiveNetworkErrors <= MAX_SILENT_RETRIES;
    }

    /**
     * @param consecutiveNetworkErrors number of consecutive network errors for the current stream
     * @return whether the user should be notified for this failure (only once per outage)
     */
    public static boolean shouldNotifyUser(final int consecutiveNetworkErrors) {
        return consecutiveNetworkErrors == MAX_SILENT_RETRIES + 1;
    }

    /**
     * @param forbiddenErrorCount number of YouTube HTTP 403 errors for the current stream
     * @return whether the stream should be re-resolved once before falling back to yt-dlp
     */
    public static boolean shouldRetryForbidden(final int forbiddenErrorCount) {
        return forbiddenErrorCount > 0 && forbiddenErrorCount <= MAX_FORBIDDEN_RETRIES;
    }

    /**
     * @param consecutiveNetworkErrors number of consecutive network errors for the current stream
     * @return delay before reloading the stream source
     */
    public static long retryDelayMillis(final int consecutiveNetworkErrors) {
        final long attempt = Math.max(1, consecutiveNetworkErrors);
        return Math.min(attempt * BASE_RETRY_DELAY_MILLIS, MAX_RETRY_DELAY_MILLIS);
    }
}
