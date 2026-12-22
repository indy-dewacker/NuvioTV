package com.nuvio.tv.ui.screens.detail

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.CardListStatus
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingProviderRegistry
import com.nuvio.tv.core.tracking.TrackingRatings
import com.nuvio.tv.data.anilist.AniListBookmark
import com.nuvio.tv.data.anilist.AniListOwnership
import com.nuvio.tv.data.local.EpisodeShuffleStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchProgressSettingsDataStore
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.EpisodeShuffle
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.theme.NuvioTheme
import com.squareup.moshi.Moshi
import java.io.File
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The hero watched button on the detail screen asks before it unmarks an AniList title (#179). */
@RunWith(AndroidJUnit4::class)
class HeroUnmarkConfirmationTvTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
    private val isolatedFilesDir = File(targetContext.cacheDir, "hero_unmark_${UUID.randomUUID()}")

    // The settings the view models write go here, never into the installed app's own data.
    private val isolatedContext = object : ContextWrapper(targetContext) {
        override fun getFilesDir(): File = isolatedFilesDir
        override fun getApplicationContext(): Context = this
    }

    private val removals = CopyOnWriteArrayList<String>()

    @After
    fun deleteIsolatedFiles() {
        isolatedFilesDir.deleteRecursively()
    }

    @Test
    fun aWatchedSeriesIsUnmarkedOnlyAfterConfirming() {
        show(series)
        press(heroUnmark)

        waitFor(inDialog(hasText(string(R.string.anilist_unmark_removes_message, "Frieren"))))
        composeRule.onNode(inDialog(hasText(string(R.string.anilist_unmark_episode_title)))).assertIsDisplayed()
        assertEquals(emptyList<String>(), removals.toList())

        press(inDialog(button(R.string.anilist_unmark_confirm)))

        composeRule.waitUntil(TIMEOUT_MS) { removals.isNotEmpty() }
        waitForGone(isDialog())
        assertEquals(listOf("mal:52991 1:1 1:2"), removals.toList())
    }

    @Test
    fun cancellingKeepsTheSeriesWatched() {
        show(series)
        press(heroUnmark)
        waitFor(inDialog(button(R.string.action_cancel)))

        press(inDialog(button(R.string.action_cancel)))

        waitForGone(isDialog())
        composeRule.onNode(heroUnmark).assertIsDisplayed()
        assertEquals(emptyList<String>(), removals.toList())
    }

    @Test
    fun aWatchedMovieIsUnmarkedOnlyAfterConfirming() {
        show(movie)
        press(heroUnmark)

        waitFor(inDialog(hasText(string(R.string.anilist_unmark_removes_message, "Spirited Away"))))
        assertEquals(emptyList<String>(), removals.toList())

        press(inDialog(button(R.string.anilist_unmark_confirm)))

        composeRule.waitUntil(TIMEOUT_MS) { removals.isNotEmpty() }
        waitForGone(isDialog())
        assertEquals(listOf("mal:199"), removals.toList())
    }

    private fun show(meta: Meta) {
        isolatedFilesDir.mkdirs()
        val factory = ProfileDataStoreFactory(isolatedContext)
        // Only read here, so it can use the app's own profile list.
        val profiles = ProfileDataStore(targetContext, Moshi.Builder().build())
        val profileManager = ProfileManager(profiles, factory, emptySet(), isolatedContext)
        val progressSettings = WatchProgressSettingsDataStore(factory, profileManager)
        val layout = LayoutPreferenceDataStore(factory, profileManager)
        val viewModel = MetaDetailsViewModel(
            context = isolatedContext,
            metaRepository = FakeMetaRepository(meta),
            watchProgressRepository = FakeWatchProgressRepository(meta),
            watchedItemsPreferences = WatchedItemsPreferences(factory, profileManager),
            watchProgressSettingsDataStore = progressSettings,
            layoutPreferenceDataStore = layout,
            episodeShuffleStore = EpisodeShuffleStore(factory, profileManager, layout),
            episodeShuffle = EpisodeShuffle(),
            playerSettingsDataStore = PlayerSettingsDataStore(factory, profileManager, isolatedContext),
            profileManager = profileManager,
            metaDetailsSessionState = MetaDetailsSessionState(),
            watchedSeriesStateHolder = WatchedSeriesStateHolder(factory, profileManager),
            aniListOwnership = MalOwnership,
            aniListBookmark = NoBookmark,
            savedStateHandle = SavedStateHandle(mapOf("itemId" to meta.id, "itemType" to meta.apiType))
        )
        // The test activity has no Hilt component, so the screen's rating view model is put in the
        // store it looks in.
        val store = ViewModelStore()
        val ratings = TrackingRatings(emptySet(), TrackingProviderRegistry(emptySet()), progressSettings, profileManager)
        ViewModelProvider(store, viewModelFactory { initializer { RatingViewModel(ratings) } })[RatingViewModel::class.java]
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore = store
        }
        composeRule.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    MetaDetailsScreen(viewModel = viewModel, onBackPress = {})
                }
            }
        }
        waitFor(heroUnmark)
    }

    private val series = meta("mal:52991", ContentType.SERIES, "Frieren").copy(
        videos = (1..2).map {
            Video("mal:52991:$it", "Episode $it", "2023-09-29", null, season = 1, episode = it, overview = null)
        }
    )
    private val movie = meta("mal:199", ContentType.MOVIE, "Spirited Away")

    private fun meta(id: String, type: ContentType, name: String) = Meta(
        id = id, type = type, name = name, poster = null, posterShape = PosterShape.POSTER,
        background = null, logo = null, description = null, releaseInfo = "2023", genres = emptyList(),
        runtime = null, director = emptyList(), cast = emptyList(), videos = emptyList(), country = null,
        awards = null, language = null, links = emptyList()
    )

    private class FakeMetaRepository(private val meta: Meta) : MetaRepository by unused() {
        override fun getMetaFromAllAddons(
            type: String,
            id: String,
            sourceAddonBaseUrl: String?
        ): Flow<NetworkResult<Meta>> = flowOf(NetworkResult.Success(meta))
        override suspend fun getAioMetadataMeta(type: String, id: String): Meta? = null
    }

    /** Everything is watched until a removal, which is recorded and takes effect. */
    private inner class FakeWatchProgressRepository(meta: Meta) : WatchProgressRepository by unused() {
        private val episodes = MutableStateFlow(
            meta.videos.associate { (it.season!! to it.episode!!) to completed(meta, it) }
        )
        private val movieWatched = MutableStateFlow(true)

        override val allProgress: Flow<List<WatchProgress>> = flowOf(emptyList())
        override val continueWatching: Flow<List<WatchProgress>> = flowOf(emptyList())
        override fun getProgress(contentId: String): Flow<WatchProgress?> = flowOf(null)
        override fun getAllEpisodeProgress(contentId: String) = episodes
        override fun observeRemoteProgressLoaded(): Flow<Boolean> = flowOf(true)
        override fun activeProviderOwnsCompletedHistoryProjection() = false
        override fun isWatchedByVideoId(videoId: String, episode: Int): Boolean? = null
        override fun isWatched(contentId: String, videoId: String?, season: Int?, episode: Int?) = movieWatched
        override suspend fun removeFromHistory(contentId: String, videoId: String?, season: Int?, episode: Int?) {
            removals += contentId
            movieWatched.value = false
        }
        override suspend fun removeFromHistoryBatch(
            contentId: String,
            videoId: String?,
            episodes: List<Triple<Int, Int, String?>>
        ) {
            removals += "$contentId " + episodes.joinToString(" ") { "${it.first}:${it.second}" }
            this.episodes.value = emptyMap()
        }
    }

    private object MalOwnership : AniListOwnership {
        override fun ownsWrite(media: TrackingMediaReference) = media.ids.mal != null
        override val readRoutingActive = MutableStateFlow(true)
        override fun isAniListContentId(contentId: String?) = contentId?.startsWith("mal:") == true
    }

    private object NoBookmark : AniListBookmark {
        override fun state(contentId: String) = flowOf(null)
        override fun setStatus(contentId: String, status: CardListStatus, isMovie: Boolean) = error("unused")
        override fun remove(contentId: String) = error("unused")
    }

    private val heroUnmark = hasContentDescription(string(R.string.hero_mark_unwatched)) and hasClickAction()

    private fun string(id: Int, vararg args: Any) = targetContext.getString(id, *args)

    private fun button(id: Int) = hasText(string(id)) and hasClickAction()

    private fun inDialog(matcher: SemanticsMatcher) = matcher and hasAnyAncestor(isDialog())

    // TV buttons ignore touch, so performClick does nothing on them.
    private fun press(matcher: SemanticsMatcher) {
        composeRule.onNode(matcher).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun waitFor(matcher: SemanticsMatcher) = composeRule.waitUntil(TIMEOUT_MS) {
        composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForGone(matcher: SemanticsMatcher) = composeRule.waitUntil(TIMEOUT_MS) {
        composeRule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L

        /** An interface whose every call fails, to delegate the members a test does not expect to. */
        inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(
            T::class.java.classLoader, arrayOf(T::class.java)
        ) { _, method, _ -> error("unexpected ${T::class.java.simpleName}.${method.name}") } as T

        fun completed(meta: Meta, video: Video) = WatchProgress(
            contentId = meta.id, contentType = "series", name = meta.name, poster = null, backdrop = null,
            logo = null, videoId = video.id, season = video.season, episode = video.episode, episodeTitle = null,
            position = 1_000L, duration = 1_000L, lastWatched = 100L
        )
    }
}
