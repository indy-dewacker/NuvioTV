package com.nuvio.tv

import android.content.Intent
import com.nuvio.tv.domain.deeplink.AppDeepLink
import com.nuvio.tv.ui.navigation.Screen
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchIntentReplayTest {

    @Test
    fun `fresh launch from the Continue Watching row is handled`() {
        assertTrue(isFreshLaunchIntent(hasSavedInstanceState = false, intentFlags = 0))
    }

    @Test
    fun `activity recreated after process death does not replay the launch`() {
        assertFalse(isFreshLaunchIntent(hasSavedInstanceState = true, intentFlags = 0))
    }

    @Test
    fun `relaunch from Recents does not replay the launch`() {
        assertFalse(
            isFreshLaunchIntent(
                hasSavedInstanceState = false,
                intentFlags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY or Intent.FLAG_ACTIVITY_NEW_TASK
            )
        )
    }

    @Test
    fun `cold-start tile opens the Stream screen of its episode for the first main content only`() {
        val launch = ColdStartTileLaunch(tile("tt0944947", season = 1, episode = 2))

        assertStreamRoute("tt0944947", season = 1, episode = 2, launch.consume(layoutChosen = true))
        assertNull(launch.consume(layoutChosen = true))
        assertNull(launch.consume(layoutChosen = true))
    }

    @Test
    fun `cold-start tile is used up by a profile that still has to choose a layout`() {
        val launch = ColdStartTileLaunch(tile("tt0944947", season = 1, episode = 2))

        assertNull(launch.consume(layoutChosen = false))
        assertNull(launch.consume(layoutChosen = true))
    }

    @Test
    fun `new-intent tile opens its title once after an earlier tile was used up`() {
        val earlier = ColdStartTileLaunch(tile("tt0944947", season = 1, episode = 2))
        val pending = MutableStateFlow<Intent?>(null)
        earlier.consume(layoutChosen = true)
        assertNull(consumeNewTileLaunch(pending, layoutChosen = true))

        pending.value = tile("tt0903747", season = 3, episode = 7)

        assertStreamRoute("tt0903747", season = 3, episode = 7, consumeNewTileLaunch(pending, layoutChosen = true))
        assertNull(consumeNewTileLaunch(pending, layoutChosen = true))
        assertNull(earlier.consume(layoutChosen = true))
    }

    @Test
    fun `new-intent tile waits for the layout choice`() {
        val pending = MutableStateFlow<Intent?>(tile("tt0903747", season = 3, episode = 7))

        assertNull(consumeNewTileLaunch(pending, layoutChosen = false))
        assertStreamRoute("tt0903747", season = 3, episode = 7, consumeNewTileLaunch(pending, layoutChosen = true))
    }

    @Test
    fun `fresh launch by a deep link keeps the link`() {
        for (url in listOf(ADDON_LINK, META_LINK)) {
            assertEquals(url, linkAfterCreation(url, hasSavedInstanceState = false, intentFlags = 0))
        }
    }

    @Test
    fun `recreated activity does not replay the deep link it was opened with`() {
        for (url in listOf(ADDON_LINK, META_LINK)) {
            assertNull(linkAfterCreation(url, hasSavedInstanceState = true, intentFlags = 0))
        }
    }

    @Test
    fun `relaunch from Recents does not replay the deep link`() {
        for (url in listOf(ADDON_LINK, META_LINK)) {
            assertNull(
                linkAfterCreation(
                    url,
                    hasSavedInstanceState = false,
                    intentFlags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
                )
            )
        }
    }

    @Test
    fun `new-intent deep link is kept again when it repeats the handled one`() {
        val pending = MutableStateFlow<String?>(null)
        captureCreationDeepLink(pending, link(ADDON_LINK), isFreshLaunch = true)
        pending.value = null

        captureNewDeepLink(pending, link(ADDON_LINK))

        assertEquals(ADDON_LINK, pending.value)
    }

    private fun linkAfterCreation(url: String, hasSavedInstanceState: Boolean, intentFlags: Int): String? {
        val pending = MutableStateFlow<String?>(null)
        captureCreationDeepLink(pending, link(url), isFreshLaunchIntent(hasSavedInstanceState, intentFlags))
        return pending.value
    }

    private fun link(url: String): Intent = mockk { every { dataString } returns url }

    private fun assertStreamRoute(contentId: String, season: Int, episode: Int, route: String?) {
        assertNotNull(route)
        assertTrue(route, route!!.startsWith("stream/$contentId%3A$season%3A$episode/series/Some%20Show?"))
        val arguments = route.substringAfter('?').split('&')
        listOf(
            "contentId=$contentId",
            "season=$season",
            "episode=$episode",
            "returnToDetailOnBack=true",
            "returnToHomeOnBack=true"
        ).forEach { assertTrue("$it missing in $route", it in arguments) }
    }

    @Test
    fun `a link reuses the open Detail screen only for the same title`() {
        val link = AppDeepLink.Meta(type = "series", id = "tt0944947")
        val detail = Screen.Detail.route

        assertTrue(isDetailOpenFor(link, detail, "tt0944947", "series"))
        assertFalse(isDetailOpenFor(link, detail, "tt0903747", "series"))
        assertFalse(isDetailOpenFor(link, detail, "tt0944947", "movie"))
        assertFalse(isDetailOpenFor(link, Screen.Home.route, null, null))
        assertFalse(isDetailOpenFor(link, null, null, null))
    }

    /** The extras a Continue Watching or Watch Next tile carries. */
    private fun tile(contentId: String, season: Int, episode: Int): Intent {
        val strings = mapOf(
            "contentId" to contentId,
            "contentType" to "series",
            "videoId" to "$contentId:$season:$episode",
            "name" to "Some Show",
            "launchMode" to "stream"
        )
        val numbers = mapOf("season" to season, "episode" to episode)
        return mockk {
            every { getStringExtra(any()) } answers { strings[firstArg<String>()] }
            every { getIntExtra(any(), any()) } answers { numbers[firstArg<String>()] ?: secondArg<Int>() }
        }
    }

    private companion object {
        const val ADDON_LINK = "stremio://addon.example/manifest.json"
        const val META_LINK = "nuvioanime://meta?type=series&id=tt0944947"
    }
}
