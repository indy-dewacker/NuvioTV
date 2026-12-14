package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.TmdbSettings
import com.nuvio.tv.domain.model.WatchedItem
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * Home catalog rows reconcile series badges against the local watched items. A series AniList
 * reports completed has no local watched items while AniList owns anime reads over Nuvio Sync
 * (ADR-0001), so that reconcile must leave its badge alone (#17).
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AniListCompletedCatalogReconcileTest {

    private val created = mutableListOf<HomeViewModel>()
    private lateinit var tempDir: File
    private lateinit var holder: WatchedSeriesStateHolder

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        tempDir = Files.createTempDirectory("anilist_catalog_reconcile_test").toFile()
        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns tempDir
        }
        val profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
        holder = WatchedSeriesStateHolder(ProfileDataStoreFactory(context), profileManager)
        // Both series hold a badge, the completed one earned from AniList's COMPLETED entry.
        holder.update(setOf(COMPLETED, PARTLY_WATCHED))
    }

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        created.clear()
        Dispatchers.resetMain()
        tempDir.deleteRecursively()
    }

    @Test
    fun `a catalog row keeps the badge of a series AniList reports completed`() {
        val viewModel = newViewModel()
        synchronized(viewModel.cwBadgeEpisodeCache) {
            viewModel.cwBadgeEpisodeCache["series:$COMPLETED"] = setOf(1 to 1, 1 to 2, 1 to 3)
            viewModel.cwBadgeEpisodeCache["series:$PARTLY_WATCHED"] = setOf(1 to 1, 1 to 2)
        }

        viewModel.reconcilePosterStatusObserversPipeline(listOf(seriesRow()))

        val status = viewModel._uiState.value.movieWatchedStatus
        assertEquals(true, status[homeItemStatusKey(COMPLETED, "series")])
        // A local series still goes through the reconcile: one episode of two is not fully watched.
        assertEquals(false, status[homeItemStatusKey(PARTLY_WATCHED, "series")])
        assertEquals(setOf(COMPLETED), holder.fullyWatchedSeriesIds.value)
    }

    private fun newViewModel(): HomeViewModel {
        val repository = mockk<WatchProgressRepository>(relaxed = true) {
            every { getAllEpisodeProgress(any()) } returns flowOf(emptyMap())
            every { observeWatchedMovieIds() } returns MutableStateFlow(emptySet())
            every { activeProviderOwnsCompletedHistoryProjection() } returns false
            // AniList adds no watched items for what it owns; the local series has one episode of two.
            every { watchedItems } returns MutableStateFlow(
                listOf(
                    WatchedItem(
                        contentId = PARTLY_WATCHED,
                        contentType = "series",
                        title = "Local series",
                        season = 1,
                        episode = 1,
                        watchedAt = 1L
                    )
                )
            )
            coEvery { aniListCompletedSeries(any()) } answers {
                firstArg<Collection<String>>().filterTo(linkedSetOf()) { it == COMPLETED }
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
            metaRepository = mockk(relaxed = true),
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

    private fun series(id: String, name: String) = MetaPreview(
        id = id,
        type = ContentType.SERIES,
        name = name,
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        imdbRating = null,
        genres = emptyList()
    )

    private fun seriesRow() = CatalogRow(
        addonId = "anime.addon",
        addonName = "Anime Addon",
        addonBaseUrl = "https://anime.example",
        catalogId = "popular",
        catalogName = "Popular",
        type = ContentType.SERIES,
        items = listOf(series(COMPLETED, "Completed anime"), series(PARTLY_WATCHED, "Local series"))
    )

    private companion object {
        const val COMPLETED = "mal:11061"
        const val PARTLY_WATCHED = "tt0000001"
    }
}
