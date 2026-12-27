# Contributing to NewestPipe

NewestPipe is a personal fork of NewPipe. Contributions are welcome as issues and pull requests,
as long as they respect the scope and the architecture documented in
[`docs/architecture/yt-dlp.md`](../docs/architecture/yt-dlp.md).

## Development flow

1. Open (or pick) an issue. Every PR should link to an issue (`Closes #123`).
2. Create a branch from `dev`:
   - `feat/<short-name>` for features
   - `fix/<short-name>` for bug fixes
   - `chore/<short-name>` for tooling, CI or docs
3. Commit with clear messages. Conventional Commits prefixes are preferred:
   `feat(ytdlp): ...`, `fix(queue): ...`, `docs: ...`.
4. Open a pull request against `dev`. CI must pass before merging:
   - `:ytdlp:testDebugUnitTest` and `:shared:jvmTest`
   - `:app:assembleDebug`, `runKtlint`, `runCheckstyle`, `checkDependenciesOrder`
   - PR labeler applies `area/*` labels based on touched paths.
5. Merge with a merge commit once the checks are green. Keep `dev` installable at all times.

Direct pushes to `dev` are restricted by branch protection; open a PR.

## Code guidelines

- Pure logic (queue state machine, backoff, error classification, stores, output parsing) belongs
  in `ytdlp/src/main/java/org/schabi/newpipe/ytdlp` and must be covered by JVM unit tests.
- Android glue (service, engine wrapper, storage) must stay thin and call the pure core.
- Kotlin formatting follows `.editorconfig` (Android Studio style, 4 spaces, trailing commas).
  Run `./gradlew :app:formatKtlint` before committing app Kotlin.
- Java code in `app/` must pass Checkstyle (max line length 100, no star imports).
- New user-visible strings go in English and French (`values/strings.xml` and
  `values-fr/strings.xml`, plus `shared/.../values*` for Compose strings).
- Files start with the SPDX header:
  ```
  /*
   * SPDX-FileCopyrightText: 2026 NewestPipe contributors
   * SPDX-License-Identifier: GPL-3.0-or-later
   */
  ```

## Labels and milestones

| Label | Meaning |
| --- | --- |
| `type:bug`, `type:feature`, `type:task` | Nature of the issue |
| `needs-triage` | Added automatically to new issues |
| `area:ytdlp`, `area:offline-library`, `area:app`, `area:shared`, `area:ci`, `area:docs` | Touched area (PRs labelled automatically) |
| `dependencies` | Dependabot updates |
| `upstream-sync` | Upstream NewPipe sync follow-up opened by the weekly watcher |

Milestones group releases (`v0.1 — yt-dlp & offline library`, `v0.2 — offline library++`).

## GitHub events and automation

- `CI` runs on pushes to `dev`/`main`/`release/**` and on pull requests.
- `Release` runs on `v*` tags and attaches the continuous APK + SHA-256 to a GitHub Release.
- `PR labeler` runs on `pull_request_target`.
- `Issue triage` adds `needs-triage` on new issues.
- `Upstream watch` runs weekly and compares `TeamNewPipe/NewPipe@dev` with `.upstream-base`.

## Upstream sync

1. Fetch `upstream` (`git remote add upstream https://github.com/TeamNewPipe/NewPipe.git`).
2. Merge `upstream/dev` into `dev` (or rebase the fork-specific commits if the history is simple).
3. Resolve conflicts in favor of upstream for untouched files; keep NewestPipe hooks in
   `App.kt`, `MainActivity.java`, `VideoDetailFragment.java`, `settings` and `AndroidManifest.xml`.
4. Update `.upstream-base` with the merged upstream `dev` SHA and close the `upstream-sync` issue.

## Security and privacy

Never commit signing keys, cookies, tokens or downloaded media. yt-dlp cookies are stored in
`noBackupFilesDir` and excluded from backups. Release signing uses a dedicated keystore stored
in GitHub Actions secrets; see [`docs/security.md`](../docs/security.md). Report sensitive
issues privately to the repository owner.
