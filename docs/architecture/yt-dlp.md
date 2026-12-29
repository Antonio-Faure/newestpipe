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
├─ YtDlpArgsBuilder.kt     pure yt-dlp option builder (profiles, PoToken, cookies, pacing)
├─ YtDlpPrefs.kt           prefs keys, client profiles & PoToken bridge types
├─ NetscapeCookies.kt      pure cookie header/Netscape conversion + auth detection
├─ Stores.kt               atomic JSON stores (queue.json, index.json) + query helpers
├─ YtDlpOutputParser       parses `@@NEWESTPIPE_META@@` and `@@NEWESTPIPE_FILE@@` print lines
├─ YtDlpEngine.kt          wrapper around youtubedl-android (init, execute, update, cancel)
├─ YtDlpStorage.kt         file layout + synchronized state mutations + prefs helpers
├─ YtDlpCookieStore.kt     exports NewPipe/imported cookies as Netscape cookies.txt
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
- `Player`: when YouTube rejects a stream URL with HTTP 403, the player retries once with a fresh
  stream extraction and WebView PoToken, then automatically enqueues the video in the yt-dlp queue
  with `playWhenReady = true` (offline playback starts when the download finishes).
- `VideoDetailFragment`:
  - `openVideoPlayer()` and the download button route to `enqueueYtDlpDownloadThenPlay()` when
    *Download before watching* is enabled.
  - The detail download control shows a red check (not downloaded), a rotating loading indicator
    (queued/downloading) or a green check (downloaded), with a contextual action: download,
    cancel, retry or delete (confirmed). Long-pressing a downloaded item plays it offline;
    long-pressing a not-downloaded item keeps the download-then-play behaviour.
  - A package-scoped broadcast `ACTION_TASK_FINISHED` / `ACTION_QUEUE_CHANGED` refreshes the
    download control; a completed task with `playWhenReady = true` opens the **regular player**
    via `OfflinePlayback.launch()` (MainActivity extra `EXTRA_ITEM_ID`).
- `VideoPlayerUi` shows the same check + contextual download/cancel/delete/retry control in the
  player bottom bar while streaming. It is hidden when playing a downloaded item.
- `OfflinePlayback` builds an `OfflineStreamInfo` (a `StreamInfo` subclass containing the stored
  title, uploader, duration, thumbnail and description) whose progressive stream points to the
  local `content://` or `file://` URI. `PlayQueueItem` keeps this local `StreamInfo`, so
  `MediaSourceManager` skips NewPipeExtractor and the main player UI (seekbar, speed, fullscreen,
  popup/background, description tab, notifications) works exactly as for streaming.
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
   - `-f <720p video+audio selector>` + `--merge-output-format mp4` (merged with bundled ffmpeg, progressive fallback if needed)
   - `-o <library>/downloads/%(title).120B [%(id)s].%(ext)s`
   - `--print before_dl:@@NEWESTPIPE_META@@...` to stream metadata to the notification
   - `--print after_move:@@NEWESTPIPE_FILE@@%(filepath)s` to get the final path
   - `--write-info-json --write-description` to save the full title and multi-line description
     next to the media, then parsed into `DownloadMetadata.description`.
4. On success the file is validated, the thumbnail is fetched locally, and the media +
   `.info.json` / `.description` are moved to **`Download/NewestPipe`** on Android 10+ through
   `MediaStore.Downloads` (`OfflineMediaExporter.publish()`, no storage permission, no duplicate
   private copy; the library stores the returned `content://` URI). On older Android or if
   publishing fails, the file stays in the private `offline_library/downloads` folder. The item is
   indexed in `index.json` (with title, description, thumbnail and URI), the task is marked
   `COMPLETED` and the next allowed time is `now + minDelay`.
5. `OfflineLibrarySidecars` writes a private sidecar next to private files or under
   `<library>/downloads/.sidecars/` for shared-storage items; the full description is stored in
   both the index and sidecar and shown in the offline library and the player description tab.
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

## Stealth / anti-ban layer

Inspired by PipePipe's client/PoToken work and yt-dlp's 2026.12 YouTube extractor:

- **Auto-updating yt-dlp (verified)**: youtubedl-android 0.18.1 bundles yt-dlp **2025.11.12**
  (13 months old). `YtDlpDownloads.autoUpdateIfDue()` checks for a newer release once per day
  (stable/nightly), downloads the `SHA2-256SUMS` asset, verifies the SHA-256 of the `yt-dlp` asset
  and only then installs it atomically (`VerifiedYtDlpUpdater`); mismatches keep the previous
  binary. The bundled Python 3.12 runtime satisfies yt-dlp's `>= 3.11` requirement, and the
  official zipimport binary bundles `yt-dlp-ejs`, so no extra `--remote-components` download is
  needed. See [docs/security.md](../security.md) for the audit and hardening details.
- **Client profiles with fallback chain** (`YtDlpClientProfile`):
  - `stealth` (default): first attempt defers to yt-dlp's current default client chain
    (`tv_samsung` + `visionos` for logged-out requests, `tv_downgraded` + `web` with auth
    cookies). Recovery attempts pin a single client and rotate: `visionos`, `tv_samsung`, `tv`,
    `web_safari` (with WebView PoToken), `mweb` (with WebView PoToken), `ios_producer`, then
    yt-dlp defaults again.
  - `web`, `web_safari` and `mweb` need a GVS PoToken for HTTPS/DASH formats; the WebView
    BotGuard streaming token is passed as `CLIENT.gvs+…`, the player token as
    `CLIENT.player+…` with the matching `visitor_data`. `mweb` is dropped when no token is
    available; PoToken-only rotation steps are skipped without a token.
  - `visionos`, `tv`, `tv_samsung` and `ios_producer` work without a PoToken.
  - With logged-in YouTube cookies (`LOGIN_INFO` + `SAPISID`/`PAPISID`), the `stealth` profile
    leaves client selection to yt-dlp's authenticated defaults and skips PoToken prefetching,
    matching PipePipe's observation that logged-in sessions are more stable on those clients.
- **Shared cookies with NewPipeExtractor**: imported `cookies.txt` YouTube cookies are also sent
  by `DownloaderImpl` on YouTube requests (merged with NewPipe's ReCaptcha/restricted-mode
  cookies), so metadata and stream extraction use the same authenticated session as yt-dlp.
- **WebView PoToken sharing**: `App.kt` registers a `YtDlpPoTokenSource` backed by NewPipe's
  existing BotGuard WebView (`PoTokenProviderImpl`). The streaming token is passed as
  `mweb.gvs+…`, the player token as `mweb.player+…` and the visitor data as `visitor_data=…`
  (with `fetch_pot=never`, since no external POT provider exists in the Android runtime). When a
  bot check or format/PoToken failure happens, the service calls `invalidate()`, which discards
  the BotGuard generator/visitor data so the next attempt mints a fresh token
  (PipePipe's `SabrAttestationRetryHandler` pattern).
- **Cookies**: `YtDlpCookieStore` exports NewPipe's ReCaptcha/restricted-mode cookie header
  (and a user-imported `cookies.txt`) as a Netscape file, merged with `#HttpOnly_` support and
  deduplication. `--cookies` is only passed when the feature is enabled and cookies exist.
- **Cache persistence**: youtubedl-android forces `--no-cache-dir` unless the request already has
  `--cache-dir`. NewestPipe passes `--cache-dir <filesDir>/ytdlp/cache` so player JS, n/sig data,
  EJS scripts and visitor data are reused between downloads.
- **In-process pacing**: `--sleep-requests` (default 1 s) pauses between the HTTP requests made by
  one yt-dlp invocation; `--retries`, `--fragment-retries` and `--extractor-retries` are set to 1
  so the controlled queue and its exponential anti-ban backoff own all retries instead of yt-dlp
  looping internally.
- **Error classification**: YouTube format/PoToken errors (`Requested format is not available`,
  `Only images are available`, `PO Token`, `Unable to extract…`) are classified as `BOT_CHECK` and
  therefore rotate to the next client, while age-restriction errors are `LOGIN_REQUIRED`.
- **No UA spoofing / impersonation**: each yt-dlp client sends its own user agent/context; the
  bundled Python runtime has no `curl_cffi`, so `--impersonate` is not usable and custom
  `--user-agent` is deliberately not passed.

Known limits: NewPipe's WebView token is minted for the `web` client context; if YouTube enables
the `html5_generate_content_po_token` experiment (GVS token bound to video ID instead of visitor
data), `mweb.gvs` may be rejected and the queue will rotate to non-PoToken clients. Stable
yt-dlp has no SABR support, which is why PipePipe's MWEB/SABR default is not copied as-is.

## Original metadata (no YouTube auto-translation)

YouTube auto-translates video titles and descriptions according to the `hl` parameter of
NewPipeExtractor requests when a translation exists. Since NewestPipe displays the original title
on the video detail page (from the player response) but previously received translated feed items
and descriptions, the extractor is initialized and reconfigured with the neutral `fil` localization
(`Localization.getExtractorLocalization()`). YouTube does not auto-translate metadata to Filipino;
view/subscriber counts use `K/M/B` suffixes and the extractor ships complete Filipino time-ago
patterns, so parsing and date formatting keep working. The user's content-language preference is
still used for audio track selection, and the app UI language is independent.

## Reliability and corruption handling

- **Post-download validation** (`MediaFileValidator`): before indexing, the downloaded file is
  opened with Android's `MediaExtractor` and must expose at least one audio/video track. A
  truncated/corrupted file is deleted (with its sidecar and partial files) and the task fails with
  a retryable error, so the controlled queue retries a fresh download with backoff; after
  `maxRetries` the task is marked `FAILED`.
- **Playback repair** (`VideoDetailFragment` + main player): on ExoPlayer error while playing a
  downloaded item, a dialog offers to delete the file or delete and redownload it
  (`YtDlpDownloads.redownload`) with the stored URL/format and `playWhenReady = true`.
- **Index resilience** (`JsonFileHelper`): queue and library stores write atomically and keep a
  `.bak` mirror of the last valid state; a corrupted main file is quarantined as `.corrupt` and
  restored from `.bak`.
- **Per-file sidecars** (`OfflineLibrarySidecars`): private-file items are written next to the
  media as `<file>.meta.json`; shared-storage (`content://`) items get a managed sidecar in
  `<library>/downloads/.sidecars/`. `OfflineLibraryMaintenance.reconcile()` runs once per service
  start and at most once per minute when the UI snapshots: it removes entries whose media vanished
  (checking shared URIs through MediaStore), restores entries from sidecars (rebuilding a lost
  index), deletes orphan sidecars and removes stale `.part`/`.ytdl`/`.tmp` files older than 7 days.
- **Manual retry**: `YtDlpDownloads.retry()` removes partial files matching the video id before
  requeueing, so yt-dlp never resumes a corrupted `.part`.

## Settings

| Key | Default | Meaning |
| --- | --- | --- |
| `yt_dlp_enabled` | `true` | Enable yt-dlp integration |
| `yt_dlp_download_before_watch` | `false` | Play/download buttons download with yt-dlp first, then play offline |
| `yt_dlp_min_delay_seconds` | `5` | Minimum delay between two yt-dlp runs |
| `yt_dlp_base_backoff_seconds` | `60` | First anti-ban pause |
| `yt_dlp_max_backoff_seconds` | `1800` | Backoff cap |
| `yt_dlp_max_retries` | `3` | Automatic retries before `FAILED` |
| `yt_dlp_update_channel` | `stable` | `stable` or `nightly` when updating the yt-dlp binary |
| `yt_dlp_auto_update` | `true` | Check for a newer yt-dlp binary once per day |
| `yt_dlp_client_profile` | `stealth` | Client profile: `auto`, `stealth`, `mweb`, `web_safari`, `android_vr`, `ios_producer`, `tv` |
| `yt_dlp_sleep_requests_seconds` | `1` | `--sleep-requests` value between yt-dlp HTTP requests |
| `yt_dlp_use_cookies` | `true` | Reuse NewPipe session cookies and imported `cookies.txt` |
| `yt_dlp_use_web_potoken` | `true` | Share WebView BotGuard PoToken with `mweb` |
| `yt_dlp_use_cache` | `true` | Persist yt-dlp cache directory between downloads |

## Storage layout

```
Download/NewestPipe/            shared folder on Android 10+ (MediaStore.Downloads)
├─ <title> [<id>].<ext>        media (content:// URI in the library index)
├─ <title> [<id>].info.json    full title/description/metadata written by yt-dlp
└─ <title> [<id>].description  plain-text description written by yt-dlp
<external files dir>/offline_library/   private staging + legacy/API<29 items
├─ downloads/                   staged/private media files
│  └─ .sidecars/                managed sidecars for shared-storage items
├─ thumbnails/                  locally cached thumbnails
└─ index.json                   legacy location (migrated to filesDir/ytdlp)
<files dir>/ytdlp/queue.json    persisted queue state
<files dir>/ytdlp/library_index.json   offline library index
```

## Known limitations and next steps

- Video downloads are capped at 720p (bestvideo+bestaudio merged with the bundled ffmpeg); 1080p is not exposed and the release APK targets arm64-v8a only to offset the ffmpeg size.
- Legacy NewPipe downloads (Downloads tab) are not merged into the offline library yet.
- Anti-ban pause keeps the foreground service alive; moving long pauses to WorkManager/AlarmManager
  is planned.
- No automatic download of subscriptions yet.
