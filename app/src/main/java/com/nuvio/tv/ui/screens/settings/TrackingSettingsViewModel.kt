package com.nuvio.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRatings
import com.nuvio.tv.data.local.TraktAuthDataStore
import com.nuvio.tv.data.mdblist.MdbListAuthStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrackingSettingsUiState(
    val connectedProviderIds: Set<TrackingProviderId> = emptySet(),
    val ratingSource: TrackingProviderId? = null,
    val availableRatingSources: List<TrackingProviderId> = emptyList(),
    val isReady: Boolean = false
)

/**
 * The screen state for one set of emitted values.
 *
 * Pure on purpose, so it can be reasoned about and tested with plain values instead of a data
 * store. A null [connectedProviderIds] means the stored credentials do not belong to the profile the
 * app is showing, so nothing can be read yet and the state stays [TrackingSettingsUiState.isReady]
 * false; every other caller reaches it once the providers answered.
 */
internal fun trackingSettingsUiState(
    connectedProviderIds: Set<TrackingProviderId>?,
    ratingSource: TrackingProviderId? = null,
    availableRatingSources: (Set<TrackingProviderId>) -> List<TrackingProviderId> = { emptyList() }
): TrackingSettingsUiState {
    if (connectedProviderIds == null) return TrackingSettingsUiState()
    return TrackingSettingsUiState(
        connectedProviderIds = connectedProviderIds,
        ratingSource = ratingSource?.takeIf { it in connectedProviderIds },
        availableRatingSources = availableRatingSources(connectedProviderIds),
        isReady = true
    )
}

@HiltViewModel
class TrackingSettingsViewModel @Inject constructor(
    private val trackingRatings: TrackingRatings,
    traktAuthDataStore: TraktAuthDataStore,
    mdbListAuth: MdbListAuthStore,
    profiles: ProfileManager
) : ViewModel() {
    private val _uiState = MutableStateFlow(TrackingSettingsUiState())
    val uiState: StateFlow<TrackingSettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val connected = combine(traktAuthDataStore.state, mdbListAuth.state, profiles.activeProfileId) { trakt, mdblist, profileId ->
                if (mdblist.scope.profileId != profileId) null else buildSet<TrackingProviderId> {
                    if (trakt.isAuthenticated) add(TrackingProviderId.TRAKT)
                    if (mdblist.isAuthenticated) add(TrackingProviderId.MDBLIST)
                }
            }
            combine(
                connected,
                trackingRatings.source
            ) { connectedProviderIds, ratingSource ->
                trackingSettingsUiState(
                    connectedProviderIds = connectedProviderIds,
                    ratingSource = ratingSource,
                    availableRatingSources = trackingRatings::availableSources
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    fun selectRatingSource(source: TrackingProviderId?) {
        viewModelScope.launch {
            trackingRatings.setSource(source)
        }
    }
}
