package com.nuvio.tv.ui.screens.settings

import android.content.Context
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** Layout settings are local-only (spec #22): a change is written to the profile's layout store. */
@OptIn(ExperimentalCoroutinesApi::class)
class LayoutSettingsViewModelPersistTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `changing a layout setting persists it locally`() = runTest(mainDispatcher.dispatcher) {
        val layoutPrefs = mockk<LayoutPreferenceDataStore>(relaxed = true)
        val viewModel = LayoutSettingsViewModel(
            context = mockk<Context>(relaxed = true),
            layoutPreferenceDataStore = layoutPrefs,
            streamBadgeSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            trailerSettingsDataStore = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            metaRepository = mockk(relaxed = true)
        )
        runCurrent()

        viewModel.onEvent(LayoutSettingsEvent.SetHideUnreleasedContent(true))
        runCurrent()

        coVerify(exactly = 1) { layoutPrefs.setHideUnreleasedContent(true) }
    }
}
