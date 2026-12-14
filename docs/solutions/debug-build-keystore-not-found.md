---
title: assembleDebug fails with "Missing release signing keys: ..."
date: 2026-12-12
module: build
tags: [gradle, signing, keystore, NUVIO_RELEASE_STORE_FILE, NUVIO_RELEASE_KEY_ALIAS, "signing config 'release'", JDK 17, kotlin daemon, in-process]
files: [app/build.gradle.kts, local.example.properties]
---
## Problem

On a fresh checkout or new worktree, `./gradlew :app:assembleDebug` fails with:

```
Missing release signing keys: NUVIO_RELEASE_STORE_FILE, NUVIO_RELEASE_KEY_ALIAS, ... See docs/project-notes.md (Signing key).
```

even though only a debug build was asked for.

## Root cause

Debug builds are signed with the fork's release signing config (`app/build.gradle.kts`, `signingConfigs` block, ADR-0005). It has no default alias, passwords or keystore path: `NUVIO_RELEASE_STORE_FILE`, `NUVIO_RELEASE_KEY_ALIAS`, `NUVIO_RELEASE_KEY_PASSWORD` and `NUVIO_RELEASE_STORE_PASSWORD` come only from env vars or `local.properties`. Without them the build fails with a message naming the missing keys.

## Fix

Set the four `NUVIO_RELEASE_*` keys in `local.properties` (or as env vars), pointing `NUVIO_RELEASE_STORE_FILE` at the fork's keystore kept outside the repo. How to generate, store and back up the key: `docs/project-notes.md` (Signing key). Unit tests and `CI_USE_DEBUG_SIGNING=true` release builds do not need the keys.

Related setup that also bites a fresh environment:

- The build needs JDK 17: set `JAVA_HOME` to a JDK 17 install.
- Several Gradle runs in parallel (e.g. one per worktree) exhaust the Kotlin compile daemon; pass `-Pkotlin.compiler.execution.strategy=in-process` to each run.
