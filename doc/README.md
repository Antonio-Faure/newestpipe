<p align="center"><a href="https://github.com/Antonio-Faure/newestpipe"><img src="/assets/new_pipe_icon_5.png" width="150"></a></p>

<h2 align="center"><b>NewestPipe</b></h2>
<h4 align="center">A personal fork of NewPipe with an embedded yt-dlp engine and a clean offline library.</h4>

<p align="center">
<a href="https://github.com/Antonio-Faure/newestpipe/actions/workflows/ci.yml"><img src="https://github.com/Antonio-Faure/newestpipe/actions/workflows/ci.yml/badge.svg?branch=dev&event=push" alt="CI"></a>
<a href="https://www.gnu.org/licenses/gpl-3.0" alt="License: GPLv3"><img src="https://img.shields.io/badge/License-GPL%20v3-blue.svg"></a>
</p>

> [!warning]
> NewestPipe is a personal, unofficial fork of [TeamNewPipe/NewPipe](https://github.com/TeamNewPipe/NewPipe).
> It is not affiliated with or endorsed by NewPipe e.V. “NewPipe” is a registered word mark subject to
> [its trademark policy](https://newpipe-ev.de/policy/trademark/). The app ships under its own
> application id (`dev.newestpipe`) and can be installed alongside upstream NewPipe.

## What is NewestPipe?

NewPipe regularly hits YouTube anti-bot checks (`Sign in to confirm you're not a bot`, HTTP 403 on
stream requests, temporary IP blocks). NewestPipe tackles that problem directly:

- **Embedded yt-dlp engine** ([`ytdlp/`](ytdlp)) — powered by
  [youtubedl-android](https://github.com/yausername/youtubedl-android) (GPL-3.0), with the bundled
  Python runtime and QuickJS. yt-dlp can be updated from the app (stable / nightly channel).
- **Controlled download queue** — a single foreground worker, one yt-dlp request at a time,
  configurable delay between downloads, and exponential backoff with jitter whenever YouTube asks
  for a bot check. No retry loops hammering YouTube.
- **Stealth layer** — SHA-256-verified auto-updated yt-dlp binary (bundled version is from Nov 2025), combined
  client chain (`tv_samsung,web_safari,mweb,android_vr,web_embedded,ios_producer`) with per-attempt
  rotation, WebView BotGuard PoToken sharing (`mweb.gvs` / `mweb.player`) with invalidation on
  rejection, cookie reuse (NewPipe ReCaptcha/restricted-mode cookies + optional imported
  `cookies.txt`), persistent yt-dlp cache, in-process `--sleep-requests` pacing and no inner retry
  loops. See [docs/architecture/yt-dlp.md](docs/architecture/yt-dlp.md#stealth--anti-ban-layer).
- **Download before watching** — when enabled, tapping play or download on a video fetches it with
  yt-dlp first, then plays the local file in the in-app offline player. Tapping play on an already
  downloaded video opens it immediately.
- **Offline library** — a dedicated Compose Multiplatform screen (drawer → *Offline library*):
  search, video/audio filters, local thumbnails, storage usage, queue status with retry/cancel, and
  deletion. A minimal in-app player plays downloaded files without touching the network.

Out of scope for now: estimated dislikes (Return YouTube Dislike) and automatic background
downloads of subscriptions.

## Project layout

| Path | Content |
| --- | --- |
| `ytdlp/` | NewestPipe Android library: yt-dlp wrapper, queue state machine, backoff policy, offline library index, download foreground service. Pure-JVM testable core in `ytdlp/src/main/java/org/schabi/newpipe/ytdlp` and tests in `ytdlp/src/test`. |
| `app/` | Legacy Android app: yt-dlp settings screen, download-before-watch hooks in `VideoDetailFragment`, offline host and `OfflinePlayerActivity`. |
| `shared/` | Compose Multiplatform UI. Contains `OfflineLibraryScreen` and the platform abstraction `OfflineLibraryActions`. |
| `desktopApp/`, `iosApp/` | Upstream NewPipe multiplatform targets, kept in sync with upstream. |
| `docs/architecture/yt-dlp.md` | Architecture, data flow, anti-ban strategy and roadmap. |
| `docs/security.md` | Red-team audit results, hardening fixes, release signing and residual risks. |

## Building

Requirements:

- JDK 21
- Android SDK with platform `android-37.0` and build-tools `37.0.0`
- Android 7.0+ device (API 24) — required by the embedded Python runtime

```bash
# Debug APK (applicationId: dev.newestpipe.debug)
./gradlew :app:assembleDebug -DskipFormatKtlint

# Continuous APK (installable, debug-signed release build)
./gradlew :app:assembleContinuous -DskipFormatKtlint

# Unit tests (yt-dlp core + shared formatting)
./gradlew :ytdlp:testDebugUnitTest :shared:jvmTest

# Formatting and static analysis (run automatically by app builds)
./gradlew :app:formatKtlint :app:runKtlint :app:runCheckstyle :app:checkDependenciesOrder
```

The universal APK embeds the Python/QuickJS runtimes for all ABIs and is therefore larger than
upstream NewPipe; use App Bundles or ABI splits when distributing widely.

## GitHub workflow

- **CI** (`.github/workflows/ci.yml`): push/PR → Gradle build, ktlint/checkstyle, unit tests, debug
  APK artifact.
- **Release** (`.github/workflows/release.yml`): push tag `v*` → continuous APK attached to a
  GitHub Release with SHA-256 checksum.
- **PR labeler** (`.github/workflows/pr-labeler.yml`): applies `area/*` labels based on touched
  paths.
- **Issue triage** (`.github/workflows/triage.yml`): adds `needs-triage` to new issues.
- **Upstream watch** (`.github/workflows/upstream-watch.yml`): weekly check of upstream NewPipe
  `dev` compared to `.upstream-base`; opens a single `upstream-sync` issue when upstream moved.
- **Dependabot** (`.github/dependabot.yml`): weekly Gradle and GitHub Actions updates.

Issue forms, the PR template, labels and milestones are documented in
[`.github/CONTRIBUTING.md`](.github/CONTRIBUTING.md).

## License

NewestPipe inherits the GNU General Public License v3.0 or later from NewPipe (`LICENSE`).
yt-dlp is released under the Unlicense; youtubedl-android is GPL-3.0. Upstream credits and
copyright notices are kept in every modified file.

Upstream NewPipe resources: [website](https://newpipe.net) · [blog](https://newpipe.net/blog/) ·
[FAQ](https://newpipe.net/FAQ/).
