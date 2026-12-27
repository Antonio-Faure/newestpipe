# yt-dlp integration — architecture

## Goals

1. **Escape YouTube extraction blocks.** NewPipe relies on NewPipeExtractor for stream resolution.
   When YouTube answers with `SignInConfirmNotBotException` or HTTP 403, yt-dlp's extractor and
   QuickJS runtime are used instead as a download engine.
2. **Download before watching.** A video is fetched locally first, then played offline.
3. **A clean offline library.** Downloaded media is indexed with metadata, local thumbnail and
   storage usage, and played by an in-app player.
4. **Never hammer YouTube.** All yt-dlp invocations go through a controlled queue with pacing and
   exponential backoff.

Estimated dislikes and automatic background downloads are intentionally not part of this scope.

## Modules

```
ytdlp/  (Android library, org.schabi.newpipe.ytdlp)
├─ YtDlpModels.kt          formats, task/queue/library models (serializable)
├─ QueuePolicy            min delay, bot backoff, network backoff, max retries
├─ DownloadQueue.kt        pure state machine: enqueue/resolve/download/complete/retry/cancel
├─ YtDlpErrorClassifier    classifies yt-dlp stderr into BOT_CHECK / NETWORK / ...
├─ Stores.kt               atomic JSON stores (queue.json, index.json) + query helpers
├─ YtDlpOutputParser       parses `@@NEWESTPIPE_META@@` and `@@NEWESTPIPE_FILE@@` print lines
├─ YtDlpEngine.kt          wrapper around youtubedl-android (init, execute, update, cancel)
├─ YtDlpStorage.kt         file layout + synchronized state mutations + prefs helpers
├─ YtDlpDownloadService.kt single foreground worker running the queue
├─ ThumbnailFetcher.kt     stores thumbnails locally for offline display
└─ YtDlpDownloads.kt       public API used by the app (enqueue/snapshot/delete/update)
```

The pure core (`DownloadQueue`, `QueuePolicy`, `YtDlpErrorClassifier`, `Stores`,
`YtDlpOutputParser`) has no Android dependency beyond the module itself and is covered by JVM unit
tests in `ytdlp/src/test`.

### App integration

- `App.onCreate()` warms up the Python runtime in the background (`YtDlpDownloads.preload`).
- `YtDlpSettingsFragment` exposes engine toggle, download-before-watch, binary update and pacing
  settings (default prefs keys in `YtDlpPrefs`).
- `VideoDetailFragment`:
  - `openVideoPlayer()` and the download button route to `enqueueYtDlpDownloadThenPlay()` when
    *Download before watching* is enabled.
  - Long-pressing the download button always uses the yt-dlp download-then-play path.
  - A package-scoped broadcast `ACTION_TASK_FINISHED` opens `OfflinePlayerActivity` when the
    completed task had `playWhenReady = true`.
- `ComposeOfflineLibraryHost` implements the shared `OfflineLibraryHost` interface (loaded
  reflectively, like other NewPipe Compose hosts) and maps yt-dlp data to UI models.
- `shared/`: `OfflineLibraryScreen` (Compose Multiplatform) is reachable from the drawer via
  `Destination.OfflineLibrary`.

## Download flow

1. `YtDlpDownloads.enqueue(context, url, format, playWhenReady)` deduplicates against the offline
   library and non-terminal queued tasks, appends a `DownloadTask` to `queue.json` and starts
   `YtDlpDownloadService` as a foreground service.
2. The service worker picks `QueueState.nextRunnable(now)`. Only one task can be active.
3. `YtDlpEngine.execute()` runs **one** yt-dlp invocation with:
   - `--no-playlist --no-mtime --newline --progress --continue`
   - `-f <progressive selector>` (no ffmpeg merge required)
   - `-o <library>/downloads/%(title).120B [%(id)s].%(ext)s`
   - `--print before_dl:@@NEWESTPIPE_META@@...` to stream metadata to the notification
   - `--print after_move:@@NEWESTPIPE_FILE@@%(filepath)s` to get the final path
4. On success the file is indexed in `index.json`, the thumbnail is fetched locally, the task is
   marked `COMPLETED` and the next allowed time is `now + minDelay`.
5. On failure `YtDlpErrorClassifier` decides:
   - `BOT_CHECK` / `RATE_LIMITED`: the task goes back to `QUEUED` with `retryAt` and the **whole
     queue** is gated by `nextAllowedAtMillis`. The delay is
     `baseBackoff * 2^(consecutiveBlocks-1)` capped at `maxBackoff`, plus up to 25 % jitter. A
     successful download resets the block counter.
   - `NETWORK` / `UNKNOWN`: only the task backs off, using a shorter per-task backoff.
   - `UNSUPPORTED` / `LOGIN_REQUIRED` / `STORAGE`: immediate permanent failure.
   - Retries are capped by `maxRetries`; after exhaustion the task stays `FAILED` until the user
     presses *Retry* in the offline library.
6. After process death, tasks left in `RESOLVING` / `DOWNLOADING` are re-queued by
   `recoverInterrupted()` on the next service start.

The queue sleeps in one-second slices while an anti-ban pause is active so it picks up newly
enqueued tasks or cancellations quickly without polling yt-dlp.

## Settings

| Key | Default | Meaning |
| --- | --- | --- |
| `yt_dlp_enabled` | `true` | Enable yt-dlp integration |
| `yt_dlp_download_before_watch` | `false` | Play/download buttons download with yt-dlp first, then play offline |
| `yt_dlp_min_delay_seconds` | `2` | Minimum delay between two yt-dlp runs |
| `yt_dlp_base_backoff_seconds` | `30` | First anti-ban pause |
| `yt_dlp_max_backoff_seconds` | `1800` | Backoff cap |
| `yt_dlp_max_retries` | `3` | Automatic retries before `FAILED` |
| `yt_dlp_update_channel` | `stable` | `stable` or `nightly` when updating the yt-dlp binary |

## Storage layout

```
<external files dir>/offline_library/
├─ downloads/   downloaded media files
├─ thumbnails/  locally cached thumbnails
└─ index.json   offline library index
<files dir>/ytdlp/queue.json   persisted queue state
```

## Known limitations and next steps

- Progressive formats only (no ffmpeg module bundled yet): 720p/480p caps for video+audio.
- Legacy NewPipe downloads (Downloads tab) are not merged into the offline library yet.
- Anti-ban pause keeps the foreground service alive; moving long pauses to WorkManager/AlarmManager
  is planned.
- No automatic download of subscriptions yet.
