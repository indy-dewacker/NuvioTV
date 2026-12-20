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

## R3: after removing the Nuvio account and Supabase (#22)

Measured with `./gradlew :app:assembleRelease` on `feature/spec-22` at `3f582dac7f747c537799458a26ab861f4a877ad5`, after the last R3 ticket landed, on top of dev with R5 (#68).

- Date: 2026-12-19
- Universal APK (`app-universal-release.apk`): 170662097 bytes, 46249223 bytes smaller than R1 (-21.32%), 2922548 bytes smaller than R5 (-1.68%)
- `arm64-v8a` APK (`app-arm64-v8a-release.apk`): 59520783 bytes, 17516575 bytes smaller than R1 (-22.74%), 2922548 bytes smaller than R5 (-4.68%)

## R6: after deleting TMDB, trailers, custom posters and the sherpa ASR fallback (#25)

Measured with `./gradlew :app:assembleRelease` on `feature/spec-25-ticket-101` on top of `c1cd8ca2a110da6bfa6c1e08e75300abd6cebc9c`, with the #101 changes applied (the commit that lands them is the one that carries this section). The previous baseline is R3 (#22).

- Date: 2026-12-20
- Universal APK (`app-universal-release.apk`): 127214005 bytes, 89697315 bytes smaller than R1 (-41.35%), 43448092 bytes smaller than R3 (-25.46%)
- `arm64-v8a` APK (`app-arm64-v8a-release.apk`): 47652135 bytes, 29385223 bytes smaller than R1 (-38.14%), 11868648 bytes smaller than R3 (-19.94%)

## R7: after trimming cloudstream, nicehttp, jsoup, jackson, conscrypt and crypto-js (#83)

Measured with `./gradlew :app:assembleRelease` on `83-trim-unused-cloudstream-nicehttp-jsoup-jackso` on top of `b6180882ffcc2734e7d8ca86bf68e92b0bc2caf5`, with the #83 changes applied (the commit that lands them is the one that carries this section). The previous baseline is R6 (#25).

- Date: 2026-12-20
- Universal APK (`app-universal-release.apk`): 122613500 bytes, 94297820 bytes smaller than R1 (-43.47%), 4600505 bytes smaller than R6 (-3.62%)
- `arm64-v8a` APK (`app-arm64-v8a-release.apk`): 45560792 bytes, 31476566 bytes smaller than R1 (-40.86%), 2091343 bytes smaller than R6 (-4.39%)

## Smoke journey

Every roadmap sub-project must keep this working:

1. Browse an AIOMetadata catalog.
2. Play an AIOStreams stream.
3. Finish the episode.
4. AniList shows the episode watched.
