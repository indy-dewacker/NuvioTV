package com.nuvio.tv.data.repository

import android.util.Log
import androidx.annotation.VisibleForTesting
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.local.AnimeSkipSettingsDataStore
import com.nuvio.tv.data.remote.api.AniSkipApi
import com.nuvio.tv.data.remote.api.AnimeSkipApi
import com.nuvio.tv.data.remote.api.AnimeSkipRequest
import com.nuvio.tv.data.remote.api.AnimeSkipEpisode
import com.nuvio.tv.data.remote.api.AnimeSkipTimestamp
import com.nuvio.tv.data.remote.api.IntroDbApi
import com.nuvio.tv.data.remote.api.IntroDbSegment
import com.nuvio.tv.data.remote.api.IntroDbSegmentsResponse
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import retrofit2.Response

data class SkipInterval(
    val startTime: Double, // seconds
    val endTime: Double,   // seconds
    val type: String,      // intro/op, recap, outro/ed, movie-credits, post-credits
    val provider: String   // "introdb", "aniskip", "animeskip"
)

internal fun IntroDbSegmentsResponse.toSkipIntervals(movie: Boolean): List<SkipInterval> {
    if (!movie) return listOfNotNull(
        intro.toSkipIntervalOrNull("intro"),
        recap.toSkipIntervalOrNull("recap"),
        outro.toSkipIntervalOrNull("outro")
    )
    val credits = outro.toSkipIntervalOrNull("movie-credits")
    val scene = postCredits.toSkipIntervalOrNull("post-credits")
    // Skipping credits must not also skip the post-credits scene.
    val safeCredits = if (credits != null && scene != null &&
        scene.startTime < credits.endTime && scene.endTime > credits.startTime
    ) {
        credits.copy(endTime = scene.startTime).takeIf { it.endTime > it.startTime }
    } else credits
    return listOfNotNull(safeCredits, scene)
}

private fun IntroDbSegment?.toSkipIntervalOrNull(type: String): SkipInterval? {
    if (this == null) return null
    val start = startSec ?: startMs?.let { it / 1000.0 } ?: return null
    val end = endSec ?: endMs?.let { it / 1000.0 } ?: return null
    if (!start.isFinite() || !end.isFinite() || start < 0 || end <= start) return null
    return SkipInterval(startTime = start, endTime = end, type = type, provider = "introdb")
}

@Singleton
class SkipIntroRepository @Inject constructor(
    private val introDbApi: IntroDbApi,
    private val aniSkipApi: AniSkipApi,
    private val animeSkipApi: AnimeSkipApi,
    private val simklResolver: SimklIdResolver,
    private val animeSkipSettingsDataStore: AnimeSkipSettingsDataStore
) {
    private val cache = ConcurrentHashMap<String, List<SkipInterval>>()
    private val animeSkipShowIdCache = ConcurrentHashMap<String, String>()

    @VisibleForTesting
    internal var introDbConfigured = BuildConfig.INTRODB_API_URL.isNotEmpty()

    /** Collects whether any request behind one lookup failed; such a lookup is not cached. */
    private class LookupStatus {
        @Volatile
        var failed = false
        val onFailure: () -> Unit = { failed = true }
    }

    /** Serves [key] from the cache, or runs [lookup] and caches its result when every request was answered. */
    private suspend fun cachedLookup(
        key: String,
        lookup: suspend CoroutineScope.(LookupStatus) -> List<SkipInterval>
    ): List<SkipInterval> {
        cache[key]?.let { return it }
        val status = LookupStatus()
        val intervals = coroutineScope { lookup(status) }
        if (!status.failed) cache[key] = intervals
        return intervals
    }

    suspend fun getMovieSkipIntervals(contentId: String?, videoId: String? = null): List<SkipInterval> {
        if (!introDbConfigured) return emptyList()
        val ids = listOfNotNull(contentId, videoId).distinct()
        val directImdbId = ids.firstNotNullOfOrNull { id ->
            id.substringBefore(':').takeIf { it.matches(Regex("tt[0-9]+")) }
        }
        return cachedLookup("movie:${directImdbId ?: ids.joinToString("|")}") { status ->
            val imdbId = directImdbId ?: ids.firstNotNullOfOrNull { id ->
                val parts = id.split(':')
                val value = parts.getOrNull(1) ?: return@firstNotNullOfOrNull null
                when (parts[0]) {
                    "mal", "kitsu" ->
                        simklResolver.resolveIds(parts[0], value, onFailure = status.onFailure)?.imdb
                    else -> null
                }
            }
            if (imdbId != null) fetchFromIntroDb(status, imdbId, isMovie = true) else emptyList()
        }
    }

    /**
     * Standard path for IMDB-identified content.
     */
    suspend fun getSkipIntervals(imdbId: String?, season: Int, episode: Int): List<SkipInterval> {
        if (imdbId == null) return emptyList()
        return cachedLookup("$imdbId:$season:$episode") { status ->
            val introDbDeferred = async {
                if (introDbConfigured) fetchFromIntroDb(status, imdbId, season, episode) else emptyList()
            }
            // Resolve IMDB -> season-specific MAL/AniList via Simkl episode mapping
            val simklIdsDeferred = async { simklResolver.resolveIdsForImdbEpisode(imdbId, season, episode, status.onFailure) }
            val simklIds = simklIdsDeferred.await()
            val malId = simklIds?.mal
            val anilistId = simklIds?.anilist

            // Remap the TVDB episode number to the anime-entry-local episode number.
            // When the resolved entry owns a specific TVDB season, its episode mapping
            // tells us which anime episode corresponds to the requested TVDB episode.
            val animeEpisode = if (simklIds != null) {
                val mapping = simklResolver.getEpisodeMapping(simklIds.simklId, simklIds.type, status.onFailure)
                mapping.firstOrNull { it.tvdbSeason == season && it.tvdbEpisode == episode }
                    ?.animeEpisode
                    ?: episode
            } else episode

            val aniSkipDeferred = async {
                if (malId != null) fetchFromAniSkip(status, malId, animeEpisode) else emptyList()
            }
            val animeSkipDeferred = async {
                if (anilistId != null) fetchFromAnimeSkip(status, anilistId, animeEpisode, season = null) else emptyList()
            }

            mergeByPriority(
                introDbDeferred.await(),
                aniSkipDeferred.await(),
                animeSkipDeferred.await()
            )
        }
    }

    suspend fun getSkipIntervalsForMal(
        malId: String,
        episode: Int,
        imdbId: String? = null,
        imdbSeason: Int? = null,
        imdbEpisode: Int? = null
    ): List<SkipInterval> = cachedLookup("mal:$malId:$episode") { status ->
        val aniSkipDeferred = async { fetchFromAniSkip(status, malId, episode) }

        val simklIdsDeferred = async { simklResolver.resolveIds("mal", malId, onFailure = status.onFailure) }
        val simklIds = simklIdsDeferred.await()
        val resolvedImdbId = imdbId ?: simklIds?.imdb

        val tvdbDeferred = async {
            if (introDbConfigured && resolvedImdbId != null && imdbSeason == null && simklIds != null) {
                simklResolver.resolveEpisodeTvdb("mal", malId, episode, status.onFailure)
            } else null
        }

        // Anime-Skip only needs the AniList id, so it must not depend on the IntroDB episode mapping.
        val anilistId = simklIds?.anilist
        val animeSkipDeferred = async {
            if (anilistId != null) fetchFromAnimeSkip(status, anilistId, episode, season = null) else emptyList()
        }

        var introDb = emptyList<SkipInterval>()
        if (resolvedImdbId != null && introDbConfigured) {
            val tvdb = tvdbDeferred.await()
            val introDbSeason = imdbSeason ?: tvdb?.first
            if (introDbSeason != null) {
                val introDbEpisode = imdbEpisode ?: tvdb?.second ?: episode
                introDb = fetchFromIntroDb(status, resolvedImdbId, introDbSeason, introDbEpisode)
            }
        }

        mergeByPriority(introDb, aniSkipDeferred.await(), animeSkipDeferred.await())
    }

    suspend fun getSkipIntervalsForKitsu(
        kitsuId: String,
        episode: Int,
        imdbId: String? = null,
        imdbSeason: Int? = null,
        imdbEpisode: Int? = null
    ): List<SkipInterval> = cachedLookup("kitsu:$kitsuId:$episode") { status ->
        // Resolve all IDs via Simkl
        val simklIdsDeferred = async { simklResolver.resolveIds("kitsu", kitsuId, onFailure = status.onFailure) }
        val simklIds = simklIdsDeferred.await()
        val malIdStr = simklIds?.mal
        val resolvedImdbId = imdbId ?: simklIds?.imdb

        val aniSkipDeferred = async {
            if (malIdStr != null) fetchFromAniSkip(status, malIdStr, episode) else emptyList()
        }

        val tvdbDeferred = async {
            if (introDbConfigured && resolvedImdbId != null && imdbSeason == null && simklIds != null) {
                simklResolver.resolveEpisodeTvdb("kitsu", kitsuId, episode, status.onFailure)
            } else null
        }

        // Anime-Skip only needs the AniList id, so it must not depend on the IntroDB episode mapping.
        val anilistId = simklIds?.anilist
        val animeSkipDeferred = async {
            if (anilistId != null) fetchFromAnimeSkip(status, anilistId, episode, season = null) else emptyList()
        }

        var introDb = emptyList<SkipInterval>()
        if (resolvedImdbId != null && introDbConfigured) {
            val tvdb = tvdbDeferred.await()
            val introDbSeason = imdbSeason ?: tvdb?.first
            if (introDbSeason != null) {
                val introDbEpisode = imdbEpisode ?: tvdb?.second ?: episode
                introDb = fetchFromIntroDb(status, resolvedImdbId, introDbSeason, introDbEpisode)
            }
        }

        mergeByPriority(introDb, aniSkipDeferred.await(), animeSkipDeferred.await())
    }

    /**
     * Merge provider results into one best-of: fill each segment category (opening / ending /
     * recap) from the highest-priority provider that has it. Arguments MUST be passed in priority
     * order (IntroDB, then AniSkip, then Anime-Skip as fallback),
     * so a partial result from one provider never shadows a complete segment from another.
     */
    private fun mergeByPriority(vararg providerResults: List<SkipInterval>): List<SkipInterval> {
        val chosen = LinkedHashMap<String, SkipInterval>()
        for (result in providerResults) {
            for (interval in result) {
                val category = segmentCategory(interval.type) ?: continue
                chosen.putIfAbsent(category, interval)
            }
        }
        return chosen.values.toList()
    }

    /**
     * The segments or records a provider answered with; a 404 is an answer without any.
     * Null, with [status] marked, when the request failed or [read] finds no usable data in the answer.
     */
    private suspend fun <T, R> request(
        status: LookupStatus,
        label: String,
        call: suspend () -> Response<T>,
        read: (T) -> List<R>?
    ): List<R>? {
        val answer = try {
            val response = call()
            when {
                response.code() == 404 -> emptyList()
                response.isSuccessful -> response.body()?.let(read)
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d("SkipIntro", "$label failed: ${e.message}")
            null
        }
        if (answer == null) status.onFailure()
        return answer
    }

    private suspend fun fetchFromIntroDb(
        status: LookupStatus,
        imdbId: String,
        season: Int? = null,
        episode: Int? = null,
        isMovie: Boolean = false
    ): List<SkipInterval> = request(
        status,
        "IntroDB: $imdbId S${season}E${episode}",
        { introDbApi.getSegments(imdbId, season, episode, true.takeIf { isMovie }) }
    ) { it.toSkipIntervals(isMovie) }.orEmpty()

    private suspend fun fetchFromAniSkip(status: LookupStatus, malId: String, episode: Int): List<SkipInterval> {
        val types = listOf("op", "ed", "recap", "mixed-op", "mixed-ed")
        return request(
            status,
            "AniSkip: MAL $malId ep $episode",
            { aniSkipApi.getSkipTimes(malId, episode, types) }
        ) { body ->
            body.results.orEmpty().takeIf { body.found }.orEmpty().map { result ->
                SkipInterval(
                    startTime = result.interval.startTime,
                    endTime = result.interval.endTime,
                    type = result.skipType,
                    provider = "aniskip"
                )
            }
        }.orEmpty()
    }

    // season: null when anilistId is season-specific; pass season number when using fallback ID
    private suspend fun fetchFromAnimeSkip(
        status: LookupStatus,
        anilistId: String,
        episode: Int,
        season: Int?
    ): List<SkipInterval> {
        val clientId = animeSkipSettingsDataStore.clientId.firstOrNull()?.trim()
        if (clientId.isNullOrBlank()) return emptyList()
        val enabled = animeSkipSettingsDataStore.enabled.firstOrNull() ?: false
        if (!enabled) return emptyList()

        for (showId in resolveAnimeSkipShowIds(status, anilistId, clientId)) {
            val result = request(
                status,
                "AnimeSkip: show $showId ep $episode",
                {
                    animeSkipApi.query(
                        clientId = clientId,
                        body = AnimeSkipRequest(
                            query = "{ findEpisodesByShowId(showId: \"$showId\") { season number baseDuration timestamps { at type { name } } } }"
                        )
                    )
                }
            ) { body ->
                body.data?.findEpisodesByShowId
                    ?.filter { ep ->
                        ep.number?.toIntOrNull() == episode &&
                            (season == null || ep.season?.toIntOrNull() == season)
                    }
                    ?.bestAnimeSkipIntervals()
            }
            if (!result.isNullOrEmpty()) return result
        }
        return emptyList()
    }

    private suspend fun resolveAnimeSkipShowIds(
        status: LookupStatus,
        anilistId: String,
        clientId: String
    ): List<String> {
        animeSkipShowIdCache[anilistId]?.let { cached ->
            return if (cached == NO_ID) emptyList() else listOf(cached)
        }
        val showIds = request(
            status,
            "AnimeSkip: shows for anilist $anilistId",
            {
                animeSkipApi.query(
                    clientId = clientId,
                    body = AnimeSkipRequest(
                        query = "{ findShowsByExternalId(service: ANILIST, serviceId: \"$anilistId\") { id } }"
                    )
                )
            }
        ) { body -> body.data?.findShowsByExternalId?.map { it.id } } ?: return emptyList()
        if (showIds.size == 1) animeSkipShowIdCache[anilistId] = showIds[0]
        else if (showIds.isEmpty()) animeSkipShowIdCache[anilistId] = NO_ID
        return showIds
    }

    companion object {
        private const val NO_ID = "__none__"
    }
}

/**
 * A show can hold several community entries for the same episode number, some of them incomplete.
 * Pick the entry covering the most segment categories (opening / ending / recap), then the one
 * with the most segments; on a tie the earlier entry wins.
 */
internal fun List<AnimeSkipEpisode>.bestAnimeSkipIntervals(): List<SkipInterval> =
    map { it.timestamps.orEmpty().toAnimeSkipIntervals(it.baseDuration) }
        .filter { it.isNotEmpty() }
        .maxWithOrNull(
            compareBy<List<SkipInterval>>(
                { intervals -> intervals.mapNotNull { segmentCategory(it.type) }.toSet().size },
                { it.size }
            )
        )
        .orEmpty()

/**
 * Anime-Skip timestamps only mark where a segment starts; each one ends where the next begins.
 * The last timestamp has no known end. Only an ending may run to the end of the episode, and only
 * when it starts in the second half of it (if the duration is known); an open-ended intro or recap
 * is dropped, since stretching it would skip the whole episode.
 */
internal fun List<AnimeSkipTimestamp>.toAnimeSkipIntervals(baseDuration: Double? = null): List<SkipInterval> {
    val sorted = sortedBy { it.at }
    return sorted.mapIndexedNotNull { i, ts ->
        val type = when (ts.type.name.lowercase()) {
            "intro", "new intro" -> "op"
            "credits", "new credits" -> "ed"
            "mixed intro" -> "mixed-op"
            "mixed credits" -> "mixed-ed"
            "recap" -> "recap"
            else -> return@mapIndexedNotNull null
        }
        val next = sorted.getOrNull(i + 1)
        val endTime = when {
            next != null -> next.at.takeIf { it > ts.at } ?: return@mapIndexedNotNull null
            segmentCategory(type) == "ending" && (baseDuration == null || ts.at >= baseDuration / 2) ->
                Double.MAX_VALUE
            else -> return@mapIndexedNotNull null
        }
        SkipInterval(startTime = ts.at, endTime = endTime, type = type, provider = "animeskip")
    }
}

internal fun segmentCategory(type: String): String? = when (type.lowercase()) {
    "intro", "op", "mixed-op" -> "opening"
    "outro", "ed", "mixed-ed", "credits", "ending" -> "ending"
    "recap" -> "recap"
    else -> null
}
