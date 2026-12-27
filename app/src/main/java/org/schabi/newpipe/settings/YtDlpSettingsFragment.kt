/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.settings

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import org.schabi.newpipe.DownloaderImpl
import org.schabi.newpipe.R
import org.schabi.newpipe.ytdlp.YtDlpCookieStore
import org.schabi.newpipe.ytdlp.YtDlpDownloads
import org.schabi.newpipe.ytdlp.YtDlpPrefs
import org.schabi.newpipe.ytdlp.ytDlpUpdateChannel

/**
 * Settings for the yt-dlp engine and its controlled download queue.
 */
class YtDlpSettingsFragment : BasePreferenceFragment() {
    private var updateInProgress = false

    private val importCookiesLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                importCookies(uri)
            }
        }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.yt_dlp_settings, rootKey)

        val enabledPreference = findPreference<Preference>(YtDlpPrefs.KEY_ENABLED)
        val downloadBeforeWatch = findPreference<Preference>(YtDlpPrefs.KEY_DOWNLOAD_BEFORE_WATCH)
        val updatePreference = findPreference<Preference>(PREF_UPDATE_BINARY)

        val prefs = PreferenceManager.getDefaultSharedPreferences(
            requireContext().applicationContext
        )
        downloadBeforeWatch?.isEnabled = prefs.getBoolean(
            YtDlpPrefs.KEY_ENABLED,
            YtDlpPrefs.DEFAULT_ENABLED
        )
        enabledPreference?.setOnPreferenceChangeListener { _, newValue ->
            downloadBeforeWatch?.isEnabled = newValue as? Boolean ?: true
            true
        }

        updateVersionSummary()
        updateDownloadFolderSummary()
        updatePreference?.setOnPreferenceClickListener {
            startBinaryUpdate()
            true
        }
        findPreference<Preference>(PREF_DOWNLOAD_FOLDER)?.setOnPreferenceClickListener {
            val folder = YtDlpDownloads.downloadFolderLabel(requireContext())
            val clipboard = requireContext().getSystemService(android.content.ClipboardManager::class.java)
            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("NewestPipe", folder))
            Toast.makeText(requireContext(), folder, Toast.LENGTH_SHORT).show()
            true
        }

        findPreference<Preference>(PREF_IMPORT_COOKIES)?.setOnPreferenceClickListener {
            importCookiesLauncher.launch(arrayOf("*/*"))
            true
        }
        findPreference<Preference>(PREF_CLEAR_COOKIES)?.setOnPreferenceClickListener {
            YtDlpCookieStore.clearCookies(requireContext())
            refreshExtractorCookies(requireContext().applicationContext)
            updateCookiesSummary()
            Toast.makeText(requireContext(), R.string.ytdlp_settings_cookies_cleared, Toast.LENGTH_SHORT).show()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        updateVersionSummary()
        updateDownloadFolderSummary()
        updateCookiesSummary()
    }

    private fun updateDownloadFolderSummary() {
        if (!isAdded) return
        val preference = findPreference<Preference>(PREF_DOWNLOAD_FOLDER) ?: return
        preference.summary = getString(
            R.string.ytdlp_settings_download_folder_summary,
            YtDlpDownloads.downloadFolderLabel(requireContext())
        )
    }

    private fun importCookies(uri: Uri) {
        val appContext = requireContext().applicationContext
        Thread({
            val content = runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8_192)
                    var total = 0
                    while (true) {
                        val read = input.read(chunk)
                        if (read < 0) break
                        total += read
                        if (total > MAX_COOKIES_FILE_BYTES) return@use null
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toString(Charsets.UTF_8.name())
                }
            }.getOrNull()
            val saved = content != null &&
                YtDlpCookieStore.saveUserCookies(appContext, content)
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                if (saved) {
                    refreshExtractorCookies(appContext)
                }
                updateCookiesSummary()
                val message = if (saved) {
                    R.string.ytdlp_settings_cookies_imported_toast
                } else {
                    R.string.ytdlp_settings_cookies_import_failed
                }
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            }
        }, "ytdlp-cookies-import").start()
    }

    private fun refreshExtractorCookies(appContext: android.content.Context) {
        DownloaderImpl.getInstance()?.updateImportedYoutubeCookies(
            YtDlpCookieStore.youtubeCookieHeaderForExtractor(appContext)
        )
    }

    private fun updateCookiesSummary() {
        if (!isAdded) return
        val importPreference = findPreference<Preference>(PREF_IMPORT_COOKIES) ?: return
        val hasUserCookies = YtDlpCookieStore.hasUserCookies(requireContext())
        importPreference.summary = if (hasUserCookies) {
            getString(R.string.ytdlp_settings_cookies_imported, COOKIES_FILE_NAME)
        } else {
            getString(R.string.ytdlp_settings_no_cookies_imported)
        }
        findPreference<Preference>(PREF_CLEAR_COOKIES)?.isEnabled = hasUserCookies
    }

    private fun startBinaryUpdate() {
        if (updateInProgress) return
        updateInProgress = true
        val updatePreference = findPreference<Preference>(PREF_UPDATE_BINARY)
        updatePreference?.summary = getString(R.string.ytdlp_settings_updating)
        val appContext = requireContext().applicationContext
        val channel = PreferenceManager.getDefaultSharedPreferences(appContext)
            .ytDlpUpdateChannel()
        Thread({
            val result = YtDlpDownloads.updateBinary(appContext, channel)
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                updateInProgress = false
                updateVersionSummary()
                val message = when {
                    result.errorMessage != null -> getString(
                        R.string.ytdlp_settings_update_failed,
                        result.errorMessage
                    )

                    result.updated -> getString(R.string.ytdlp_settings_updated)

                    else -> getString(R.string.ytdlp_settings_up_to_date)
                }
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            }
        }, "ytdlp-binary-update").start()
    }

    private fun updateVersionSummary() {
        if (!isAdded) return
        val updatePreference = findPreference<Preference>(PREF_UPDATE_BINARY) ?: return
        if (updateInProgress) return
        val version = YtDlpDownloads.version(requireContext().applicationContext)
        updatePreference.summary = if (version.isNullOrBlank()) {
            getString(
                R.string.ytdlp_settings_version_bundled_summary,
                YtDlpPrefs.BUNDLED_YTDLP_VERSION
            )
        } else {
            getString(R.string.ytdlp_settings_version_summary, version)
        }
    }

    companion object {
        private const val PREF_UPDATE_BINARY = "yt_dlp_update_binary"
        private const val PREF_DOWNLOAD_FOLDER = "yt_dlp_download_folder"
        private const val PREF_IMPORT_COOKIES = "yt_dlp_import_cookies"
        private const val PREF_CLEAR_COOKIES = "yt_dlp_clear_cookies"
        private const val COOKIES_FILE_NAME = "cookies.txt"
        private const val MAX_COOKIES_FILE_BYTES = 2_000_000
    }
}
