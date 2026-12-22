package com.nuvio.tv.ui.screens.player

import android.net.Uri
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.player.OpenSubtitlesHasher
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.StreamLinkCacheDataStore
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.SubtitleRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** The player rewrites the saved link; each rewrite keeps the inline subtitles of the stream it saves. */
class SavedLinkSubtitlesTest {
    private val linkCache = StreamLinkCacheDataStore(
        mockk<ProfileDataStoreFactory> { every { get(1, any()) } returns TestPreferencesStore() },
        mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
    )
    private var url = "$BASE-0"
    private var videoHash: String? = null
    private var subtitles = listOf(subtitle("s1"))

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `the rewrite after computing a video hash keeps the inline subtitles`() = runTest {
        computedHash("00000000000000aa")

        val listed = controller().fetchAddonSubtitlesNow()

        val saved = savedLink()
        assertEquals(listOf(subtitle("s1")), listed)
        assertEquals("00000000000000aa", saved?.videoHash)
        assertEquals(listOf(subtitle("s1")), saved?.subtitles)
    }

    @Test
    fun `a player restored without its in-memory subtitles keeps the ones saved for the link`() = runTest {
        // Picked with credentials in the URL; the player holds the link without them.
        saveLink("https://user:pass@addon.example/play/movie-tt1-0")
        subtitles = emptyList()
        computedHash("00000000000000cc")

        controller().fetchAddonSubtitlesNow()

        val saved = savedLink()
        assertEquals("$BASE-0", saved?.url)
        assertEquals("00000000000000cc", saved?.videoHash)
        assertEquals(listOf(subtitle("s1")), saved?.subtitles)
    }

    @Test
    fun `a rewrite for another stream does not inherit the saved subtitles`() = runTest {
        saveLink("$BASE-0")
        url = "$BASE-1"
        subtitles = emptyList()
        computedHash("00000000000000dd")

        controller().fetchAddonSubtitlesNow()

        val saved = savedLink()
        assertEquals("$BASE-1", saved?.url)
        assertEquals("00000000000000dd", saved?.videoHash)
        assertEquals(emptyList<Subtitle>(), saved?.subtitles)
    }

    @Test
    fun `a source switch saves the subtitles of the new stream`() = runTest {
        controller().switchToSourceStream(stream("$BASE-1", listOf(subtitle("s2"))))
        runCurrent()

        val saved = savedLink()
        assertEquals("$BASE-1", saved?.url)
        assertEquals(listOf(subtitle("s2")), saved?.subtitles)
    }

    @Test
    fun `a switch to a stream without inline subtitles saves none`() = runTest {
        val controller = controller()
        controller.switchToSourceStream(stream("$BASE-1", listOf(subtitle("s2"))))
        runCurrent()
        controller.switchToSourceStream(stream("$BASE-2", emptyList()))
        runCurrent()

        val saved = savedLink()
        assertEquals("$BASE-2", saved?.url)
        assertEquals(emptyList<Subtitle>(), saved?.subtitles)
    }

    @Test
    fun `a redirect saves the subtitles of the release it landed on, also after a later hash`() = runTest {
        val controller = controller()
        controller._uiState.value = PlayerUiState(
            sourceAllStreams = listOf(
                stream("$BASE-0", listOf(subtitle("s1"))),
                stream("$BASE-1", listOf(subtitle("s2")))
            )
        )

        controller.handleStreamRedirect("$BASE-0", "$BASE-1")
        runCurrent()

        val saved = savedLink()
        assertEquals("$BASE-1", saved?.url)
        assertEquals(listOf(subtitle("s2")), saved?.subtitles)

        computedHash("00000000000000bb")
        controller.fetchAddonSubtitlesNow()

        val rewritten = savedLink()
        assertEquals("00000000000000bb", rewritten?.videoHash)
        assertEquals(listOf(subtitle("s2")), rewritten?.subtitles)
    }

    private fun computedHash(hash: String) {
        mockkObject(OpenSubtitlesHasher)
        coEvery { OpenSubtitlesHasher.compute(any(), any(), any()) } returns
            OpenSubtitlesHasher.Result(hash = hash, fileSize = 1_000L)
    }

    private suspend fun saveLink(url: String) = linkCache.save(
        contentKey = "movie|tt1",
        url = url,
        streamName = "Source",
        headers = emptyMap(),
        subtitles = listOf(subtitle("s1"))
    )

    private suspend fun savedLink() = linkCache.getValid("movie|tt1", maxAgeMs = 3_600_000L)

    private fun TestScope.controller(): PlayerRuntimeController {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        // A switch rebuilds the player; it stops at the settings read, so no real player is built.
        val settingsStore = mockk<PlayerSettingsDataStore>(relaxed = true)
        every { settingsStore.playerSettings } returns flow<PlayerSettings> { awaitCancellation() }
        val addons = mockk<AddonRepository>(relaxed = true)
        every { addons.getInstalledAddons() } returns flowOf(emptyList())
        val addonSubtitles = mockk<SubtitleRepository>()
        coEvery {
            addonSubtitles.getSubtitles(any(), any(), any(), any(), any(), any(), any(), any())
        } returns emptyList()

        val controller = mockk<PlayerRuntimeController>(relaxed = true)
        every { controller.scope } returns backgroundScope
        every { controller._uiState } returns MutableStateFlow(PlayerUiState())
        every { controller.playerSettingsDataStore } returns settingsStore
        every { controller.addonRepository } returns addons
        every { controller.subtitleRepository } returns addonSubtitles
        every { controller.streamLinkCacheDataStore } returns linkCache
        every { controller.streamReuseLastLinkEnabled } returns true
        every { controller.streamCacheKey } returns "movie|tt1"
        every { controller.contentId } returns "tt1"
        every { controller.contentType } returns "movie"
        every { controller.currentVideoId } returns "tt1"
        every { controller.title } returns "Movie"
        every { controller.currentHeaders } returns emptyMap()
        every { controller.currentAddonName } returns "Addon"
        every { controller._exoPlayer } returns null
        every { controller.sourceStreamsScope } returns null
        every { controller.currentVideoTrackIsLikelyVc1 } returns false
        every { controller.currentStreamUrl } answers { url }
        every { controller.currentStreamUrl = any() } answers { url = firstArg() }
        every { controller.currentVideoHash } answers { videoHash }
        every { controller.currentVideoHash = any() } answers { videoHash = firstArg() }
        every { controller.streamSubtitles } answers { subtitles }
        every { controller.streamSubtitles = any() } answers { subtitles = firstArg() }
        return controller
    }

    private fun subtitle(id: String) = Subtitle(
        id = id,
        url = "https://cdn.example/$id.srt",
        lang = "eng",
        addonName = "Addon",
        addonLogo = null,
        isStreamProvided = true
    )

    private fun stream(url: String, subtitles: List<Subtitle>) = Stream(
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
        const val BASE = "https://addon.example/play/movie-tt1"
    }
}
