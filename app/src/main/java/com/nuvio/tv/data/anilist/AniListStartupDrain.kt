package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends the AniList writes that failed in an earlier run, once per process start, for the active
 * profile as soon as it is ready. A profile that needs reconnection keeps them (see [AniListWriteQueue.drain]).
 */
@Singleton
class AniListStartupDrain @Inject constructor(
    private val aniListWriteQueue: AniListWriteQueue,
    private val profileManager: ProfileManager
) {
    private val started = AtomicBoolean(false)

    fun start(scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            profileManager.activeProfileReady.first { ready -> ready }
            aniListWriteQueue.drain(profileManager.activeProfileId.value)
        }
    }
}
