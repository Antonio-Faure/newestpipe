/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.settings

import android.os.Bundle
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.ytdlp.YtDlpDownloads
import org.schabi.newpipe.ytdlp.YtDlpPrefs
import org.schabi.newpipe.ytdlp.ytDlpUpdateChannel

/**
 * Settings for the yt-dlp engine and its controlled download queue.
 */
class YtDlpSettingsFragment : PreferenceFragmentCompat() {
    private var updateInProgress = false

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
        updatePreference?.setOnPreferenceClickListener {
            startBinaryUpdate()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        updateVersionSummary()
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
            getString(R.string.ytdlp_settings_version_bundled)
        } else {
            getString(R.string.ytdlp_settings_version_summary, version)
        }
    }

    companion object {
        private const val PREF_UPDATE_BINARY = "yt_dlp_update_binary"
    }
}
