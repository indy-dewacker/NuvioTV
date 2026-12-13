package com.nuvio.tv.data.anilist

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Sends AniList list writes, and keeps the ones AniList has not confirmed in a per-profile queue.
 *
 * Every write is one `mediaWithListEntry` lookup and at most one absolute `saveEntry` or `deleteEntry`, planned by
 * [planAniListWrite] against the entry as it is now, so re-running a queued write is harmless. All
 * writes and drains run one at a time, so an older queued event never lands after a newer one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultAniListWriteQueue(
    private val api: AniListApi,
    private val auth: AniListAuthRepository,
    private val storage: DataStoreAniListWriteQueueStorage,
    activeProfileId: StateFlow<Int>,
    scope: CoroutineScope,
    private val warn: (String) -> Unit = { message -> Log.w(TAG, message) }
) : AniListWriteQueue {
    private val mutex = Mutex()

    override val pendingCount: Flow<Int> = activeProfileId.flatMapLatest(storage::count)

    init {
        scope.launch {
            var previous: Pair<Int, AniListAuthState>? = null
            activeProfileId
                .flatMapLatest { profileId -> auth.state(profileId).map { state -> profileId to state } }
                .collect { current ->
                    val (profileId, state) = current
                    val before = previous?.takeIf { it.first == profileId }?.second
                    previous = current
                    when {
                        // A manual Disconnect drops what was waiting; NeedsReconnection keeps it.
                        state is AniListAuthState.Disconnected && before != null &&
                            before !is AniListAuthState.Disconnected -> storage.clear(profileId)
                        state is AniListAuthState.Connected && before is AniListAuthState.NeedsReconnection ->
                            drain(profileId)
                    }
                }
        }
    }

    /** Writes [event] for the AniList entry [entryKey] (`mal:<id>` or `anilist:<id>`) of [profileId]. */
    suspend fun submit(profileId: Int, entryKey: String, event: AniListWriteEvent) = mutex.withLock {
        val scope = auth.authScope(profileId) ?: return@withLock
        val write = AniListQueuedWrite(entryKey, scope.userId, event)
        if (auth.state(profileId).first() !is AniListAuthState.Connected) {
            storage.put(profileId, write)
            return@withLock
        }
        when (send(scope, write)) {
            // An older event for the same entry is superseded by this one, unless it is a later watch.
            Outcome.DONE -> storage.removeSupersededBy(profileId, write)
            Outcome.RETRY -> storage.put(profileId, write)
        }
    }

    override suspend fun drain(profileId: Int) = mutex.withLock {
        when (auth.state(profileId).first()) {
            AniListAuthState.Disconnected -> {
                storage.clear(profileId)
                return@withLock
            }
            is AniListAuthState.NeedsReconnection -> return@withLock
            is AniListAuthState.Connected -> Unit
        }
        val scope = auth.authScope(profileId) ?: return@withLock
        for (write in storage.read(profileId)) {
            if (write.userId != scope.userId) {
                // Made for another AniList account than the one the profile holds now.
                storage.remove(profileId, write)
                continue
            }
            when (send(scope, write)) {
                // Removed only once AniList answered, so a drain cut short re-sends it, never loses it.
                Outcome.DONE -> storage.remove(profileId, write)
                Outcome.RETRY -> return@withLock
            }
        }
    }

    private suspend fun send(scope: AniListAuthScope, write: AniListQueuedWrite): Outcome {
        val key = aniListMediaKey(write.entryKey) ?: return Outcome.DONE
        return try {
            if (!auth.isCurrent(scope)) return Outcome.RETRY
            val media = api.mediaWithListEntry(scope.accessToken, key)
            if (media == null) {
                warn("AniList has no anime for ${write.entryKey}; the write is dropped")
                return Outcome.DONE
            }
            val plan = planAniListWrite(write.event, media) ?: return Outcome.DONE
            if (!auth.isCurrent(scope)) return Outcome.RETRY
            when (plan) {
                is AniListPlan.Save -> api.saveEntry(
                    scope.accessToken, media.id, plan.write.progress, plan.write.status,
                    startedAt = if (plan.write.setStartDate) today() else null
                )
                is AniListPlan.Delete -> api.deleteEntry(scope.accessToken, plan.listEntryId)
            }
            Outcome.DONE
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: AniListApiException) {
            when (error) {
                is AniListApiException.Unauthorized -> {
                    auth.markNeedsReconnection(scope.profileId)
                    Outcome.RETRY
                }
                is AniListApiException.Invalid -> {
                    // A request AniList refuses as such will be refused again; keeping it would block the queue.
                    warn("AniList refused the write for ${write.entryKey}: ${error.message}")
                    Outcome.DONE
                }
                is AniListApiException.Network,
                is AniListApiException.RateLimited,
                is AniListApiException.Server -> Outcome.RETRY
            }
        }
    }

    private fun today(): AniListDate = LocalDate.now().let { AniListDate(it.year, it.monthValue, it.dayOfMonth) }

    private enum class Outcome { DONE, RETRY }

    private companion object {
        const val TAG = "AniListWriteQueue"
    }
}
