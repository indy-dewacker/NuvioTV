package com.nuvio.tv.core.calendar

import android.util.Log
import com.nuvio.tv.core.player.PlayerSessionTracker
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.CalendarSnapshot
import com.nuvio.tv.data.local.CalendarStore
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.core.util.parseEpisodeReleaseInstant
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import com.nuvio.tv.domain.model.CalendarSeries
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Year
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CalendarRepository"
internal const val CALENDAR_FETCH_CONCURRENCY = 3
internal const val CALENDAR_FETCH_BATCH_SIZE = 6
private const val TARGETS_SHARE_TIMEOUT_MS = 5_000L
private const val SOURCE_WAIT_MS = 15_000L

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class CalendarRepository @Inject constructor(
    private val store: CalendarStore,
    private val metaRepository: MetaRepository,
    profileManager: ProfileManager,
    libraryRepository: LibraryRepository,
    watchProgressRepository: WatchProgressRepository,
    private val cwEnrichmentCache: ContinueWatchingEnrichmentCache,
    private val aniListAiring: AniListAiringCalendar
) {
    private data class Loaded(val key: String, val snapshot: CalendarSnapshot)
    private data class FollowSources(
        val library: List<LibraryEntry>,
        val progress: List<WatchProgress>,
        val watched: List<WatchedItem>,
        val seeds: List<WatchProgress>
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loadMutex = Mutex()
    private val loaded = MutableStateFlow<Loaded?>(null)
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val pendingLock = Any()
    private var pendingAll = false
    private val pendingIds = HashSet<String>()
    private val fetchPermits = Semaphore(CALENDAR_FETCH_CONCURRENCY)
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private val _completedRefreshes = MutableStateFlow(0)
    val completedRefreshes: StateFlow<Int> = _completedRefreshes.asStateFlow()

    /**
     * The calendar is local-only (spec #22): one snapshot per profile under `local_p<profileId>`.
     * A snapshot saved earlier under a signed-in `<userId>_p<profileId>` key is not migrated.
     */
    private val cacheKey: Flow<String> = profileManager.activeProfileId
        .map { profileId -> "local_p$profileId" }
        .distinctUntilChanged()

    private val snapshots: Flow<CalendarSnapshot> = cacheKey.flatMapLatest { key ->
        flow {
            ensureLoaded(key)
            emitAll(loaded.mapNotNull { state -> state?.takeIf { it.key == key }?.snapshot })
        }
    }

    val premiereTargets: Flow<List<CalendarTarget>> = combine(
        libraryRepository.libraryItems,
        watchProgressRepository.allProgress
            .map { progress ->
                progress.mapTo(HashSet()) { it.contentId } to
                    progress.mapNotNullTo(HashSet()) { videoSeriesId(it.videoId) }
            }
            .distinctUntilChanged()
    ) { library, (progressContentIds, progressSeriesIds) ->
        calendarPremiereCandidates(
            library = library,
            progressContentIds = progressContentIds,
            progressSeriesIds = progressSeriesIds,
            watchedEpisodes = watchProgressRepository.getWatchedShowEpisodes(),
            siblings = watchProgressRepository.getShowIdSiblings(),
            isDropped = watchProgressRepository::isDroppedShow,
            currentYear = Year.now().value
        )
    }.distinctUntilChanged()
        .shareIn(scope, SharingStarted.WhileSubscribed(TARGETS_SHARE_TIMEOUT_MS), replay = 1)

    private val upcomingIds: Flow<Set<String>> = combine(
        snapshots.map { snapshot ->
            val nowMs = System.currentTimeMillis()
            snapshot.series.asSequence()
                .filter { series ->
                    series.episodes.any { episode ->
                        (parseEpisodeReleaseInstant(episode.released)?.toEpochMilli() ?: 0L) > nowMs
                    }
                }
                .mapTo(HashSet()) { it.contentId }
        },
        cwEnrichmentCache.snapshotVersion.map {
            cwEnrichmentCache.getNextUpSnapshot().asSequence()
                .filterNot { it.hasAired }
                .mapTo(HashSet()) { it.contentId }
        }
    ) { stored, continueWatching -> stored + continueWatching }
        .distinctUntilChanged()

    val targets: Flow<List<CalendarTarget>> = combine(
        combine(
            libraryRepository.libraryItems,
            watchProgressRepository.allProgress,
            watchProgressRepository.watchedItems,
            watchProgressRepository.observeNextUpSeeds()
        ) { library, progress, watched, seeds -> FollowSources(library, progress, watched, seeds) },
        premiereTargets,
        upcomingIds
    ) { sources, premieres, upcoming ->
        val siblings = watchProgressRepository.getShowIdSiblings()
        val followed = calendarTargets(
            sources.library,
            sources.progress,
            System.currentTimeMillis(),
            watchProgressRepository::isDroppedShow,
            sources.watched,
            sources.seeds,
            siblings,
            upcoming
        )
        val followedIds = followed.flatMapTo(HashSet()) { siblings.validSiblingIds(it.contentId) }
        followed + premieres.filter { premiere ->
            siblings.validSiblingIds(premiere.contentId).none { it in followedIds }
        }
    }.distinctUntilChanged()
        .shareIn(scope, SharingStarted.WhileSubscribed(TARGETS_SHARE_TIMEOUT_MS), replay = 1)

    val series: Flow<List<CalendarSeries>> = combine(snapshots, targets, aniListAiring.series) { snapshot, targets, aniList ->
        val byId = snapshot.series.associateBy { it.contentId }
        val tracked = targets.mapNotNull { byId[it.contentId] }
        val trackedIds = tracked.mapTo(HashSet()) { it.contentId }
        tracked + aniList.filter { it.contentId !in trackedIds }
    }.distinctUntilChanged()

    val premieres: Flow<List<CalendarSeries>> = combine(snapshots, premiereTargets) { snapshot, candidates ->
        val byId = snapshot.series.associateBy { it.contentId }
        candidates.mapNotNull { byId[it.contentId] }
    }.distinctUntilChanged()

    val premiereRefreshIds: Flow<Set<String>> = combine(snapshots, premiereTargets) { snapshot, candidates ->
        val byId = snapshot.series.associateBy { it.contentId }
        val nowMs = System.currentTimeMillis()
        candidates.asSequence()
            .filter { target ->
                needsPremiereCheck(byId[target.contentId], nowMs) &&
                    isCalendarDue(byId[target.contentId], snapshot.retries[target.contentId]?.retryAt, nowMs)
            }
            .mapTo(HashSet()) { it.contentId }
    }.distinctUntilChanged()

    init {
        scope.launch {
            for (request in requests) {
                val only = synchronized(pendingLock) {
                    val scoped = if (pendingAll) null else pendingIds.toSet()
                    pendingAll = false
                    pendingIds.clear()
                    scoped
                }
                if (only != null && only.isEmpty()) continue
                try {
                    runRefresh(only)
                } catch (error: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    logFailure("Calendar refresh cancelled", error)
                } catch (error: Exception) {
                    logFailure("Calendar refresh failed", error)
                } finally {
                    _isRefreshing.value = false
                    _completedRefreshes.value += 1
                }
            }
        }
    }

    fun refresh() {
        synchronized(pendingLock) { pendingAll = true }
        requests.trySend(Unit)
    }

    suspend fun expireAll() {
        val key = withTimeoutOrNull(SOURCE_WAIT_MS) { cacheKey.first() } ?: return
        val snapshot = ensureLoaded(key)
        save(
            key,
            snapshot.copy(series = snapshot.series.map { it.copy(nextRefreshAt = 0L) }, retries = emptyMap())
        )
    }

    fun refresh(only: Set<String>) {
        if (only.isEmpty()) return
        synchronized(pendingLock) { pendingIds += only }
        requests.trySend(Unit)
    }

    private suspend fun runRefresh(only: Set<String>?) {
        val key = withTimeoutOrNull(SOURCE_WAIT_MS) { cacheKey.first() } ?: return
        var snapshot = ensureLoaded(key)
        if (only != null) {
            val scoped = withTimeoutOrNull(SOURCE_WAIT_MS) { targets.first() }
                ?.filter { it.contentId in only }
                ?: return
            val byId = snapshot.series.associateBy { it.contentId }
            val nowMs = System.currentTimeMillis()
            if (scoped.none { isCalendarDue(byId[it.contentId], snapshot.retries[it.contentId]?.retryAt, nowMs) }) return
        }
        _isRefreshing.value = true
        if (only == null) aniListAiring.refresh()

        val tracked = withTimeoutOrNull(SOURCE_WAIT_MS) { targets.first() } ?: return
        val startedAt = System.currentTimeMillis()
        val byId = snapshot.series.associateBy { it.contentId }
        val due = tracked.filter { target ->
            (only == null || target.contentId in only) &&
                isCalendarDue(byId[target.contentId], snapshot.retries[target.contentId]?.retryAt, startedAt)
        }

        for (batch in due.chunked(CALENDAR_FETCH_BATCH_SIZE)) {
            if (cacheKey.first() != key) return
            val results = coroutineScope {
                batch.map { target ->
                    async {
                        fetchPermits.withPermit {
                            PlayerSessionTracker.isSessionOpen.first { open -> !open }
                            target to metaRepository.getEpisodeSchedule(target.contentType, target.contentId)
                        }
                    }
                }.awaitAll()
            }
            snapshot = snapshot.withResults(results, System.currentTimeMillis())
            save(key, snapshot)
        }

        save(key, snapshot.pruned(tracked.mapTo(HashSet()) { it.contentId }, System.currentTimeMillis()))
    }

    private fun logFailure(message: String, error: Exception) {
        Log.w(TAG, "$message: ${error.javaClass.simpleName}")
    }

    private suspend fun ensureLoaded(key: String): CalendarSnapshot = loadMutex.withLock {
        loaded.value?.takeIf { it.key == key }?.snapshot
            ?: store.read(key).also { loaded.value = Loaded(key, it) }
    }

    private suspend fun save(key: String, snapshot: CalendarSnapshot) {
        val changed = loadMutex.withLock {
            val previous = loaded.value
            when {
                previous == null || previous.key != key -> true
                previous.snapshot == snapshot -> false
                else -> {
                    loaded.value = Loaded(key, snapshot)
                    true
                }
            }
        }
        if (changed) store.write(key, snapshot)
    }
}
