package com.nuvio.tv.core.calendar

import android.util.Log
import com.nuvio.tv.core.player.PlayerSessionTracker
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.CalendarSnapshot
import com.nuvio.tv.data.local.CalendarStore
import com.nuvio.tv.data.anilist.AniListStatus
import com.nuvio.tv.domain.model.CalendarSeries
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CalendarRepository"
internal const val CALENDAR_FETCH_CONCURRENCY = 3
internal const val CALENDAR_FETCH_BATCH_SIZE = 6
private const val SOURCE_WAIT_MS = 15_000L

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
class CalendarRepository @Inject constructor(
    private val store: CalendarStore,
    private val metaRepository: MetaRepository,
    profileManager: ProfileManager,
    watchProgressRepository: WatchProgressRepository,
    private val aniListAiring: AniListAiringCalendar
) {
    private data class Loaded(val key: String, val snapshot: CalendarSnapshot)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loadMutex = Mutex()
    private val loaded = MutableStateFlow<Loaded?>(null)
    private val requests = Channel<Unit>(Channel.CONFLATED)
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

    /** The titles whose add-on schedule the calendar fetches: AniList Watching only. */
    val targets: Flow<List<CalendarTarget>> = aniListAiring.shows
        .map { shows -> watchingTargets(shows) }
        .distinctUntilChanged()

    val series: Flow<List<CalendarSeries>> = combine(snapshots, aniListAiring.shows) { snapshot, shows ->
        val byId = snapshot.series.associateBy { it.contentId }
        val watching = watchingTargets(shows).mapTo(HashSet()) { it.contentId }
        shows.mapNotNull { show ->
            if (show.status != AniListStatus.CURRENT && show.status != AniListStatus.PLANNING) return@mapNotNull null
            byId[show.contentId]?.takeIf { show.contentId in watching && it.episodes.isNotEmpty() }
                ?: toCalendarSeries(show, nowMs = 0L).takeIf { it.episodes.isNotEmpty() }
        }.distinctBy { it.contentId }
    }.distinctUntilChanged()

    val premieres: Flow<List<CalendarSeries>> = combine(
        aniListAiring.shows,
        watchProgressRepository.allProgress
            .map { progress ->
                progress.mapTo(HashSet()) { it.contentId } to
                    progress.mapNotNullTo(HashSet()) { videoSeriesId(it.videoId) }
            }
            .distinctUntilChanged()
    ) { shows, (progressContentIds, progressSeriesIds) ->
        aniListPremiereSeries(
            shows = shows,
            progressContentIds = progressContentIds,
            progressSeriesIds = progressSeriesIds,
            watchedEpisodes = watchProgressRepository.getWatchedShowEpisodes(),
            siblings = watchProgressRepository.getShowIdSiblings()
        )
    }.distinctUntilChanged()

    /** Emits whenever the AniList account behind [premieres] changes, so Home can read its list. */
    val premiereAccounts: Flow<AniListListAccount> = aniListAiring.account.filterNotNull()

    init {
        scope.launch {
            for (request in requests) {
                try {
                    runRefresh()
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
        requests.trySend(Unit)
    }

    /** Reads the AniList lists only; no add-on request, so a long list costs Home nothing. */
    suspend fun refreshPremieres() = aniListAiring.refresh()

    suspend fun expireAll() {
        val key = withTimeoutOrNull(SOURCE_WAIT_MS) { cacheKey.first() } ?: return
        val snapshot = ensureLoaded(key)
        save(
            key,
            snapshot.copy(series = snapshot.series.map { it.copy(nextRefreshAt = 0L) }, retries = emptyMap())
        )
    }

    private suspend fun runRefresh() {
        val key = withTimeoutOrNull(SOURCE_WAIT_MS) { cacheKey.first() } ?: return
        var snapshot = ensureLoaded(key)
        _isRefreshing.value = true
        aniListAiring.refresh()

        val tracked = withTimeoutOrNull(SOURCE_WAIT_MS) { targets.first() } ?: return
        val startedAt = System.currentTimeMillis()
        val byId = snapshot.series.associateBy { it.contentId }
        val due = tracked.filter { target ->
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
