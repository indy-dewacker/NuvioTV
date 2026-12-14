package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.TmdbSettings
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.nio.file.Files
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
    private lateinit var tempDir: File
    private lateinit var factory: ProfileDataStoreFactory
    private lateinit var holder: WatchedSeriesStateHolder
    private val completedOnAniList = mutableSetOf(COMPLETED)
    private val metaRepository = mockk<MetaRepository> {
        every { getMetaFromPrimaryAddon(any(), any()) } returns flowOf(NetworkResult.Error("no meta"))
        every { getMetaFromAllAddons(any(), any()) } returns flowOf(NetworkResult.Error("no meta"))
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        tempDir = Files.createTempDirectory("anilist_completed_badge_meta_test").toFile()
        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns tempDir
        }
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
        factory = ProfileDataStoreFactory(context)
        holder = WatchedSeriesStateHolder(factory, profileManager)
    }

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        created.clear()
        Dispatchers.resetMain()
        // The holder persists in the background: an edit queued on its store runs after its writes,
        // so the directory is not deleted under one.
        runBlocking { factory.get(1, "watched_series_cache").edit { } }
        tempDir.deleteRecursively()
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
            startupSyncService = mockk(relaxed = true),
            catalogRepository = mockk(relaxed = true),
            watchProgressRepository = repository,
            libraryRepository = mockk(relaxed = true),
            metaRepository = metaRepository,
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            tmdbSettingsDataStore = mockk(relaxed = true),
            mdbListSettingsDataStore = mockk(relaxed = true),
            traktSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            authSessionNoticeDataStore = mockk(relaxed = true),
            tmdbService = mockk(relaxed = true),
            tmdbMetadataService = mockk(relaxed = true),
            mdbListRepository = mockk(relaxed = true),
            imdbEpisodeRatingsRepository = mockk(relaxed = true),
            trailerService = mockk(relaxed = true),
            watchedSeriesStateHolder = holder,
            cwEnrichmentCache = cwEnrichmentCache,
            profileManager = profileManager,
            tvRecommendationManager = mockk(relaxed = true),
            simklSyncRepository = mockk(relaxed = true),
            simklRewatchWriter = mockk(relaxed = true),
            serverCatalog = mockk(relaxed = true),
            calendarRepository = mockk(relaxed = true) {
                every { premieres } returns flowOf(emptyList())
                every { premiereRefreshIds } returns flowOf(emptySet())
            },
            trailerPlayerPool = mockk(relaxed = true),
            backgroundTrailerController = mockk(relaxed = true)
        )
        viewModel.startupGracePeriodActive = false
        viewModel.currentTmdbSettings = TmdbSettings(enabled = false)
        created += viewModel
        return viewModel
    }

    private companion object {
        const val COMPLETED = "mal:11061"
        const val WATCHING = "mal:5114"
    }
}
