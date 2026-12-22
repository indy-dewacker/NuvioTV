package com.nuvio.tv.ui.screens.player

import android.content.Context
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.player.SubtitleArchiveException
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.Subtitle
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class MpvAddonSubtitleSelectionTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @get:Rule
    val cache = TemporaryFolder()

    /** One entry per started download, in order. */
    private val downloads = mutableListOf<Pair<String, CompletableDeferred<String>>>()

    /** What mpv was asked to add, by subtitle id, and the file or URL it was given. */
    private val added = mutableListOf<Pair<String, String>>()

    /** The subtitle track mpv has selected: an add-on subtitle id, an internal track id or none. */
    private var selectedInMpv: String? = null

    private var isPlaying = true
    private val uiState = MutableStateFlow(
        PlayerUiState(subtitleTracks = listOf(TrackInfo(index = 0, name = "English", language = "en", trackId = "3")))
    )

    @Before
    fun setUp() {
        mockkStatic(SUBTITLE_TIMING_FILE)
    }

    @After
    fun tearDown() {
        unmockkStatic(SUBTITLE_TIMING_FILE)
    }

    @Test
    fun `a finished download selects the subtitle and keeps playing`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        isPlaying = false // mpv pauses on the track switch.
        finish(0)

        assertEquals(listOf("a"), added.map { it.first })
        assertEquals("text", File(added.single().second).readText())
        assertEquals(A, uiState.value.selectedAddonSubtitle)
        assertTrue(isPlaying)
    }

    @Test
    fun `turning subtitles off drops the pending subtitle`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.disableSubtitles()
        finish(0)

        assertNothingAdded()
        assertNull(selectedInMpv)
        assertNull(uiState.value.selectedAddonSubtitle)
    }

    @Test
    fun `picking an internal track drops the pending subtitle`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.selectSubtitleTrack(0)
        finish(0)

        assertNothingAdded()
        assertEquals("3", selectedInMpv)
        assertNull(uiState.value.selectedAddonSubtitle)
    }

    @Test
    fun `turning subtitles off in the preferences drops the pending subtitle`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.applySubtitlePreferences(preferred = "none", secondary = null)
        finish(0)

        assertNothingAdded()
        assertNull(selectedInMpv)
    }

    @Test
    fun `a newer subtitle that finishes first stays selected`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.selectAddonSubtitle(B)
        runCurrent()
        finish(1)
        finish(0)

        assertOnlyBSelected()
    }

    @Test
    fun `a newer subtitle that finishes last is the only one added`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.selectAddonSubtitle(B)
        runCurrent()
        finish(0)
        finish(1)

        assertOnlyBSelected()
    }

    @Test
    fun `picking the active subtitle again drops the pending one`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()
        controller.selectAddonSubtitle(B)
        runCurrent()
        finish(0)

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.selectAddonSubtitle(B)
        finish(1)

        assertOnlyBSelected()
    }

    @Test
    fun `releasing the player drops the pending subtitle`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.releasePlayer(flushPlaybackState = false)
        finish(0)

        assertNothingAdded()
        assertNull(uiState.value.selectedAddonSubtitle)
    }

    @Test
    fun `the next episode drops the pending subtitle and the outgoing episode's list`() =
        runTest(mainDispatcher.dispatcher) {
            val controller = controller()
            uiState.value = uiState.value.copy(addonSubtitles = listOf(A, B), selectedAddonSubtitle = B)

            controller.selectAddonSubtitle(A)
            runCurrent()
            controller.switchToEpisodeStream(NEXT_EPISODE)
            downloads[0].second.complete("text")
            // Only the subtitle job: the start-up of the new stream is not under test.
            runCurrent()

            assertNothingAdded()
            assertEquals("https://example.test/episode-2.mkv", uiState.value.currentStreamUrl)
            assertNull(uiState.value.selectedAddonSubtitle)
            assertEquals(emptyList<Subtitle>(), uiState.value.addonSubtitles)
        }

    @Test
    fun `asking again for the downloading subtitle keeps its download`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.selectAddonSubtitle(A)
        runCurrent()
        assertEquals(listOf(A.url), downloads.map { it.first })
        finish(0)

        assertEquals(listOf("a"), added.map { it.first })
        assertEquals(A, uiState.value.selectedAddonSubtitle)
    }

    @Test
    fun `a forced reload restarts the download`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        controller.selectAddonSubtitle(A, forceReload = true)
        runCurrent()
        assertEquals(listOf(A.url, A.url), downloads.map { it.first })
        finish(0)
        assertNothingAdded()
        finish(1)

        assertEquals(listOf("a"), added.map { it.first })
        assertEquals(A, uiState.value.selectedAddonSubtitle)
    }

    @Test
    fun `a failed download adds the original URL`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        downloads[0].second.completeExceptionally(IOException("connection reset"))
        runCurrent()

        assertEquals(listOf("a" to "https://subs.test/a.srt"), added)
        assertEquals(A, uiState.value.selectedAddonSubtitle)
    }

    @Test
    fun `an unusable archive adds nothing and can be asked for again`() = runTest(mainDispatcher.dispatcher) {
        val controller = controller()

        controller.selectAddonSubtitle(A)
        runCurrent()
        downloads[0].second.completeExceptionally(
            SubtitleArchiveException(SubtitleArchiveException.Reason.NO_SUBTITLE, "no subtitle")
        )
        runCurrent()
        assertNothingAdded()
        assertNull(uiState.value.selectedAddonSubtitle)

        controller.selectAddonSubtitle(A)
        runCurrent()
        assertEquals(2, downloads.size)
    }

    private fun assertNothingAdded() = assertEquals(emptyList<Pair<String, String>>(), added)

    private fun assertOnlyBSelected() {
        assertEquals(listOf("b"), added.map { it.first })
        assertEquals("b", selectedInMpv)
        assertEquals(B, uiState.value.selectedAddonSubtitle)
    }

    private fun TestScope.finish(download: Int) {
        downloads[download].second.complete("text")
        runCurrent()
    }

    private fun TestScope.controller(): PlayerRuntimeController {
        val controller = mockk<PlayerRuntimeController>(relaxed = true)
        val context = mockk<Context>(relaxed = true)
        val view = mpvView(controller)
        var job: Job? = null
        var key: String? = null
        var streamUrl = "https://example.test/episode-1.mkv"
        every { context.cacheDir } returns cache.root
        every { controller.context } returns context
        every { controller.scope } returns backgroundScope
        every { controller._uiState } returns uiState
        every { controller.currentInternalPlayerEngine } returns InternalPlayerEngine.MVP_PLAYER
        every { controller.mpvView } returns view
        every { controller._exoPlayer } returns null
        every { controller.contentId } returns null
        every { controller.isUserExplicitSubtitleSelection } returns false
        // The track refresh is not under test.
        every { controller.mpvTrackRefreshInProgress } returns true
        every { controller.currentStreamUrl } answers { streamUrl }
        every { controller.currentStreamUrl = any() } answers { streamUrl = firstArg() }
        every { controller.mpvAddonSubtitleSelectionJob } answers { job }
        every { controller.mpvAddonSubtitleSelectionJob = any() } answers { job = firstArg() }
        every { controller.mpvAddonSubtitleSelectionKey } answers { key }
        every { controller.mpvAddonSubtitleSelectionKey = any() } answers { key = firstArg() }
        coEvery { controller.downloadSubtitleBody(any(), any(), any()) } coAnswers {
            val body = CompletableDeferred<String>()
            downloads += secondArg<String>() to body
            body.await()
        }
        return controller
    }

    private fun mpvView(controller: PlayerRuntimeController): NuvioMpvSurfaceView {
        val view = mockk<NuvioMpvSurfaceView>(relaxed = true)
        val titles = listOf(A, B).associateBy { controller.buildAddonSubtitleTrackId(it) }
        every { view.isPlayingNow() } answers { isPlaying }
        every { view.setPaused(any()) } answers { isPlaying = !firstArg<Boolean>() }
        every { view.disableSubtitles() } answers { selectedInMpv = null; true }
        every { view.selectSubtitleTrackById(any()) } answers { selectedInMpv = firstArg<Int>().toString(); true }
        every { view.addAndSelectExternalSubtitle(any(), any(), any()) } answers {
            val id = titles.getValue(secondArg()).id
            added += id to firstArg()
            selectedInMpv = id
            true
        }
        every { view.readTrackSnapshot() } answers {
            MpvTrackSnapshot(
                audioTracks = emptyList(),
                subtitleTracks = added.mapIndexed { index, (id, _) ->
                    MpvTrack(
                        id = 10 + index,
                        type = "sub",
                        name = titles.entries.first { it.value.id == id }.key,
                        language = "en",
                        codec = "subrip",
                        channelCount = null,
                        isSelected = selectedInMpv == id,
                        isForced = false,
                        isExternal = true,
                    )
                },
            )
        }
        return view
    }

    private companion object {
        const val SUBTITLE_TIMING_FILE = "com.nuvio.tv.ui.screens.player.PlayerRuntimeControllerSubtitleTimingKt"
        val A = Subtitle(id = "a", url = "https://subs.test/a.srt", lang = "en", addonName = "Subs", addonLogo = null)
        val B = Subtitle(id = "b", url = "https://subs.test/b.srt", lang = "en", addonName = "Subs", addonLogo = null)
        val NEXT_EPISODE = Stream(
            name = "Episode 2",
            title = null,
            description = null,
            url = "https://example.test/episode-2.mkv",
            ytId = null,
            externalUrl = null,
            behaviorHints = null,
            addonName = "Streams",
            addonLogo = null,
        )
    }
}
