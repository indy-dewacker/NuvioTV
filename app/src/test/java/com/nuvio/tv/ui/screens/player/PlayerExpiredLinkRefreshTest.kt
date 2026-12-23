package com.nuvio.tv.ui.screens.player

import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.domain.model.Stream
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Drives the real refresh and source switch against an add-on that signs a new URL every time. */
class PlayerExpiredLinkRefreshTest {
    private val uiState = MutableStateFlow(PlayerUiState())
    private var url = signedUrl(0)
    private var signed = 0
    private var refreshAttempted = false
    private var exoPlayer: ExoPlayer? = null

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `a dead source with a newly signed URL each time is refreshed only once`() = runTest {
        val controller = controller()

        assertTrue(refresh(controller))
        assertEquals(signedUrl(1), url)

        assertFalse(refresh(controller))
    }

    @Test
    fun `a link that expires again after playing steadily is refreshed again`() = runTest {
        val controller = controller()
        assertTrue(refresh(controller))

        exoPlayer = mockk<ExoPlayer>(relaxed = true).also { player ->
            every { player.playbackState } returns Player.STATE_READY
            every { player.isPlaying } returns true
        }
        controller.scheduleStableProgressReset()
        advanceTimeBy(60_000L)
        runCurrent()
        exoPlayer = null

        assertTrue(refresh(controller))
        assertEquals(signedUrl(2), url)
    }

    @Test
    fun `a source picked by the viewer can be refreshed`() = runTest {
        val controller = controller()
        assertTrue(refresh(controller))

        controller.switchToSourceStream(stream(signedUrl(++signed)))
        runCurrent()

        assertTrue(refresh(controller))
    }

    private fun TestScope.refresh(controller: PlayerRuntimeController): Boolean {
        uiState.value = uiState.value.copy(sourceAllStreams = listOf(stream(signedUrl(++signed))))
        val started = controller.tryRefreshExpiredLinkAfterError("HTTP 403")
        runCurrent()
        return started
    }

    private fun TestScope.controller(): PlayerRuntimeController {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        // A rebuild stops at reading the settings, so no real player is built.
        val settingsStore = mockk<PlayerSettingsDataStore>(relaxed = true)
        every { settingsStore.playerSettings } returns flow<PlayerSettings> { awaitCancellation() }
        val controller = mockk<PlayerRuntimeController>(relaxed = true)
        every { controller.scope } returns backgroundScope
        every { controller._uiState } returns uiState
        every { controller._playbackTimeline } returns MutableStateFlow(PlaybackTimelineState())
        every { controller.playerSettingsDataStore } returns settingsStore
        every { controller.currentInternalPlayerEngine } returns InternalPlayerEngine.EXOPLAYER
        every { controller.currentStreamUrl } answers { url }
        every { controller.currentStreamUrl = any() } answers { url = firstArg() }
        every { controller.currentHeaders } returns emptyMap()
        every { controller.currentAddonName } returns "Addon"
        every { controller._exoPlayer } answers { exoPlayer }
        every { controller.sourceStreamsScope } returns null
        every { controller.streamName } returns "Source"
        // Keeps the add-on request from running: the fresh streams are already in the state.
        every { controller.contentId } returns null
        every { controller.linkRefreshAttempted } answers { refreshAttempted }
        every { controller.linkRefreshAttempted = any() } answers { refreshAttempted = firstArg() }
        return controller
    }

    private fun stream(url: String) = Stream(
        name = "Source",
        title = null,
        description = null,
        url = url,
        ytId = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = "Addon",
        addonLogo = null
    )

    private companion object {
        fun signedUrl(n: Int) = "https://example.test/video.mkv?token=$n"
    }
}
