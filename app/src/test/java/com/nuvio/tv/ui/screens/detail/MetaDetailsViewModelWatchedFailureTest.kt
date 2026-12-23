package com.nuvio.tv.ui.screens.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.nuvio.tv.R
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.anilist.FakeAniListOwnership
import com.nuvio.tv.data.local.EpisodeShuffleProfile
import com.nuvio.tv.data.local.EpisodeShuffleStore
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
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A watched mark or unmark that fails says so, and the episodes go back to what is stored. */
@OptIn(ExperimentalCoroutinesApi::class)
class MetaDetailsViewModelWatchedFailureTest {
    private val season1 = (1..12).map { 1 to it }.toSet()
    private val season2 = (1..2).map { 2 to it }.toSet()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a failed season mark shows the error and all 12 episodes stay unwatched`() {
        val screen = Screen()
        screen.failWith = IOException("disk full")

        screen.send(MetaDetailsEvent.OnMarkSeasonWatched(1))

        screen.assertError("disk full")
        screen.assertWatched(emptySet())
    }

    @Test
    fun `a failed season unmark shows the error and every episode stays watched, also after a progress update`() {
        val screen = Screen(stored = season1)
        // The store reports in between, while the unmark is still shown optimistically.
        screen.beforeFailure = { screen.progress.value = mapOf((2 to 1) to unfinished(2, 1)) }
        screen.failWith = IOException("disk full")

        screen.send(MetaDetailsEvent.OnMarkSeasonUnwatched(1))

        screen.assertError("disk full")
        screen.assertWatched(season1)

        screen.progress.value = mapOf((2 to 2) to unfinished(2, 2))

        screen.assertWatched(season1)
    }

    @Test
    fun `failed previous-episodes and previous-seasons marks show the error and stay unwatched`() {
        val video = Video("tt1:1:5", "Episode 5", null, null, season = 1, episode = 5, overview = null)
        listOf(
            MetaDetailsEvent.OnMarkPreviousEpisodesWatched(video),
            MetaDetailsEvent.OnMarkPreviousSeasonsWatched(2)
        ).forEach { event ->
            val screen = Screen()
            screen.failWith = IOException("disk full")

            screen.send(event)

            screen.assertError("disk full")
            screen.assertWatched(emptySet())
        }
    }

    @Test
    fun `an error without a message shows the default text for every batch action`() {
        val video = Video("tt1:1:5", "Episode 5", null, null, season = 1, episode = 5, overview = null)
        listOf(
            emptySet<Pair<Int, Int>>() to MetaDetailsEvent.OnMarkSeasonWatched(1),
            season1 to MetaDetailsEvent.OnMarkSeasonUnwatched(1),
            emptySet<Pair<Int, Int>>() to MetaDetailsEvent.OnMarkPreviousEpisodesWatched(video),
            emptySet<Pair<Int, Int>>() to MetaDetailsEvent.OnMarkPreviousSeasonsWatched(2)
        ).forEach { (stored, event) ->
            val screen = Screen(stored)
            screen.failWith = IOException()

            screen.send(event)

            screen.assertError("Failed to update watched status")
        }
    }

    @Test
    fun `a failed single-episode unmark shows the error and the episode stays watched`() {
        val screen = Screen(stored = season1)
        screen.beforeFailure = { screen.progress.value = mapOf((2 to 1) to unfinished(2, 1)) }
        screen.failWith = IOException()

        screen.send(MetaDetailsEvent.OnToggleEpisodeWatched(screen.video(1, 3)))

        screen.assertError("Failed to update episode watched status")
        screen.assertWatched(season1)
    }

    @Test
    fun `a failed whole-series unmark shows the error and the series stays watched`() {
        val screen = Screen(stored = season1 + season2)
        screen.beforeFailure = { screen.progress.value = mapOf((2 to 1) to unfinished(2, 1)) }
        screen.failWith = IOException("disk full")
        assertTrue(screen.state.isMovieWatched)

        screen.send(MetaDetailsEvent.OnToggleMovieWatched)

        screen.assertError("disk full")
        screen.assertWatched(season1 + season2)
        assertTrue(screen.state.isMovieWatched)
        assertFalse(screen.state.isMovieWatchedPending)
    }

    @Test
    fun `failed single and whole-series marks go back to unwatched when the episode ids say so`() {
        listOf<(Screen) -> MetaDetailsEvent>(
            { MetaDetailsEvent.OnToggleEpisodeWatched(it.video(1, 3)) },
            { MetaDetailsEvent.OnToggleMovieWatched }
        ).forEach { event ->
            // The video id answer wins over a half-saved mark unless the mark is optimistic.
            val screen = Screen(watchedByVideoId = false)
            screen.beforeFailure = { screen.stored.value = setOf(1 to 3) }
            screen.failWith = IOException("disk full")

            screen.send(event(screen))

            screen.assertError("disk full")
            screen.assertWatched(emptySet())
        }
    }

    @Test
    fun `a partly saved season mark shows the episodes that were stored`() {
        val screen = Screen()
        screen.beforeFailure = { screen.stored.value = setOf(1 to 1, 1 to 2) }
        screen.failWith = IOException("disk full")

        screen.send(MetaDetailsEvent.OnMarkSeasonWatched(1))

        screen.assertError("disk full")
        screen.assertWatched(setOf(1 to 1, 1 to 2))
    }

    @Test
    fun `a failed unmark keeps the optimistic mark an earlier action set`() {
        val screen = Screen(watchedByVideoId = false)
        screen.send(MetaDetailsEvent.OnMarkSeasonWatched(1))
        screen.assertWatched(season1)
        screen.failWith = IOException("disk full")
        screen.beforeFailure = { screen.progress.value = mapOf((2 to 1) to unfinished(2, 1)) }

        screen.send(MetaDetailsEvent.OnMarkSeasonUnwatched(1))

        screen.assertError("disk full")
        screen.assertWatched(season1)
    }

    @Test
    fun `after a failure nothing is pending and repeating the action succeeds`() {
        listOf(
            Triple(emptySet(), MetaDetailsEvent.OnMarkSeasonWatched(1), "watched 12"),
            Triple(season1, MetaDetailsEvent.OnMarkSeasonUnwatched(1), "unwatched 12"),
            Triple(emptySet(), MetaDetailsEvent.OnMarkPreviousSeasonsWatched(2), "watched 12")
        ).forEach { (stored, event, success) ->
            val screen = Screen(stored)
            screen.failWith = IOException("disk full")
            screen.send(event)
            screen.assertError("disk full")

            screen.failWith = null
            screen.send(event)

            assertEquals(success, screen.state.userMessage)
            assertFalse(screen.state.userMessageIsError)
            assertEquals(emptySet<String>(), screen.state.episodeWatchedPendingKeys)
            screen.assertWatched(if (stored.isEmpty()) season1 else emptySet())
        }
    }

    @Test
    fun `no success message is shown while the write is still running`() {
        val screen = Screen()
        val gate = CompletableDeferred<Unit>()
        screen.gate = gate

        screen.send(MetaDetailsEvent.OnMarkSeasonWatched(1))

        assertEquals(null, screen.state.userMessage)
        assertEquals(12, screen.state.episodeWatchedPendingKeys.size)

        gate.complete(Unit)

        assertEquals("watched 12", screen.state.userMessage)
        assertEquals(emptySet<String>(), screen.state.episodeWatchedPendingKeys)
    }

    /** The detail screen of a two-season show over a store that can be told to fail. */
    private class Screen(
        stored: Set<Pair<Int, Int>> = emptySet(),
        watchedByVideoId: Boolean? = null
    ) {
        val stored = MutableStateFlow(emptySet<Pair<Int, Int>>())
        val progress = MutableStateFlow(emptyMap<Pair<Int, Int>, WatchProgress>())
        var failWith: Exception? = null
        var beforeFailure: () -> Unit = {}
        var gate: CompletableDeferred<Unit>? = null
        private val videos = (1..12).map { video(1, it) } + (1..2).map { video(2, it) }
        private val viewModel: MetaDetailsViewModel

        val state: MetaDetailsUiState
            get() = viewModel.uiState.value

        init {
            val repository = mockk<WatchProgressRepository>(relaxed = true)
            every { repository.getAllEpisodeProgress(any()) } returns progress
            every { repository.isWatchedByVideoId(any(), any()) } returns watchedByVideoId
            every { repository.continueWatching } returns flowOf(emptyList())
            coEvery { repository.markAsCompleted(any(), any<Boolean>()) } coAnswers {
                val item = firstArg<WatchProgress>()
                write { it + (item.season!! to item.episode!!) }
            }
            coEvery { repository.markAsCompletedBatch(any()) } coAnswers {
                val items = firstArg<List<WatchProgress>>()
                write { old -> old + items.map { it.season!! to it.episode!! } }
            }
            coEvery { repository.removeFromHistory(any(), any(), any(), any()) } coAnswers {
                val key = arg<Int>(2) to arg<Int>(3)
                write { it - key }
            }
            coEvery { repository.removeFromHistoryBatch(any(), any(), any()) } coAnswers {
                val episodes = thirdArg<List<Triple<Int, Int, String?>>>()
                write { old -> old - episodes.map { it.first to it.second }.toSet() }
            }
            val context = mockk<Context>(relaxed = true)
            every { context.getString(R.string.detail_error_update_watched_failed) } returns
                "Failed to update watched status"
            every { context.getString(R.string.detail_error_update_episode_watched_failed) } returns
                "Failed to update episode watched status"
            every { context.getString(R.string.detail_marked_episodes_watched, 12) } returns "watched 12"
            every { context.getString(R.string.detail_marked_episodes_unwatched, 12) } returns "unwatched 12"

            // Every StateFlow the ViewModel reads by value gets a real one (see MetaDetailsViewModelAniListUnmarkTest).
            val profileManager = mockk<ProfileManager>(relaxed = true)
            every { profileManager.activeProfileId } returns MutableStateFlow(1)
            val factory = mockk<ProfileDataStoreFactory>()
            val store = TestPreferencesStore()
            every { factory.get(any(), any()) } returns store
            // A spy, not a mock: its profileId default argument reads a field a mock leaves null.
            val watchedItems = spyk(WatchedItemsPreferences(factory, profileManager))
            every { watchedItems.getWatchedEpisodesForContent(any(), any()) } returns this.stored
            every { watchedItems.getWatchedEpisodesWithTimestamps(any()) } returns flowOf(emptyMap())
            val layoutPreferences = mockk<LayoutPreferenceDataStore>(relaxed = true)
            every { layoutPreferences.preferExternalMetaAddonDetail } returns MutableStateFlow(false)
            val watchProgressSettings = mockk<WatchProgressSettingsDataStore>(relaxed = true)
            every { watchProgressSettings.nextUpFromFurthestEpisode } returns MutableStateFlow(true)
            val metaRepository = mockk<MetaRepository>(relaxed = true)
            every { metaRepository.getMetaFromAllAddons(any(), any(), any()) } returns emptyFlow()
            val shuffleStore = mockk<EpisodeShuffleStore>(relaxed = true)
            every { shuffleStore.profiles } returns flowOf(EpisodeShuffleProfile(1))

            viewModel = MetaDetailsViewModel(
                context = context,
                metaRepository = metaRepository,
                watchProgressRepository = repository,
                watchedItemsPreferences = watchedItems,
                watchProgressSettingsDataStore = watchProgressSettings,
                layoutPreferenceDataStore = layoutPreferences,
                episodeShuffleStore = shuffleStore,
                episodeShuffle = mockk(relaxed = true),
                playerSettingsDataStore = mockk(relaxed = true),
                profileManager = profileManager,
                metaDetailsSessionState = mockk(relaxed = true),
                watchedSeriesStateHolder = WatchedSeriesStateHolder(factory, profileManager),
                aniListOwnership = FakeAniListOwnership(false),
                aniListBookmark = mockk(relaxed = true) {
                    every { state(any()) } returns MutableStateFlow(null)
                },
                savedStateHandle = SavedStateHandle(mapOf("itemId" to "tt1", "itemType" to "series"))
            )
            viewModel.showMetaForTest(meta())
            // After the meta, as on a real load: the series badge is worked out when watched state arrives.
            this.stored.value = stored
            assertWatched(stored)
        }

        private suspend fun write(change: (Set<Pair<Int, Int>>) -> Set<Pair<Int, Int>>) {
            gate?.await()
            failWith?.let {
                beforeFailure()
                throw it
            }
            stored.value = change(stored.value)
        }

        fun send(event: MetaDetailsEvent) = viewModel.onEvent(event)

        fun assertError(message: String) {
            assertEquals(message, state.userMessage)
            assertTrue(state.userMessageIsError)
            assertEquals(emptySet<String>(), state.episodeWatchedPendingKeys)
        }

        fun assertWatched(expected: Set<Pair<Int, Int>>) = assertEquals(expected, state.watchedEpisodes)

        fun video(season: Int, episode: Int) = Video(
            id = "tt1:$season:$episode",
            title = "Episode $episode",
            released = null,
            thumbnail = null,
            season = season,
            episode = episode,
            overview = null
        )

        private fun meta() = Meta(
            id = "tt1",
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
            videos = videos,
            country = null,
            awards = null,
            language = null,
            links = emptyList()
        )
    }

    private fun unfinished(season: Int, episode: Int) = WatchProgress(
        contentId = "tt1",
        contentType = "series",
        name = "Show",
        poster = null,
        backdrop = null,
        logo = null,
        videoId = "tt1:$season:$episode",
        season = season,
        episode = episode,
        episodeTitle = null,
        position = 100L,
        duration = 1_000L,
        lastWatched = 100L
    )
}
