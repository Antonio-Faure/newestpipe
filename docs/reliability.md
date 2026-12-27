# Reliability and corruption handling — NewestPipe

## Download integrity

1. **Transport**: yt-dlp downloads to a `.part` file with `--continue`; the service retries failed
   tasks through the controlled queue with backoff. `--retries`, `--fragment-retries` and
   `--extractor-retries` are set to 1 so retries always go through the queue.
2. **Post-download validation**: `MediaFileValidator` opens the completed file with Android's
   `MediaExtractor`. The file must be non-empty and contain at least one audio or video track.
   A file failing validation is deleted (media, `.meta.json` sidecar and matching `.part`) and the
   task fails with a retryable error; the queue retries with backoff and marks it `FAILED` after
   `maxRetries`.
3. **Manual retry**: pressing *Retry* in the offline library queue deletes partial files matching
   the video id before requeueing, so a corrupted `.part` is never resumed.

## Playback repair

`OfflinePlayerActivity` catches ExoPlayer playback errors and shows a dialog:

- **Delete and redownload**: removes the item (file + index + sidecar) and enqueues the same URL
  and format with `playWhenReady = true`; the offline player opens automatically when done.
- **Delete**: removes the item permanently.
- **Cancel**: keeps the file for inspection.

Missing files and paths outside `downloadsDir` are rejected before playback starts.

## Index resilience

- `JsonFileHelper` writes queue and library JSON atomically (`.tmp` + rename) and mirrors the
  last valid state into `.bak`. A corrupted main file is moved to `.corrupt` and the backup is
  restored automatically.
- Each library item is also stored as `<media-file>.meta.json` next to the media file.
- `OfflineLibraryMaintenance.reconcile()`:
  - removes index entries whose media file disappeared;
  - restores missing entries from sidecars (rebuilds a lost index);
  - deletes sidecars whose media file is gone;
  - deletes stale `.part` / `.ytdl` / `.tmp` files older than 7 days.

Reconciliation runs when the download service starts and is throttled to once per minute when
the Compose UI polls the library snapshot, so it does not scan the disk every second.
