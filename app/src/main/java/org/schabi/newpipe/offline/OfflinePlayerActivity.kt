/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.offline

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.SimpleExoPlayer
import com.google.android.exoplayer2.audio.AudioAttributes
import com.google.android.exoplayer2.source.ProgressiveMediaSource
import com.google.android.exoplayer2.ui.PlayerView
import com.google.android.exoplayer2.upstream.DefaultDataSource
import java.io.File
import org.schabi.newpipe.R
import org.schabi.newpipe.util.ThemeHelper
import org.schabi.newpipe.ytdlp.PathSafety
import org.schabi.newpipe.ytdlp.YtDlpDownloads
import org.schabi.newpipe.ytdlp.YtDlpExtras
import org.schabi.newpipe.ytdlp.YtDlpStorage

/**
 * Minimal in-app player for media downloaded in the offline library. It plays local files only,
 * without touching YouTube or any network stream.
 */
class OfflinePlayerActivity : AppCompatActivity() {
    private var player: SimpleExoPlayer? = null
    private var playerView: PlayerView? = null
    private var playbackErrorShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.setTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_offline_player)

        val filePath = intent.getStringExtra(YtDlpExtras.EXTRA_FILE_PATH)
        val file = filePath?.let(::File)
        if (file == null || !file.exists() ||
            !PathSafety.isInside(YtDlpStorage.downloadsDir(this), file.absolutePath)
        ) {
            Toast.makeText(this, R.string.ytdlp_missing_file, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val titleView = findViewById<TextView>(R.id.offline_player_title)
        titleView.text = intent.getStringExtra(YtDlpExtras.EXTRA_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: file.nameWithoutExtension
        findViewById<ImageButton>(R.id.offline_player_back).setOnClickListener { finish() }

        val exoPlayer = SimpleExoPlayer.Builder(this).build()
        player = exoPlayer
        exoPlayer.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        exoPlayer.addListener(
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    handlePlaybackError(error)
                }
            }
        )

        val view = findViewById<PlayerView>(R.id.offline_player_view)
        playerView = view
        view.player = exoPlayer
        val dataSourceFactory = DefaultDataSource.Factory(this)
        val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(MediaItem.fromUri(Uri.fromFile(file)))
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private fun handlePlaybackError(error: PlaybackException) {
        if (playbackErrorShown || isFinishing) return
        playbackErrorShown = true
        player?.pause()
        val itemId = intent.getStringExtra(YtDlpExtras.EXTRA_ITEM_ID)
        val item = itemId?.let { YtDlpDownloads.findItemById(this, it) }
        if (item == null) {
            Toast.makeText(this, R.string.ytdlp_playback_error, Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.ytdlp_playback_error)
            .setMessage(R.string.ytdlp_playback_corrupt_message)
            .setPositiveButton(R.string.ytdlp_playback_redownload) { _, _ ->
                redownloadItem(item.id)
            }
            .setNeutralButton(R.string.ytdlp_playback_delete) { _, _ ->
                YtDlpDownloads.deleteItem(this, item.id)
                finish()
            }
            .setNegativeButton(R.string.ytdlp_playback_cancel, null)
            .show()
    }

    private fun redownloadItem(itemId: String) {
        val result = YtDlpDownloads.redownload(this, itemId, true)
        if (result.taskId != null) {
            Toast.makeText(this, R.string.ytdlp_download_queued, Toast.LENGTH_LONG).show()
            finish()
        } else {
            val error = result.errorMessage ?: getString(R.string.general_error)
            Toast.makeText(
                this,
                getString(R.string.ytdlp_download_failed, error),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        playerView?.player = null
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        @JvmStatic
        @JvmOverloads
        fun launch(context: Context, filePath: String, title: String, itemId: String? = null) {
            val intent = Intent(context, OfflinePlayerActivity::class.java).apply {
                putExtra(YtDlpExtras.EXTRA_FILE_PATH, filePath)
                putExtra(YtDlpExtras.EXTRA_TITLE, title)
                itemId?.let { putExtra(YtDlpExtras.EXTRA_ITEM_ID, it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
