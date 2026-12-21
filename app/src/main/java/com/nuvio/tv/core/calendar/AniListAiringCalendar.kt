package com.nuvio.tv.core.calendar

import android.util.Log
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.anilist.AniListAiringShow
import com.nuvio.tv.data.anilist.AniListApi
import com.nuvio.tv.data.anilist.AniListAuthRepository
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.domain.model.CalendarEpisode
import com.nuvio.tv.domain.model.CalendarSeries
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AniListAiringCalendar"
private const val CALENDAR_ANILIST_SEASON = 1

/**
 * Upcoming episodes of the active profile's AniList Watching and Planning lists. Empty unless the
 * profile is connected (ADR-0001); a failed refresh keeps the last copy.
 */
@Singleton
class AniListAiringCalendar @Inject constructor(
    private val api: AniListApi,
    private val auth: AniListAuthRepository,
    private val profileManager: ProfileManager
) {
    private data class Cache(val profileId: Int, val userId: Long, val series: List<CalendarSeries>)

    private val cache = MutableStateFlow<Cache?>(null)

    val series: Flow<List<CalendarSeries>> = combine(
        cache,
        auth.state,
        profileManager.activeProfileId
    ) { cached, state, profileId ->
        val connected = state as? AniListAuthState.Connected
        if (connected == null || cached == null || cached.profileId != profileId || cached.userId != connected.userId) {
            emptyList()
        } else {
            cached.series
        }
    }.distinctUntilChanged()

    suspend fun refresh() {
        val profileId = profileManager.activeProfileId.value
        if (auth.state.value !is AniListAuthState.Connected) return
        val scope = auth.authScope(profileId) ?: return
        try {
            val shows = api.airingSchedule(scope.accessToken, scope.userId)
            if (!auth.isCurrent(scope)) return
            cache.value = Cache(profileId, scope.userId, shows.map(::toCalendarSeries))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "AniList airing refresh failed: ${error.javaClass.simpleName}")
        }
    }
}

internal fun toCalendarSeries(show: AniListAiringShow, nowMs: Long = System.currentTimeMillis()): CalendarSeries {
    val contentId = show.idMal?.let { "mal:$it" } ?: "anilist:${show.id}"
    return CalendarSeries(
        contentId = contentId,
        contentType = "series",
        name = show.title,
        poster = show.poster,
        background = show.banner,
        episodes = show.episodes.sortedBy { it.episode }.map { airing ->
            CalendarEpisode(
                videoId = "$contentId:$CALENDAR_ANILIST_SEASON:${airing.episode}",
                season = CALENDAR_ANILIST_SEASON,
                episode = airing.episode,
                released = Instant.ofEpochSecond(airing.airingAtEpochSec).toString()
            )
        },
        fetchedAt = nowMs,
        nextRefreshAt = nowMs
    )
}
