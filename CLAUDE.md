# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

@CONTEXT.md

## What this is

NuvioTV: an Android TV media app (Kotlin, Jetpack Compose, TV Material 3, Media3, Hilt). Single application module `:app`, package `com.nuvio.tv`. Users bring their own sources (Stremio-style addons, plugins, debrid, torrent, Usenet, media servers); the app provides catalog, metadata, playback and sync. License GPL-3.0.

## Commands

```bash
./gradlew :app:assembleFullDebug                 # normal dev build (README)
./gradlew :app:testFullDebugUnitTest             # all unit tests
./gradlew :app:testFullDebugUnitTest --tests '*StreamAutoPlaySelector*'   # one test class / pattern
```

- Local build setup (JDK 17 via `JAVA_HOME`, `sdk.dir`, a release keystore even for debug builds, the in-process Kotlin flag for parallel runs): see `docs/project-notes.md`.
- Copy `local.example.properties` to `local.properties` and fill in what you need (Supabase, Simkl, MDBList, etc.). Placeholders let it build, but backend features will not work.
- Two flavors on the `distribution` dimension: `full` (plugins, in-app updater, in-app trailers, custom server connections) and `playstore` (those switched off, `applicationId` `com.nuvio.app`). The gates are `FEATURE_*` `BuildConfig` flags set per flavor in `app/build.gradle.kts`. Flavor-specific sources and tests live in `app/src/full`, `app/src/playstore` and `app/src/testFull`. Always check that a change holds for both flavors.
- Debug builds use applicationId `com.nuviodebug.com` (`com.nuvio.appdebug` for playstore), and are signed with the release signing config.
- CI (`.github/workflows/pr-full-debug-build.yml`) runs a fixed subset of unit tests (updater, Usenet/Newznab/NNTP, stream fallback/autoplay, plugin isolation, player startup) plus `assembleFullDebug`. Run at least that subset for changes in those areas.
- `tests/usenet_prebuilts_test.py` is a Python `unittest` for `native/usenet/scripts` (prebuilt native-library fetch/check). Run it with `python -m unittest tests/usenet_prebuilts_test.py`.
- Native code is optional and off by default: Dolby Vision Profile 7→8.1 (`DOVI_*` in `local.properties`, sources under `app/src/main/cpp`, prebuilt `libdovi` in `DV7/`), a local FFmpeg downmix decoder (`USE_LOCAL_FFMPEG_DECODER`, module `:ffmpeg-decoder-downmix`), `libmpv-android/`, `native/usenet/`, and an in-tree `org/libtorrent4j`. `:baselineprofile` is the baseline-profile module.

## Architecture

Layered under `app/src/main/java/com/nuvio/tv/`:

- `domain/`: models, repository interfaces and deeplink types.
- `data/`: implementations of those repositories, plus `local` (DataStore/storage), `remote` (HTTP APIs), `mapper`, and one package per integration (`trakt`, `simkl`, `mdblist`, `mediaserver`, `trailer`).
- `core/`: cross-cutting engines that do not fit a single repository. Notable ones:
  - `player/`: Media3 setup, Dolby Vision RPU/HDR10+ handling, load control, auto-play/fallback policy (`StreamAutoPlaySelector`, `StreamFallbackSession`), external-player launching.
  - `streams/`: stream ranking, badges and release-name parsing.
  - `plugin/`: sandbox rules for user plugins (a `full`-flavor feature).
  - `usenet/`, `torrent/`, `debrid/`: the built-in source types. See `BUILT_IN_USENET.md` and `STREAM_FALLBACK.md` at the root, and `docs/USENET_SORTING.md`.
  - `sync/`, `tracking/`, `profile/`, `auth/`, `cloud/`: account-scoped sync via Supabase and the Trakt/Simkl/MDBList trackers. State is scoped per profile and account.
  - `di/`: Hilt modules, one per area (`NetworkModule`, `RepositoryModule`, `TrackingModule`, `UsenetModule`, ...). New repositories and services are wired there. `NuvioApplication` is the `@HiltAndroidApp`.
- `ui/`: Compose TV UI. `navigation/` (`Screen`, `NuvioNavHost`), `screens/<feature>/` (screen + ViewModel per feature), shared `components/` and `theme/`.

Things that span several files:

- **Tracking providers.** Library sources (local, Trakt, Simkl, MDBList) sit behind `TrackingLibraryProvider`, with optional list management via `TrackingListManager`. The Library repository and dialogs go through these ports and never call a tracker directly. See `docs/architecture/mdblist-library.md` for the pattern, including the write-scoping and cache-invalidation rules.
- **Experience modes.** Essential vs Advanced mode changes which settings and screens are exposed. See `docs/essential-mode.md`.
- **Strings.** All user-facing text is in `app/src/main/res/values*/strings.xml`. Translations are accepted as PRs, and new strings need a default `values/` entry.
- Compose stability is configured in `compose_stability_config.conf`.

## Contribution rules that affect how you change code

From `CONTRIBUTING.md`, which is enforced strictly (PRs that break it are closed unannounced):

- Keep each change to one problem. No bundled refactors, cosmetic or "polish" UI changes, new dependencies or architecture changes without an approved feature request.
- Behavior changes (playback, source selection, resume/watched state, sync, settings defaults, navigation/focus, caching, etc.) need a linked reproducible bug or approved request, and an explanation of old, broken and new behavior.
- Playback and device-specific fixes must be gated to the affected decoder, SoC or model (as Media3 does). A change for all devices needs testing on at least two devices with different SoCs, and the PR lists them.
- UI fixes need before/after screenshots or video. The PR template must be filled in completely.
- Default branch is `dev`.
