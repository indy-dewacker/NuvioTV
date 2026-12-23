---
title: MetaDetailsViewModel test leaks ClassCastException on Dispatchers.Main and fails the next test with UncaughtExceptionsBeforeTest
date: 2026-12-12
module: ui/screens/detail (tests)
tags: [MockK, relaxed mock, ClassCastException, StateFlow, UncaughtExceptionsBeforeTest, Dispatchers.Main, coroutines-test, WatchedSeriesStateHolder, "$default"]
files: [app/src/test/java/com/nuvio/tv/ui/screens/detail/MetaDetailsViewModelAniListUnmarkTest.kt, app/src/main/java/com/nuvio/tv/data/local/WatchedSeriesStateHolder.kt]
---
## Problem

A `MetaDetailsViewModel` unit test built on relaxed MockK mocks passes itself, but a later coroutine test in the same run fails with `UncaughtExceptionsBeforeTest`. The leaked cause is a `ClassCastException` (`java.lang.Object cannot be cast to ...<StateType>`, or to `java.util.Set`) thrown on `Dispatchers.Main`.

## Root cause

Two things. A relaxed mock of a `StateFlow<T>` property returns a flow whose `value` is a bare `Object`, because generics are erased, so collecting it in the ViewModel casts and throws. And `WatchedSeriesStateHolder.updateWithValidation` has a default argument `profileId = profileManager.activeProfileId.value`. Kotlin evaluates it inside the synthetic `updateWithValidation$default` method, which reads the mock's `profileManager` field directly. On a mocked holder that field is null, so no stub on `updateWithValidation` is ever reached.

## Fix

In the test, stub every flow the ViewModel collects with a real `MutableStateFlow` holding a real value (e.g. a state object, an empty `Set`). Use a real `WatchedSeriesStateHolder(factory, profileManager)` with mocked `ProfileDataStoreFactory` and `ProfileManager` (the manager's `activeProfileId` stubbed with a real `StateFlow`) in place of a mock. See `MetaDetailsViewModelAniListUnmarkTest`.

A plain `Flow` that the ViewModel reads with `first()` needs a stub too: on a relaxed mock it is empty and leaks `NoSuchElementException: Expected at least one element` (#142, `nextUpFromFurthestEpisode`).
