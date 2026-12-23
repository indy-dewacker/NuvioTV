package com.nuvio.tv

import android.content.Intent
import com.nuvio.tv.domain.deeplink.AppDeepLink
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Whether the intent passed to `onCreate` is a fresh launch to act on. After process death
 * Android recreates the activity with its original intent (and restores the back stack), and
 * Recents can relaunch with it too; acting on a replayed Continue Watching launch reopens the
 * episode the app was first launched for, not the one being watched.
 */
internal fun isFreshLaunchIntent(hasSavedInstanceState: Boolean, intentFlags: Int): Boolean =
    !hasSavedInstanceState && intentFlags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

/**
 * The TV home tile that cold-started the activity, null for any other launch. It belongs to the
 * first main content shown, so a later profile switch starts on Home.
 */
internal class ColdStartTileLaunch(private var intent: Intent?) {

    /**
     * The route to open, at most once. The launch is used up even when no layout is chosen yet
     * and nothing opens.
     */
    fun consume(layoutChosen: Boolean): String? {
        val launch = intent
        intent = null
        return launch?.takeIf { layoutChosen }?.let(::tileLaunchRoute)
    }
}

/**
 * The route for a tile delivered to the running activity, at most once per tile. Unlike a cold
 * start it waits for the layout choice.
 */
internal fun consumeNewTileLaunch(pending: MutableStateFlow<Intent?>, layoutChosen: Boolean): String? {
    if (!layoutChosen) return null
    val launch = pending.value ?: return null
    pending.value = null
    return tileLaunchRoute(launch)
}

/**
 * Keeps the deep link the activity was created with, on a fresh launch only: a recreated activity
 * still has the intent of a link it already handled.
 */
internal fun captureCreationDeepLink(pending: MutableStateFlow<String?>, intent: Intent?, isFreshLaunch: Boolean) {
    if (isFreshLaunch) captureNewDeepLink(pending, intent)
}

/** Keeps the deep link delivered to the running activity, also when it repeats an earlier one. */
internal fun captureNewDeepLink(pending: MutableStateFlow<String?>, intent: Intent?) {
    pending.value = intent?.dataString?.trim()?.takeIf(String::isNotBlank) ?: return
}

/**
 * Whether the screen on top is already the Detail screen of the linked title. Only then may the
 * link reuse it: a single-top navigation from another title's Detail keeps showing that title.
 */
internal fun isDetailOpenFor(
    link: AppDeepLink.Meta,
    currentRoute: String?,
    currentItemId: String?,
    currentItemType: String?
): Boolean = currentRoute == Screen.Detail.route &&
    currentItemId == link.id &&
    currentItemType == link.type

/** The Stream screen for a playable tile, else the Detail screen; null when the intent is no tile. */
private fun tileLaunchRoute(intent: Intent): String? {
    val contentId = intent.getStringExtra("contentId") ?: return null
    val contentType = intent.getStringExtra("contentType") ?: return null
    val videoId = intent.getStringExtra("videoId")
    val name = intent.getStringExtra("name")
    if (intent.getStringExtra("launchMode") != "stream" || videoId == null || name == null) {
        return Screen.Detail.createRoute(itemId = contentId, itemType = contentType)
    }
    return Screen.Stream.createRoute(
        videoId = videoId,
        contentType = contentType,
        title = name,
        poster = intent.getStringExtra("poster"),
        backdrop = intent.getStringExtra("backdrop"),
        logo = intent.getStringExtra("logo"),
        season = intent.getIntExtra("season", -1).takeIf { it >= 0 },
        episode = intent.getIntExtra("episode", -1).takeIf { it >= 0 },
        episodeName = intent.getStringExtra("episodeTitle"),
        contentId = contentId,
        contentName = name,
        returnToDetailOnBack = contentType.equals("series", ignoreCase = true),
        returnToHomeOnBack = true
    )
}
