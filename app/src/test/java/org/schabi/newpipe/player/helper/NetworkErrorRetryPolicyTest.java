/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.helper;

import static com.google.android.exoplayer2.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS;
import static com.google.android.exoplayer2.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED;
import static com.google.android.exoplayer2.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.net.UnknownHostException;

import org.junit.Test;

public class NetworkErrorRetryPolicyTest {
    @Test
    public void testRetryableErrors() {
        assertTrue(NetworkErrorRetryPolicy.isRetryableNetworkError(
                ERROR_CODE_IO_NETWORK_CONNECTION_FAILED));
        assertTrue(NetworkErrorRetryPolicy.isRetryableNetworkError(
                ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT));
        assertFalse(NetworkErrorRetryPolicy.isRetryableNetworkError(
                ERROR_CODE_IO_BAD_HTTP_STATUS));
    }

    @Test
    public void testSilentRetryAndNotificationThreshold() {
        assertFalse(NetworkErrorRetryPolicy.isSilentRetry(0));
        assertTrue(NetworkErrorRetryPolicy.isSilentRetry(1));
        assertTrue(NetworkErrorRetryPolicy.isSilentRetry(
                NetworkErrorRetryPolicy.MAX_SILENT_RETRIES));
        assertFalse(NetworkErrorRetryPolicy.isSilentRetry(
                NetworkErrorRetryPolicy.MAX_SILENT_RETRIES + 1));

        assertFalse(NetworkErrorRetryPolicy.shouldNotifyUser(1));
        assertTrue(NetworkErrorRetryPolicy.shouldNotifyUser(
                NetworkErrorRetryPolicy.MAX_SILENT_RETRIES + 1));
        assertFalse(NetworkErrorRetryPolicy.shouldNotifyUser(
                NetworkErrorRetryPolicy.MAX_SILENT_RETRIES + 2));
    }

    @Test
    public void testDetectsNestedNetworkExceptions() {
        final Exception wrapped = new Exception(new Exception(
                new UnknownHostException("Unable to resolve host \"www.youtube.com\"")));
        assertTrue(NetworkErrorRetryPolicy.isNetworkRelatedFailure(wrapped));
        assertFalse(NetworkErrorRetryPolicy.isNetworkRelatedFailure(
                new IllegalStateException("not a network error")));
    }

    @Test
    public void testForbiddenRetryPolicy() {
        assertFalse(NetworkErrorRetryPolicy.shouldRetryForbidden(0));
        assertTrue(NetworkErrorRetryPolicy.shouldRetryForbidden(1));
        assertFalse(NetworkErrorRetryPolicy.shouldRetryForbidden(
                NetworkErrorRetryPolicy.MAX_FORBIDDEN_RETRIES + 1));
    }

    @Test
    public void testRetryDelayBacksOffAndCaps() {
        assertEquals(1500L, NetworkErrorRetryPolicy.retryDelayMillis(1));
        assertEquals(3000L, NetworkErrorRetryPolicy.retryDelayMillis(2));
        assertEquals(4500L, NetworkErrorRetryPolicy.retryDelayMillis(3));
        assertEquals(6000L, NetworkErrorRetryPolicy.retryDelayMillis(4));
        assertEquals(7500L, NetworkErrorRetryPolicy.retryDelayMillis(5));
        assertEquals(8000L, NetworkErrorRetryPolicy.retryDelayMillis(6));
        assertEquals(8000L, NetworkErrorRetryPolicy.retryDelayMillis(50));
        assertEquals(1500L, NetworkErrorRetryPolicy.retryDelayMillis(0));
    }
}
