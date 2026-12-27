/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.offline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.VideoStream;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class OfflineStreamInfoTest {
    @Test
    public void offlineStreamInfoSurvivesQueueItemSerialization() throws Exception {
        final String url = "https://www.youtube.com/watch?v=abc123";
        final OfflineStreamInfo info = new OfflineStreamInfo(
                "item-1",
                "content://media/external/downloads/42",
                ServiceList.YouTube.getServiceId(),
                url,
                url,
                "Downloaded title",
                "abc123",
                StreamType.VIDEO_STREAM);
        info.setUploaderName("Channel");
        info.setDescription(new Description("Full description", Description.Type.PLAIN_TEXT));
        info.setDuration(42L);
        info.setThumbnails(List.of(new Image(
                "file:///data/thumb.jpg",
                Image.HEIGHT_UNKNOWN,
                Image.WIDTH_UNKNOWN,
                Image.ResolutionLevel.UNKNOWN)));
        final VideoStream stream = new VideoStream.Builder()
                .setId("abc123")
                .setContent("content://media/external/downloads/42", true)
                .setMediaFormat(MediaFormat.MPEG_4)
                .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
                .setIsVideoOnly(false)
                .setResolution(VideoStream.RESOLUTION_UNKNOWN)
                .build();
        info.setVideoStreams(Collections.singletonList(stream));
        info.setAudioStreams(new ArrayList<>());
        info.setVideoOnlyStreams(new ArrayList<>());
        info.setSubtitles(new ArrayList<>());

        final PlayQueueItem item = new PlayQueueItem(info);
        assertTrue(item.isOffline());
        assertEquals("item-1", item.getOfflineItemId());

        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(item);
        }
        final PlayQueueItem restored;
        try (ObjectInputStream input = new ObjectInputStream(
                new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (PlayQueueItem) input.readObject();
        }
        assertTrue(restored.isOffline());
        assertEquals("item-1", restored.getOfflineItemId());
        assertNotNull(restored.getLocalStreamInfo());
        assertEquals("Downloaded title", restored.getLocalStreamInfo().getName());
        assertEquals("abc123", restored.getLocalStreamInfo().getId());
        assertEquals("Full description",
                restored.getLocalStreamInfo().getDescription().content());
        assertEquals(url, restored.getLocalStreamInfo().getOriginalUrl());
        assertEquals("Downloaded title", restored.getStream().blockingGet().getName());
    }
}
