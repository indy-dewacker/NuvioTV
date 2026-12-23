package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.addon.AddonRefreshSignal
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * COMPLETED on AniList means every episode is watched, so Home badges such a series from the
 * AniList list at once, with no meta fetch for its episode count. Other series keep resolving
 * their episodes through meta.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AniListCompletedBadgeWithoutMetaTest {

    private val created = mutableListOf<HomeViewModel>()
    private lateinit var holder: WatchedSeriesStateHolder
    private val completedOnAniList = mutableSetOf(COMPLETED)
    private val metaRepository = mockk<MetaRepository> {
        every { getMetaFromPrimaryAddon(any(), any()) } returns flowOf(NetworkResult.Error("no meta"))
        every { getMetaFromAllAddons(any(), any()) } returns flowOf(NetworkResult.Error("no meta"))
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        // In memory: the holder writes on its own IO scope, which a test cannot join. On disk, a late
        // write hit the deleted temp directory and failed the next coroutine test in the JVM.
        val store = TestPreferencesStore()
        val factory = mockk<ProfileDataStoreFactory> { every { get(any(), any()) } returns store }
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
        holder = WatchedSeriesStateHolder(factory, profileManager)
    }

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        created.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `a series completed on AniList is badged without a meta fetch`() = runBlocking {
        val viewModel = newViewModel()

        viewModel.evaluateContinueWatchingBadges()

        assertEquals(setOf(COMPLETED), holder.fullyWatchedSeriesIds.value)
        assertTrue(holder.isSeriesValidationFresh(COMPLETED))
        verify(exactly = 0) { metaRepository.getMetaFromPrimaryAddon(any(), COMPLETED) }
        verify(exactly = 0) { metaRepository.getMetaFromAllAddons(any(), COMPLETED) }
        assertFalse(viewModel.cwBadgeEpisodeCache.containsKey("series:$COMPLETED"))
        // The series still being watched on AniList keeps today's meta resolution.
        verify { metaRepository.getMetaFromPrimaryAddon("series", WATCHING) }
    }

    @Test
    fun `a series AniList no longer reports completed is resolved through meta again`() = runBlocking {
        val viewModel = newViewModel()
        // Badged from AniList more than a day ago, since moved back to watching there.
        badgeAniListCompletedSeries(
            holder,
            viewModel.watchProgressRepository,
            listOf(COMPLETED),
            now = System.currentTimeMillis() - 24L * 60 * 60 * 1000 - 60_000L
        )
        completedOnAniList.clear()

        viewModel.evaluateContinueWatchingBadges()

        verify { metaRepository.getMetaFromPrimaryAddon("series", COMPLETED) }
    }

    private fun newViewModel(): HomeViewModel {
        val repository = mockk<WatchProgressRepository>(relaxed = true) {
            every { getAllEpisodeProgress(any()) } returns flowOf(emptyMap())
            every { observeWatchedMovieIds() } returns MutableStateFlow(emptySet())
            coEvery { getWatchedShowEpisodes() } returns mapOf(
                // AniList's episode count of a COMPLETED entry can differ from the addon's meta.
                COMPLETED to (1..12).map { 1 to it }.toSet(),
                WATCHING to setOf(1 to 1)
            )
            coEvery { getShowIdSiblings() } returns emptyMap()
            coEvery { aniListCompletedSeries(any()) } answers {
                firstArg<Collection<String>>().filterTo(linkedSetOf()) { it in completedOnAniList }
            }
        }
        val profileManager = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileReady } returns MutableStateFlow(false)
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val cwEnrichmentCache =
            mockk<com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache>(relaxed = true) {
                every { cacheCleared } returns MutableStateFlow(0)
            }
        val viewModel = HomeViewModel(
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = com.nuvio.tv.domain.model.EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            addonRefreshSignal = AddonRefreshSignal(),
            catalogRepository = mockk(relaxed = true),
            watchProgressRepository = repository,
            aniListBookmark = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership(),
            metaRepository = metaRepository,
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            watchedSeriesStateHolder = holder,
            cwEnrichmentCache = cwEnrichmentCache,
            profileManager = profileManager,
            tvRecommendationManager = mockk(relaxed = true),
            calendarRepository = mockk(relaxed = true) {
                every { premieres } returns flowOf(emptyList())
                every { premiereAccounts } returns flowOf()
            }
        )
        viewModel.startupGracePeriodActive = false
        created += viewModel
        return viewModel
    }

    private companion object {
        const val COMPLETED = "mal:11061"
        const val WATCHING = "mal:5114"
    }
}
