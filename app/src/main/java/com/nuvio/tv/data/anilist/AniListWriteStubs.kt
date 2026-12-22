package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import com.nuvio.tv.core.tracking.TrackingScrobbler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface AniListScrobbler : TrackingScrobbler

/** Stub until the writer ticket: AniList takes no scrobbles yet. */
class NoOpAniListScrobbler : AniListScrobbler {
    override val providerId = TrackingProviderId.ANILIST

    override suspend fun scrobble(action: TrackingScrobbleAction, event: TrackingScrobbleEvent) = Unit
}

interface AniListWriteQueue {
    /** Writes waiting for the active profile. */
    val pendingCount: Flow<Int>

    /** Writes AniList has not confirmed yet for the active profile, oldest first. */
    val pendingWrites: Flow<List<AniListQueuedWrite>>
        get() = flowOf(emptyList())

    suspend fun drain(profileId: Int)
}

/** Stub until the writer ticket: nothing is ever queued. */
class EmptyAniListWriteQueue : AniListWriteQueue {
    override val pendingCount: Flow<Int> = flowOf(0)

    override suspend fun drain(profileId: Int) = Unit
}
