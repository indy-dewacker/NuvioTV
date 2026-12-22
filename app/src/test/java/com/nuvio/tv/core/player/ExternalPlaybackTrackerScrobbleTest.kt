package com.nuvio.tv.core.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingCapability
import com.nuvio.tv.core.tracking.TrackingProvider
import com.nuvio.tv.core.tracking.TrackingProviderDescriptor
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingProviderRegistry
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleCoordinator
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import com.nuvio.tv.core.tracking.TrackingScrobbler
import com.nuvio.tv.data.anilist.AniListStatus
import com.nuvio.tv.data.anilist.DefaultAniListOwnership
import com.nuvio.tv.data.anilist.DefaultAniListScrobbler
import com.nuvio.tv.data.anilist.DefaultAniListWriteQueue
import com.nuvio.tv.data.anilist.FakeAniListApi
import com.nuvio.tv.data.anilist.FakeAniListAuth
import com.nuvio.tv.data.anilist.InMemoryQueueStores
import com.nuvio.tv.data.anilist.SavedEntry
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** From an external player's result to the AniList entry, through the real scrobble routing. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExternalPlaybackTrackerScrobbleTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val activeProfile = MutableStateFlow(1)
    private val auth = FakeAniListAuth(activeProfile).apply { connect(1) }
    private val api = FakeAniListApi().apply { anime(5114L, status = AniListStatus.CURRENT, progress = 12) }
    private val watchProgress = mockk<WatchProgressRepository>(relaxed = true)

    /** Every scrobble the tracker sent, also the ones AniList ignores. */
    private val scrobbles = mutableListOf<Pair<TrackingScrobbleAction, Double>>()

    private val episode13 = listOf(SavedEntry("token-1-100", 51140L, 13, AniListStatus.CURRENT))

    @Test
    fun `a result with only end_by completion advances AniList to the episode`() = runTest {
        play(parse(resultIntent(endBy = "playback_completion")))

        assertEquals(episode13, api.saves)
    }

    @Test
    fun `an mpv-android end of file without extras advances AniList to the episode`() = runTest {
        play(parse(resultIntent(action = "is.xyz.mpv.MPVActivity.result")))

        assertEquals(episode13, api.saves)
    }

    @Test
    fun `a completion whose position was reset near the start still advances AniList`() = runTest {
        play(parse(resultIntent(endBy = "playback_completion", position = 1_000, duration = 1_440_000)))

        assertEquals(episode13, api.saves)
    }

    @Test
    fun `a stop halfway writes nothing to AniList`() = runTest {
        play(parse(resultIntent(endBy = "user", position = 720_000, duration = 1_440_000)))

        coVerify(exactly = 1) { watchProgress.saveProgress(match { it.position == 720_000L }, 1) }
        assertEquals(
            listOf(TrackingScrobbleAction.START to 0.0, TrackingScrobbleAction.STOP to 50.0),
            scrobbles
        )
        assertEquals(0, api.requestCount)
    }

    @Test
    fun `a result without position that is no completion does not scrobble`() = runTest {
        play(parse(resultIntent(endBy = "user")))
        play(ExternalPlayerResult(positionMs = 0L, durationMs = null, endedByUser = true))

        // The second result was processed: it is saved locally, unfinished.
        coVerify(exactly = 1) { watchProgress.saveProgress(match { !it.isCompleted() }, 1) }
        assertEquals(emptyList<Pair<TrackingScrobbleAction, Double>>(), scrobbles)
    }

    private fun parse(intent: Intent): ExternalPlayerResult? =
        ExternalPlayerResultContract().parseResult(Activity.RESULT_OK, intent)

    private fun resultIntent(
        action: String? = null,
        endBy: String? = null,
        position: Int? = null,
        duration: Int? = null
    ): Intent = mockk(relaxed = true) {
        every { this@mockk.action } returns action
        every { getStringExtra("end_by") } returns endBy
        every { getLongExtra(any(), any()) } answers { secondArg() }
        every { getIntExtra(any(), any()) } answers {
            when (firstArg<String>()) {
                "position" -> position
                "duration" -> duration
                else -> null
            } ?: secondArg()
        }
    }

    private fun TestScope.play(result: ExternalPlayerResult?) {
        val tracker = tracker()
        tracker.startTracking(
            metadata = ExternalPlaybackMetadata(
                contentId = "mal:5114",
                contentType = "series",
                contentName = "Fullmetal Alchemist: Brotherhood",
                poster = null,
                backdrop = null,
                logo = null,
                videoId = "mal:5114:13",
                season = 1,
                episode = 13,
                episodeTitle = null,
                year = "2009",
                profileId = 1
            ),
            autoNextEnabled = false
        )
        tracker.onActivityResult(result)
        testScheduler.runCurrent()
    }

    private fun TestScope.tracker(): ExternalPlaybackTracker {
        val queue = DefaultAniListWriteQueue(
            api, auth, InMemoryQueueStores().storage(), activeProfile, backgroundScope, warn = {}
        )
        val aniList = object : TrackingProvider {
            override val descriptor = TrackingProviderDescriptor(
                id = TrackingProviderId.ANILIST,
                displayName = "AniList",
                capabilities = setOf(TrackingCapability.SCROBBLE)
            )
            override val isAuthenticated = MutableStateFlow(true)
            override val scrobbler: TrackingScrobbler = RecordingScrobbler(DefaultAniListScrobbler(queue, activeProfile))
        }
        return ExternalPlaybackTracker(
            appContext = mockk<Context>(relaxed = true),
            watchProgressRepository = watchProgress,
            trackingScrobbleCoordinator = TrackingScrobbleCoordinator(
                TrackingProviderRegistry(listOf(aniList)),
                DefaultAniListOwnership(auth, backgroundScope)
            ),
            addonEventDispatcher = mockk(relaxed = true),
            metaRepository = mockk(relaxed = true),
            episodeShufflePlayback = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            skipIntroRepository = mockk(relaxed = true),
            profileManager = mockk<ProfileManager>(relaxed = true) {
                every { activeProfileId } returns this@ExternalPlaybackTrackerScrobbleTest.activeProfile
            }
        )
    }

    private inner class RecordingScrobbler(
        private val delegate: TrackingScrobbler
    ) : TrackingScrobbler by delegate {
        override suspend fun scrobble(action: TrackingScrobbleAction, event: TrackingScrobbleEvent) {
            scrobbles += action to event.progressPercent
            delegate.scrobble(action, event)
        }
    }
}
