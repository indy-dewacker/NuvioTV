package com.nuvio.tv.ui.screens.player

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.domain.model.Stream
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

/** Drives the real rebuild (release, then initialize) up to where it reads the player settings. */
class PlayerRecoveryRetryLimitTest {
    private var rebuilds = 0
    private var timeoutAttempts = 0
    private var retriedAfter416 = false
    private var retriedAfterNpe = false
    private var retriedAfterHolderCrash = false
    private var autoRetries = 0

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `a source that always times out is rebuilt twice, then runs out of automatic retries`() = runTest {
        val controller = controller()
        val error = PlaybackException(
            "timeout",
            SocketTimeoutException("timeout"),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        )

        repeat(5) {
            controller.retryCurrentStreamAfterTimeout(fromPositionMs = 0L)
            runCurrent()
        }
        assertEquals(2, rebuilds)
        assertEquals(2, timeoutAttempts)

        repeat(2) {
            assertTrue(controller.attemptAutoRetry(error, "timeout"))
            advanceTimeBy(2_000L)
            runCurrent()
        }
        assertEquals(4, rebuilds)
        assertEquals(2, timeoutAttempts)
        assertFalse(controller.attemptAutoRetry(error, "timeout"))
    }

    @Test
    fun `a source that always answers 416 is retried once, then gets no automatic retry`() = runTest {
        val controller = controller()

        repeat(3) {
            controller.retryCurrentStreamFromStartAfter416()
            runCurrent()
        }

        assertEquals(1, rebuilds)
        assertFalse(controller.attemptAutoRetry(httpError(416), "HTTP 416"))
        assertTrue(controller.attemptAutoRetry(httpError(503), "HTTP 503"))
    }

    @Test
    fun `the one-shot crash retries stay used after a rebuild`() = runTest {
        val controller = controller()
        retriedAfterNpe = true
        retriedAfterHolderCrash = true

        controller.retryCurrentStreamAfterUnexpectedNpe(fromPositionMs = 0L)
        runCurrent()
        controller.retryCurrentStreamAfterMediaPeriodHolderCrash(fromPositionMs = 0L)
        runCurrent()

        assertEquals(2, rebuilds)
        assertTrue(retriedAfterNpe)
        assertTrue(retriedAfterHolderCrash)
    }

    @Test
    fun `another source starts with fresh retry limits`() = runTest {
        val controller = controller()
        useUpLimits()

        controller.switchToSourceStream(stream())

        runCurrent()
        assertFreshLimits()
    }

    @Test
    fun `another episode starts with fresh retry limits`() = runTest {
        val controller = controller()
        useUpLimits()

        controller.switchToEpisodeStream(stream())

        runCurrent()
        assertFreshLimits()
    }

    @Test
    fun `a retry by the user starts with fresh retry limits`() = runTest {
        val controller = controller()
        useUpLimits()

        controller.onEvent(PlayerEvent.OnRetry)

        runCurrent()
        assertFreshLimits()
    }

    @Test
    fun `an engine picked by the user starts with fresh retry limits`() = runTest {
        val controller = controller()
        useUpLimits()

        controller.switchToInternalPlayerEngine(InternalPlayerEngine.MVP_PLAYER)

        runCurrent()
        assertFreshLimits()
    }

    @Test
    fun `another disc title starts with fresh retry limits`() = runTest {
        val controller = controller()
        every { controller.discTitlePlaylists } returns mapOf(
            "00002" to mockk<BlurayPlaylistResolver.RemoteLayout.Playlist>(relaxed = true)
        )
        useUpLimits()

        controller.selectDiscTitle("00002")

        runCurrent()
        assertFreshLimits()
    }

    private fun useUpLimits() {
        timeoutAttempts = 2
        retriedAfter416 = true
        retriedAfterNpe = true
        retriedAfterHolderCrash = true
    }

    private fun assertFreshLimits() {
        assertEquals(0, timeoutAttempts)
        assertFalse(retriedAfter416)
        assertFalse(retriedAfterNpe)
        assertFalse(retriedAfterHolderCrash)
    }

    private fun TestScope.controller(): PlayerRuntimeController {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        // Every rebuild reads the settings once; it stops there, so no real player is built.
        val settingsStore = mockk<PlayerSettingsDataStore>(relaxed = true)
        every { settingsStore.playerSettings } returns flow<PlayerSettings> {
            rebuilds++
            awaitCancellation()
        }
        val controller = mockk<PlayerRuntimeController>(relaxed = true)
        every { controller.scope } returns backgroundScope
        every { controller._uiState } returns MutableStateFlow(PlayerUiState())
        every { controller.playerSettingsDataStore } returns settingsStore
        every { controller.currentStreamUrl } returns URL
        every { controller.currentHeaders } returns emptyMap()
        every { controller._exoPlayer } returns null
        every { controller.sourceStreamsScope } returns null
        every { controller.streamName } returns "Source"
        every { controller.currentVideoTrackIsLikelyVc1 } returns false

        every { controller.timeoutRecoveryAttempts } answers { timeoutAttempts }
        every { controller.timeoutRecoveryAttempts = any() } answers { timeoutAttempts = firstArg() }
        every { controller.hasRetriedCurrentStreamAfter416 } answers { retriedAfter416 }
        every { controller.hasRetriedCurrentStreamAfter416 = any() } answers { retriedAfter416 = firstArg() }
        every { controller.hasRetriedCurrentStreamAfterUnexpectedNpe } answers { retriedAfterNpe }
        every { controller.hasRetriedCurrentStreamAfterUnexpectedNpe = any() } answers { retriedAfterNpe = firstArg() }
        every { controller.hasRetriedCurrentStreamAfterMediaPeriodHolderCrash } answers { retriedAfterHolderCrash }
        every { controller.hasRetriedCurrentStreamAfterMediaPeriodHolderCrash = any() } answers {
            retriedAfterHolderCrash = firstArg()
        }
        every { controller.errorRetryCount } answers { autoRetries }
        every { controller.errorRetryCount = any() } answers { autoRetries = firstArg() }
        return controller
    }

    private fun httpError(code: Int) = PlaybackException(
        "HTTP $code",
        HttpDataSource.InvalidResponseCodeException(
            code,
            null,
            null,
            emptyMap(),
            DataSpec(mockk<Uri>(relaxed = true)),
            ByteArray(0)
        ),
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
    )

    private fun stream() = Stream(
        name = "Other",
        title = null,
        description = null,
        url = "https://example.test/other.mkv",
        ytId = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = "Addon",
        addonLogo = null
    )

    private companion object {
        const val URL = "https://example.test/video.mkv"
    }
}
