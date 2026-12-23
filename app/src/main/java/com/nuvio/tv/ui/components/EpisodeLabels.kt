package com.nuvio.tv.ui.components

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.parseTrackingExternalIds

/**
 * AniList and MAL list every season as its own title, so a season number next to one of their ids
 * is always 1 and tells the viewer nothing.
 */
internal fun hasPerSeasonId(contentId: String?): Boolean {
    val ids = parseTrackingExternalIds(contentId)
    return ids.mal != null || ids.anilist != null
}

/** "Episode 11" for a title with a per-season id, "S1 E11" otherwise. [compact] gives "Ep 11". */
internal fun episodeLabel(
    context: Context,
    contentId: String?,
    season: Int,
    episode: Int,
    compact: Boolean = false
): String = when {
    // Season 0 holds the specials, where the season does say something.
    season == 0 || !hasPerSeasonId(contentId) ->
        context.getString(R.string.season_episode_format, season, episode)
    compact -> context.getString(R.string.episode_number_short, episode)
    else -> context.getString(R.string.episode_number, episode)
}
