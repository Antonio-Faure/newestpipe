/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.offline

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.PlayQueueItem
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.ytdlp.OfflineMediaItem
import org.schabi.newpipe.ytdlp.YtDlpDownloads
import org.schabi.newpipe.ytdlp.YtDlpExtras

/**
 * Metadata holder for a downloaded item played through the regular streaming player.
 * Being a [StreamInfo] subclass lets the whole NewPipe player UI (seekbar, speed, fullscreen,
 * quality menu, description tab, notifications, popup/background modes) work unchanged.
 */
class OfflineStreamInfo(
    val offlineItemId: String,
    val offlineSourceUri: String,
    serviceId: Int,
    url: String,
    originalUrl: String,
    name: String,
    id: String,
    streamType: StreamType
) : StreamInfo(serviceId, url, originalUrl, streamType, id, name, 0)

/** Builds a local [StreamInfo] and opens it in the main NewPipe/NewestPipe player. */
object OfflinePlayback {
    @JvmStatic
    fun buildStreamInfo(context: Context, item: OfflineMediaItem): OfflineStreamInfo {
        val appContext = context.applicationContext
        val sourceUri = sourceUriOf(item.filePath)
        val probe = runCatching { probeMedia(appContext, sourceUri) }.getOrNull()
        val durationSeconds = item.durationSeconds.takeIf { it > 0L } ?: probe?.durationSeconds ?: 0L
        val streamType = if (item.isAudio) StreamType.AUDIO_STREAM else StreamType.VIDEO_STREAM
        val videoId = item.videoId ?: item.id
        val info = OfflineStreamInfo(
            offlineItemId = item.id,
            offlineSourceUri = sourceUri,
            serviceId = resolveServiceId(item.url),
            url = item.url,
            originalUrl = item.url,
            name = item.title,
            id = videoId,
            streamType = streamType
        )
        info.uploaderName = item.uploader.orEmpty()
        info.uploaderUrl = item.uploaderUrl.orEmpty()
        info.subChannelName = ""
        info.subChannelUrl = ""
        info.duration = durationSeconds
        info.viewCount = item.viewCount
        info.likeCount = item.likeCount
        info.dislikeCount = -1L
        info.uploaderSubscriberCount = item.uploaderSubscriberCount
        info.setUploaderVerified(item.uploaderVerified)
        val description = item.description.orEmpty()
        info.description = if (description.isBlank()) {
            Description.EMPTY_DESCRIPTION
        } else {
            Description(description, Description.Type.PLAIN_TEXT)
        }
        item.thumbnailPath?.let { thumb ->
            localImage(thumb)?.let { info.thumbnails = listOf(it) }
        }
        item.uploaderAvatarPath?.let { avatar ->
            localImage(avatar)?.let { info.uploaderAvatars = listOf(it) }
        }
        val format = mediaFormatFor(item)
        val resolution = when {
            probe != null && probe.height > 0 -> "${probe.height}p"
            else -> VideoStream.RESOLUTION_UNKNOWN
        }
        val videoStream = VideoStream.Builder()
            .setId(videoId)
            .setContent(sourceUri, true)
            .setMediaFormat(format)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setIsVideoOnly(false)
            .setResolution(resolution)
            .build()
        info.videoStreams = listOf(videoStream)
        info.audioStreams = emptyList()
        info.videoOnlyStreams = emptyList()
        info.subtitles = emptyList()
        return info
    }

    @JvmStatic
    fun buildPlayQueue(context: Context, item: OfflineMediaItem): PlayQueue = SinglePlayQueue(PlayQueueItem(buildStreamInfo(context, item)))

    /** Opens [item] in the regular main player, with the same UI as streaming. */
    @JvmStatic
    fun launch(context: Context, item: OfflineMediaItem) {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(YtDlpExtras.EXTRA_ITEM_ID, item.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        context.startActivity(intent)
    }

    @JvmStatic
    fun launch(context: Context, itemId: String) {
        val item = YtDlpDownloads.findItemById(context.applicationContext, itemId) ?: return
        launch(context, item)
    }

    private fun sourceUriOf(filePath: String): String = when {
        filePath.startsWith("content://") || filePath.startsWith("file://") -> filePath
        else -> Uri.fromFile(File(filePath)).toString()
    }

    /** Keeps the originating service (YouTube, PeerTube, ...) so offline playback matches it. */
    private fun resolveServiceId(url: String): Int = runCatching { NewPipe.getServiceByUrl(url).serviceId }
        .getOrDefault(ServiceList.YouTube.serviceId)

    private fun localImage(path: String): Image? {
        val file = File(path)
        if (!file.isFile) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(path, options) }
        val width = options.outWidth.takeIf { it > 0 } ?: Image.WIDTH_UNKNOWN
        val height = options.outHeight.takeIf { it > 0 } ?: Image.HEIGHT_UNKNOWN
        val level = if (height > 0) {
            Image.ResolutionLevel.fromHeight(height)
        } else {
            Image.ResolutionLevel.UNKNOWN
        }
        return Image(Uri.fromFile(file).toString(), height, width, level)
    }

    private fun mediaFormatFor(item: OfflineMediaItem): MediaFormat {
        if (item.filePath.startsWith("content://")) {
            MediaFormat.getFromMimeType(item.mimeType)?.let { return it }
        }
        val extension = item.filePath.substringAfterLast('.', "").lowercase()
        if (extension.isNotEmpty() && extension.length <= 5) {
            MediaFormat.getFromSuffix(extension)?.let { return it }
        }
        return if (item.mimeType.startsWith("audio/")) MediaFormat.M4A else MediaFormat.MPEG_4
    }

    private data class MediaProbe(
        val durationSeconds: Long,
        val width: Int,
        val height: Int
    )

    private fun probeMedia(context: Context, sourceUri: String): MediaProbe {
        val uri = Uri.parse(sourceUri)
        val retriever = MediaMetadataRetriever()
        try {
            if (sourceUri.startsWith("content://")) {
                retriever.setDataSource(context, uri)
            } else {
                retriever.setDataSource(uri.path ?: sourceUri)
            }
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            return MediaProbe(
                durationSeconds = durationMs / 1000L,
                width = width,
                height = height
            )
        } finally {
            runCatching { retriever.release() }
        }
    }
}
