/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

/** One yt-dlp CLI option (name and optional value). */
data class YtDlpOption(val name: String, val value: String? = null)

/** Everything that influences the yt-dlp command line for a single task. */
data class YtDlpRequestConfig(
    val outputTemplate: String,
    val format: YtDlpFormat,
    val profile: YtDlpClientProfile = YtDlpClientProfile.STEALTH,
    val attempt: Int = 0,
    val poToken: YtDlpPoToken? = null,
    val cookiesFile: String? = null,
    val hasAuthCookies: Boolean = false,
    val cacheDir: String? = null,
    val sleepRequestsSeconds: Double = 1.0,
)

/**
 * Builds the list of yt-dlp options in a pure, unit-testable way. The engine only has to forward
 * them to youtubedl-android.
 */
object YtDlpArgsBuilder {
    private const val YOUTUBE_KEY = "youtube"
    private const val MWEB_CLIENT = "mweb"
    private val PO_TOKEN_CLIENTS = setOf("web", "web_safari", "web_embedded", "web_music", "mweb")

    fun buildConfig(config: YtDlpRequestConfig): List<YtDlpOption> {
        val options = mutableListOf<YtDlpOption>()
        // One task = one yt-dlp process. Keep yt-dlp's own retry loop minimal so the controlled
        // queue and its anti-ban backoff stay in charge of retries.
        options += YtDlpOption("--no-playlist")
        options += YtDlpOption("--no-mtime")
        options += YtDlpOption("--newline")
        options += YtDlpOption("--progress")
        options += YtDlpOption("--socket-timeout", "15")
        options += YtDlpOption("--retries", "1")
        options += YtDlpOption("--fragment-retries", "1")
        options += YtDlpOption("--extractor-retries", "1")
        options += YtDlpOption("--continue")
        if (config.sleepRequestsSeconds > 0.0) {
            options += YtDlpOption(
                "--sleep-requests",
                formatSeconds(config.sleepRequestsSeconds),
            )
        }
        options += YtDlpOption("-f", config.format.selector)
        if (!config.format.audioOnly) {
            options += YtDlpOption("--merge-output-format", "mp4")
        }
        options += YtDlpOption("-o", config.outputTemplate)
        options += YtDlpOption("--print", YtDlpOutputParser.META_TEMPLATE)
        options += YtDlpOption("--print", YtDlpOutputParser.FILE_TEMPLATE)
        // Save the full title/description metadata next to the media file.
        options += YtDlpOption("--write-info-json")
        options += YtDlpOption("--write-description")

        config.cookiesFile?.takeIf { it.isNotBlank() }?.let { cookies ->
            options += YtDlpOption("--cookies", cookies)
        }
        config.cacheDir?.takeIf { it.isNotBlank() }?.let { cache ->
            options += YtDlpOption("--cache-dir", cache)
        }
        buildExtractorArgs(config)?.let { extractorArgs ->
            options += YtDlpOption("--extractor-args", extractorArgs)
        }
        return options
    }

    /**
     * Builds the `youtube:` extractor argument string for the selected client profile step and
     * the optional WebView-generated PoToken.
     *
     * - With logged-in cookies, yt-dlp picks its authenticated defaults (`tv_downgraded`, `web`)
     *   which are more reliable than forcing the anonymous chain, so STEALTH stays out of the way.
     * - Web clients need a GVS PO Token; when one is available it is passed as
     *   `CLIENT.gvs+...` / `CLIENT.player+...` with the matching `visitor_data`. `mweb` is dropped
     *   when no token could be obtained.
     */
    fun buildExtractorArgs(config: YtDlpRequestConfig): String? {
        if (config.hasAuthCookies && config.profile == YtDlpClientProfile.STEALTH) {
            return null
        }
        val step = config.profile.stepForAttempt(config.attempt, config.poToken != null)
        val parts = mutableListOf<String>()
        val client = step?.playerClient
        val poToken = config.poToken
        if (!client.isNullOrEmpty()) {
            val clients = client.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableList()
            if (MWEB_CLIENT in clients && poToken == null) {
                clients.remove(MWEB_CLIENT)
            }
            if (clients.isNotEmpty()) {
                parts += "player_client=${clients.joinToString(",")}"
            }
            step.extraExtractorArgs?.takeIf { it.isNotBlank() }?.let { parts += it }
            val tokenClients = clients.filter { it in PO_TOKEN_CLIENTS }
            if (tokenClients.isNotEmpty() && poToken != null) {
                if (poToken.visitorData.isNotBlank()) {
                    parts += "visitor_data=${poToken.visitorData}"
                }
                val tokens = mutableListOf<String>()
                for (tokenClient in tokenClients) {
                    if (!poToken.streamingDataToken.isNullOrBlank()) {
                        tokens += "$tokenClient.gvs+${poToken.streamingDataToken}"
                    }
                    if (poToken.playerRequestToken.isNotBlank()) {
                        tokens += "$tokenClient.player+${poToken.playerRequestToken}"
                    }
                }
                if (tokens.isNotEmpty()) {
                    // Repeated po_token values are comma-separated inside one --extractor-args.
                    parts += "po_token=${tokens.joinToString(",")}"
                }
            }
        } else {
            step?.extraExtractorArgs?.takeIf { it.isNotBlank() }?.let { parts += it }
        }
        if (parts.isEmpty()) return null
        // No external POT provider is bundled with the Android Python runtime.
        parts += "fetch_pot=never"
        return "$YOUTUBE_KEY:${parts.joinToString(";")}"
    }

    private fun formatSeconds(seconds: Double): String {
        val rounded = (seconds * 100.0).toLong() / 100.0
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
    }
}
