package com.nuvio.tv.core.player

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleCoordinator
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.repository.SkipInterval
import com.nuvio.tv.data.repository.SkipIntroRepository
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * What an external player's result saves, scrobbles and clears, also when its duration lookup is
 * still running while another external playback starts.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExternalPlaybackTrackerLateResultTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private data class Saved(
        val videoId: String,
        val position: Long,
        val duration: Long,
        val completed: Boolean
    )

    private val preferences = FakeSharedPreferences()
    private val context = mockk<Context>(relaxed = true) {
        every { getSharedPreferences("external_playback_pending", any()) } returns preferences
    }
    private val settings = MutableStateFlow(PlayerSettings(streamAutoPlayNextEpisodeEnabled = true))
    private val saved = mutableListOf<Saved>()
    private val scrobbles = mutableListOf<Pair<TrackingScrobbleAction, TrackingScrobbleEvent>>()
    private val navigations = mutableListOf<ExternalAutoNextEpisode>()
    private val metaLookup = CompletableDeferred<NetworkResult<Meta>>()
    private var savedProgress: WatchProgress? = null
    private val skipIntro = mockk<SkipIntroRepository>(relaxed = true)

    private val nextSnapshot = ExternalNextEpisodeSnapshot(
        metadataResolved = true,
        nextVideoId = "mal:1:2",
        nextSeason = 1,
        nextEpisode = 2
    )
    private val titleA = metadata("mal:1", episode = 1)
    private val titleB = metadata("mal:2", episode = 1)

    @Test
    fun `a late result keeps the newer session tracked and saves its own progress`() = runTest {
        val tracker = tracker()
        tracker.launchTracking(titleA)
        tracker.onActivityResult(position(600_000))
        tracker.launchTracking(titleB)
        finishLookup(minutes = 24)

        assertSame(titleB, tracker.pendingMetadata)
        verify(exactly = 0) { context.stopService(any()) }
        assertEquals(listOf(Saved("mal:1:1", 600_000, 1_440_000, false)), saved)

        tracker.onActivityResult(position(300_000, duration = 1_200_000))

        assertEquals(Saved("mal:2:1", 300_000, 1_200_000, false), saved.last())
        assertEquals(2, saved.size)
        assertFalse(tracker.isTracking)
        assertTrue(preferences.all.isEmpty())
    }

    @Test
    fun `the newer session survives a process death after the late result`() = runTest {
        val tracker = tracker()
        tracker.launchTracking(titleA)
        tracker.onActivityResult(position(600_000))
        tracker.launchTracking(titleB)
        finishLookup(minutes = 24)

        tracker().onActivityResult(position(300_000, duration = 1_200_000))

        assertEquals(Saved("mal:2:1", 300_000, 1_200_000, false), saved.last())
    }

    @Test
    fun `relaunching the same episode is a newer session`() = runTest {
        val tracker = tracker()
        tracker.launchTracking(titleA)
        tracker.onActivityResult(position(600_000))
        tracker.launchTracking(titleA)
        finishLookup(minutes = 24)

        assertSame(titleA, tracker.pendingMetadata)
        verify(exactly = 0) { context.stopService(any()) }

        tracker().onActivityResult(position(900_000, duration = 1_440_000))

        assertEquals(
            listOf(
                Saved("mal:1:1", 600_000, 1_440_000, false),
                Saved("mal:1:1", 900_000, 1_440_000, false)
            ),
            saved
        )
    }

    @Test
    fun `a late result is scrobbled with its own start position and credits marker`() = runTest {
        settings.value = PlayerSettings(externalPlayerSendSkipSegments = true)
        credits(malId = "1", startSeconds = 1205.0)
        credits(malId = "2", startSeconds = 1349.0)
        val tracker = tracker()
        tracker.launch(titleA, startMs = 0)
        tracker.onActivityResult(position(720_000))
        tracker.launch(titleB, startMs = 1_380_000)
        finishLookup(minutes = 24)

        assertEquals(listOf(TrackingScrobbleAction.START, TrackingScrobbleAction.STOP), scrobbles.map { it.first })
        scrobbles.forEach { (_, event) ->
            assertNull(event.startProgressPercent)
            assertFalse(event.sessionless)
            assertTrue(event.hasPlaybackSession)
        }
        val stop = scrobbles.last().second
        assertEquals(50.0, stop.progressPercent, 0.01)
        // Credits at 1205 s, read 5 s early: 1200 of 1440 s.
        assertEquals(83.33, stop.contentEndPercent!!, 0.01)

        // The newer session still has its own values: 1380000 of 1440000.
        tracker.onActivityResult(position(1_400_000, duration = 1_440_000))
        assertEquals(95.83, scrobbles.last().second.startProgressPercent!!, 0.01)
    }

    @Test
    fun `a late completion marks its title watched without advancing over the newer session`() = runTest {
        val tracker = tracker()
        tracker.launchTracking(titleA)
        tracker.onActivityResult(position(1_400_000))
        tracker.launchTracking(titleB)
        finishLookup(minutes = 24)

        assertEquals(listOf(Saved("mal:1:1", 1_400_000, 1_440_000, true)), saved)
        assertEquals(emptyList<ExternalAutoNextEpisode>(), navigations)
        assertNull(tracker.autoNextOverlay.value)
        assertSame(titleB, tracker.pendingMetadata)
    }

    @Test
    fun `an auto-launched session stops an auto-next that is still resolving`() = runTest {
        savedProgress = progress(duration = 1_440_000)
        val tracker = tracker()
        // The next episode is not known yet, so the handoff waits for the series metadata.
        tracker.startTracking(titleA, autoNextEnabled = true)
        tracker.onActivityResult(position(1_400_000))
        tracker.startTracking(titleB, autoLaunch = true, autoNextEnabled = true)
        finishLookup(minutes = 24)

        assertEquals(listOf(Saved("mal:1:1", 1_400_000, 1_440_000, true)), saved)
        assertEquals(emptyList<ExternalAutoNextEpisode>(), navigations)
        assertSame(titleB, tracker.pendingMetadata)
    }

    @Test
    fun `a late completion without a newer session still advances`() = runTest {
        val tracker = tracker()
        tracker.launchTracking(titleA)
        tracker.onActivityResult(position(1_400_000))
        finishLookup(minutes = 24)

        assertAdvanced(tracker)
    }

    @Test
    fun `a late completion still advances when the stream screen already stopped tracking`() = runTest {
        val tracker = tracker()
        tracker.launchTracking(titleA)
        tracker.onActivityResult(position(1_400_000))
        tracker.stopTracking()
        assertFalse(preferences.all.isEmpty())
        finishLookup(minutes = 24)

        assertAdvanced(tracker)
    }

    @Test
    fun `a late placeholder result is ignored and the newer session stays tracked`() = runTest {
        // A saved duration under 30 seconds, read from storage that answers late.
        val storage = CompletableDeferred<WatchProgress>()
        val tracker = tracker(episodeProgress = storage)
        tracker.launchTracking(titleA)
        tracker.onActivityResult(position(10_000))
        tracker.launchTracking(titleB)
        storage.complete(progress(duration = 20_000))
        testScheduler.runCurrent()

        assertEquals(emptyList<Saved>(), saved)
        assertSame(titleB, tracker.pendingMetadata)
        verify(exactly = 0) { context.stopService(any()) }

        tracker().onActivityResult(position(300_000, duration = 1_200_000))
        assertEquals(listOf(Saved("mal:2:1", 300_000, 1_200_000, false)), saved)
    }

    @Test
    fun `a user exit past 90 percent saves the episode as completed and scrobbles start and stop`() = runTest {
        finish(position(1_300_000, duration = 1_440_000))

        assertEquals(listOf(Saved("mal:1:1", 1_300_000, 1_440_000, true)), saved)
        assertStartThenStopAt(90.28)
    }

    @Test
    fun `a user exit halfway saves the episode as in progress`() = runTest {
        finish(position(600_000, duration = 1_440_000))

        assertEquals(listOf(Saved("mal:1:1", 600_000, 1_440_000, false)), saved)
    }

    @Test
    fun `a reported completion halfway saves the episode as completed`() = runTest {
        finish(completion(600_000, duration = 1_440_000))

        assertEquals(listOf(Saved("mal:1:1", 600_000, 1_440_000, true)), saved)
        assertStartThenStopAt(100.0)
    }

    @Test
    fun `a completion without position or duration saves the episode as completed`() = runTest {
        finish(completion(0, duration = null))

        assertEquals(listOf(Saved("mal:1:1", 0, 0, true)), saved)
    }

    @Test
    fun `a completion under 30 seconds is ignored and one of 30 seconds is saved`() = runTest {
        finish(completion(29_999, duration = 29_999))

        assertEquals(emptyList<Saved>(), saved)
        assertEquals(emptyList<TrackingScrobbleAction>(), scrobbles.map { it.first })

        finish(completion(30_000, duration = 30_000))

        assertEquals(listOf(Saved("mal:1:1", 30_000, 30_000, true)), saved)
    }

    @Test
    fun `a result without duration uses the previously saved one`() = runTest {
        savedProgress = progress(duration = 1_440_000)

        finish(position(1_300_000))

        assertEquals(listOf(Saved("mal:1:1", 1_300_000, 1_440_000, true)), saved)
        assertStartThenStopAt(90.28)
    }

    @Test
    fun `no result clears the pending session without saving or scrobbling`() = runTest {
        val tracker = tracker()
        tracker.launchTracking(titleA)
        assertTrue(tracker.isTracking)
        assertFalse(preferences.all.isEmpty())

        tracker.onActivityResult(null)
        testScheduler.runCurrent()

        assertFalse(tracker.isTracking)
        assertTrue(preferences.all.isEmpty())
        assertEquals(emptyList<Saved>(), saved)
        assertEquals(emptyList<TrackingScrobbleAction>(), scrobbles.map { it.first })
    }

    private fun assertStartThenStopAt(percent: Double) {
        assertEquals(listOf(TrackingScrobbleAction.START, TrackingScrobbleAction.STOP), scrobbles.map { it.first })
        assertEquals(0.0, scrobbles.first().second.progressPercent, 0.0)
        assertEquals(percent, scrobbles.last().second.progressPercent, 0.01)
    }

    /** Plays [titleA] from the start until the player returns [result]. */
    private fun TestScope.finish(result: ExternalPlayerResult) {
        val tracker = tracker()
        tracker.launchTracking(titleA)
        tracker.onActivityResult(result)
        testScheduler.runCurrent()
    }

    private fun completion(positionMs: Long, duration: Long?) =
        ExternalPlayerResult(positionMs = positionMs, durationMs = duration, endedByUser = false)

    private fun assertAdvanced(tracker: ExternalPlaybackTracker) {
        assertEquals(listOf(Saved("mal:1:1", 1_400_000, 1_440_000, true)), saved)
        assertEquals(listOf("mal:1:2"), navigations.map { it.nextVideoId })
        assertFalse(tracker.isTracking)
        assertTrue(preferences.all.isEmpty())
    }

    private fun position(positionMs: Long, duration: Long? = null) =
        ExternalPlayerResult(positionMs = positionMs, durationMs = duration, endedByUser = true)

    private fun TestScope.finishLookup(minutes: Int) {
        metaLookup.complete(
            NetworkResult.Success(
                mockk<Meta>(relaxed = true) {
                    every { videos } returns emptyList()
                    every { runtime } returns "$minutes min"
                }
            )
        )
        testScheduler.runCurrent()
    }

    private fun ExternalPlaybackTracker.launchTracking(metadata: ExternalPlaybackMetadata) =
        startTracking(metadata, nextEpisodeSnapshot = nextSnapshot, autoNextEnabled = true)

    private suspend fun ExternalPlaybackTracker.launch(metadata: ExternalPlaybackMetadata, startMs: Long) {
        activityLauncher = mockk(relaxed = true)
        assertTrue(
            launchPlayer(
                metadata = metadata,
                url = "https://example.test/video",
                title = null,
                headers = null,
                resumePositionMs = startMs,
                startFromBeginning = startMs == 0L,
                context = context
            )
        )
    }

    private fun credits(malId: String, startSeconds: Double) {
        coEvery { skipIntro.getSkipIntervalsForMal(malId, any(), any(), any(), any()) } returns
            listOf(SkipInterval(startSeconds, 1440.0, "ed", "aniskip"))
    }

    private fun metadata(contentId: String, episode: Int) = ExternalPlaybackMetadata(
        contentId = contentId,
        contentType = "series",
        contentName = contentId,
        poster = null,
        backdrop = null,
        logo = null,
        videoId = "$contentId:$episode",
        season = 1,
        episode = episode,
        episodeTitle = null,
        year = null,
        profileId = 1
    )

    private fun progress(duration: Long) = WatchProgress(
        contentId = "mal:1",
        contentType = "series",
        name = "",
        poster = null,
        backdrop = null,
        logo = null,
        videoId = "mal:1:1",
        season = 1,
        episode = 1,
        episodeTitle = null,
        position = 0L,
        duration = duration,
        lastWatched = 0L
    )

    private fun TestScope.tracker(
        episodeProgress: CompletableDeferred<WatchProgress>? = null
    ): ExternalPlaybackTracker {
        val watchProgress = mockk<WatchProgressRepository>(relaxed = true) {
            every { getEpisodeProgress(any(), any(), any(), any()) } answers {
                if (episodeProgress != null) flow { emit(episodeProgress.await()) } else flowOf(savedProgress)
            }
            coEvery { sourceCompletionThreshold(any()) } returns null
            coEvery { saveProgress(any(), 1) } answers {
                val progress = firstArg<WatchProgress>()
                saved += Saved(progress.videoId, progress.position, progress.duration, progress.isCompleted())
            }
        }
        val coordinator = mockk<TrackingScrobbleCoordinator> {
            coEvery { scrobble(any(), any()) } answers {
                scrobbles += firstArg<TrackingScrobbleAction>() to secondArg()
                emptyList()
            }
        }
        val tracker = ExternalPlaybackTracker(
            appContext = context,
            watchProgressRepository = watchProgress,
            trackingScrobbleCoordinator = coordinator,
            addonEventDispatcher = mockk(relaxed = true),
            metaRepository = mockk<MetaRepository>(relaxed = true) {
                every { getMetaFromAllAddons(any(), any()) } returns flow { emit(metaLookup.await()) }
            },
            episodeShufflePlayback = mockk(relaxed = true) {
                coEvery { externalSnapshot(any(), any(), any()) } returns nextSnapshot
            },
            playerSettingsDataStore = mockk<PlayerSettingsDataStore>(relaxed = true) {
                every { playerSettings } returns settings
            },
            skipIntroRepository = skipIntro,
            profileManager = mockk<ProfileManager>(relaxed = true) {
                every { activeProfileId } returns MutableStateFlow(1)
            }
        )
        backgroundScope.launch(mainDispatcherRule.dispatcher) {
            tracker.autoPlayNext.collect { navigations += it }
        }
        return tracker
    }

    /** Only what the tracker's persisted session needs. */
    private class FakeSharedPreferences : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getString(key: String, default: String?) = values[key] as String? ?: default
        override fun getInt(key: String, default: Int) = values[key] as Int? ?: default
        override fun getLong(key: String, default: Long) = values[key] as Long? ?: default
        override fun getFloat(key: String, default: Float) = values[key] as Float? ?: default
        override fun getBoolean(key: String, default: Boolean) = values[key] as Boolean? ?: default
        override fun getStringSet(key: String, default: MutableSet<String>?) = default
        override fun contains(key: String) = key in values
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val puts = mutableMapOf<String, Any?>()
            private val removes = mutableSetOf<String>()
            private var clear = false

            override fun putString(key: String, value: String?) = apply { puts[key] = value }
            override fun putInt(key: String, value: Int) = apply { puts[key] = value }
            override fun putLong(key: String, value: Long) = apply { puts[key] = value }
            override fun putFloat(key: String, value: Float) = apply { puts[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { puts[key] = value }
            override fun putStringSet(key: String, value: MutableSet<String>?) = apply { puts[key] = value }
            override fun remove(key: String) = apply { removes += key }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clear) values.clear()
                removes.forEach(values::remove)
                values.putAll(puts)
            }
        }
    }
}
