package com.nuvio.tv.ui.screens.detail

import androidx.lifecycle.SavedStateHandle
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.anilist.AniListOwnership
import com.nuvio.tv.data.anilist.isAniListOwned
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressSource
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.data.simkl.SimklAuthRepository
import com.nuvio.tv.data.simkl.SimklAuthState
import com.nuvio.tv.data.simkl.SimklSyncRepository
import com.nuvio.tv.data.simkl.SimklSyncState
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Drives the detail ViewModel's episode and season unmark for an AniList-owned item: the removal
 * waits for Confirm, Cancel writes nothing, and a double press writes at most one removal.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MetaDetailsViewModelAniListUnmarkTest {
    private val episode3 = video(3)
    private val episode4 = video(4)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `an AniList-owned episode unmark waits, and Confirm removes that episode once`() {
        val (viewModel, repository) = viewModel()

        viewModel.onEvent(MetaDetailsEvent.OnToggleEpisodeWatched(episode3))

        assertEquals(AniListUnmarkRequest.Episode(episode3, 1, 3), viewModel.aniListUnmarkConfirmation.value)
        coVerify(exactly = 0) { repository.removeFromHistory(any(), any(), any(), any()) }

        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)

        coVerify(exactly = 1) { repository.removeFromHistory(PARENT, "kitsu:7442:3", 1, 3) }
        coVerify(exactly = 1) { repository.removeFromHistory(any(), any(), any(), any()) }
        assertNull(viewModel.aniListUnmarkConfirmation.value)
    }

    @Test
    fun `cancelling an episode unmark writes nothing and the episode stays watched`() {
        val (viewModel, repository) = viewModel()

        viewModel.onEvent(MetaDetailsEvent.OnToggleEpisodeWatched(episode3))
        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkCancelled)

        coVerify(exactly = 0) { repository.removeFromHistory(any(), any(), any(), any()) }
        assertNull(viewModel.aniListUnmarkConfirmation.value)
        assertTrue(viewModel.isSeasonFullyWatched(1))
    }

    @Test
    fun `an AniList-owned season unmark waits, and Confirm removes that season's episodes`() {
        val (viewModel, repository) = viewModel()

        viewModel.onEvent(MetaDetailsEvent.OnMarkSeasonUnwatched(1))

        assertEquals(AniListUnmarkRequest.Season(1), viewModel.aniListUnmarkConfirmation.value)
        coVerify(exactly = 0) { repository.removeFromHistoryBatch(any(), any(), any()) }

        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)

        coVerify(exactly = 1) {
            repository.removeFromHistoryBatch(
                PARENT,
                null,
                listOf(Triple(1, 3, "kitsu:7442:3"), Triple(1, 4, "kitsu:7442:4"))
            )
        }
    }

    @Test
    fun `cancelling a season unmark writes nothing and the season stays watched`() {
        val (viewModel, repository) = viewModel()

        viewModel.onEvent(MetaDetailsEvent.OnMarkSeasonUnwatched(1))
        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkCancelled)

        coVerify(exactly = 0) { repository.removeFromHistoryBatch(any(), any(), any()) }
        assertTrue(viewModel.isSeasonFullyWatched(1))
    }

    @Test
    fun `two quick unmark presses and a Confirm write at most one removal`() {
        val (viewModel, repository) = viewModel()

        viewModel.onEvent(MetaDetailsEvent.OnToggleEpisodeWatched(episode3))
        viewModel.onEvent(MetaDetailsEvent.OnToggleEpisodeWatched(episode3))
        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)
        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)

        coVerify(exactly = 1) { repository.removeFromHistory(any(), any(), any(), any()) }

        val (seasonViewModel, seasonRepository) = viewModel()
        seasonViewModel.onEvent(MetaDetailsEvent.OnMarkSeasonUnwatched(1))
        seasonViewModel.onEvent(MetaDetailsEvent.OnMarkSeasonUnwatched(1))
        seasonViewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)
        seasonViewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)

        coVerify(exactly = 1) { seasonRepository.removeFromHistoryBatch(any(), any(), any()) }
    }

    @Test
    fun `with the toggle off an episode unmark is written at once without a confirmation`() {
        val (viewModel, repository) = viewModel(useAniListForAnime = false)

        viewModel.onEvent(MetaDetailsEvent.OnToggleEpisodeWatched(episode3))

        assertNull(viewModel.aniListUnmarkConfirmation.value)
        coVerify(exactly = 1) { repository.removeFromHistory(PARENT, "kitsu:7442:3", 1, 3) }
    }

    private fun viewModel(useAniListForAnime: Boolean = true): Pair<MetaDetailsViewModel, WatchProgressRepository> {
        val profileManager = mockk<ProfileManager>(relaxed = true)
        every { profileManager.activeProfileId } returns MutableStateFlow(1)
        val store = TestPreferencesStore()
        val factory = mockk<ProfileDataStoreFactory>()
        every { factory.get(any(), any()) } returns store
        val repository = mockk<WatchProgressRepository>(relaxed = true)
        every { repository.getAllEpisodeProgress(any()) } returns flowOf(
            mapOf((1 to 3) to completed(3), (1 to 4) to completed(4))
        )
        every { repository.isWatchedByVideoId(any(), any()) } returns null
        val backgroundTrailer = mockk<com.nuvio.tv.core.player.BackgroundTrailerController>(relaxed = true)
        every { backgroundTrailer.pendingTransfer(any()) } returns null
        val trailerPool = mockk<com.nuvio.tv.core.player.TrailerPlayerPool>(relaxed = true)
        every { trailerPool.peekHandoff(any()) } returns null
        // A relaxed mock's generic StateFlow.value is an erased Object, so every StateFlow the
        // ViewModel reads by value gets a real one; otherwise init throws on Dispatchers.Main and the
        // next coroutine test in the JVM fails with UncaughtExceptionsBeforeTest.
        val simklSyncRepository = mockk<SimklSyncRepository>(relaxed = true)
        every { simklSyncRepository.state } returns MutableStateFlow(SimklSyncState())
        val simklAuthRepository = mockk<SimklAuthRepository>(relaxed = true)
        every { simklAuthRepository.state } returns MutableStateFlow(SimklAuthState())
        val traktSettingsDataStore = mockk<TraktSettingsDataStore>(relaxed = true)
        every { traktSettingsDataStore.watchProgressSource } returns MutableStateFlow(WatchProgressSource.TRAKT)
        // A real holder: its updateWithValidation default argument reads a field a mock leaves null.
        val watchedSeriesStateHolder = WatchedSeriesStateHolder(factory, profileManager)
        // loadMeta reads these with first(), which throws on a relaxed mock's empty flow.
        val mdbListSettingsDataStore = mockk<MDBListSettingsDataStore>(relaxed = true)
        every { mdbListSettingsDataStore.settings } returns flowOf(MDBListSettings())
        val layoutPreferenceDataStore = mockk<LayoutPreferenceDataStore>(relaxed = true)
        every { layoutPreferenceDataStore.preferExternalMetaAddonDetail } returns MutableStateFlow(false)
        val metaRepository = mockk<MetaRepository>(relaxed = true)
        every { metaRepository.getMetaFromAllAddons(any(), any(), any()) } returns emptyFlow()

        val viewModel = MetaDetailsViewModel(
            context = mockk(relaxed = true),
            metaRepository = metaRepository,
            tmdbSettingsDataStore = mockk(relaxed = true),
            tmdbService = mockk(relaxed = true),
            tmdbMetadataService = mockk(relaxed = true),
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
            traktAuthDataStore = mockk(relaxed = true),
            traktCommentsService = mockk(relaxed = true),
            traktRelatedService = mockk(relaxed = true),
            traktSettingsDataStore = traktSettingsDataStore,
            watchProgressSettingsDataStore = mockk(relaxed = true),
            simklRelatedService = mockk(relaxed = true),
            simklAuthRepository = simklAuthRepository,
            layoutPreferenceDataStore = layoutPreferenceDataStore,
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            profileManager = profileManager,
            metaDetailsSessionState = mockk(relaxed = true),
            watchedSeriesStateHolder = watchedSeriesStateHolder,
            posterOptions = mockk(relaxed = true),
            simklSyncRepository = simklSyncRepository,
            simklTrackingHistoryWriter = mockk(relaxed = true),
            aniListOwnership = RuleOwnership(useAniListForAnime),
            savedStateHandle = SavedStateHandle(mapOf("itemId" to PARENT, "itemType" to "series"))
        )
        viewModel.showMetaForTest(meta())
        assertTrue("the fixture must start with season 1 watched", viewModel.isSeasonFullyWatched(1))
        return viewModel to repository
    }

    private class RuleOwnership(private val useAniListForAnime: Boolean) : AniListOwnership {
        private val state = AniListAuthState.Connected(42, "neo", 2_000_000_000_000L)
        override fun ownsWrite(media: TrackingMediaReference) = isAniListOwned(media.ids, state, useAniListForAnime)
        override val readRoutingActive: StateFlow<Boolean> = MutableStateFlow(false)
        override fun isAniListContentId(contentId: String?) = error("unused")
    }

    private fun meta() = Meta(
        id = PARENT,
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
        videos = listOf(episode3, episode4),
        country = null,
        awards = null,
        language = null,
        links = emptyList()
    )

    private fun video(episode: Int) = Video(
        id = "kitsu:7442:$episode",
        title = "Episode $episode",
        released = null,
        thumbnail = null,
        season = 1,
        episode = episode,
        overview = null
    )

    private fun completed(episode: Int) = WatchProgress(
        contentId = PARENT,
        contentType = "series",
        name = "Show",
        poster = null,
        backdrop = null,
        logo = null,
        videoId = "kitsu:7442:$episode",
        season = 1,
        episode = episode,
        episodeTitle = null,
        position = 1_000L,
        duration = 1_000L,
        lastWatched = 100L
    )

    private companion object {
        const val PARENT = "mal:16498"
    }
}
