## Summary

<!-- What does this PR change and why? -->

## Related issue

Closes #

## Area

- [ ] yt-dlp engine (`ytdlp/`)
- [ ] Controlled download queue / anti-ban pacing
- [ ] Offline library (`shared/` + `app/` host)
- [ ] Download before watching / offline player
- [ ] CI, tooling or documentation

## Verification

- [ ] `./gradlew :ytdlp:testDebugUnitTest :shared:jvmTest -DskipFormatKtlint`
- [ ] `./gradlew :app:assembleDebug :app:runKtlint :app:runCheckstyle :app:checkDependenciesOrder -DskipFormatKtlint`
- [ ] Tested on a device or emulator (describe below)

Device/emulator notes:

## Checklist

- [ ] Changes follow the architecture described in `docs/architecture/yt-dlp.md`
- [ ] Unit tests added or updated for pure logic changes
- [ ] No secrets, cookies or personal data committed
- [ ] User-visible strings added to both `values/strings.xml` and `values-fr/strings.xml`
