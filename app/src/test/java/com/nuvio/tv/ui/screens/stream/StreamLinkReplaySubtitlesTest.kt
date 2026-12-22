package com.nuvio.tv.ui.screens.stream

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.SavedStateHandle
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.player.ExternalPlaybackTracker
import com.nuvio.tv.core.player.SubtitleFileCache
import com.nuvio.tv.core.player.SubtitleInput
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.StreamLinkCacheDataStore
import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.domain.repository.SubtitleRepository
import com.nuvio.tv.ui.screens.player.StreamSidecarSubtitles
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StreamLinkReplaySubtitlesTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val preferences = TestPreferencesStore()
    private val profiles = mockk<ProfileManager>(relaxed = true) {
        every { activeProfileId } returns MutableStateFlow(1)
    }
    private val factory = mockk<ProfileDataStoreFactory> {
        every { get(1, "stream_link_cache") } returns preferences
    }
    private var settings = PlayerSettings(streamReuseLastLinkEnabled = true)
    private val launchedSubtitles = mutableListOf<List<SubtitleInput>?>()

    @Before
    fun setUp() = forgetInMemorySubtitles()

    @After
    fun tearDown() = forgetInMemorySubtitles()

    @Test
    fun `a replay after an app restart offers the inline subtitle of the first play`() = runTest {
        play(stream(subtitles = listOf(english)))
        forgetInMemorySubtitles()

        assertEquals(URL, replayedUrl())
        assertEquals(
            listOf(
                Subtitle(
                    id = "s1",
                    url = "https://cdn.example/a.en.srt",
                    lang = "eng",
                    addonName = "Addon",
                    addonLogo = "https://addon.example/logo.png",
                    isStreamProvided = true,
                    headers = mapOf("Referer" to "https://cdn.example/"),
                    label = "English"
                )
            ),
            StreamSidecarSubtitles.forUrl(URL)
        )
    }

    @Test
    fun `a replay offers the inline subtitle after another title was played`() = runTest {
        play(stream(subtitles = listOf(english)))
        play(
            stream(url = "https://cdn.example/other.mkv", subtitles = listOf(english.copy(id = "other"))),
            videoId = "tt2"
        )

        assertEquals(URL, replayedUrl())
        assertEquals(listOf("s1"), StreamSidecarSubtitles.forUrl(URL).map { it.id })
    }

    @Test
    fun `a replay of a stream without inline subtitles offers none`() = runTest {
        play(stream(subtitles = emptyList()))
        // The same link was last played with subtitles, for another title.
        play(stream(subtitles = listOf(english)), videoId = "tt2")

        assertEquals(URL, replayedUrl())
        assertEquals(emptyList<Subtitle>(), StreamSidecarSubtitles.forUrl(URL))
    }

    @Test
    fun `a link saved before subtitles were kept still replays, without inline subtitles`() = runTest {
        play(stream(subtitles = listOf(english)))
        val key = stringPreferencesKey(preferences.value.asMap().keys.single().name)
        preferences.edit {
            it[key] = """{"url":"$URL","streamName":"Source","cachedAtMs":${System.currentTimeMillis()},""" +
                """"headers":{},"addonName":"Addon"}"""
        }

        assertEquals(URL, replayedUrl())
        assertEquals(emptyList<Subtitle>(), StreamSidecarSubtitles.forUrl(URL))
    }

    @Test
    fun `a replay in an external player forwards the saved inline subtitle`() = runTest {
        settings = PlayerSettings(
            streamReuseLastLinkEnabled = true,
            externalPlayerForwardSubtitles = true,
            subtitleStyle = SubtitleStyleSettings(preferredLanguage = "eng")
        )
        play(stream(subtitles = listOf(english)))
        forgetInMemorySubtitles()

        val viewModel = viewModel()
        runCurrent()
        val playback = requireNotNull(viewModel.uiState.value.autoPlayPlaybackInfo)
        viewModel.launchExternalPlayer(playback, requireNotNull(playback.url), context = mockk(relaxed = true))

        assertEquals(
            listOf("https://cdn.example/a.en.srt" to "eng"),
            launchedSubtitles.single()?.map { it.url to it.lang }
        )
    }

    /** What an app restart does to the process-wide copy. */
    private fun forgetInMemorySubtitles() = StreamSidecarSubtitles.set(null, emptyList())

    private fun TestScope.play(stream: Stream, videoId: String = "tt1") {
        viewModel(videoId).getStreamForPlayback(stream)
        runCurrent()
        assertTrue(preferences.value.asMap().isNotEmpty())
    }

    private fun TestScope.replayedUrl(): String? {
        val viewModel = viewModel()
        runCurrent()
        return viewModel.uiState.value.autoPlayPlaybackInfo?.url
    }

    private fun viewModel(videoId: String = "tt1"): StreamScreenViewModel {
        val settingsStore = mockk<PlayerSettingsDataStore>(relaxed = true) {
            every { playerSettings } returns flowOf(settings)
        }
        val addons = mockk<AddonRepository>(relaxed = true) {
            every { getInstalledAddons() } returns flowOf(emptyList())
        }
        val streams = mockk<StreamRepository>(relaxed = true) {
            every {
                getStreamsFromAllAddons(any(), any(), any(), any(), any(), any(), any())
            } returns emptyFlow()
        }
        val meta = mockk<MetaRepository>(relaxed = true) {
            every { getMetaFromAllAddons(any(), any()) } returns MutableStateFlow(com.nuvio.tv.core.network.NetworkResult.Loading)
        }
        val addonSubtitles = mockk<SubtitleRepository> {
            coEvery { getSubtitles(any(), any(), any(), any(), any(), any(), any(), any()) } returns emptyList()
        }
        val fileCache = mockk<SubtitleFileCache> {
            coEvery { cacheSubtitles(any(), any()) } answers { firstArg() }
        }
        val tracker = mockk<ExternalPlaybackTracker>(relaxed = true) {
            coEvery {
                launchPlayer(any(), any(), any(), any(), any(), any(), captureNullable(launchedSubtitles), any(), any(), any())
            } returns true
        }
        return StreamScreenViewModel(
            context = mockk(relaxed = true),
            streamRepository = streams,
            addonRepository = addons,
            metaRepository = meta,
            playerSettingsDataStore = settingsStore,
            streamLinkCacheDataStore = StreamLinkCacheDataStore(factory, profiles),
            streamBadgePresentation = mockk(relaxed = true),
            streamBadgeSettingsDataStore = mockk(relaxed = true),
            bingeGroupCacheDataStore = mockk(relaxed = true),
            watchProgressRepository = mockk(relaxed = true),
            trackingScrobbleCoordinator = mockk(relaxed = true),
            youTubeStreamResolver = mockk(relaxed = true),
            externalPlaybackTracker = tracker,
            subtitleRepository = addonSubtitles,
            subtitleFileCache = fileCache,
            profileManager = profiles,
            savedStateHandle = SavedStateHandle(
                mapOf("videoId" to videoId, "contentType" to "movie", "title" to "Movie")
            )
        )
    }

    private val english = Subtitle(
        id = "s1",
        url = "https://cdn.example/a.en.srt",
        lang = "eng",
        addonName = "Addon",
        addonLogo = "https://addon.example/logo.png",
        isStreamProvided = true,
        headers = mapOf("Referer" to "https://cdn.example/"),
        label = "English"
    )

    private fun stream(url: String = URL, subtitles: List<Subtitle>) = Stream(
        name = "Source",
        title = null,
        description = null,
        url = url,
        ytId = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = "Addon",
        addonLogo = null,
        subtitles = subtitles
    )

    private companion object {
        const val URL = "https://cdn.example/a.mkv"
    }
}
