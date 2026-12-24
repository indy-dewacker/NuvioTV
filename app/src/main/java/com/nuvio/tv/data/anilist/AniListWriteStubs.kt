package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackingScrobbler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface AniListScrobbler : TrackingScrobbler

interface AniListWriteQueue {
    /** Writes waiting for the active profile. */
    val pendingCount: Flow<Int>

    /** Writes AniList has not confirmed yet for the active profile, oldest first. */
    val pendingWrites: Flow<List<AniListQueuedWrite>>
        get() = flowOf(emptyList())

    suspend fun drain(profileId: Int)
}
