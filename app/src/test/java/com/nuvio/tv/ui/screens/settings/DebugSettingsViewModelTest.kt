package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DebugSettingsViewModelTest {
    private val layout = mockk<LayoutPreferenceDataStore>(relaxed = true) {
        every { composeHighlighterEnabled } returns MutableStateFlow(true)
    }
    private val player = mockk<PlayerSettingsDataStore>(relaxed = true) {
        every { playerSettings } returns MutableStateFlow(PlayerSettings(enableBufferLogs = true))
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the remaining debug toggles show their stored state and save changes`() {
        val viewModel = DebugSettingsViewModel(layout, player)

        assertTrue(viewModel.uiState.value.composeHighlighterEnabled)
        assertTrue(viewModel.uiState.value.bufferLogsEnabled)

        viewModel.onEvent(DebugSettingsEvent.ToggleComposeHighlighter(false))
        viewModel.onEvent(DebugSettingsEvent.ToggleBufferLogs(false))

        coVerify { layout.setComposeHighlighterEnabled(false) }
        coVerify { player.setEnableBufferLogs(false) }
    }
}
