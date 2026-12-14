# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

@CONTEXT.md

## What this is

Nuvio Anime (a hard fork of NuvioTV): an Android TV media app (Kotlin, Jetpack Compose, TV Material 3, Media3, Hilt). Single application module `:app`, package `com.nuvio.tv`. Users bring their own sources (Stremio-style addons, plugins, debrid, torrent, Usenet, media servers); the app provides catalog, metadata, playback and sync. License GPL-3.0.

## Commands

```bash
./gradlew :app:assembleDebug                 # normal dev build
./gradlew :app:testDebugUnitTest             # all unit tests
./gradlew :app:testDebugUnitTest --tests '*StreamAutoPlaySelector*'   # one test class / pattern
```

- Local build setup (JDK 17 via `JAVA_HOME`, `sdk.dir`, a release keystore even for debug builds, the in-process Kotlin flag for parallel runs): see `docs/project-notes.md`.
- Copy `local.example.properties` to `local.properties` and fill in what you need (Supabase, `SIMKL_CLIENT_ID` for the Skip Intro mapper, etc.). Placeholders let it build, but backend features will not work.
- Single build flavor. ApplicationIds are `be.ondie.nuvioanime` (release) and `be.ondie.nuvioanime.debug` (debug). The deep-link scheme is `nuvioanime://` (the `stremio` scheme is kept).
- Deploy is by sideloading the APK onto the TV (ADR-0007). There is no store release and no in-app updater.
- Every build, debug included, is signed with the fork's dedicated release key (ADR-0005), kept outside the repo and in GitHub Actions secrets. Setup, backup and restore: `docs/project-notes.md` (Signing key). Losing it means uninstalling the app to update.
- CI (`.github/workflows/pr-full-debug-build.yml`, the only workflow) runs a fixed subset of unit tests (Usenet/Newznab/NNTP, stream fallback/autoplay, plugin isolation, player startup) plus `assembleDebug`, signed from the secrets. Run at least that subset for changes in those areas.
- `tests/usenet_prebuilts_test.py` is a Python `unittest` for `native/usenet/scripts` (prebuilt native-library fetch/check). Run it with `python -m unittest tests/usenet_prebuilts_test.py`.
- Native code is optional and off by default: Dolby Vision Profile 7→8.1 (`DOVI_*` in `local.properties`, sources under `app/src/main/cpp`, prebuilt `libdovi` in `DV7/`), a local FFmpeg downmix decoder (`USE_LOCAL_FFMPEG_DECODER`, module `:ffmpeg-decoder-downmix`), `libmpv-android/`, `native/usenet/`, and an in-tree `org/libtorrent4j`. `:baselineprofile` is the baseline-profile module.

## Architecture

Layered under `app/src/main/java/com/nuvio/tv/`:

- `domain/`: models, repository interfaces and deeplink types.
- `data/`: implementations of those repositories, plus `local` (DataStore/storage), `remote` (HTTP APIs), `mapper`, and one package per integration (`anilist`, `mediaserver`, `trailer`).
- `core/`: cross-cutting engines that do not fit a single repository. Notable ones:
  - `player/`: Media3 setup, Dolby Vision RPU/HDR10+ handling, load control, auto-play/fallback policy (`StreamAutoPlaySelector`, `StreamFallbackSession`), external-player launching.
  - `streams/`: stream ranking, badges and release-name parsing.
  - `plugin/`: sandbox rules for user plugins.
  - `usenet/`, `torrent/`, `debrid/`: the built-in source types. See `BUILT_IN_USENET.md` and `STREAM_FALLBACK.md` at the root, and `docs/USENET_SORTING.md`.
  - `sync/`, `tracking/`, `profile/`, `auth/`, `cloud/`: account-scoped sync via Supabase and the AniList tracker. State is scoped per profile and account.
  - `di/`: Hilt modules, one per area (`NetworkModule`, `RepositoryModule`, `TrackingModule`, `UsenetModule`, ...). New repositories and services are wired there. `NuvioApplication` is the `@HiltAndroidApp`.
- `ui/`: Compose TV UI. `navigation/` (`Screen`, `NuvioNavHost`), `screens/<feature>/` (screen + ViewModel per feature), shared `components/` and `theme/`.

Things that span several files:

- **Tracking providers.** Library sources (local and AniList) sit behind `TrackingLibraryProvider`, with optional list management via `TrackingListManager`. The Library repository and dialogs go through these ports and never call a tracker directly. Trakt, Simkl and MDBList were removed and the ports stay (ADR-0011). `SimklIdResolver` stays as an unauthenticated ID and episode mapper for Skip Intro, keyed by `SIMKL_CLIENT_ID`.
- **Experience modes.** Essential vs Advanced mode changes which settings and screens are exposed. See `docs/essential-mode.md`.
- **Strings.** All user-facing text is in `app/src/main/res/values*/strings.xml`. Translations are accepted as PRs, and new strings need a default `values/` entry.
- Compose stability is configured in `compose_stability_config.conf`.

## Rules that affect how you change code

- Keep each change to one problem. No bundled refactors, cosmetic or "polish" UI changes, new dependencies or architecture changes without an issue that asks for them.
- Behavior changes (playback, source selection, resume/watched state, sync, settings defaults, navigation/focus, caching, etc.) are tied to an issue, and the change explains old, broken and new behavior.
- Playback and device-specific fixes stay gated to the affected decoder, SoC or model (as Media3 does).
- Default branch is `dev`.
