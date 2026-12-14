package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.simkl.SimklAnimeIdPreference
import com.nuvio.tv.data.simkl.SimklRewatchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * What the tracking screen state does with the values it is handed.
 *
 * The state is built by a pure function, so the rewatch preferences and the source fallback can be
 * checked without a data store or a running screen: the combine that reads the store needs coroutines
 * and a device, this does not.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TrackingSettingsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `rewatch settings reach the state exactly as they are stored`() {
        val state = trackingSettingsUiState(
            connectedProviderIds = setOf(TrackingProviderId.SIMKL),
            simklPreferences = SimklTrackingPreferences(
                animeIdPreference = SimklAnimeIdPreference.MAL,
                rewatchMode = SimklRewatchMode.SEMI_AUTOMATIC,
                watchedThresholdPercent = 92
            )
        )

        assertEquals(SimklAnimeIdPreference.MAL, state.simklAnimeIdPreference)
        assertEquals(SimklRewatchMode.SEMI_AUTOMATIC, state.simklRewatchMode)
        assertEquals(92, state.simklWatchedThresholdPercent)
        assertTrue(state.isReady)
    }

    @Test
    fun `rewatch defaults stay off on the threshold mobile ships`() {
        val state = trackingSettingsUiState(
            connectedProviderIds = emptySet(),
            simklPreferences = SimklTrackingPreferences()
        )

        // Off is the default on both platforms. A device that never opened this screen must not
        // start writing rewatch sessions into the account.
        assertEquals(SimklRewatchMode.OFF, state.simklRewatchMode)
        assertEquals(
            TraktSettingsDataStore.DEFAULT_SIMKL_WATCHED_THRESHOLD_PERCENT,
            state.simklWatchedThresholdPercent
        )
    }

    @Test
    fun `connected providers are reported as connected`() {
        val state = trackingSettingsUiState(
            connectedProviderIds = setOf(TrackingProviderId.TRAKT, TrackingProviderId.SIMKL),
            simklPreferences = SimklTrackingPreferences()
        )

        assertEquals(
            setOf(TrackingProviderId.TRAKT, TrackingProviderId.SIMKL),
            state.connectedProviderIds
        )
    }
}
