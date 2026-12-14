package com.nuvio.tv.ui.screens.detail

import androidx.lifecycle.SavedStateHandle
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tmdb.TmdbMetadataService
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.anilist.AniListOwnership
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressSource
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.data.simkl.SimklSyncRepository
import com.nuvio.tv.data.simkl.SimklSyncState
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.TmdbSettings
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The details screen's More like this loads from TMDB alone, and an empty answer leaves no section. */
@OptIn(ExperimentalCoroutinesApi::class)
class MetaDetailsViewModelMoreLikeThisTest {
    private val tmdbService = mockk<TmdbService>(relaxed = true)
    private val tmdbMetadataService = mockk<TmdbMetadataService>(relaxed = true)
    private val tmdbSettingsDataStore = mockk<TmdbSettingsDataStore>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { tmdbSettingsDataStore.settings } returns MutableStateFlow(TmdbSettings(enabled = true, useMoreLikeThis = true))
        coEvery { tmdbService.ensureTmdbId(any(), any(), any()) } returns "603"
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `More like this is the TMDB result, and a later empty TMDB answer clears it`() {
        val viewModel = viewModel()
        var tmdbAnswer = listOf(preview("tt1"), preview("tt2"))
        coEvery { tmdbMetadataService.fetchMoreLikeThis("603", ContentType.SERIES, "en", any()) } answers { tmdbAnswer }

        viewModel.loadMoreLikeThisForTest(META)

        assertEquals(listOf("tt1", "tt2"), viewModel.moreLikeThisForTest.map { it.id })
        coVerify(exactly = 1) { tmdbMetadataService.fetchMoreLikeThis("603", ContentType.SERIES, "en", any()) }

        tmdbAnswer = emptyList()

        viewModel.loadMoreLikeThisForTest(META)

        coVerify(exactly = 2) { tmdbMetadataService.fetchMoreLikeThis("603", ContentType.SERIES, "en", any()) }
        assertEquals(emptyList<MetaPreview>(), viewModel.moreLikeThisForTest)
    }

    @Test
    fun `no TMDB id leaves More like this empty without asking TMDB for recommendations`() {
        val viewModel = viewModel()
        coEvery { tmdbService.ensureTmdbId(any(), any(), any()) } returns null

        viewModel.loadMoreLikeThisForTest(META)

        assertEquals(emptyList<MetaPreview>(), viewModel.moreLikeThisForTest)
        coVerify(exactly = 0) { tmdbMetadataService.fetchMoreLikeThis(any(), any(), any(), any()) }
    }

    private fun viewModel(): MetaDetailsViewModel {
        val profileManager = mockk<ProfileManager>(relaxed = true)
        every { profileManager.activeProfileId } returns MutableStateFlow(1)
        val factory = mockk<ProfileDataStoreFactory>()
        every { factory.get(any(), any()) } returns TestPreferencesStore()
        val repository = mockk<WatchProgressRepository>(relaxed = true)
        every { repository.getAllEpisodeProgress(any()) } returns flowOf(emptyMap())
        every { repository.isWatchedByVideoId(any(), any()) } returns null
        val backgroundTrailer = mockk<com.nuvio.tv.core.player.BackgroundTrailerController>(relaxed = true)
        every { backgroundTrailer.pendingTransfer(any()) } returns null
        val trailerPool = mockk<com.nuvio.tv.core.player.TrailerPlayerPool>(relaxed = true)
        every { trailerPool.peekHandoff(any()) } returns null
        val simklSyncRepository = mockk<SimklSyncRepository>(relaxed = true)
        every { simklSyncRepository.state } returns MutableStateFlow(SimklSyncState())
        val traktSettingsDataStore = mockk<TraktSettingsDataStore>(relaxed = true)
        every { traktSettingsDataStore.watchProgressSource } returns MutableStateFlow(WatchProgressSource.TRAKT)
        val mdbListSettingsDataStore = mockk<MDBListSettingsDataStore>(relaxed = true)
        every { mdbListSettingsDataStore.settings } returns flowOf(MDBListSettings())
        val layoutPreferenceDataStore = mockk<LayoutPreferenceDataStore>(relaxed = true)
        every { layoutPreferenceDataStore.preferExternalMetaAddonDetail } returns MutableStateFlow(false)
        every { layoutPreferenceDataStore.hideUnreleasedContent } returns flowOf(false)
        every { layoutPreferenceDataStore.customPosterUrlPattern } returns flowOf("")
        every { layoutPreferenceDataStore.customPosterEnabledScreens } returns flowOf(emptySet())
        val metaRepository = mockk<MetaRepository>(relaxed = true)
        every { metaRepository.getMetaFromAllAddons(any(), any(), any()) } returns emptyFlow()

        val viewModel = MetaDetailsViewModel(
            context = mockk(relaxed = true),
            metaRepository = metaRepository,
            tmdbSettingsDataStore = tmdbSettingsDataStore,
            tmdbService = tmdbService,
            tmdbMetadataService = tmdbMetadataService,
            imdbEpisodeRatingsRepository = mockk(relaxed = true),
            mdbListRepository = mockk(relaxed = true),
            mdbListSettingsDataStore = mdbListSettingsDataStore,
            libraryRepository = mockk(relaxed = true),
            watchProgressRepository = repository,
            watchedItemsPreferences = WatchedItemsPreferences(factory, profileManager),
            trailerService = mockk(relaxed = true),
            trailerSettingsDataStore = mockk(relaxed = true),
            trailerPlayerPool = trailerPool,
            backgroundTrailerController = backgroundTrailer,
            traktSettingsDataStore = traktSettingsDataStore,
            layoutPreferenceDataStore = layoutPreferenceDataStore,
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            profileManager = profileManager,
            metaDetailsSessionState = mockk(relaxed = true),
            watchedSeriesStateHolder = WatchedSeriesStateHolder(factory, profileManager),
            posterOptions = mockk(relaxed = true),
            simklSyncRepository = simklSyncRepository,
            simklTrackingHistoryWriter = mockk(relaxed = true),
            aniListOwnership = mockk<AniListOwnership>(relaxed = true),
            savedStateHandle = SavedStateHandle(mapOf("itemId" to META.id, "itemType" to "series"))
        )
        viewModel.showMetaForTest(META)
        return viewModel
    }

    private fun preview(id: String) = MetaPreview(
        id = id,
        type = ContentType.SERIES,
        name = id,
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        imdbRating = null,
        genres = emptyList()
    )

    private companion object {
        val META = Meta(
            id = "tt0000001",
            type = ContentType.SERIES,
            name = "Show",
            poster = null,
            posterShape = PosterShape.POSTER,
            background = null,
            logo = null,
            description = null,
            releaseInfo = null,
            imdbRating = null,
            genres = emptyList(),
            runtime = null,
            director = emptyList(),
            cast = emptyList(),
            videos = emptyList(),
            country = null,
            awards = null,
            language = null,
            links = emptyList()
        )
    }
}
