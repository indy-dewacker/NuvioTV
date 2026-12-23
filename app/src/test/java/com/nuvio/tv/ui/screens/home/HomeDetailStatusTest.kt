package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.addon.AddonRefreshSignal
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.util.displayStatus
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.util.asStable
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The status a home hero shows before and after the focused title's details are prefetched. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HomeDetailStatusTest {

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
    fun `hero switches to the details status once the focused title's details arrive`() = runBlocking {
        val details = CompletableDeferred<NetworkResult<Meta>>()
        val viewModel = newViewModel(repository(flow { emit(NetworkResult.Loading); emit(details.await()) }))

        viewModel.onItemFocus(item())
        assertEquals("Currently Airing", viewModel.carouselStatus())
        assertEquals("Currently Airing", viewModel.modernStatus())

        details.complete(NetworkResult.Success(meta("Not yet aired")))
        viewModel.awaitDetails()

        assertEquals("Not yet aired", viewModel.carouselStatus())
        assertEquals("Not yet aired", viewModel.modernStatus())
    }

    @Test
    fun `details fetched as an adjacent item are kept for when it gets focus`() = runBlocking {
        val repository = repository(flowOf(NetworkResult.Success(meta("Not yet aired"))))
        val viewModel = newViewModel(repository)

        viewModel.preloadAdjacentItem(item())
        viewModel.awaitDetails()
        viewModel.onItemFocus(item())
        viewModel.focusPrefetchJob?.join()

        assertEquals("Not yet aired", viewModel.modernStatus())
        verify(exactly = 1) { repository.getMetaFromAllAddons(any(), any(), any()) }
    }

    @Test
    fun `hero keeps the catalog status when the details fail`() = runBlocking {
        val repository = repository(flowOf(NetworkResult.Error("no meta")))
        val viewModel = newViewModel(repository)

        viewModel.onItemFocus(item())

        verify(timeout = 5_000, exactly = 1) { repository.getMetaFromAllAddons("series", ID, any()) }
        viewModel.focusPrefetchJob?.join()
        assertEquals("Currently Airing", viewModel.carouselStatus())
        assertEquals("Currently Airing", viewModel.modernStatus())
    }

    @Test
    fun `title focused during the startup grace period gets its details once it ends`() = runBlocking {
        val repository = repository(flowOf(NetworkResult.Success(meta("Not yet aired"))))
        val viewModel = newViewModel(repository, startupGrace = true)

        viewModel.onItemFocus(item().copy(id = "mal:2"))
        viewModel.onItemFocus(item())
        delay(HomeViewModel.EXTERNAL_META_PREFETCH_FOCUS_DEBOUNCE_MS * 3)
        verify(exactly = 0) { repository.getMetaFromAllAddons(any(), any(), any()) }

        viewModel.awaitDetails()

        assertEquals("Not yet aired", viewModel.carouselStatus())
        verify(exactly = 1) { repository.getMetaFromAllAddons(any(), any(), any()) }
    }

    @Test
    fun `catalog title focused at startup gets status and extras from one fetch`() = runBlocking {
        val repository = repository(flowOf(NetworkResult.Success(metaWithExtras())))
        val viewModel = newViewModel(repository, startupGrace = true)
        val card = catalogCard()

        viewModel.onHeroFocus(card.payload)
        viewModel.onItemFocus(item())
        val extras = withTimeout(5_000) { viewModel.heroMetaExtras.first { it[ID]?.malScore != null } }
            .getValue(card.payload.heroExtrasKey)

        val hero = card.heroPreviewWithStatus(viewModel.detailStatuses.value[ID]).withExtras(extras)
        assertEquals("Not yet aired", hero.statusText)
        assertEquals(8.2, hero.malScore!!, 0.0)
        assertEquals(listOf("Drama"), hero.genres.toList())
        verify(exactly = 1) { repository.getMetaFromAllAddons(any(), any(), any()) }
    }

    @Test
    fun `Continue Watching card focused at startup gets the extras from one fetch`() = runBlocking {
        val repository = repository(flowOf(NetworkResult.Success(metaWithExtras())))
        val viewModel = newViewModel(repository, startupGrace = true)
        val card = continueWatchingCard()

        viewModel.onHeroFocus(card.payload)
        val extras = withTimeout(5_000) {
            viewModel.heroMetaExtras.first { it[ID]?.malScore != null && it[ID]?.plannedEpisodes != null }
        }.getValue(card.payload.heroExtrasKey)

        val hero = card.heroPreview.withExtras(extras)
        assertEquals(8.2, hero.malScore!!, 0.0)
        assertEquals(listOf("Drama"), hero.genres.toList())
        assertEquals(24, hero.plannedEpisodes)
        verify(exactly = 1) { repository.getMetaFromAllAddons(any(), any(), any()) }
    }

    private fun metaWithExtras() = meta("Not yet aired").copy(malScore = 8.2, genres = listOf("Drama"))

    private fun continueWatchingCard() = ModernCarouselItem(
        key = "cw",
        title = "Akira",
        subtitle = null,
        imageUrl = null,
        heroPreview = HeroPreview(
            title = "Akira", logo = null, description = null, contentTypeText = null, yearText = null,
            genres = emptyList<String>().asStable(), poster = null, backdrop = null, imageUrl = null
        ),
        payload = ModernPayload.ContinueWatching(
            ContinueWatchingItem.InProgress(
                WatchProgress(
                    contentId = ID, contentType = "series", name = "Akira", poster = null, backdrop = null, logo = null,
                    videoId = "$ID:1:1", season = 1, episode = 1, episodeTitle = null, position = 1, duration = 10,
                    lastWatched = 1
                )
            )
        )
    )

    private suspend fun HomeViewModel.awaitDetails() {
        withTimeout(5_000) { detailStatuses.first { ID in it } }
    }

    private fun HomeViewModel.carouselStatus() = item().displayStatus(detailStatuses.value[ID])

    private fun HomeViewModel.modernStatus() = catalogCard().heroPreviewWithStatus(detailStatuses.value[ID]).statusText

    private fun catalogCard() = buildCatalogItem(
        item = item(),
        row = CatalogRow(
            addonId = "addon",
            addonName = "Addon",
            addonBaseUrl = "https://addon.example",
            catalogId = "airing",
            catalogName = "Airing",
            type = ContentType.SERIES,
            items = listOf(item())
        ),
        useLandscapePosters = false,
        occurrence = 0
    )

    private fun repository(result: Flow<NetworkResult<Meta>>) = mockk<MetaRepository>(relaxed = true) {
        every { getMetaFromAllAddons(any(), any(), any()) } returns result
    }

    private fun item() = MetaPreview(
        id = ID,
        type = ContentType.SERIES,
        name = "Akira (Shin Anime)",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        genres = emptyList(),
        status = "Currently Airing"
    )

    private fun meta(status: String?) = Meta(
        id = ID,
        type = ContentType.SERIES,
        name = "Akira (Shin Anime)",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        status = status,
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

    private fun newViewModel(metaRepository: MetaRepository, startupGrace: Boolean = false): HomeViewModel {
        val viewModel = HomeViewModel(
            episodeShuffleStore = mockk(relaxed = true),
            episodeShuffle = com.nuvio.tv.domain.model.EpisodeShuffle(),
            appContext = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            addonRefreshSignal = AddonRefreshSignal(),
            catalogRepository = mockk(relaxed = true),
            watchProgressRepository = mockk<WatchProgressRepository>(relaxed = true) {
                every { getAllEpisodeProgress(any()) } returns flowOf(emptyMap())
                every { observeWatchedMovieIds() } returns MutableStateFlow(emptySet())
            },
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership(),
            aniListBookmark = mockk(relaxed = true) {
                every { plannedEpisodes(any()) } returns flowOf(24)
            },
            metaRepository = metaRepository,
            collectionsDataStore = mockk(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            watchedSeriesStateHolder = mockk(relaxed = true),
            cwEnrichmentCache = mockk(relaxed = true) {
                every { cacheCleared } returns MutableStateFlow(0)
            },
            profileManager = mockk(relaxed = true) {
                every { activeProfileReady } returns MutableStateFlow(false)
                every { activeProfileId } returns MutableStateFlow(1)
            },
            tvRecommendationManager = mockk(relaxed = true),
            calendarRepository = mockk(relaxed = true) {
                every { premieres } returns flowOf(emptyList())
                every { premiereAccounts } returns flowOf()
            }
        )
        if (!startupGrace) viewModel.startupGracePeriodActive = false
        created += viewModel
        return viewModel
    }

    private companion object {
        const val ID = "mal:1"
    }
}
