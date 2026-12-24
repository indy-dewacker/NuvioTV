package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class NoOpAniListScrobbler : AniListScrobbler {
    override val providerId = TrackingProviderId.ANILIST

    override suspend fun scrobble(action: TrackingScrobbleAction, event: TrackingScrobbleEvent) = Unit
}

/** Nothing is ever queued. */
class EmptyAniListWriteQueue : AniListWriteQueue {
    override val pendingCount: Flow<Int> = flowOf(0)

    override suspend fun drain(profileId: Int) = Unit
}
