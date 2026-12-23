# Project notes

## Build and test
- Never run `:baselineprofile:assemble` or `connected*`/`install*` tasks as a compile check: they run on every attached device, a real TV included. Compile with `:baselineprofile:compileNonMinifiedReleaseKotlin`.

- Build: `./gradlew :app:assembleDebug` (Gradle 8.13 wrapper; CI uses JDK 17).
- Test: `./gradlew :app:testDebugUnitTest -Pkotlin.compiler.execution.strategy=in-process`
- Test filter[unit]: `./gradlew :app:testDebugUnitTest -Pkotlin.compiler.execution.strategy=in-process --tests '{filter}'`
- Local test run with a report: `scripts/gradle-test.sh '<filter>'...` (no filter: full suite) finds JDK 17, waits for 6 GB free memory, saves the log under `build/gradle-test/`, lists failed tests, and fails when a filter matches no test.
- Unit tests: CI subset is in `.github/workflows/pr-full-debug-build.yml`.
- Needs the Android SDK: `sdk.dir` in `local.properties` (gitignored, copy from `local.example.properties`) or `ANDROID_HOME`.
- Needs JDK 17: set `JAVA_HOME` to it.
- Windows host: JDK 17 is at `C:/Program Files/Java/jdk-17`; Claude Code copies `local.properties` from the main checkout into every worktree it creates (`.worktreeinclude`); after a manual `git worktree add`, copy it yourself.
- Needs the fork's release keystore even for debug builds (they use the release signing config): set the four `NUVIO_RELEASE_*` keys in `local.properties`. See Signing key below and `docs/solutions/debug-build-keystore-not-found.md`.
- Parallel Gradle runs (one per worktree): add `-Pkotlin.compiler.execution.strategy=in-process`, or the Kotlin daemon runs out.
- Build cache: Gradle user home (~/.gradle) is shared across worktrees; each worktree has its own `build/` and needs its own `local.properties`.
- Dev build defaults (memory/time): `assembleDebug` builds one APK, `armeabi-v7a` only, no universal APK. Pick another ABI with `-Pnuvio.devAbi=x86_64` (emulator) or `-Pnuvio.devAbi=all` (every ABI plus universal). Unknown values fail the build. Tasks containing `release` or `bundle`, and CI, always build every ABI plus universal.
- `gradle.properties`: heap stays `-Xmx6144m`, daemon idle timeout 60 s, build cache on, `org.gradle.workers.max=3`; `org.gradle.configuration-cache=true` (problems fail the build); `org.gradle.parallel` stays off on purpose (single app module, little to parallelise, and #24). Run at most 2 concurrent builds across parallel worktrees: 5 at once stalled for 2+ hours on the shared build-cache lock (spec #24), while one alone took 3 to 4 minutes.
- Timings (#139, Windows, `-Pkotlin.compiler.execution.strategy=in-process`, JDK 17). Cold `./gradlew :app:assembleDebug` in a fresh worktree: 6m03. One-line Kotlin edit then `assembleDebug`: 5m25 (a one-line edit in `StreamAutoPlaySelector.kt` still recompiles most of the app). Second no-change `assembleDebug`: 35 s without the configuration cache entry, 3.7 s ("Configuration cache entry reused"). Full `testDebugUnitTest --rerun`: about 65 s with one fork.
- `maxParallelForks` stays 1: with 4 forks the full suite took 55 s once but failed on the next run (`MpvStartupPauseTest`, an `UncaughtExceptionsBeforeTest` leak that passes alone). Flakes block it; file them separately.
- Not re-measured: the two-worktrees-at-once case from #24 (configuration cache is per worktree, parallel stays off).
- Changed tests only: `scripts/changed-tests.sh [base-ref]` maps changed `.kt` files to test classes `Foo`, `FooTest`, `FooTests` and runs just those (`DRY_RUN=1` prints the filter; no match prints a message and exits 0).
- CI caches Gradle through `actions/setup-java` `cache: gradle`.
- Before sideloading the default APK, confirm `adb shell getprop ro.product.cpu.abilist` includes `armeabi-v7a`.

## Conventions

- JVM tests in `app/src/test/java/com/nuvio/tv/<package>`.
- Test libs: JUnit4, kotlin("test"), kotlinx-coroutines-test, MockK, OkHttp mockwebserver. No property-test library.
- Hilt: one module per area in `core/di/`; tracking ports are `@Binds @IntoSet`, registries key them by provider id.
- Per-profile state: `ProfileDataStoreFactory.get(profileId, feature)`; credentials implement `ProfileScopedCredentialStore`.
- Client ids: `buildConfigField` via `resolveProperty(...)` in `app/build.gradle.kts`, placeholder in `local.example.properties`.
- Strings: `app/src/main/res/values/strings.xml`, append new keys with a feature prefix.
- Single build flavor; `FEATURE_*` flags are all `true` in `defaultConfig`.

## Signing key

Every build is signed with one dedicated key (ADR-0005). It is created and handled by the owner only; never commit it and never create it in CI.

Generate it once with JDK 17 `keytool`, outside the repo (for example in `~/keys/`):

```bash
keytool -genkeypair -v -keystore ~/keys/nuvioanime-release.jks -alias nuvioanime -keyalg RSA -keysize 2048 -validity 36500
```

Pick your own strong store and key passwords. Do not use upstream's default alias or passwords.

Local builds read these four keys from env vars, then `local.properties`:

```properties
NUVIO_RELEASE_STORE_FILE=C:/Users/you/keys/nuvioanime-release.jks
NUVIO_RELEASE_KEY_ALIAS=nuvioanime
NUVIO_RELEASE_KEY_PASSWORD=<key password>
NUVIO_RELEASE_STORE_PASSWORD=<store password>
```

CI (`pr-full-debug-build.yml`) reads four GitHub Actions secrets, decodes the keystore into `$RUNNER_TEMP`, and fails before Gradle if any is empty. Upload them:

```bash
base64 -w0 ~/keys/nuvioanime-release.jks | gh secret set NUVIO_RELEASE_KEYSTORE_BASE64
gh secret set NUVIO_RELEASE_KEY_ALIAS --body nuvioanime
gh secret set NUVIO_RELEASE_KEY_PASSWORD
gh secret set NUVIO_RELEASE_STORE_PASSWORD
```

Backup: copy the `.jks` file and the alias and both passwords to at least two places outside the repo and outside GitHub (a password manager plus an offline drive). Restore: copy the `.jks` back, point `NUVIO_RELEASE_STORE_FILE` at it, and re-run the `gh secret set` commands above (to rebuild the base64 secret from the file).

If the key is lost, the app cannot be updated in place: Android rejects an APK signed with a different key. Uninstall the app from the TV (losing its local data) and install the newly signed APK.

## Impeccable

Design skills for Claude Code, installed at project scope and committed (`.claude/skills/impeccable/`, `.claude/agents/impeccable-*.md`). Pinned version: 4.13.16.

- Install: `npx impeccable@4.13.16 install --yes --providers=claude-code --project --no-hooks`
- No design hook: the detector and hook target web files (HTML/CSS/JSX), not Compose, so `.claude/settings.json` has no Impeccable entry. Do not add a CI detect job either.
- Context files at the repo root: `PRODUCT.md` (audience, constraints) and `DESIGN.md` (tokens and rules, replaces the old `docs/design-system/README.md` and `tokens.json`).
- Re-run interactively in Claude Code: `/impeccable init` rewrites `PRODUCT.md`; `/impeccable document` rewrites `DESIGN.md`. Check the diff: `DESIGN.md` also carries the hand-mapped token tables from `ui/theme/*.kt`.
- Updating the skills is a separate ticket.

## Runtime

- Slow suites: none.
- Run: none — Android TV APK, needs a device or emulator; no UI driver in the repo.
- Emulator checks: `scripts/emulator.sh` (screenshot, visible text, focused node, D-pad move to a text, guarded select, link, recents; `--help` lists them). It only accepts an `emulator-<port>` serial, never the TV.
- Live env: none.

## Flaky
2026-12-12 ServerMatcherTest > slowDetailsOnlyHoldTheMatchForAFewSeconds (timing-based; failed once in a full parallel suite run, passed alone; issue #15)
2026-12-14 LocalhostZeroCopyDataSourceTest failed once in a full run, passed alone and in the rerun. (LibrarySortingTest, flaky alongside it, was fixed in #74: AniListCompletedSeriesBadgeTest leaked a DataStore write.)
2026-12-14 LocalhostZeroCopyDataSourceTest > testHttpError404 (failed in the full suite, passed when re-run alone)
2026-12-15 AsrMatchingTest
2026-12-15 DefaultDataSourceRoutingTest > testRoutingToLocalhostZeroCopyWhenEnabled
2026-12-15 AniListCompletedSeriesBadgeTest (UncaughtExceptionsBeforeTest leaked from an earlier ui/screens/home test; passed alone and on a package rerun)
2026-12-22 AniListCompletedSeriesBadgeTest > a mid-session completion badges only the newly completed series (UncaughtExceptionsBeforeTest)
2026-12-22 AniListCompletedSeriesBadgeTest > a mid-session completion badges only the newly completed series (UncaughtExceptionsBeforeTest: DataStore write leaked from the anilist_catalog_reconcile test's temp dir; listed flaky)
2026-12-22 AniListCompletedSeriesBadgeTest > a mid-session completion badges only the newly completed series (listed flaky; in the ui.screens.home.* package run it fails with UncaughtExceptionsBeforeTest leaked by a temp-dir DataStore write of AniListCompletedBadgeWithoutMetaTest, passes alone; the rest of that package passed)
