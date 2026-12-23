package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.screens.detail.AniListUnmarkRequest
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Home's long-press watched toggle and badges, for add-on types other than movie (here "youtube"). */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HomePosterWatchedTest {

    private val created = mutableListOf<HomeViewModel>()

    @Before
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        created.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `marking a youtube video watched from Home stores it as one item of its own type`() {
        val repository = watchProgressRepository(watchedIds = emptySet())
        val viewModel = newViewModel(repository)

        viewModel.togglePosterMovieWatched(youtubeVideo())

        coVerify(timeout = 2_000, exactly = 1) {
            repository.markAsCompleted(
                match<WatchProgress> {
                    it.contentId == VIDEO_ID && it.contentType == "youtube" &&
                        it.season == null && it.episode == null
                },
                any<Boolean>()
            )
        }
    }

    @Test
    fun `marking a finished anime episode watched from Continue Watching hands the AniList-owned item to the repository`() {
        val repository = watchProgressRepository(watchedIds = emptySet())
        val viewModel = newViewModel(repository)
        val progress = WatchProgress(
            contentId = "mal:5114",
            contentType = "series",
            name = "Anime",
            poster = null,
            backdrop = null,
            logo = null,
            videoId = "mal:5114:1:3",
            season = 1,
            episode = 3,
            episodeTitle = null,
            position = 1_300_000L,
            duration = 1_400_000L,
            lastWatched = 100L
        )

        viewModel.onEvent(HomeEvent.OnMarkContinueWatchingWatched(ContinueWatchingItem.InProgress(progress)))

        // The repository routes an AniList-owned id to AniList (WatchProgressRepositoryHistoryRoutingTest);
        // Home must reach it with the mal id and the episode intact and no tracker-specific step in between.
        coVerify(timeout = 2_000, exactly = 1) {
            repository.markAsCompleted(
                match<WatchProgress> { it.contentId == "mal:5114" && it.season == 1 && it.episode == 3 },
                any<Boolean>()
            )
        }
    }

    @Test
    fun `Home marks every episode of a series watched and unmarks them again`() {
        for (id in listOf("mal:5114", "tt0903747")) {
            val repository = watchProgressRepository(watchedIds = emptySet())
            val viewModel = newViewModel(repository, seriesMeta(id))
            val series = youtubeVideo().copy(id = id, type = ContentType.SERIES, rawType = "series")
            val status = { viewModel._uiState.value.movieWatchedStatus[homeItemStatusKey(id, "series")] }

            viewModel.togglePosterSeriesWatched(series)

            coVerify(timeout = 2_000, exactly = 1) {
                repository.markAsCompletedBatch(
                    match { marked -> marked.map { Triple(it.contentId, it.season, it.episode) } == listOf(Triple(id, 1, 1), Triple(id, 1, 2)) }
                )
            }
            awaitNothingPending(viewModel)
            assertEquals(true, status())

            viewModel.togglePosterSeriesWatched(series)

            coVerify(timeout = 2_000, exactly = 1) {
                repository.removeFromHistoryBatch(id, any(), listOf(Triple(1, 1, "$id:1"), Triple(1, 2, "$id:2")))
            }
            awaitNothingPending(viewModel)
            assertEquals(false, status())
        }
    }

    @Test
    fun `Home does not unmark a series whose episodes are AniList's without asking`() {
        val repository = watchProgressRepository(watchedIds = emptySet())
        val viewModel = newViewModel(repository, seriesMeta("tt0903747", episodeIdPrefix = "mal:5114"), aniListConnected = true)
        val series = youtubeVideo().copy(id = "tt0903747", type = ContentType.SERIES, rawType = "series")
        viewModel.togglePosterSeriesWatched(series)
        awaitNothingPending(viewModel)

        viewModel.togglePosterSeriesWatched(series)
        awaitNothingPending(viewModel)

        coVerify(exactly = 0) { repository.removeFromHistoryBatch(any(), any(), any()) }
        val statusKey = homeItemStatusKey(series.id, "series")
        assertEquals(true, viewModel._uiState.value.movieWatchedStatus[statusKey])
        val asked = AniListUnmarkRequest.Title(name = series.name, removesEntry = true)
        assertEquals(asked, viewModel.aniListUnmarkConfirmation.value)

        viewModel.cancelAniListUnmark()
        viewModel.confirmAniListUnmark()
        coVerify(exactly = 0) { repository.removeFromHistoryBatch(any(), any(), any()) }

        viewModel.togglePosterSeriesWatched(series)
        awaitNothingPending(viewModel)
        viewModel.confirmAniListUnmark()
        viewModel.confirmAniListUnmark()
        awaitNothingPending(viewModel)

        coVerify(timeout = 2_000, exactly = 1) { repository.removeFromHistoryBatch(series.id, any(), any()) }
        assertEquals(false, viewModel._uiState.value.movieWatchedStatus[statusKey])
    }

    @Test
    fun `Home marks a movie watched and unmarks a watched one`() {
        for (id in listOf("mal:199", "tt0245429")) {
            val movie = youtubeVideo().copy(id = id, type = ContentType.MOVIE, rawType = "movie")
            val unwatched = watchProgressRepository(watchedIds = emptySet())
            newViewModel(unwatched).togglePosterMovieWatched(movie)
            coVerify(timeout = 2_000, exactly = 1) {
                unwatched.markAsCompleted(match<WatchProgress> { it.contentId == id && it.contentType == "movie" }, any<Boolean>())
            }

            val watched = watchProgressRepository(watchedIds = setOf(id))
            val viewModel = newViewModel(watched)
            viewModel.reconcilePosterStatusObserversPipeline(
                listOf(youtubeRow().copy(type = ContentType.MOVIE, rawType = "movie", items = listOf(movie)))
            )
            viewModel.togglePosterMovieWatched(movie)
            coVerify(timeout = 2_000, exactly = 1) { watched.removeFromHistory(id, any(), any(), any()) }
            coVerify(exactly = 0) { watched.markAsCompleted(any(), any<Boolean>()) }
        }
    }

    @Test
    fun `Home reports a watched youtube video as watched, so its menu offers to unmark it`() {
        val viewModel = newViewModel(watchProgressRepository(watchedIds = setOf(VIDEO_ID)))

        viewModel.reconcilePosterStatusObserversPipeline(listOf(youtubeRow()))

        assertEquals(
            true,
            viewModel._uiState.value.movieWatchedStatus[homeItemStatusKey(VIDEO_ID, "youtube")]
        )
    }

    private fun watchProgressRepository(watchedIds: Set<String>) = mockk<WatchProgressRepository>(relaxed = true) {
        every { getAllEpisodeProgress(any()) } returns flowOf(emptyMap())
        every { observeWatchedMovieIds() } returns MutableStateFlow(watchedIds)
    }

    private fun youtubeVideo() = MetaPreview(
        id = VIDEO_ID,
        type = ContentType.UNKNOWN,
        rawType = "youtube",
        name = "Sample video",
        poster = null,
        posterShape = PosterShape.LANDSCAPE,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        genres = emptyList()
    )

    private fun youtubeRow() = CatalogRow(
        addonId = "youtube.addon",
        addonName = "YouTube Addon",
        addonBaseUrl = "https://youtube.example",
        catalogId = "latest",
        catalogName = "Latest",
        type = ContentType.UNKNOWN,
        rawType = "youtube",
        items = listOf(youtubeVideo())
    )

    private fun awaitNothingPending(viewModel: HomeViewModel) = runBlocking {
        withTimeout(2_000) { viewModel._uiState.first { it.movieWatchedPending.isEmpty() } }
    }

    private fun seriesMeta(id: String, episodeIdPrefix: String = id) = Meta(
        id = id, type = ContentType.SERIES, name = "Show", poster = null, posterShape = PosterShape.POSTER,
        background = null, logo = null, description = null, releaseInfo = null, genres = emptyList(),
        runtime = null, director = emptyList(), cast = emptyList(),
        videos = listOf(1, 2).map { episode ->
            Video(
                id = "$episodeIdPrefix:$episode", title = "Episode $episode", released = null, thumbnail = null,
                season = 1, episode = episode, overview = null
            )
        },
        country = null, awards = null, language = null, links = emptyList()
    )

    private fun newViewModel(
        watchProgressRepository: WatchProgressRepository,
        meta: Meta? = null,
        aniListConnected: Boolean = false
    ): HomeViewModel {
        val profileManager = mockk<com.nuvio.tv.core.profile.ProfileManager>(relaxed = true) {
            every { activeProfileReady } returns MutableStateFlow(false)
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val cwEnrichmentCache =
            mockk<com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache>(relaxed = true) {
                every { cacheCleared } returns MutableStateFlow(0)
            }
        val store = TestPreferencesStore()
        val factory = mockk<ProfileDataStoreFactory> { every { get(any(), any()) } returns store }
        val viewModel = HomeViewModel(
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = com.nuvio.tv.domain.model.EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            addonRefreshSignal = AddonRefreshSignal(),
            catalogRepository = mockk(relaxed = true),
            watchProgressRepository = watchProgressRepository,
            aniListBookmark = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership(aniListConnected),
            metaRepository = mockk(relaxed = true) {
                if (meta != null) {
                    every { getMetaFromPrimaryAddon(any(), meta.id) } returns flowOf(NetworkResult.Success(meta))
                }
            },
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            // Real: its updateWithValidation default argument reads a field a mock leaves null.
            watchedSeriesStateHolder = WatchedSeriesStateHolder(factory, profileManager),
            cwEnrichmentCache = cwEnrichmentCache,
            profileManager = profileManager,
            tvRecommendationManager = mockk(relaxed = true),
            calendarRepository = mockk(relaxed = true) {
                every { premieres } returns kotlinx.coroutines.flow.flowOf(emptyList())
                every { premiereAccounts } returns kotlinx.coroutines.flow.flowOf()
            }
        )
        viewModel.startupGracePeriodActive = false
        created += viewModel
        return viewModel
    }

    private companion object {
        const val VIDEO_ID = "yt_id:abc123"
    }
}
