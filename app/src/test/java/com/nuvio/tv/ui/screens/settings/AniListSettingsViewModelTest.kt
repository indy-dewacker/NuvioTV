package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.server.AniListConnectServerHost
import com.nuvio.tv.core.server.AniListConnectStart
import com.nuvio.tv.data.anilist.AniListApiException
import com.nuvio.tv.data.anilist.AniListAuthRepository
import com.nuvio.tv.data.anilist.AniListAuthScope
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.anilist.AniListSettingsStore
import com.nuvio.tv.data.anilist.AniListWriteQueue
import io.mockk.every
import io.mockk.mockk
import java.util.TimeZone
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AniListSettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val profileId = 3
    private val auth = FakeAuthRepository()
    private val settings = FakeSettingsStore(activeProfileId = profileId)
    private val writeQueue = FakeWriteQueue()
    private val host = FakeServerHost()
    private val profiles = mockk<ProfileManager> {
        every { activeProfileId } returns MutableStateFlow(profileId)
    }

    private fun viewModel() = AniListSettingsViewModel(auth, settings, writeQueue, host, profiles)

    @Test
    fun `a disconnected account shows no toggle and no connect dialog`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(AniListAuthState.Disconnected, state.authState)
        assertFalse(state.hasAccount)
        assertNull(state.connect)
    }

    @Test
    fun `connect starts the page and shows its url`() = runTest {
        val viewModel = viewModel()

        viewModel.startConnect()
        advanceUntilIdle()

        assertEquals(1, host.starts)
        assertEquals("http://192.168.1.20:8091/", viewModel.uiState.value.connect?.serverUrl)
        assertTrue(host.running)
    }

    @Test
    fun `a start failure shows its reason in the dialog`() = runTest {
        host.failWith = R.string.error_network_required
        val viewModel = viewModel()

        viewModel.startConnect()
        advanceUntilIdle()

        val connect = viewModel.uiState.value.connect
        assertNotNull(connect)
        assertNull(connect?.serverUrl)
        assertEquals(R.string.error_network_required, connect?.errorRes)
    }

    @Test
    fun `a saved token connects the active profile and closes the dialog`() = runTest {
        val viewModel = viewModel()
        viewModel.startConnect()
        advanceUntilIdle()

        val result = host.submit("abc.def.ghi")
        runCurrent()

        assertEquals("Mira", result.getOrNull())
        assertEquals(listOf(profileId to "abc.def.ghi"), auth.saved)
        val state = viewModel.uiState.value
        assertNull(state.connect)
        assertEquals(AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L), state.authState)
        assertTrue(state.hasAccount)
        // The answer to the phone still has to leave, then the page stops.
        assertTrue(host.running)
        advanceTimeBy(AniListSettingsViewModel.SUCCESS_RESPONSE_GRACE_MS + 1)
        assertFalse(host.running)
    }

    @Test
    fun `a failed save keeps the dialog open and the account disconnected`() = runTest {
        auth.failure = AniListApiException.Unauthorized()
        val viewModel = viewModel()
        viewModel.startConnect()
        advanceUntilIdle()

        val result = host.submit("abc.def.ghi")
        advanceUntilIdle()

        assertEquals("AniList rejected the access token", result.exceptionOrNull()?.message)
        val state = viewModel.uiState.value
        assertEquals("http://192.168.1.20:8091/", state.connect?.serverUrl)
        assertEquals(AniListAuthState.Disconnected, state.authState)
        assertTrue(host.running)
    }

    @Test
    fun `closing the dialog stops the page`() = runTest {
        val viewModel = viewModel()
        viewModel.startConnect()
        advanceUntilIdle()

        viewModel.closeConnect()
        advanceUntilIdle()

        assertFalse(host.running)
        assertNull(viewModel.uiState.value.connect)
    }

    @Test
    fun `starting again replaces the running page`() = runTest {
        val viewModel = viewModel()
        viewModel.startConnect()
        viewModel.startConnect()

        assertEquals(2, host.starts)
        assertEquals(1, host.stops)
        assertTrue(host.running)
    }

    @Test
    fun `the toggle starts on and switching it off is stored for the active profile`() = runTest {
        auth.state.value = AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L)
        val viewModel = viewModel()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.useForAnime)

        viewModel.setUseForAnime(false)
        advanceUntilIdle()

        assertEquals(listOf(profileId to false), settings.writes)
        assertFalse(viewModel.uiState.value.useForAnime)
        // Settings opened again read the stored value.
        val reopened = viewModel()
        advanceUntilIdle()
        assertFalse(reopened.uiState.value.useForAnime)
    }

    @Test
    fun `disconnect clears the active profile's account`() = runTest {
        auth.state.value = AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.disconnect()
        advanceUntilIdle()

        assertEquals(listOf(profileId), auth.disconnected)
        assertEquals(AniListAuthState.Disconnected, viewModel.uiState.value.authState)
        assertFalse(viewModel.uiState.value.hasAccount)
    }

    @Test
    fun `pending writes are shown as their count`() = runTest {
        writeQueue.count.value = 3
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.pendingCount)

        writeQueue.count.value = 0
        advanceUntilIdle()
        assertEquals(0, viewModel.uiState.value.pendingCount)
    }

    @Test
    fun `an account that needs reconnection reconnects through the same page`() = runTest {
        auth.state.value = AniListAuthState.NeedsReconnection(7L, "Mira", 1_798_761_600_000L)
        val viewModel = viewModel()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.hasAccount)

        viewModel.startConnect()
        host.submit("new.jwt.token")
        runCurrent()

        assertEquals(listOf(profileId to "new.jwt.token"), auth.saved)
        assertEquals(AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L), viewModel.uiState.value.authState)
        assertNull(viewModel.uiState.value.connect)
    }

    @Test
    fun `the expiry is a long date in the device locale`() {
        assertEquals("1 January 2027", formatAniListExpiryDate(1_798_761_600_000L, Locale.UK))
        assertEquals("January 1, 2027", formatAniListExpiryDate(1_798_761_600_000L, Locale.US))
    }

    @Test
    fun `the expiry date does not move back a day west of UTC`() {
        val previous = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            assertEquals("1 January 2027", formatAniListExpiryDate(1_798_761_600_000L, Locale.UK))
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    private class FakeServerHost : AniListConnectServerHost {
        var failWith: Int? = null
        var starts = 0
        var stops = 0
        var running = false
        private var submitToken: (suspend (String) -> Result<String>)? = null

        override fun start(submitToken: suspend (String) -> Result<String>): AniListConnectStart {
            starts++
            failWith?.let { return AniListConnectStart.Failed(it) }
            this.submitToken = submitToken
            running = true
            return AniListConnectStart.Started("http://192.168.1.20:8091/") {
                stops++
                running = false
            }
        }

        suspend fun submit(token: String): Result<String> = submitToken!!.invoke(token)
    }

    private class FakeAuthRepository : AniListAuthRepository {
        override val state = MutableStateFlow<AniListAuthState>(AniListAuthState.Disconnected)
        var failure: Exception? = null
        val saved = mutableListOf<Pair<Int, String>>()
        val disconnected = mutableListOf<Int>()

        override fun state(profileId: Int): Flow<AniListAuthState> = state

        override suspend fun saveToken(profileId: Int, rawToken: String): Result<AniListAuthState.Connected> {
            failure?.let { return Result.failure(it) }
            saved += profileId to rawToken
            val connected = AniListAuthState.Connected(7L, "Mira", 1_798_761_600_000L)
            state.value = connected
            return Result.success(connected)
        }

        override suspend fun disconnect(profileId: Int) {
            disconnected += profileId
            state.value = AniListAuthState.Disconnected
        }

        override suspend fun markNeedsReconnection(profileId: Int) = Unit
        override suspend fun authScope(profileId: Int): AniListAuthScope? = null
        override suspend fun isCurrent(scope: AniListAuthScope): Boolean = false
    }

    /** Shared across ViewModels in a test, like the per-profile DataStore it stands for. */
    private class FakeSettingsStore(private val activeProfileId: Int) : AniListSettingsStore {
        private val values = MutableStateFlow<Map<Int, Boolean>>(emptyMap())
        val writes = mutableListOf<Pair<Int, Boolean>>()

        override fun useAniListForAnime(profileId: Int): Flow<Boolean> =
            values.map { it[profileId] ?: true }

        override val useAniListForAnime = MutableStateFlow(true)

        override suspend fun setUseAniListForAnime(profileId: Int, enabled: Boolean) {
            writes += profileId to enabled
            values.value = values.value + (profileId to enabled)
            if (profileId == activeProfileId) useAniListForAnime.value = enabled
        }
    }

    private class FakeWriteQueue : AniListWriteQueue {
        val count = MutableStateFlow(0)
        override val pendingCount: Flow<Int> = count
        override suspend fun drain(profileId: Int) = Unit
    }
}
