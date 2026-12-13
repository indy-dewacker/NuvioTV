# APK size baseline and smoke journey

## Release APK size baseline

Measured with `./gradlew :app:assembleFullRelease` on the unchanged code, before the single-flavor collapse of #28.

- Commit measured: `f9222f9fe5fe5cdcb85f90f9f85c37ad1b38ed2a`
- Date: 2026-12-13
- Universal APK (`app-full-universal-release.apk`): 216911320 bytes
- `arm64-v8a` APK (`app-full-arm64-v8a-release.apk`): 77037358 bytes

## Smoke journey

Every roadmap sub-project must keep this working:

1. Browse an AIOMetadata catalog.
2. Play an AIOStreams stream.
3. Finish the episode.
4. AniList shows the episode watched.
