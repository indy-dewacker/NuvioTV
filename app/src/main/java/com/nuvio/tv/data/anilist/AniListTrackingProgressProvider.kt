package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.ListStatusLookup
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.domain.model.WatchProgress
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
    private val cacheMutex = Mutex()
    private val refreshMutex = Mutex()
    private var inFlight: Deferred<Unit>? = null
    @Volatile private var refreshMark: RefreshMark? = null

    init {
        scope.launch {
            combine(activeProfileId, auth.state) { profileId, _ -> profileId }
                .collectLatest { profileId -> followScope(profileId) }
        }
    }

    override val isAuthenticated: Flow<Boolean> =
        auth.state.map { state -> state is AniListAuthState.Connected }.distinctUntilChanged()

    private val projection: Flow<AniListProgressProjection> =
        combine(cache, optimistic, activeProfileId) { cached, overrides, profileId ->
            projectionOf(cached?.takeIf { it.profileId == profileId }, overrides)
        }

    override val remoteProgressLoaded: Flow<Boolean> =
        combine(cache, activeProfileId) { cached, profileId -> cached?.profileId == profileId }
            .distinctUntilChanged()

    /** Where the user stopped inside an episode is Nuvio's, never AniList's. */
    override val allProgress: Flow<List<WatchProgress>> = flowOf(emptyList())

    override val nextUpSeeds: Flow<List<WatchProgress>> = projection.map { it.nextUpSeeds }.loadOnStart()

    /** The list status per catalog item; empty until a list is cached, and it never blocks. */
    val listStatusLookup: Flow<ListStatusLookup> = projection.map { it.listStatusLookup }.loadOnStart()

    override val watchedMovieIds: Flow<Set<String>> = projection.map { it.watchedMovieIds }.loadOnStart()

    override fun episodeProgress(contentId: String): Flow<Map<Pair<Int, Int>, WatchProgress>> =
        projection.map { it.episodeProgress(contentId) }.loadOnStart()

    override fun airedEpisodeOrder(contentId: String): Flow<List<Pair<Int, Int>>> = flowOf(emptyList())

    /** AniList counts episodes per entry from 1, so only the episode number is compared with the progress. */
    override fun isWatched(contentId: String, videoId: String?, season: Int?, episode: Int?): Flow<Boolean> =
        projection.map { it.isWatched(contentId, episode) }.loadOnStart()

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
            val next = when {
                episode != null -> (base ?: emptyEntry(key, isMovie = false)).let { entry ->
                    entry.copy(
                        progress = maxOf(entry.progress, episode),
                        status = if (entry.status == AniListStatus.COMPLETED) entry.status else AniListStatus.CURRENT
                    )
                }
                else -> (base ?: emptyEntry(key, isMovie = progress.contentType == "movie"))
                    .copy(status = AniListStatus.COMPLETED)
            }
            overrides + (key to next)
        }
    }

    /** AniList keeps a counter, so unwatching episode N also unwatches every later one. */
    override fun applyOptimisticRemoval(contentId: String, season: Int?, episode: Int?) {
        val key = keyOf(contentId) ?: return
        optimistic.value = optimistic.value.let { overrides ->
            val base = overrides[key] ?: currentProjection().entry(key) ?: return
            val next = if (episode != null) {
                base.copy(
                    progress = minOf(base.watchedCount, episode - 1).coerceAtLeast(0),
                    status = if (base.status == AniListStatus.COMPLETED) AniListStatus.CURRENT else base.status
                )
            } else {
                base.copy(progress = 0, status = AniListStatus.CURRENT)
            }
            overrides + (key to next)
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
        val userId = when (val state = auth.state(profileId).first()) {
            is AniListAuthState.Connected -> state.userId
            is AniListAuthState.NeedsReconnection -> state.userId
            AniListAuthState.Disconnected -> null
        }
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

    private fun currentProjection(): AniListProgressProjection =
        projectionOf(cache.value?.takeIf { it.profileId == activeProfileId.value }, optimistic.value)

    private fun projectionOf(cached: Cache?, overrides: Map<String, AniListWatchEntry>): AniListProgressProjection =
        AniListProgressProjection(cached?.entries.orEmpty(), overrides)

    private fun keyOf(contentId: String): String? =
        currentProjection().entry(contentId)?.key ?: AniListProgressProjection.keyOf(contentId)

    private fun emptyEntry(key: String, isMovie: Boolean) = AniListWatchEntry(
        key = key,
        mediaId = null,
        idMal = null,
        status = AniListStatus.CURRENT,
        progress = 0,
        episodes = null,
        isMovie = isMovie,
        updatedAtEpochSec = null
    )

    private fun <T> Flow<T>.loadOnStart(): Flow<T> = onStart {
        scope.launch { refresh(TrackingRefreshIntent.AUTOMATIC) }
    }.distinctUntilChanged()

    companion object {
        const val AUTOMATIC_INTERVAL_MS = 15L * 60 * 1_000
        const val ERROR_RETRY_MS = 60_000L
    }
}
