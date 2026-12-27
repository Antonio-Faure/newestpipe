/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.util

/**
 * Maps NewestPipe release tags (for example `v0.1.14-newestpipe.1`) to an Android version code.
 *
 * The release workflow applies the same formula to set the APK `versionCode` and `versionName`
 * (the tag without its leading `v`). Keeping the APK version in sync with the release tag lets
 * stores such as Komi Store and the in-app update checker detect every fork release.
 */
object ForkVersion {
    private val TAG_PATTERN =
        Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)(?:-newestpipe\\.(\\d+))?$")

    fun versionCodeFromTag(tag: String?): Int? {
        val match = TAG_PATTERN.find(tag?.trim().orEmpty()) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].toIntOrNull() ?: return null
        val build = match.groupValues[4].toIntOrNull() ?: 0
        return major * 10_000_000 + minor * 100_000 + patch * 1_000 + build
    }

    fun versionNameFromTag(tag: String?): String? = tag?.trim()?.takeIf { it.isNotEmpty() }?.removePrefix("v")
}
