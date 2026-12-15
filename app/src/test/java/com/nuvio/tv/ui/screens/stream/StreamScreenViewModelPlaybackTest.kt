package com.nuvio.tv.ui.screens.stream

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StreamScreenViewModelPlaybackTest {
    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(): StreamScreenViewModel {
        val profiles = mockk<ProfileManager>(relaxed = true) {
            every { activeProfileId } returns MutableStateFlow(1)
        }
        return StreamScreenViewModel(
            context = mockk<Context>(relaxed = true),
            streamRepository = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            metaRepository = mockk(relaxed = true),
            playerSettingsDataStore = mockk(relaxed = true),
            streamLinkCacheDataStore = mockk(relaxed = true),
            streamBadgePresentation = mockk(relaxed = true),
            streamBadgeSettingsDataStore = mockk(relaxed = true),
            bingeGroupCacheDataStore = mockk(relaxed = true),
            watchProgressRepository = mockk(relaxed = true),
            trackingScrobbleCoordinator = mockk(relaxed = true),
            youTubeStreamResolver = mockk(relaxed = true),
            externalPlaybackTracker = mockk(relaxed = true),
            subtitleRepository = mockk(relaxed = true),
            subtitleFileCache = mockk(relaxed = true),
            serverStreams = mockk(relaxed = true),
            serverPlayback = mockk(relaxed = true),
            party = mockk(relaxed = true),
            profileManager = profiles,
            savedStateHandle = SavedStateHandle(mapOf("videoId" to "tt1", "contentType" to "movie", "title" to "Movie"))
        )
    }

    @Test fun `a selected stream's url, name and headers reach the player unchanged`() {
        val stream = Stream(
            name = "[RD+] Torrentio\n1080p", title = null, description = "Movie.2020.1080p", url = "https://cdn.example/a.mkv",
            ytId = null, infoHash = "abc123", fileIdx = 4, externalUrl = null,
            behaviorHints = StreamBehaviorHints(null, "bg", null, null, filename = "a.mkv"),
            addonName = "Torrentio", addonLogo = null
        )
        val info = viewModel().getStreamForPlayback(stream, saveLastLink = false)
        assertEquals("https://cdn.example/a.mkv", info.url)
        assertEquals("[RD+] Torrentio\n1080p", info.streamName)
        assertEquals("bg", info.bingeGroup)
        assertFalse(info.isTorrent)
        assertNull(info.infoHash)
    }
}
