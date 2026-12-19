# Solutions

- [assembleDebug fails with "Missing release signing keys: ..."](debug-build-keystore-not-found.md) — gradle, signing, keystore, NUVIO_RELEASE_STORE_FILE, NUVIO_RELEASE_KEY_ALIAS, "signing config 'release'", JDK 17, kotlin daemon, in-process
- [MetaDetailsViewModel test leaks ClassCastException on Dispatchers.Main and fails the next test with UncaughtExceptionsBeforeTest](viewmodel-test-relaxed-mock-classcastexception-leaks.md) — MockK, relaxed mock, ClassCastException, StateFlow, UncaughtExceptionsBeforeTest, Dispatchers.Main, coroutines-test, WatchedSeriesStateHolder, "$default"
- [LibrarySortingTest fails at random with UncaughtExceptionsBeforeTest caused by AccessDeniedException from a deleted DataStore temp dir](datastore-temp-dir-teardown-leaks-accessdeniedexception.md) — flaky, UncaughtExceptionsBeforeTest, AccessDeniedException, DataStore, temp directory, tearDown, Dispatchers.IO, WatchedSeriesStateHolder, TestPreferencesStore, LibrarySortingTest
