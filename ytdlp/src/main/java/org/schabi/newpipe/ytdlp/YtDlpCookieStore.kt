/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.ytdlp

import android.content.Context
import androidx.preference.PreferenceManager
import java.io.File

/**
 * Builds the Netscape cookies file passed to yt-dlp. It reuses the cookies already stored by
 * NewPipe (ReCaptcha WebView session + restricted mode) and merges them with an optional
 * user-imported cookies.txt file.
 */
object YtDlpCookieStore {
    private const val COOKIES_FILE = "cookies.txt"
    private const val USER_COOKIES_FILE = "cookies_user.txt"

    data class PreparedCookies(val filePath: String, val hasAuthCookies: Boolean)

    // Cookies live in noBackupFilesDir so they are never included in Auto Backup / cloud backups.
    private fun baseDir(context: Context): File =
        File(context.applicationContext.noBackupFilesDir, "ytdlp").apply { mkdirs() }

    fun cookiesFile(context: Context): File = File(baseDir(context), COOKIES_FILE)

    fun userCookiesFile(context: Context): File = File(baseDir(context), USER_COOKIES_FILE)

    fun hasUserCookies(context: Context): Boolean {
        val file = userCookiesFile(context)
        return file.exists() && file.length() > 0L
    }

    /**
     * Exports/merges cookies and returns the prepared cookies file with authentication info, or
     * `null` when cookies are disabled or when no cookie is available.
     */
    fun prepareCookies(context: Context): PreparedCookies? {
        val appContext = context.applicationContext
        val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
        if (!prefs.getBoolean(YtDlpPrefs.KEY_USE_COOKIES, YtDlpPrefs.DEFAULT_USE_COOKIES)) {
            return null
        }
        val recaptcha = prefs.getString(NetscapeCookies.newPipeRecaptchaKey(), null)
        val restricted = prefs.getBoolean(NetscapeCookies.newPipeRestrictedModeKey(), false)
        val newPipeCookies = NetscapeCookies.newPipeCookies(recaptcha, restricted)

        val userFile = userCookiesFile(appContext)
        val userContent = if (userFile.exists() && userFile.length() > 0L) {
            runCatching { userFile.readText() }.getOrNull()
        } else {
            null
        }
        if (newPipeCookies.isEmpty() && userContent.isNullOrBlank()) return null

        val merged = NetscapeCookies.mergeIntoUserFile(
            userContent = userContent,
            extraCookies = newPipeCookies,
            nowSeconds = System.currentTimeMillis() / 1_000L,
        )
        if (!NetscapeCookies.isValidNetscapeFile(merged)) return null
        val written = writeAtomically(cookiesFile(appContext), merged) ?: return null
        return PreparedCookies(
            filePath = written.absolutePath,
            hasAuthCookies = NetscapeCookies.hasYouTubeAuth(merged),
        )
    }

    /**
     * Returns the user-imported YouTube cookies as a Cookie header for NewPipeExtractor's HTTP
     * client, or `null` when cookies are disabled or no YouTube cookie was imported.
     */
    fun youtubeCookieHeaderForExtractor(context: Context): String? {
        val appContext = context.applicationContext
        val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
        if (!prefs.getBoolean(YtDlpPrefs.KEY_USE_COOKIES, YtDlpPrefs.DEFAULT_USE_COOKIES)) {
            return null
        }
        val file = userCookiesFile(appContext)
        val content = if (file.exists() && file.length() > 0L) {
            runCatching { file.readText() }.getOrNull()
        } else {
            null
        }
        return NetscapeCookies.youtubeCookieHeader(content)
    }

    /** Validates and saves a user-imported Netscape cookies.txt file. */
    fun saveUserCookies(context: Context, content: String): Boolean {
        if (!NetscapeCookies.isValidNetscapeFile(content)) return false
        val file = userCookiesFile(context)
        file.parentFile?.mkdirs()
        file.writeText(content)
        return true
    }

    /** Deletes the user-imported cookies and the generated cookies file. */
    fun clearCookies(context: Context) {
        userCookiesFile(context).delete()
        cookiesFile(context).delete()
    }

    private fun writeAtomically(target: File, content: String): File? {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeText(content)
        if (temp.renameTo(target)) return target
        target.writeText(content)
        temp.delete()
        return target
    }
}
