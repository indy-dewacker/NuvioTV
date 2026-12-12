# Project notes

## Build and test

- Build: `./gradlew :app:assembleFullDebug` (Gradle 8.13 wrapper; CI uses JDK 17).
- Unit tests: `./gradlew :app:testFullDebugUnitTest --tests '<pattern>'`; CI subset is in `.github/workflows/pr-full-debug-build.yml`.
- Needs the Android SDK: `sdk.dir` in `local.properties` (gitignored, copy from `local.example.properties`) or `ANDROID_HOME`.
- Needs JDK 17: set `JAVA_HOME` to it.
- Needs a release keystore even for debug builds (they use the release signing config): set `NUVIO_RELEASE_STORE_FILE` in `local.properties` to a local keystore made with the default alias and passwords in `app/build.gradle.kts`. See `docs/solutions/debug-build-keystore-not-found.md`.
- Parallel Gradle runs (one per worktree): add `-Pkotlin.compiler.execution.strategy=in-process`, or the Kotlin daemon runs out.
- Build cache: Gradle user home (~/.gradle) is shared across worktrees; each worktree has its own `build/` and needs its own `local.properties`.

## Conventions

- JVM tests in `app/src/test/java/com/nuvio/tv/<package>`; `app/src/testFull` only for full-flavor features (plugins, updater).
- Test libs: JUnit4, kotlin("test"), kotlinx-coroutines-test, MockK, OkHttp mockwebserver. No property-test library.
- Hilt: one module per area in `core/di/`; tracking ports are `@Binds @IntoSet`, registries key them by provider id.
- Per-profile state: `ProfileDataStoreFactory.get(profileId, feature)`; credentials implement `ProfileScopedCredentialStore`.
- Client ids: `buildConfigField` via `resolveProperty(...)` in `app/build.gradle.kts`, placeholder in `local.example.properties`.
- Strings: `app/src/main/res/values/strings.xml`, append new keys with a feature prefix.
- Tracking code is not flavor-gated; must build in `full` and `playstore`.

## Runtime

- Slow suites: none.
- Run: none — Android TV APK, needs a device or emulator; no UI driver in the repo.
- Live env: none.

## Flaky
2026-12-12 ServerMatcherTest > slowDetailsOnlyHoldTheMatchForAFewSeconds (timing-based; failed once in a full parallel suite run, passed alone; issue #15)
