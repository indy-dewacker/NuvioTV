---
title: LibrarySortingTest fails at random with UncaughtExceptionsBeforeTest caused by AccessDeniedException from a deleted DataStore temp dir
date: 2026-12-19
module: ui/screens (tests)
tags: [flaky, UncaughtExceptionsBeforeTest, AccessDeniedException, DataStore, temp directory, tearDown, Dispatchers.IO, WatchedSeriesStateHolder, TestPreferencesStore, LibrarySortingTest]
files: [app/src/test/java/com/nuvio/tv/ui/screens/home/AniListCompletedSeriesBadgeTest.kt, app/src/main/java/com/nuvio/tv/data/local/WatchedSeriesStateHolder.kt]
issue: 61
---
## Problem

`LibrarySortingTest` (or another coroutine test that runs right after it) fails now and then in a full or home+library run with `UncaughtExceptionsBeforeTest`. The leaked cause is a `java.nio.file.AccessDeniedException` on a DataStore file under a temp directory. On its own the test always passes.

## Root cause

An earlier test, `AniListCompletedSeriesBadgeTest`, used an on-disk DataStore in a temp directory. `WatchedSeriesStateHolder` persists on its own `Dispatchers.IO` scope, which the test can't join, so a write could still be running when `tearDown` deleted the directory. The exception then surfaced in whichever coroutine test ran next.

## Fix

Tests that touch `WatchedSeriesStateHolder` (or any class that writes on its own IO scope) use the in-memory `TestPreferencesStore` instead of a file-backed DataStore in a temp dir (#74, spec #22). It was reproduced 2 times in about 24 runs before the fix, and 0 times in 20 `--rerun` runs after it.
