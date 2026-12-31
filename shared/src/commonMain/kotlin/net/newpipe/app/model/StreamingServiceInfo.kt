/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.model

/**
 * A streaming service exposed in the app
 */
data class StreamingServiceInfo(
    val serviceId: Int,
    val name: String
)
