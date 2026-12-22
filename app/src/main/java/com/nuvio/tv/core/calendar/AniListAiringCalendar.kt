package com.nuvio.tv.core.calendar

import android.util.Log
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.anilist.AniListAiringShow
import com.nuvio.tv.data.anilist.AniListApi
import com.nuvio.tv.data.anilist.AniListAuthRepository
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.local.CalendarAniListList
import com.nuvio.tv.data.local.CalendarSnapshot
import com.nuvio.tv.data.local.CalendarStore
import com.nuvio.tv.domain.model.CalendarEpisode
import com.nuvio.tv.domain.model.CalendarSeries
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AniListAiringCalendar"
private const val CALENDAR_ANILIST_SEASON = 1

/** The profile and AniList user whose list is shown. */
data class AniListListAccount(val profileId: Int, val userId: Long)

/**
 * The active profile's AniList Watching and Planning lists. Empty when AniList is disconnected
 * (ADR-0001); a failed refresh keeps the last copy, also across restarts.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class AniListAiringCalendar @Inject constructor(
    private val api: AniListApi,
    private val auth: AniListAuthRepository,
    private val profileManager: ProfileManager,
    private val store: CalendarStore
) {
    private val cache = MutableStateFlow<Map<Int, CalendarAniListList>>(emptyMap())

    val account: Flow<AniListListAccount?> = combine(auth.state, profileManager.activeProfileId) { state, profileId ->
        when (state) {
            is AniListAuthState.Connected -> AniListListAccount(profileId, state.userId)
            is AniListAuthState.NeedsReconnection -> AniListListAccount(profileId, state.userId)
            AniListAuthState.Disconnected -> null
        }
    }.distinctUntilChanged()

    val shows: Flow<List<AniListAiringShow>> = account.flatMapLatest { account ->
        if (account == null) {
            flowOf(emptyList())
        } else {
            flow {
                if (account.profileId !in cache.value) {
                    // Drop the previous profile's list before reading this one from disk.
                    emit(emptyList())
                    restore(account.profileId)
                }
                emitAll(
                    cache.map { lists ->
                        lists[account.profileId]?.takeIf { it.userId == account.userId }?.shows.orEmpty()
                    }
                )
            }
        }
    }.distinctUntilChanged()

    suspend fun refresh() {
        val profileId = profileManager.activeProfileId.value
        if (auth.state.value !is AniListAuthState.Connected) return
        val scope = auth.authScope(profileId) ?: return
        try {
            val list = CalendarAniListList(scope.userId, api.airingSchedule(scope.accessToken, scope.userId))
            if (!auth.isCurrent(scope)) return
            cache.update { it + (profileId to list) }
            store.write(storeKey(profileId), CalendarSnapshot(aniList = list))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "AniList airing refresh failed: ${error.javaClass.simpleName}")
        }
    }

    private suspend fun restore(profileId: Int) {
        val stored = store.read(storeKey(profileId)).aniList ?: return
        cache.update { if (profileId in it) it else it + (profileId to stored) }
    }

    private fun storeKey(profileId: Int) = "anilist_p$profileId"
}

internal val AniListAiringShow.contentId: String
    get() = idMal?.let { "mal:$it" } ?: "anilist:$id"

internal fun toCalendarSeries(show: AniListAiringShow, nowMs: Long = System.currentTimeMillis()): CalendarSeries =
    calendarSeries(
        show,
        show.episodes.sortedBy { it.episode }.map { show.calendarEpisode(it.episode, it.airingAtEpochSec) },
        nowMs
    )

internal fun calendarSeries(show: AniListAiringShow, episodes: List<CalendarEpisode>, nowMs: Long) =
    CalendarSeries(
        contentId = show.contentId,
        contentType = "series",
        name = show.title,
        poster = show.poster,
        background = show.banner,
        episodes = episodes,
        fetchedAt = nowMs,
        nextRefreshAt = nowMs
    )

internal fun AniListAiringShow.calendarEpisode(episode: Int, airingAtEpochSec: Long) = CalendarEpisode(
    videoId = "$contentId:$CALENDAR_ANILIST_SEASON:$episode",
    season = CALENDAR_ANILIST_SEASON,
    episode = episode,
    released = Instant.ofEpochSecond(airingAtEpochSec).toString()
)
