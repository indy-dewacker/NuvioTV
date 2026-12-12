package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingCapability
import com.nuvio.tv.core.tracking.TrackingProvider
import com.nuvio.tv.core.tracking.TrackingProviderDescriptor
import com.nuvio.tv.core.tracking.TrackingProviderId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class AniListTrackingProvider(
    authRepository: AniListAuthRepository,
    override val scrobbler: AniListScrobbler,
    scope: CoroutineScope
) : TrackingProvider {
    override val descriptor = TrackingProviderDescriptor(
        id = TrackingProviderId.ANILIST,
        displayName = "AniList",
        capabilities = setOf(
            TrackingCapability.AUTHENTICATION,
            TrackingCapability.WATCHED_READ,
            TrackingCapability.WATCHED_WRITE,
            TrackingCapability.PROGRESS_READ,
            TrackingCapability.SCROBBLE
        )
    )

    /** A profile that needs reconnection still counts: its writes queue for AniList. */
    override val isAuthenticated: StateFlow<Boolean> = authRepository.state
        .map { state -> state !is AniListAuthState.Disconnected }
        .stateIn(scope, SharingStarted.Eagerly, authRepository.state.value !is AniListAuthState.Disconnected)
}
