package com.nuvio.tv.ui.screens.detail

import androidx.lifecycle.SavedStateHandle
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.data.anilist.AniListBookmark
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.anilist.AniListOwnership
import com.nuvio.tv.data.anilist.BookmarkState
import com.nuvio.tv.data.anilist.isAniListOwned
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchProgressSettingsDataStore
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.ContentType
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Drives the detail ViewModel's episode, season and hero unmark for an AniList-owned item: the removal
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
    fun `unmarking a watched series from the hero waits when its episodes are on AniList, and Confirm removes it once`() {
        val (viewModel, repository) = imdbSeriesViewModel(episodes = listOf(1, 2))

        viewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)
        viewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)

        assertEquals(AniListUnmarkRequest.Title("Show", removesEntry = true), viewModel.aniListUnmarkConfirmation.value)
        repository.verifyNothingWritten()

        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)
        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)

        assertNull(viewModel.aniListUnmarkConfirmation.value)
        coVerify(exactly = 1) {
            repository.removeFromHistoryBatch(
                "tt0903747",
                null,
                listOf(Triple(1, 1, "mal:16498:1"), Triple(1, 2, "mal:16498:2"))
            )
        }
        coVerify(exactly = 1) { repository.removeFromHistoryBatch(any(), any(), any()) }
    }

    @Test
    fun `cancelling a series unmark writes nothing and the series stays watched`() {
        val (viewModel, repository) = imdbSeriesViewModel()

        viewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)
        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkCancelled)

        assertNull(viewModel.aniListUnmarkConfirmation.value)
        repository.verifyNothingWritten()
        assertTrue(viewModel.isSeasonFullyWatched(1))
        // Still watched, so the next press asks to unmark again instead of marking.
        viewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)
        assertEquals(AniListUnmarkRequest.Title("Show", removesEntry = false), viewModel.aniListUnmarkConfirmation.value)
        repository.verifyNothingWritten()
    }

    @Test
    fun `a series that is no longer watched when confirmed is left alone`() {
        val progress = MutableStateFlow(emptyMap<Pair<Int, Int>, WatchProgress>())
        val (viewModel, repository) = imdbSeriesViewModel(progress = progress)
        viewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)

        progress.value = emptyMap()
        viewModel.onEvent(MetaDetailsEvent.OnAniListUnmarkConfirmed)

        repository.verifyNothingWritten()
    }

    @Test
    fun `an episode id that names the AniList entry holds the series unmark too`() {
        val (viewModel, repository) = imdbSeriesViewModel()

        viewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)

        assertEquals(AniListUnmarkRequest.Title("Show", removesEntry = false), viewModel.aniListUnmarkConfirmation.value)
        repository.verifyNothingWritten()
    }

    @Test
    fun `a series AniList does not own unmarks at once`() {
        val (viewModel, repository) = viewModel(parent = "tt0903747")

        viewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)

        assertNull(viewModel.aniListUnmarkConfirmation.value)
        coVerify(exactly = 1) {
            repository.removeFromHistoryBatch(
                "tt0903747",
                null,
                listOf(Triple(1, 3, "kitsu:7442:3"), Triple(1, 4, "kitsu:7442:4"))
            )
        }
    }

    @Test
    fun `a movie without a bookmark marks and unmarks at once`() {
        val (watchedViewModel, watchedRepository) = movieViewModel(parent = "tt0245429")
        watchedViewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)
        assertNull(watchedViewModel.aniListUnmarkConfirmation.value)
        coVerify(exactly = 1) { watchedRepository.removeFromHistory("tt0245429", null, null, null) }

        val (unwatchedViewModel, unwatchedRepository) = movieViewModel(parent = "tt0245429", watched = false)
        unwatchedViewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)
        assertNull(unwatchedViewModel.aniListUnmarkConfirmation.value)
        coVerify(exactly = 1) {
            unwatchedRepository.markAsCompleted(match { it.contentId == "tt0245429" }, any<Boolean>())
        }
    }

    @Test
    fun `with AniList disconnected, an anime series and movie unmark at once`() {
        val (seriesViewModel, seriesRepository) = viewModel(account = AniListAuthState.Disconnected)
        seriesViewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)
        coVerify(exactly = 1) {
            seriesRepository.removeFromHistoryBatch(
                PARENT,
                null,
                listOf(Triple(1, 3, "kitsu:7442:3"), Triple(1, 4, "kitsu:7442:4"))
            )
        }

        val (movieViewModel, movieRepository) = movieViewModel(parent = PARENT, account = AniListAuthState.Disconnected)
        movieViewModel.onEvent(MetaDetailsEvent.OnToggleMovieWatched)
        coVerify(exactly = 1) { movieRepository.removeFromHistory(PARENT, null, null, null) }
    }

    private fun WatchProgressRepository.verifyNothingWritten() {
        coVerify(exactly = 0) { removeFromHistory(any(), any(), any(), any()) }
        coVerify(exactly = 0) { removeFromHistoryBatch(any(), any(), any()) }
        coVerify(exactly = 0) { markAsCompleted(any(), any<Boolean>()) }
        coVerify(exactly = 0) { markAsCompletedBatch(any()) }
    }

    @Test
    fun `the bookmark follows what AniList reports for the title`() {
        val bookmark = FakeBookmark(BookmarkState(CardListStatus.PLANNING, removalLosesData = false))
        val (viewModel, _) = viewModel(bookmark)

        assertEquals(BookmarkState(CardListStatus.PLANNING, false), viewModel.bookmark.value)
        assertEquals(listOf(PARENT), bookmark.asked)

        bookmark.current.value = null

        assertNull(viewModel.bookmark.value)
    }

    @Test
    fun `a title with a bookmark has no watched button, also while its state loads`() {
        val bookmark = FakeBookmark(initial = null, offered = true)
        val (viewModel, _) = viewModel(bookmark)
        val series = viewModel.uiState.value.meta!!
        val movie = meta(PARENT).copy(type = ContentType.MOVIE, videos = emptyList())

        assertNull(viewModel.bookmark.value)
        assertFalse(showsWatchedButton(series, viewModel.bookmarkOffered.value))
        assertFalse(showsWatchedButton(movie, viewModel.bookmarkOffered.value))

        // AniList is disconnected.
        bookmark.isOffered.value = false

        assertTrue(showsWatchedButton(series, viewModel.bookmarkOffered.value))
        assertTrue(showsWatchedButton(movie, viewModel.bookmarkOffered.value))
    }

    @Test
    fun `the watched button stays hidden until it is known whether the title has a bookmark`() {
        val bookmark = FakeBookmark(initial = null, offered = null)
        val (viewModel, _) = viewModel(bookmark)
        val series = viewModel.uiState.value.meta!!

        assertFalse(showsWatchedButton(series, viewModel.bookmarkOffered.value))

        bookmark.isOffered.value = false

        assertTrue(showsWatchedButton(series, viewModel.bookmarkOffered.value))
    }

    @Test
    fun `picking a status calls setStatus once with it`() {
        val bookmark = FakeBookmark(BookmarkState(null, removalLosesData = false))
        val (viewModel, _) = viewModel(bookmark)

        viewModel.onEvent(MetaDetailsEvent.OnBookmarkStatusPicked(CardListStatus.PAUSED))

        assertEquals(listOf(Triple(PARENT, CardListStatus.PAUSED, false)), bookmark.picks)
        assertEquals(emptyList<String>(), bookmark.removals)
    }

    @Test
    fun `choosing remove calls remove once`() {
        val bookmark = FakeBookmark(BookmarkState(CardListStatus.PAUSED, removalLosesData = true))
        val (viewModel, _) = viewModel(bookmark)

        viewModel.onEvent(MetaDetailsEvent.OnBookmarkRemoved)

        assertEquals(listOf(PARENT), bookmark.removals)
        assertEquals(emptyList<Triple<String, CardListStatus, Boolean>>(), bookmark.picks)
    }

    /** [offered] null: not known yet. */
    private class FakeBookmark(initial: BookmarkState?, offered: Boolean? = initial != null) : AniListBookmark {
        val isOffered = MutableStateFlow(offered)
        val current = MutableStateFlow(initial)
        val asked = mutableListOf<String>()
        val picks = mutableListOf<Triple<String, CardListStatus, Boolean>>()
        val removals = mutableListOf<String>()

        override fun offered(contentId: String) = isOffered.filterNotNull()
        override fun state(contentId: String) = current.also { asked += contentId }
        override fun setStatus(contentId: String, status: CardListStatus, isMovie: Boolean) {
            picks += Triple(contentId, status, isMovie)
        }
        override fun remove(contentId: String) {
            removals += contentId
        }
    }

    /** A series without a bookmark whose episodes AniList tracks. */
    private fun imdbSeriesViewModel(
        episodes: List<Int> = listOf(3, 4),
        progress: MutableStateFlow<Map<Pair<Int, Int>, WatchProgress>> = MutableStateFlow(emptyMap())
    ) = viewModel(parent = "tt0903747", episodes = episodes, videoId = { "mal:16498:$it" }, progress = progress)

    private fun viewModel(
        bookmark: AniListBookmark = FakeBookmark(null),
        parent: String = PARENT,
        episodes: List<Int> = listOf(3, 4),
        videoId: (Int) -> String = { "kitsu:7442:$it" },
        progress: MutableStateFlow<Map<Pair<Int, Int>, WatchProgress>> = MutableStateFlow(emptyMap()),
        account: AniListAuthState = connected
    ): Pair<MetaDetailsViewModel, WatchProgressRepository> {
        val repository = mockk<WatchProgressRepository>(relaxed = true)
        every { repository.getAllEpisodeProgress(any()) } returns progress
        every { repository.isWatchedByVideoId(any(), any()) } returns null
        val viewModel = buildViewModel(repository, bookmark, parent, "series", account)
        viewModel.showMetaForTest(
            meta(parent).copy(videos = episodes.map { video(it).copy(id = videoId(it)) })
        )
        // After the meta, as on a real load: the series badge is worked out when progress arrives.
        progress.value = episodes.associate { (1 to it) to completed(it) }
        assertTrue("the fixture must start with season 1 watched", viewModel.isSeasonFullyWatched(1))
        return viewModel to repository
    }

    private fun movieViewModel(
        parent: String = PARENT,
        watched: Boolean = true,
        account: AniListAuthState = connected
    ): Pair<MetaDetailsViewModel, WatchProgressRepository> {
        val repository = mockk<WatchProgressRepository>(relaxed = true)
        every { repository.isWatched(any(), any(), any(), any()) } returns MutableStateFlow(watched)
        every { repository.getProgress(any()) } returns MutableStateFlow(null)
        val viewModel = buildViewModel(repository, FakeBookmark(null), parent, "movie", account)
        viewModel.showMetaForTest(
            meta(parent).copy(type = ContentType.MOVIE, name = "Film", videos = emptyList())
        )
        return viewModel to repository
    }

    private fun buildViewModel(
        repository: WatchProgressRepository,
        bookmark: AniListBookmark,
        parent: String,
        itemType: String,
        account: AniListAuthState
    ): MetaDetailsViewModel {
        val profileManager = mockk<ProfileManager>(relaxed = true)
        every { profileManager.activeProfileId } returns MutableStateFlow(1)
        val store = TestPreferencesStore()
        val factory = mockk<ProfileDataStoreFactory>()
        every { factory.get(any(), any()) } returns store
        // A relaxed mock's generic StateFlow.value is an erased Object, so every StateFlow the
        // ViewModel reads by value gets a real one; otherwise init throws on Dispatchers.Main and the
        // next coroutine test in the JVM fails with UncaughtExceptionsBeforeTest.
        // A real holder: its updateWithValidation default argument reads a field a mock leaves null.
        val watchedSeriesStateHolder = WatchedSeriesStateHolder(factory, profileManager)
        // loadMeta and computeNextToWatch read these with first(), which throws on a relaxed mock's empty flow.
        val layoutPreferenceDataStore = mockk<LayoutPreferenceDataStore>(relaxed = true)
        every { layoutPreferenceDataStore.preferExternalMetaAddonDetail } returns MutableStateFlow(false)
        val watchProgressSettings = mockk<WatchProgressSettingsDataStore>(relaxed = true)
        every { watchProgressSettings.nextUpFromFurthestEpisode } returns MutableStateFlow(true)
        val metaRepository = mockk<MetaRepository>(relaxed = true)
        every { metaRepository.getMetaFromAllAddons(any(), any(), any()) } returns emptyFlow()

        return MetaDetailsViewModel(
            context = mockk(relaxed = true),
            metaRepository = metaRepository,
            watchProgressRepository = repository,
            watchedItemsPreferences = WatchedItemsPreferences(factory, profileManager),
            watchProgressSettingsDataStore = watchProgressSettings,
            layoutPreferenceDataStore = layoutPreferenceDataStore,
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            profileManager = profileManager,
            metaDetailsSessionState = mockk(relaxed = true),
            watchedSeriesStateHolder = watchedSeriesStateHolder,
            aniListOwnership = RuleOwnership(account),
            aniListBookmark = bookmark,
            savedStateHandle = SavedStateHandle(mapOf("itemId" to parent, "itemType" to itemType))
        )
    }

    private class RuleOwnership(private val state: AniListAuthState) : AniListOwnership {
        override fun ownsWrite(media: TrackingMediaReference) = isAniListOwned(media.ids, state)
        override val readRoutingActive: StateFlow<Boolean> = MutableStateFlow(false)
        override fun isAniListContentId(contentId: String?) = error("unused")
    }

    private fun meta(id: String) = Meta(
        id = id,
        type = ContentType.SERIES,
        name = "Show",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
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
        val connected = AniListAuthState.Connected(42, "neo", 2_000_000_000_000L)
    }
}
