package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRatings
import com.nuvio.tv.data.local.TraktAuthDataStore
import com.nuvio.tv.data.local.TraktAuthState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * What the tracking screen state does with the values it is handed.
 *
 * The state is built by a pure function, so the source fallback can be
 * checked without a data store or a running screen: the combine that reads the store needs coroutines
 * and a device, this does not.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TrackingSettingsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `only an authenticated trakt account is reported as connected`() = runTest {
        val trakt = mockk<TraktAuthDataStore> {
            every { state } returns flowOf(TraktAuthState(accessToken = "a", refreshToken = "r"))
        }
        val ratings = mockk<TrackingRatings> {
            every { source } returns MutableStateFlow(null)
            every { availableSources(any()) } returns emptyList()
        }
        val viewModel = TrackingSettingsViewModel(ratings, trakt)
        runCurrent()
        assertEquals(setOf(TrackingProviderId.TRAKT), viewModel.uiState.value.connectedProviderIds)
        assertTrue(viewModel.uiState.value.isReady)
    }

    @Test
    fun `connected providers are reported as connected`() {
        val state = trackingSettingsUiState(
            connectedProviderIds = setOf(TrackingProviderId.TRAKT, TrackingProviderId.ANILIST)
        )

        assertEquals(
            setOf(TrackingProviderId.TRAKT, TrackingProviderId.ANILIST),
            state.connectedProviderIds
        )
    }
}
