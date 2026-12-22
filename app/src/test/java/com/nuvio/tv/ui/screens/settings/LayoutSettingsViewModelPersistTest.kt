package com.nuvio.tv.ui.screens.settings

import android.content.Context
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.repository.MetaRepository
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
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
            addonRepository = mockk(relaxed = true),
            metaRepository = mockk(relaxed = true)
        )
        runCurrent()

        viewModel.onEvent(LayoutSettingsEvent.SetHideUnreleasedContent(true))
        runCurrent()

        coVerify(exactly = 1) { layoutPrefs.setHideUnreleasedContent(true) }
    }

    @Test
    fun `changing prefer external meta addon clears cached metadata`() = runTest(mainDispatcher.dispatcher) {
        val metaRepository = mockk<MetaRepository>(relaxed = true)
        val viewModel = LayoutSettingsViewModel(
            context = mockk<Context>(relaxed = true),
            layoutPreferenceDataStore = mockk(relaxed = true),
            streamBadgeSettingsDataStore = mockk(relaxed = true),
            watchProgressSettingsDataStore = mockk(relaxed = true),
            addonRepository = mockk(relaxed = true),
            metaRepository = metaRepository
        )
        runCurrent()

        viewModel.onEvent(LayoutSettingsEvent.SetPreferExternalMetaAddonDetail(true))
        runCurrent()

        verify(exactly = 1) { metaRepository.clearCache() }
    }
}
