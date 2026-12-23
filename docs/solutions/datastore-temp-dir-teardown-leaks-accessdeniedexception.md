---
title: LibrarySortingTest fails at random with UncaughtExceptionsBeforeTest caused by AccessDeniedException from a deleted DataStore temp dir
date: 2026-12-19
module: ui/screens (tests)
tags: [flaky, UncaughtExceptionsBeforeTest, AccessDeniedException, DataStore, temp directory, tearDown, Dispatchers.IO, WatchedSeriesStateHolder, TestPreferencesStore, LibrarySortingTest]
files: [app/src/test/java/com/nuvio/tv/ui/screens/home/AniListCompletedSeriesBadgeTest.kt, app/src/test/java/com/nuvio/tv/ui/screens/home/AniListCompletedCatalogReconcileTest.kt, app/src/test/java/com/nuvio/tv/ui/screens/home/AniListCompletedBadgeWithoutMetaTest.kt, app/src/main/java/com/nuvio/tv/data/local/WatchedSeriesStateHolder.kt]
issue: 61
---
## Problem

`LibrarySortingTest` (or another coroutine test that runs right after it) fails now and then in a full or home+library run with `UncaughtExceptionsBeforeTest`. The leaked cause is a `java.nio.file.AccessDeniedException` on a DataStore file under a temp directory. On its own the test always passes.

## Root cause

An earlier test, `AniListCompletedSeriesBadgeTest`, used an on-disk DataStore in a temp directory. `WatchedSeriesStateHolder` persists on its own `Dispatchers.IO` scope, which the test can't join, so a write could still be running when `tearDown` deleted the directory. The exception then surfaced in whichever coroutine test ran next.

## Fix

Tests that touch `WatchedSeriesStateHolder` (or any class that writes on its own IO scope) use the in-memory `TestPreferencesStore` instead of a file-backed DataStore in a temp dir (#74, spec #22). It was reproduced 2 times in about 24 runs before the fix, and 0 times in 20 `--rerun` runs after it.

`AniListCompletedCatalogReconcileTest` and `AniListCompletedBadgeWithoutMetaTest` had the same leak and got the same fix (#142). The leak also shows up as a `FileNotFoundException` or an `IOException: failed to create directory`.

To reproduce it, run the suspected class a few hundred times in one JVM with `JUnitCore.runClasses`, with a `runTest` class before and after: the last one lists every leaked exception as suppressed. Delaying the holder's write does not reproduce it, because `ProfileDataStoreFactory` then creates the deleted directory again and the write succeeds.
