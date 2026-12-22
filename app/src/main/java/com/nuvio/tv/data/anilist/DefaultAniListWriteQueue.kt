package com.nuvio.tv.data.anilist

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

/**
 * Sends AniList list writes. Each is stored in a per-profile queue before it is sent, and stays there
 * until AniList accepts or definitively rejects it.
 *
 * Every write is one `mediaWithListEntry` lookup and at most one absolute `saveEntry` or `deleteEntry`, planned by
 * [planAniListWrite] against the entry as it is now, so re-running a queued write is harmless. All
 * sends and drains run one at a time and go through the queue in order, so a write is never sent before
 * an older one still waiting for its entry.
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

    override val pendingWrites: Flow<List<AniListQueuedWrite>> = activeProfileId.flatMapLatest(storage::writes)

    override val pendingCount: Flow<Int> = pendingWrites.map { it.size }.distinctUntilChanged()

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
    suspend fun submit(profileId: Int, entryKey: String, event: AniListWriteEvent) =
        submit(profileId, mapOf(entryKey to event))

    /**
     * Writes one event per entry key. All of them are stored before the first is sent, so a caller
     * cancelled from then on (the screen closed, the process died) leaves them for the next drain.
     */
    suspend fun submit(profileId: Int, events: Map<String, AniListWriteEvent>) {
        // Not cancellable and outside the mutex: a mark is kept even if its caller leaves at once.
        val (scope, writes) = withContext(NonCancellable) {
            val scope = auth.authScope(profileId) ?: return@withContext null
            scope to events.map { (entryKey, event) ->
                AniListQueuedWrite(entryKey, scope.userId, event, UUID.randomUUID().toString())
                    .also { storage.put(profileId, it) }
            }
        } ?: return
        for (write in writes) {
            mutex.withLock { sendThrough(scope, write) }
        }
    }

    /** Sends the writes waiting for [write]'s entry, oldest first, up to [write] itself. */
    private suspend fun sendThrough(scope: AniListAuthScope, write: AniListQueuedWrite) {
        val profileId = scope.profileId
        if (auth.state(profileId).first() !is AniListAuthState.Connected) return
        val queue = storage.read(profileId)
        // No longer queued: a newer write replaced it, or it was sent or dropped while this one waited.
        val last = queue.indexOf(write)
        if (last < 0) return
        for (queued in queue.take(last + 1)) {
            if (queued.entryKey == write.entryKey && sendQueued(scope, queued) == Outcome.RETRY) return
        }
    }

    /** Sends one stored write and removes it once AniList decided, so one cut short is re-sent, not lost. */
    private suspend fun sendQueued(scope: AniListAuthScope, write: AniListQueuedWrite): Outcome {
        // A newer write can replace this one while the ones before it are being sent.
        if (write !in storage.read(scope.profileId)) return Outcome.DONE
        // Made for another AniList account than the one the profile holds now: dropped unsent.
        val outcome = if (write.userId != scope.userId) Outcome.DONE else send(scope, write)
        if (outcome == Outcome.DONE) storage.remove(scope.profileId, write)
        return outcome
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
            if (sendQueued(scope, write) == Outcome.RETRY) return@withLock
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
                    startedAt = if (plan.write.setStartDate) today() else null,
                    repeat = plan.write.repeat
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
                is AniListApiException.Invalid -> if (error.definitive) {
                    // A request AniList refuses as such will be refused again; keeping it would block the queue.
                    warn("AniList refused the write for ${write.entryKey}: ${error.message}")
                    Outcome.DONE
                } else {
                    warn("No AniList answer for ${write.entryKey}, the write stays queued: ${error.message}")
                    Outcome.RETRY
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
