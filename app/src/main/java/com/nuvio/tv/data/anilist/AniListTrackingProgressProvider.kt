package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.ListStatusLookup
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.domain.model.WatchProgress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reads the user's AniList anime list into Nuvio's watched model: watched episodes and movies, and
 * Next Up seeds. Refreshes follow the shared tracker rules: started by a consumer or the user, never
 * by a timer; overlapping ones coalesce; one collection request each; the last complete copy is
 * cached per profile and AniList account, on disk too, and kept when a refresh fails.
 */
class AniListTrackingProgressProvider(
    private val api: AniListApi,
    private val auth: AniListAuthRepository,
    private val writeQueue: AniListWriteQueue,
    private val storage: AniListCollectionStorage,
    private val activeProfileId: StateFlow<Int>,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis
) : TrackingProgressProvider {
    override val providerId = TrackingProviderId.ANILIST

    private data class Cache(val profileId: Int, val userId: Long, val entries: List<AniListEntry>)

    /** When the last refresh of one profile and account ran, and when the next automatic one may. */
    private data class RefreshMark(val profileId: Int, val userId: Long, val nextAutomaticAtEpochMs: Long)

    private val cache = MutableStateFlow<Cache?>(null)
    private val optimistic = MutableStateFlow<Map<String, AniListWatchEntry>>(emptyMap())

    /**
     * Bookmark picks and queued writes, shown over the list until a read that started after AniList
     * decided on them. Each carries its AniList account, so it never shows for another one.
     */
    private val held = MutableStateFlow<List<AniListQueuedWrite>>(emptyList())

    /** Picks handed to the queue that it may not list as pending yet. */
    private val submitting: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val cacheMutex = Mutex()
    private val refreshMutex = Mutex()
    private var inFlight: Deferred<Unit>? = null
    @Volatile private var refreshMark: RefreshMark? = null

    init {
        scope.launch {
            combine(activeProfileId, auth.state) { profileId, _ -> profileId }
                .collectLatest { profileId -> followScope(profileId) }
        }
        scope.launch {
            var previous = emptyList<AniListQueuedWrite>()
            writeQueue.pendingWrites.collect { pending ->
                val replaced = replacedUnsent(previous, pending)
                previous = pending
                val replacedEntries = replaced.mapTo(hashSetOf()) { it.entry }
                held.update { current ->
                    current.filterNot { write ->
                        write in replaced ||
                            (write.isPick && write.submissionId !in submitting && write.entry in replacedEntries)
                    }.mergedWith(pending)
                }
            }
        }
    }

    override val isAuthenticated: Flow<Boolean> =
        auth.state.map { state -> state is AniListAuthState.Connected }.distinctUntilChanged()

    private val projection: Flow<AniListProgressProjection> =
        combine(cache, optimistic, held, activeProfileId, auth.state) { cached, overrides, writes, profileId, state ->
            projectionOf(cached?.takeIf { it.profileId == profileId }, overrides, writes, state)
        }

    override val remoteProgressLoaded: Flow<Boolean> =
        combine(cache, activeProfileId) { cached, profileId -> cached?.profileId == profileId }
            .distinctUntilChanged()

    /** Where the user stopped inside an episode is Nuvio's, never AniList's. */
    override val allProgress: Flow<List<WatchProgress>> = flowOf(emptyList())

    override val nextUpSeeds: Flow<List<WatchProgress>> = projection.map { it.nextUpSeeds }.loadOnStart()

    /** The list status per catalog item; empty until a list is cached, and it never blocks. */
    val listStatusLookup: Flow<ListStatusLookup> = projection.map { it.listStatusLookup }.loadOnStart()

    override val rewatchingSeriesIds: Flow<Set<String>> = projection.map { it.rewatchingSeriesIds }.loadOnStart()

    override val watchedMovieIds: Flow<Set<String>> = projection.map { it.watchedMovieIds }.loadOnStart()

    override fun episodeProgress(contentId: String): Flow<Map<Pair<Int, Int>, WatchProgress>> =
        projection.map { it.episodeProgress(contentId) }.loadOnStart()

    override fun airedEpisodeOrder(contentId: String): Flow<List<Pair<Int, Int>>> = flowOf(emptyList())

    /** AniList counts episodes per entry from 1, so only the episode number is compared with the progress. */
    override fun isWatched(contentId: String, videoId: String?, season: Int?, episode: Int?): Flow<Boolean> =
        projection.map { it.isWatched(contentId, episode) }.loadOnStart()

    /** The list entry of [contentId] as it shows now, or null when it is not on the list. */
    internal fun listEntry(contentId: String): Flow<AniListWatchEntry?> =
        projection.map { it.entry(contentId) }.loadOnStart()

    /** Every id the title of [contentId] is known by; just [contentId] when it is not on the list. */
    internal fun idsOf(contentId: String): Set<String> =
        currentProjection().entry(contentId)?.aliases.orEmpty() + contentId

    /** Shows [event], picked for [contentId], at once; [pickSubmitted] follows when the queue has it. */
    internal fun showPick(userId: Long, contentId: String, event: AniListWriteEvent): AniListQueuedWrite? {
        val key = keyOf(contentId) ?: return null
        val pick = AniListQueuedWrite(key, userId, event, PICK_ID_PREFIX + UUID.randomUUID())
        submitting += pick.submissionId
        held.update { it + pick }
        // An episode marked just before sits above the held writes, so the pick goes on top of it too.
        optimistic.update { overrides ->
            val marked = overrides[key]?.let { aniListEntryAfter(it, key, event) }
            if (marked == null) overrides else overrides + (key to marked)
        }
        return pick
    }

    /**
     * The queue has [pick] now. While it lists a write for that entry, the queue's copy is the one
     * shown, as the pick may have been replaced unsent. Otherwise AniList decided and the pick stays.
     */
    internal suspend fun pickSubmitted(pick: AniListQueuedWrite) {
        submitting -= pick.submissionId
        val queued = writeQueue.pendingWrites.first().filter { it.entry == pick.entry }
        if (queued.isNotEmpty()) held.update { current -> (current - pick).mergedWith(queued) }
    }

    /** Writes that left the queue because a newer one for their entry took their place. */
    private fun replacedUnsent(
        previous: List<AniListQueuedWrite>,
        pending: List<AniListQueuedWrite>
    ): Set<AniListQueuedWrite> {
        val previousIds = previous.mapTo(hashSetOf(), AniListQueuedWrite::submissionId)
        val pendingIds = pending.mapTo(hashSetOf(), AniListQueuedWrite::submissionId)
        val added = pending.filterNot { it.submissionId in previousIds }.mapTo(hashSetOf()) { it.entry }
        return previous.filterTo(hashSetOf()) { it.submissionId !in pendingIds && it.entry in added }
    }

    private fun List<AniListQueuedWrite>.mergedWith(queued: List<AniListQueuedWrite>): List<AniListQueuedWrite> {
        val ids = queued.mapTo(hashSetOf(), AniListQueuedWrite::submissionId)
        return filterNot { it.submissionId in ids } + queued
    }

    private val AniListQueuedWrite.entry: Pair<Long, String>
        get() = userId to entryKey

    private val AniListQueuedWrite.isPick: Boolean
        get() = submissionId.startsWith(PICK_ID_PREFIX)

    override suspend fun watchedShowEpisodes(): Map<String, Set<Pair<Int, Int>>> {
        refresh(TrackingRefreshIntent.AUTOMATIC)
        return currentProjection().watchedShowEpisodes
    }

    override suspend fun showIdSiblings(): Map<String, Set<String>> = emptyMap()

    override suspend fun refresh(intent: TrackingRefreshIntent) {
        val run = refreshMutex.withLock {
            inFlight?.takeIf(Deferred<Unit>::isActive) ?: scope.async { runRefresh(intent) }.also { inFlight = it }
        }
        run.await()
    }

    /** AniList holds no position inside an episode, so there is nothing to remove there. */
    override suspend fun removeProgress(contentId: String, season: Int?, episode: Int?) = Unit

    override fun applyOptimisticProgress(progress: WatchProgress, quiet: Boolean) {
        if (!progress.isCompleted()) return
        val key = keyOf(progress.contentId) ?: return
        optimistic.value = optimistic.value.let { overrides ->
            val base = overrides[key] ?: currentProjection().entry(key)
            val episode = progress.episode
            val isMovie = episode == null && progress.contentType == "movie"
            overrides + (key to (base ?: emptyWatchEntry(key, isMovie)).afterWatched(episode))
        }
    }

    /** AniList keeps a counter, so unwatching episode N also unwatches every later one. */
    override fun applyOptimisticRemoval(contentId: String, season: Int?, episode: Int?) {
        val key = keyOf(contentId) ?: return
        optimistic.value = optimistic.value.let { overrides ->
            val base = overrides[key] ?: currentProjection().entry(key) ?: return
            overrides + (key to base.afterUnmarked(episode))
        }
    }

    override fun optimisticRestorePoint(contentId: String): () -> Unit {
        val key = keyOf(contentId) ?: return {}
        val before = optimistic.value[key]
        return {
            optimistic.update { overrides -> if (before == null) overrides - key else overrides + (key to before) }
        }
    }

    override fun clearOptimistic() {
        optimistic.value = emptyMap()
    }

    override fun isHiddenFromProgress(contentId: String): Boolean = false

    override suspend fun prepareNextUpSeed(progress: WatchProgress): WatchProgress = progress

    private suspend fun runRefresh(intent: TrackingRefreshIntent) {
        val profileId = activeProfileId.value
        val state = auth.state(profileId).first() as? AniListAuthState.Connected ?: return
        if (!isDue(intent, profileId, state.userId)) return
        try {
            writeQueue.drain(profileId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // The queue keeps what it could not send; the read goes ahead.
        }
        val authScope = auth.authScope(profileId) ?: return
        // What AniList has decided on before the read is in the list this read returns.
        val pendingIds = writeQueue.pendingWrites.first().mapTo(hashSetOf(), AniListQueuedWrite::submissionId)
        val settled = held.value.filter {
            it.userId == authScope.userId && it.submissionId !in pendingIds && it.submissionId !in submitting
        }.toSet()
        val entries = try {
            api.animeListCollection(authScope.accessToken, authScope.userId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            if (error is AniListApiException.Unauthorized && auth.isCurrent(authScope)) {
                auth.markNeedsReconnection(profileId)
            }
            val retryAfterMs = (error as? AniListApiException.RateLimited)?.retryAfterSeconds?.times(1_000L)
            refreshMark = RefreshMark(profileId, authScope.userId, now() + maxOf(ERROR_RETRY_MS, retryAfterMs ?: 0L))
            return
        }
        cacheMutex.withLock {
            // A profile switch or a reconnect to another user during the request discards its result.
            if (activeProfileId.value != profileId || !auth.isCurrent(authScope)) return
            val snapshot = AniListCollectionSnapshot(authScope.userId, entries)
            try {
                storage.save(profileId, snapshot)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // The list is still shown; the disk copy catches up on the next refresh.
            }
            cache.value = Cache(profileId, authScope.userId, entries)
            optimistic.value = emptyMap()
            held.update { current -> current.filterNot { it in settled } }
            refreshMark = RefreshMark(profileId, authScope.userId, now() + AUTOMATIC_INTERVAL_MS)
        }
    }

    private fun isDue(intent: TrackingRefreshIntent, profileId: Int, userId: Long): Boolean {
        if (intent != TrackingRefreshIntent.AUTOMATIC) return true
        val mark = refreshMark?.takeIf { it.profileId == profileId && it.userId == userId } ?: return true
        return now() >= mark.nextAutomaticAtEpochMs
    }

    /** Restores the active profile's disk copy for its AniList account, and drops it on disconnect. */
    private suspend fun followScope(profileId: Int) = cacheMutex.withLock {
        val userId = auth.state(profileId).first().userId
        val current = cache.value
        if (current != null && current.profileId == profileId && current.userId == userId) return@withLock
        cache.value = null
        optimistic.value = emptyMap()
        if (userId == null) {
            storage.remove(profileId)
            return@withLock
        }
        val restored = storage.load(profileId)?.takeIf { it.userId == userId } ?: return@withLock
        if (activeProfileId.value == profileId) cache.value = Cache(profileId, userId, restored.entries)
    }

    private fun currentProjection(): AniListProgressProjection = projectionOf(
        cache.value?.takeIf { it.profileId == activeProfileId.value },
        optimistic.value,
        held.value,
        auth.state.value
    )

    private fun projectionOf(
        cached: Cache?,
        overrides: Map<String, AniListWatchEntry>,
        writes: List<AniListQueuedWrite>,
        state: AniListAuthState
    ): AniListProgressProjection {
        val userId = state.userId
        return AniListProgressProjection(cached?.entries.orEmpty(), overrides, writes.filter { it.userId == userId })
    }

    private val AniListAuthState.userId: Long?
        get() = when (this) {
            is AniListAuthState.Connected -> userId
            is AniListAuthState.NeedsReconnection -> userId
            AniListAuthState.Disconnected -> null
        }

    private fun keyOf(contentId: String): String? = currentProjection().keyFor(contentId)

    private fun <T> Flow<T>.loadOnStart(): Flow<T> = onStart {
        scope.launch { refresh(TrackingRefreshIntent.AUTOMATIC) }
    }.distinctUntilChanged()

    companion object {
        const val AUTOMATIC_INTERVAL_MS = 15L * 60 * 1_000
        const val ERROR_RETRY_MS = 60_000L
        private const val PICK_ID_PREFIX = "pick:"
    }
}
