---
title: MetaDetailsViewModel test leaks ClassCastException on Dispatchers.Main and fails the next test with UncaughtExceptionsBeforeTest
date: 2026-12-12
module: ui/screens/detail (tests)
tags: [MockK, relaxed mock, ClassCastException, StateFlow, UncaughtExceptionsBeforeTest, Dispatchers.Main, coroutines-test, WatchedSeriesStateHolder, WatchedItemsPreferences, LayoutPreferenceDataStore, ProfileManager.profiles, Iterable, "Merge.kt:190", flatMapLatest, spyk, "$default"]
files: [app/src/test/java/com/nuvio/tv/ui/screens/detail/MetaDetailsViewModelAniListUnmarkTest.kt, app/src/test/java/com/nuvio/tv/ui/screens/detail/MetaDetailsViewModelWatchedFailureTest.kt, app/src/test/java/com/nuvio/tv/ui/screens/addon/AddonWebPageCatalogSourceTest.kt, app/src/main/java/com/nuvio/tv/data/local/WatchedSeriesStateHolder.kt, app/src/main/java/com/nuvio/tv/data/local/WatchedItemsPreferences.kt, app/src/main/java/com/nuvio/tv/data/local/LayoutPreferenceDataStore.kt]
---
## Problem

A `MetaDetailsViewModel` unit test built on relaxed MockK mocks passes itself, but a later coroutine test in the same run fails with `UncaughtExceptionsBeforeTest`. The leaked cause is a `ClassCastException` (`java.lang.Object cannot be cast to ...<StateType>`, or to `java.util.Set`) thrown on `Dispatchers.Main`.

The same two causes also show up as:

- `ClassCastException: java.lang.Object cannot be cast to java.lang.Iterable` with a frame at `Merge.kt:190`, from a real `LayoutPreferenceDataStore` built on a relaxed `ProfileManager`.
- `uiState.watchedEpisodes` stays empty in a `MetaDetailsViewModel` test, although `getWatchedEpisodesForContent` on the mocked `WatchedItemsPreferences` is stubbed.

## Root cause

Two things. A relaxed mock of a `StateFlow<T>` property returns a flow whose `value` is a bare `Object`, because generics are erased, so collecting it in the ViewModel casts and throws. And `WatchedSeriesStateHolder.updateWithValidation` has a default argument `profileId = profileManager.activeProfileId.value`. Kotlin evaluates it inside the synthetic `updateWithValidation$default` method, which reads the mock's `profileManager` field directly. On a mocked holder that field is null, so no stub on `updateWithValidation` is ever reached.

The first cause reaches a real class through its mocked dependency: `LayoutPreferenceDataStore` calls `profileManager.profiles.value.find { ... }` inside `flatMapLatest` (hence the `Merge.kt` frame), so an unstubbed `profiles` casts the bare `Object` to `Iterable`. The second also hits `WatchedItemsPreferences.getWatchedEpisodesForContent`, whose `profileId` has the same default: the ViewModel calls it inside its watched-episodes flow, which then throws and never emits.

## Fix

In the test, stub every flow the ViewModel collects with a real `MutableStateFlow` holding a real value (e.g. a state object, an empty `Set`). Use a real `WatchedSeriesStateHolder(factory, profileManager)` with mocked `ProfileDataStoreFactory` and `ProfileManager` (the manager's `activeProfileId` stubbed with a real `StateFlow`) in place of a mock. See `MetaDetailsViewModelAniListUnmarkTest`.

A plain `Flow` that the ViewModel reads with `first()` needs a stub too: on a relaxed mock it is empty and leaks `NoSuchElementException: Expected at least one element` (#142, `nextUpFromFurthestEpisode`).

For a real `LayoutPreferenceDataStore`, stub `profiles` on the mocked `ProfileManager` as well as `activeProfileId`: `every { profiles } returns MutableStateFlow(emptyList())`. See `AddonWebPageCatalogSourceTest` (#189).

When the test needs to stub methods of a class with such a default argument, spy on a real instance instead of mocking it: `spyk(WatchedItemsPreferences(factory, profileManager))`, then stub the flows on the spy. See `MetaDetailsViewModelWatchedFailureTest` (#191).
