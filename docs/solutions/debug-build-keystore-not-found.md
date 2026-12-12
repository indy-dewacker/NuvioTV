---
title: assembleFullDebug fails on a fresh checkout with "Keystore file ... nuviotv.jks not found for signing config 'release'"
date: 2026-12-12
module: build
tags: [gradle, signing, keystore, nuviotv.jks, NUVIO_RELEASE_STORE_FILE, "signing config 'release'", JDK 17, kotlin daemon, in-process]
files: [app/build.gradle.kts, local.example.properties]
---
## Problem

On a fresh checkout or new worktree, `./gradlew :app:assembleFullDebug` fails with:

```
Keystore file '.../nuviotv.jks' not found for signing config 'release'.
```

even though only a debug build was asked for.

## Root cause

Debug builds are signed with the release signing config (`app/build.gradle.kts`, `signingConfigs` block). It reads the keystore path from `NUVIO_RELEASE_STORE_FILE` (env var, then `local.properties`) and otherwise falls back to `../nuviotv.jks`, a file not in the repo. Alias and passwords come from `NUVIO_RELEASE_KEY_ALIAS` / `NUVIO_RELEASE_KEY_PASSWORD` / `NUVIO_RELEASE_STORE_PASSWORD`, with defaults in the same file.

## Fix

1. Generate a local throwaway keystore with JDK 17 `keytool -genkeypair`, using the default alias and passwords that `app/build.gradle.kts` falls back to (or set your own and put them in `local.properties` under the `NUVIO_RELEASE_*` keys).
2. Point `NUVIO_RELEASE_STORE_FILE` in `local.properties` at that keystore. Keep the keystore outside the repo.

Related setup that also bites a fresh environment:

- The build needs JDK 17: set `JAVA_HOME` to a JDK 17 install.
- Several Gradle runs in parallel (e.g. one per worktree) exhaust the Kotlin compile daemon; pass `-Pkotlin.compiler.execution.strategy=in-process` to each run.
