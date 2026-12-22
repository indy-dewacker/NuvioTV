package com.nuvio.tv.ui.screens.stream

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.ExternalPlaybackTracker
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.CachedStreamLink
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamLinkCacheDataStore
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.ui.components.SourceChipItem
import com.nuvio.tv.ui.components.SourceChipStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Picking a source with "Ask every time" while add-ons are still loading, then closing the dialog. */
@OptIn(ExperimentalCoroutinesApi::class)
class StreamScreenViewModelPlayerChoiceTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    private data class Search(val result: NetworkResult<List<AddonStreams>>, val finished: Boolean)

    /** Like the repository's search session: it outlives its collectors and replays its latest result. */
    private val search = MutableStateFlow(Search(NetworkResult.Loading, finished = false))
    private val streamRepository = mockk<StreamRepository> {
        every { getStreamsFromAllAddons(any(), any(), any(), any(), any(), any(), any()) } answers {
            search.transformWhile { emit(it.result); !it.finished }
        }
    }
    private val metaRepository = mockk<MetaRepository>(relaxed = true) {
        every { getCachedMeta(any(), any()) } returns null
        every { getMetaFromAllAddons(any(), any()) } returns flowOf(NetworkResult.Error("none"))
    }
    private val streamLinkCache = mockk<StreamLinkCacheDataStore>(relaxed = true) {
        coEvery { getValid(any(), any()) } returns null
    }
    private val externalPlaybackTracker = mockk<ExternalPlaybackTracker>(relaxed = true)

    private val streamA = stream("A")
    private val streamB = stream("B")
    private val groupA = AddonStreams("A", null, listOf(streamA))
    private val groupB = AddonStreams("B", null, listOf(streamB))

    private fun stream(addon: String) = Stream(
        name = "$addon 1080p", title = null, description = null, url = "https://cdn.example/$addon.mkv",
        ytId = null, externalUrl = null, behaviorHints = null, addonName = addon, addonLogo = null
    )

    private fun addon(name: String) = Addon(
        id = name, name = name, version = "1", description = null, logo = null,
        baseUrl = "https://$name.example", catalogs = emptyList(), types = emptyList(),
        resources = listOf(AddonResource("stream", listOf("movie"), null))
    )

    private fun viewModel(
        settings: PlayerSettings = PlayerSettings(playerPreference = PlayerPreference.ASK_EVERY_TIME),
        contentId: String? = null
    ): StreamScreenViewModel {
        val profiles = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val playerSettings = mockk<PlayerSettingsDataStore>(relaxed = true) {
            every { this@mockk.playerSettings } returns MutableStateFlow(settings)
        }
        val addons = mockk<AddonRepository>(relaxed = true) {
            every { getInstalledAddons() } returns MutableStateFlow(listOf(addon("A"), addon("B")))
        }
        return StreamScreenViewModel(
            context = mockk<Context>(relaxed = true),
            streamRepository = streamRepository,
            addonRepository = addons,
            metaRepository = metaRepository,
            playerSettingsDataStore = playerSettings,
            streamLinkCacheDataStore = streamLinkCache,
            streamBadgePresentation = mockk(relaxed = true),
            streamBadgeSettingsDataStore = mockk(relaxed = true),
            bingeGroupCacheDataStore = mockk(relaxed = true),
            watchProgressRepository = mockk(relaxed = true),
            trackingScrobbleCoordinator = mockk(relaxed = true),
            youTubeStreamResolver = mockk(relaxed = true),
            externalPlaybackTracker = externalPlaybackTracker,
            subtitleRepository = mockk(relaxed = true),
            subtitleFileCache = mockk(relaxed = true),
            profileManager = profiles,
            savedStateHandle = SavedStateHandle(
                mapOf("videoId" to "tt1", "contentType" to "movie", "title" to "Movie", "contentId" to contentId)
            )
        )
    }

    private fun TestScope.respond(vararg groups: AddonStreams, finished: Boolean) {
        search.value = Search(NetworkResult.Success(groups.toList()), finished)
        runCurrent()
    }

    /** What the screen does when a source is picked, up to the dialog being on screen. */
    private suspend fun TestScope.pick(viewModel: StreamScreenViewModel, stream: Stream): StreamPlaybackInfo {
        val info = viewModel.resolveStreamForPlayback(stream)
        viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
        runCurrent()
        return requireNotNull(info)
    }

    private fun TestScope.dismissDialog(viewModel: StreamScreenViewModel) {
        viewModel.onEvent(StreamScreenEvent.OnPlayerChoiceDismissed)
        runCurrent()
    }

    private fun chip(name: String, status: SourceChipStatus) = SourceChipItem(name, status)

    private fun verifyLoads(count: Int) = verify(exactly = count) {
        streamRepository.getStreamsFromAllAddons(any(), any(), any(), any(), any(), any(), any())
    }

    @Test fun `dismissing the dialog lets the unfinished addon arrive`() = runTest {
        val viewModel = viewModel()
        runCurrent()
        respond(groupA, finished = false)
        pick(viewModel, streamA)

        dismissDialog(viewModel)
        assertEquals(listOf(streamA), viewModel.uiState.value.filteredStreams)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(
            listOf(chip("A", SourceChipStatus.SUCCESS), chip("B", SourceChipStatus.LOADING)),
            viewModel.uiState.value.sourceChips
        )

        respond(groupA, groupB, finished = true)
        assertEquals(listOf(streamA, streamB), viewModel.uiState.value.filteredStreams)
        assertEquals(
            listOf(chip("A", SourceChipStatus.SUCCESS), chip("B", SourceChipStatus.SUCCESS)),
            viewModel.uiState.value.sourceChips
        )
    }

    @Test fun `streams that arrived behind the dialog are listed once it is dismissed`() = runTest {
        val viewModel = viewModel()
        runCurrent()
        respond(groupA, finished = false)
        pick(viewModel, streamA)
        respond(groupA, groupB, finished = true)

        dismissDialog(viewModel)

        assertEquals(listOf(streamA, streamB), viewModel.uiState.value.filteredStreams)
    }

    @Test fun `an addon that returns nothing after the dismissal leaves the loading state`() = runTest {
        val viewModel = viewModel()
        runCurrent()
        respond(groupA, finished = false)
        pick(viewModel, streamA)
        dismissDialog(viewModel)

        respond(groupA, finished = true)
        assertEquals(
            listOf(chip("A", SourceChipStatus.SUCCESS), chip("B", SourceChipStatus.ERROR)),
            viewModel.uiState.value.sourceChips
        )
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(chip("A", SourceChipStatus.SUCCESS)), viewModel.uiState.value.sourceChips)
        assertEquals(listOf(streamA), viewModel.uiState.value.filteredStreams)
    }

    @Test fun `the addon filter survives the dismissal and the resumed load`() = runTest {
        val viewModel = viewModel()
        runCurrent()
        respond(groupA, finished = false)
        viewModel.onEvent(StreamScreenEvent.OnAddonFilterSelected("A"))
        pick(viewModel, streamA)

        dismissDialog(viewModel)
        assertEquals("A", viewModel.uiState.value.selectedAddonFilter)

        respond(groupA, groupB, finished = true)
        assertEquals("A", viewModel.uiState.value.selectedAddonFilter)
        assertEquals(listOf(streamA), viewModel.uiState.value.filteredStreams)
        assertEquals(listOf(streamA, streamB), viewModel.uiState.value.allStreams)
    }

    @Test fun `a load that finished before the pick is not started again`() = runTest {
        // The auto-play timeout (10 s) has not elapsed yet: only the add-ons are done.
        val viewModel = viewModel()
        runCurrent()
        respond(groupA, groupB, finished = true)
        pick(viewModel, streamA)
        val before = viewModel.uiState.value

        dismissDialog(viewModel)

        assertEquals(listOf(streamA, streamB), viewModel.uiState.value.filteredStreams)
        assertEquals(before, viewModel.uiState.value)
        verifyLoads(1)
    }

    @Test fun `streams embedded in the metadata are not looked up again`() = runTest {
        val video = Video(
            id = "tt1", title = "Movie", released = null, thumbnail = null, streams = listOf(streamA),
            season = null, episode = null, overview = null
        )
        val meta = Meta(
            id = "tt1", type = ContentType.MOVIE, name = "Movie", poster = null, posterShape = PosterShape.POSTER,
            background = null, logo = null, description = null, releaseInfo = null, genres = emptyList(),
            runtime = null, director = emptyList(), cast = emptyList(), videos = listOf(video), country = null,
            awards = null, language = null, links = emptyList()
        )
        every { metaRepository.getCachedMeta("movie", "tt1") } returns meta
        val viewModel = viewModel(contentId = "tt1")
        runCurrent()
        pick(viewModel, viewModel.uiState.value.allStreams.single())
        // One read decides whether to look, the other takes the streams.
        verify(exactly = 2) { metaRepository.getCachedMeta("movie", "tt1") }

        dismissDialog(viewModel)

        assertEquals("https://cdn.example/A.mkv", viewModel.uiState.value.filteredStreams.single().url)
        verify(exactly = 2) { metaRepository.getCachedMeta("movie", "tt1") }
    }

    @Test fun `the resumed load does not auto play again`() = runTest {
        val viewModel = viewModel(
            PlayerSettings(
                playerPreference = PlayerPreference.ASK_EVERY_TIME,
                streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM,
                streamAutoPlayTimeoutSeconds = 0,
                streamReuseLastLinkEnabled = true
            )
        )
        runCurrent()
        respond(groupA, finished = false)
        pick(viewModel, assertNotNullStream(viewModel.uiState.value.autoPlayStream))
        // The pick was saved as the last link, which must not start playback either.
        coEvery { streamLinkCache.getValid(any(), any()) } returns
            CachedStreamLink("https://cdn.example/A.mkv", "A 1080p", emptyMap(), cachedAtMs = 0L)

        dismissDialog(viewModel)
        respond(groupA, groupB, finished = true)
        advanceTimeBy(120_000)
        runCurrent()

        val state = viewModel.uiState.value
        assertEquals(listOf(streamA, streamB), state.filteredStreams)
        assertNull(state.autoPlayStream)
        assertNull(state.autoPlayPlaybackInfo)
        assertFalse(state.showDirectAutoPlayOverlay)
    }

    private fun assertNotNullStream(stream: Stream?): Stream {
        assertNotNull(stream)
        return stream!!
    }

    @Test fun `choosing a player launches the picked stream without restarting the load`() = runTest {
        coEvery {
            externalPlaybackTracker.launchPlayer(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns true
        val viewModel = viewModel()
        runCurrent()
        respond(groupA, finished = false)
        val info = pick(viewModel, streamA)
        assertEquals("https://cdn.example/A.mkv", info.url)

        viewModel.onInternalPlayerLaunching()
        runCurrent()
        verifyLoads(1)

        viewModel.launchExternalPlayer(playbackInfo = info, url = info.url!!, context = mockk(relaxed = true))
        runCurrent()
        coVerify(exactly = 1) {
            externalPlaybackTracker.launchPlayer(
                any(), "https://cdn.example/A.mkv", any(), any(), any(), any(), any(), any(), any(), any()
            )
        }
        verifyLoads(1)
    }
}
