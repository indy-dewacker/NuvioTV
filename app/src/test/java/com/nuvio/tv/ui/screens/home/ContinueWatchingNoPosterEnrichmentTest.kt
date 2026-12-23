package com.nuvio.tv.ui.screens.home

import android.text.format.DateFormat
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.calendar.CalendarRepository
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.data.local.EpisodeShuffleProfile
import com.nuvio.tv.data.local.EpisodeShuffleStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.WatchProgressSettingsDataStore
import com.nuvio.tv.domain.model.EpisodeShuffle
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ContinueWatchingNoPosterEnrichmentTest {

    private val created = mutableListOf<HomeViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        // The android.jar stub returns null for the localized pattern, which the unaired label needs.
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } returns "d MMM y"
    }

    @After
    fun tearDown() = runBlocking {
        created.forEach { it.viewModelScope.coroutineContext[Job]?.cancelAndJoin() }
        created.clear()
        unmockkStatic(DateFormat::class)
        Dispatchers.resetMain()
    }

    private fun nextUp(poster: String?) = ContinueWatchingItem.NextUp(
        NextUpInfo(
            contentId = "tt43691412",
            contentType = "series",
            name = "Show",
            poster = poster,
            backdrop = null,
            logo = null,
            videoId = "tt43691412:1:2",
            season = 1,
            episode = 2,
            episodeTitle = null,
            thumbnail = null,
            lastWatched = 1L,
            sortTimestamp = 1L
        )
    )

    private fun cachedMeta(released: String) = CwMetaSummary(
        id = "tt43691412",
        name = "Show",
        poster = "https://addon.example/poster.jpg",
        backdropUrl = null,
        logo = null,
        description = null,
        genres = emptyList(),
        releaseInfo = null,
        language = null,
        country = null,
        videos = listOf(
            CwVideoSummary("tt43691412:1:2", "Episode 2", released, null, 1, 2, null)
        )
    )

    @Test
    fun `next up card with no stored poster stays without a poster after enrichment`() = runBlocking {
        val viewModel = newViewModel()
        viewModel.cwMetaCache["series:tt43691412"] = cachedMeta("2020-01-01T00:00:00Z")

        val enriched = viewModel.enrichPremiereNextUpItem(nextUp(poster = null)) { meta -> meta.videos.first() }

        assertNull(enriched.info.poster)
        assertEquals("Episode 2", enriched.info.episodeTitle)
    }

    @Test
    fun `next up card keeps its stored poster after enrichment`() = runBlocking {
        val viewModel = newViewModel()
        viewModel.cwMetaCache["series:tt43691412"] = cachedMeta("2020-01-01T00:00:00Z")

        val enriched = viewModel.enrichPremiereNextUpItem(nextUp(poster = "https://stored/poster.jpg")) { meta -> meta.videos.first() }

        assertEquals("https://stored/poster.jpg", enriched.info.poster)
    }

    @Test
    fun `episode with a future released date still produces an unaired next up card`() = runBlocking {
        val viewModel = newViewModel()
        viewModel.cwMetaCache["series:tt43691412"] = cachedMeta("2999-01-01T00:00:00Z")

        val enriched = viewModel.enrichPremiereNextUpItem(nextUp(poster = null)) { meta -> meta.videos.first() }

        assertFalse(enriched.info.hasAired)
        assertEquals("2999-01-01T00:00:00Z", enriched.info.released)
    }

    private fun newViewModel(): HomeViewModel {
        val profileManager = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileReady } returns MutableStateFlow(false)
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val cwEnrichmentCache = mockk<ContinueWatchingEnrichmentCache>(relaxed = true) {
            every { cacheCleared } returns MutableStateFlow(0)
        }
        val episodeShuffleStore = mockk<EpisodeShuffleStore>(relaxed = true) {
            every { profiles } returns MutableStateFlow(EpisodeShuffleProfile(profileId = 1))
        }
        val watchProgressRepository = mockk<WatchProgressRepository>(relaxed = true) {
            every { watchedItems } returns MutableStateFlow(emptyList())
            every { allProgress } returns MutableStateFlow(emptyList())
            every { observeNextUpSeeds() } returns MutableStateFlow(emptyList())
        }
        val watchProgressSettingsDataStore = mockk<WatchProgressSettingsDataStore>(relaxed = true) {
            every { continueWatchingDaysCap } returns MutableStateFlow(WatchProgressSettingsDataStore.CONTINUE_WATCHING_DAYS_CAP_ALL)
            every { dismissedNextUpKeys } returns MutableStateFlow(emptySet())
            every { showUnairedNextUp } returns MutableStateFlow(true)
        }
        val layoutPreferenceDataStore = mockk<LayoutPreferenceDataStore>(relaxed = true) {
            every { this@mockk.showPremieresInCw } returns MutableStateFlow(false)
        }
        val calendarRepository = mockk<CalendarRepository>(relaxed = true) {
            every { premieres } returns flowOf(emptyList())
            every { premiereAccounts } returns flowOf()
        }
        val viewModel = HomeViewModel(
            episodeShuffleStore = episodeShuffleStore,
            episodeShuffle = EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            addonRefreshSignal = AddonRefreshSignal(),
            catalogRepository = mockk(relaxed = true),
            watchProgressRepository = watchProgressRepository,
            aniListBookmark = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership(),
            metaRepository = mockk(relaxed = true),
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = layoutPreferenceDataStore,
            playerSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = watchProgressSettingsDataStore,
            watchedSeriesStateHolder = mockk(relaxed = true),
            cwEnrichmentCache = cwEnrichmentCache,
            profileManager = profileManager,
            tvRecommendationManager = mockk(relaxed = true),
            calendarRepository = calendarRepository,
        )
        viewModel.startupGracePeriodActive = false
        created += viewModel
        return viewModel
    }
}
