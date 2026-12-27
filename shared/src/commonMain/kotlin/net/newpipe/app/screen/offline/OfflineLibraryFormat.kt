/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.offline

import kotlin.math.roundToInt

private val byteUnits = listOf("B", "KB", "MB", "GB", "TB")

/** Formats a byte count using binary multiples, e.g. `1.4 GB`. */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < byteUnits.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    if (unitIndex == 0) return "${bytes} B"
    val roundedTenths = (value * 10.0).roundToInt()
    return if (roundedTenths % 10 == 0) {
        "${roundedTenths / 10} ${byteUnits[unitIndex]}"
    } else {
        "${roundedTenths / 10}.${roundedTenths % 10} ${byteUnits[unitIndex]}"
    }
}

/** Formats a duration in seconds as `m:ss` or `h:mm:ss`. */
fun formatDuration(seconds: Long): String {
    val safeSeconds = seconds.coerceAtLeast(0L)
    val hours = safeSeconds / 3600
    val minutes = (safeSeconds % 3600) / 60
    val secs = safeSeconds % 60
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
    } else {
        "$minutes:${secs.toString().padStart(2, '0')}"
    }
}

/** Remaining time before a retry, in whole seconds (never negative). */
fun retryRemainingSeconds(nowMillis: Long, retryAtMillis: Long?): Long {
    if (retryAtMillis == null) return 0L
    return ((retryAtMillis - nowMillis).coerceAtLeast(0L) + 999L) / 1000L
}

/** Human readable percentage, clamped to `0..100`. */
fun formatProgressPercent(progress: Int): Int = progress.coerceIn(0, 100)

/** Mirrors the app-side URL validation: only plain http(s) URLs without whitespace are accepted. */
fun isSupportedHttpUrl(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty() || trimmed.length > 2048) return false
    if (trimmed.startsWith("-")) return false
    if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f }) return false
    val lower = trimmed.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
    val afterScheme = trimmed.substringAfter("://")
    val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    return host.isNotBlank() && !host.contains('@')
}
