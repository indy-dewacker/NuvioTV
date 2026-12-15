# APK size baseline and smoke journey

## Release APK size baseline

Measured with `./gradlew :app:assembleFullRelease` on the unchanged code, before the single-flavor collapse of #28.

- Commit measured: `f9222f9fe5fe5cdcb85f90f9f85c37ad1b38ed2a`
- Date: 2026-12-13
- Universal APK (`app-full-universal-release.apk`): 216911320 bytes
- `arm64-v8a` APK (`app-full-arm64-v8a-release.apk`): 77037358 bytes

## R5: after deleting the source engines (#68)

Measured with `./gradlew :app:assembleRelease` on the working tree built on top of `3d3cd174317ad3e9cc2e1b646ac83978584a8937`, with the #68 changes applied (the commit that lands them is the one that carries this section).

- Date: 2026-12-15
- Universal APK (`app-universal-release.apk`): 173584645 bytes, 43326675 bytes smaller than R1 (-19.97%)
- `arm64-v8a` APK (`app-arm64-v8a-release.apk`): 62443331 bytes, 14594027 bytes smaller than R1 (-18.94%)

## Smoke journey

Every roadmap sub-project must keep this working:

1. Browse an AIOMetadata catalog.
2. Play an AIOStreams stream.
3. Finish the episode.
4. AniList shows the episode watched.
