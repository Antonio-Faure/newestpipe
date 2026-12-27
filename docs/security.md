# Security hardening — NewestPipe

This document records the red-team audit performed on the fork and REA install, the fixes
applied, the residual risks and the release signing setup.

## Red-team audit summary (2026-12-27)

Two independent read-only audits were run:

1. **Fork / Android / CI audit** — no backdoor, obfuscation, hidden endpoint or exfiltration
   found in the changes since upstream `da0f329`. Only network calls added: thumbnail download and
   yt-dlp updates from GitHub.
2. **REA / host supply-chain audit** — `rea-agents@7.2.0` matches the official npm tarball
   (11,551 files, SLSA provenance), Node 24.24.0 matches nodejs.org SHA-256, no persistence,
   no telemetry, no credential collection.

Audit findings and their remediation:

| Severity | Finding | Fix |
| --- | --- | --- |
| High | yt-dlp auto-update executed a GitHub release asset without integrity check | `VerifiedYtDlpUpdater`: downloads `SHA2-256SUMS`, verifies SHA-256 of the `yt-dlp` asset, rejects mismatches, installs atomically; bundled version shown in settings |
| Medium | Imported/exported cookies in `filesDir` could be uploaded by Android Auto Backup | Cookies moved to `noBackupFilesDir/ytdlp`; `backup_rules.xml` + `data_extraction_rules.xml` exclude `ytdlp` and `offline_library` from cloud backup and device transfer |
| Medium | Dynamic receiver exported with `ACTION_TASK_FINISHED`, path taken from broadcast extras | Separate `RECEIVER_NOT_EXPORTED` receiver; completion handler trusts only an item id resolved from the offline library index and matching file path; `OfflinePlayerActivity` also validates the file is inside the downloads directory |
| Medium | Release APK signed with an ephemeral CI debug key | Dedicated release keystore stored in GitHub Actions secrets; `release.yml` builds `:app:assembleRelease`, verifies with `apksigner` and publishes the certificate summary; release build has clean app id `dev.newestpipe` |
| Low | Offline library index in external storage; delete/read paths not confined | Index moved to internal `filesDir/ytdlp/library_index.json` (one-time migration); `PathSafety.isInside()` canonical-path checks in engine, storage and player |
| Low | URL passed to yt-dlp without scheme/option validation | `YtDlpUrlValidator` (module) and `isSupportedHttpUrl` (shared UI) accept only plain `http(s)` URLs without whitespace, userinfo or leading `-` |
| Low | GitHub Actions pinned by mutable tags, security updates disabled | All `uses:` pinned to full commit SHAs; Dependabot security updates enabled; `sha_pinning_required` enabled on the repository |
| Low | GitHub token with `workflow` scope, old `rea-mcp` npx wrapper, frida install script | Documented; `rea-mcp` wrapper updated to the local REA 7.2.0 (no npx); frida is optional in upstream REA |

## Release signing

The release keystore was generated locally (RSA 4096, PKCS#12, alias `newestpipe`, validity
10000 days). Its certificate SHA-256 fingerprint is:

```
F5:5E:12:64:4A:DC:F3:68:5C:52:EE:3C:99:64:1C:AF:1B:EA:FC:92:E1:C4:B4:CC:31:4A:D6:75:A3:AA:E1:8B
```

GitHub Actions repository secrets expected by `.github/workflows/release.yml`:

- `RELEASE_KEYSTORE_BASE64` — base64 of the `.keystore` file
- `RELEASE_KEYSTORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

The local backup lives outside the repository at `~/.config/newestpipe/release.keystore`
(with `keystore.properties` in mode 600). **Back it up somewhere safe**: without it, users
cannot update an installed release APK (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Never commit it.

Workflow output: `NewestPipe-<versionName>-release.apk`, `.sha256` and `.certs.txt` attached to
the GitHub Release. CI debug artifacts and the local `continuous` variant keep using the debug
key and must not be distributed as releases.

## Residual risks

- `SHA2-256SUMS` is downloaded from the same GitHub release as the binary: this protects against
  corrupted downloads and partial MITM, not against a compromise of the yt-dlp GitHub release
  channel itself.
- NewPipe ReCaptcha cookies are still stored in the upstream default SharedPreferences (backed
  up by Auto Backup as before this fork). Only the yt-dlp-exported/imported cookies were moved out
  of backups.
- Release APK is self-signed; there is no Play App Signing/attestation.
- Optional `frida` native binary installed by REA comes from `prebuild-install` and is not covered
  by npm integrity; remove or verify against upstream release if you do not use dynamic
  instrumentation.
- Three GitHub Actions dependencies remain tags in workflow comments only; the commit SHAs are
  authoritative and should be bumped via Dependabot.
