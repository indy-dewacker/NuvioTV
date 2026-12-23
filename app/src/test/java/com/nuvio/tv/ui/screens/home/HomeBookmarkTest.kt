package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.data.anilist.AniListBookmark
import com.nuvio.tv.data.anilist.BookmarkState
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.components.bookmarkMenuLabel
import com.nuvio.tv.ui.components.bookmarkPickerStatuses
import com.nuvio.tv.ui.components.bookmarkStatusToWrite
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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

/** Home's long-press AniList bookmark: the menu label, the picker's rows and what a pick writes (#208). */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HomeBookmarkTest {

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
    fun `the menu offers to add an unlisted title and to change a listed one`() {
        assertEquals(R.string.bookmark_add, bookmarkMenuLabel(BookmarkState(null, false)))
        assertEquals(R.string.bookmark_change, bookmarkMenuLabel(BookmarkState(CardListStatus.WATCHING, true)))
    }

    @Test
    fun `the menu has no bookmark button for a title AniList cannot track`() {
        assertNull(bookmarkMenuLabel(null))
    }

    @Test
    fun `a Watching title is not offered Rewatching`() {
        assertEquals(
            listOf(
                CardListStatus.WATCHING,
                CardListStatus.PLANNING,
                CardListStatus.COMPLETED,
                CardListStatus.PAUSED,
                CardListStatus.DROPPED
            ),
            bookmarkPickerStatuses(CardListStatus.WATCHING)
        )
    }

    @Test
    fun `Rewatching is offered on a Completed and on a Rewatching title only`() {
        val withRewatching = listOf(
            CardListStatus.WATCHING,
            CardListStatus.PLANNING,
            CardListStatus.COMPLETED,
            CardListStatus.PAUSED,
            CardListStatus.DROPPED,
            CardListStatus.REWATCHING
        )
        assertEquals(withRewatching, bookmarkPickerStatuses(CardListStatus.COMPLETED))
        assertEquals(withRewatching, bookmarkPickerStatuses(CardListStatus.REWATCHING))
        listOf(null, CardListStatus.PLANNING, CardListStatus.PAUSED, CardListStatus.DROPPED).forEach { current ->
            assertFalse(CardListStatus.REWATCHING in bookmarkPickerStatuses(current))
        }
    }

    @Test
    fun `picking the status that is already set writes nothing`() {
        assertNull(bookmarkStatusToWrite(current = CardListStatus.PAUSED, picked = CardListStatus.PAUSED))
        assertEquals(
            CardListStatus.DROPPED,
            bookmarkStatusToWrite(current = CardListStatus.PAUSED, picked = CardListStatus.DROPPED)
        )
        assertEquals(
            CardListStatus.PLANNING,
            bookmarkStatusToWrite(current = null, picked = CardListStatus.PLANNING)
        )
    }

    @Test
    fun `picking Completed again still goes through, to clear a position saved since`() {
        assertEquals(
            CardListStatus.COMPLETED,
            bookmarkStatusToWrite(current = CardListStatus.COMPLETED, picked = CardListStatus.COMPLETED)
        )
    }

    @Test
    fun `Home knows which titles have a bookmark before their state is read`() = runBlocking {
        val viewModel = newViewModel(FakeBookmark(mapOf("mal:21" to null)))

        assertEquals(true, viewModel.bookmarkOffered("mal:21").first())
        assertEquals(false, viewModel.bookmarkOffered("tt0388629").first())
    }

    @Test
    fun `Home reads the bookmark state of the long-pressed title`() = runBlocking {
        val bookmark = FakeBookmark(mapOf("mal:21" to BookmarkState(CardListStatus.WATCHING, true)))
        val viewModel = newViewModel(bookmark)

        assertEquals(BookmarkState(CardListStatus.WATCHING, true), viewModel.bookmarkState("mal:21").first())
        assertNull(viewModel.bookmarkState("tt0388629").first())
    }

    @Test
    fun `a pick on Home is sent once, with the title's kind`() {
        val bookmark = FakeBookmark()
        val viewModel = newViewModel(bookmark)

        viewModel.setBookmarkStatus(preview("mal:21", "series"), CardListStatus.PLANNING)
        viewModel.setBookmarkStatus(preview("mal:199", "movie"), CardListStatus.COMPLETED)

        assertEquals(
            listOf(
                Triple("mal:21", CardListStatus.PLANNING, false),
                Triple("mal:199", CardListStatus.COMPLETED, true)
            ),
            bookmark.picks
        )
    }

    @Test
    fun `removing from Home deletes that title's entry`() {
        val bookmark = FakeBookmark()

        newViewModel(bookmark).removeBookmark("mal:21")

        assertEquals(listOf("mal:21"), bookmark.removals)
    }

    private class FakeBookmark(private val states: Map<String, BookmarkState?> = emptyMap()) : AniListBookmark {
        val picks = mutableListOf<Triple<String, CardListStatus, Boolean>>()
        val removals = mutableListOf<String>()

        override fun offered(contentId: String): Flow<Boolean> = flowOf(contentId in states)

        override fun state(contentId: String): Flow<BookmarkState?> = flowOf(states[contentId])

        override fun setStatus(contentId: String, status: CardListStatus, isMovie: Boolean) {
            picks += Triple(contentId, status, isMovie)
        }

        override fun remove(contentId: String) {
            removals += contentId
        }
    }

    private fun preview(id: String, type: String) = MetaPreview(
        id = id,
        type = ContentType.fromString(type),
        rawType = type,
        name = "Title",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        genres = emptyList()
    )

    private fun newViewModel(bookmark: AniListBookmark): HomeViewModel {
        val viewModel = HomeViewModel(
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = com.nuvio.tv.domain.model.EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            addonRefreshSignal = AddonRefreshSignal(),
            catalogRepository = mockk(relaxed = true),
            watchProgressRepository = mockk(relaxed = true),
            aniListBookmark = bookmark,
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership(),
            metaRepository = mockk(relaxed = true),
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            watchedSeriesStateHolder = mockk(relaxed = true),
            cwEnrichmentCache = mockk(relaxed = true) { every { cacheCleared } returns MutableStateFlow(0) },
            profileManager = mockk(relaxed = true) {
                every { activeProfileReady } returns MutableStateFlow(false)
                every { activeProfileId } returns MutableStateFlow(1)
            },
            tvRecommendationManager = mockk(relaxed = true),
            calendarRepository = mockk(relaxed = true) {
                every { premieres } returns flowOf(emptyList())
                every { premiereAccounts } returns kotlinx.coroutines.flow.flowOf()
            }
        )
        viewModel.startupGracePeriodActive = false
        created += viewModel
        return viewModel
    }
}
