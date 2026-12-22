package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.core.util.DetailReleaseStatus
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every home layout's hero reports the focused title and switches to its details status (#164). */
@RunWith(AndroidJUnit4::class)
class HomeHeroStatusTvTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val details = mutableStateOf<Map<String, DetailReleaseStatus>>(emptyMap())
    private val focusedIds = mutableListOf<String>()

    private val item = MetaPreview(
        id = "mal:1",
        type = ContentType.SERIES,
        name = "Upcoming Show",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        genres = emptyList(),
        status = "Currently Airing"
    )

    private val row = CatalogRow(
        addonId = "addon",
        addonName = "Addon",
        addonBaseUrl = "https://addon.example",
        catalogId = "airing",
        catalogName = "Airing",
        type = ContentType.SERIES,
        items = listOf(item),
        hasMore = false
    )

    private val divider = GridItem.SectionDivider("Airing", "airing", "https://addon.example", "addon", "series")

    @Test
    fun classicHeroSwitchesToTheDetailsStatus() = assertHeroSwitches(hasContentDescription(item.name)) {
        ClassicHomeContent(
            uiState = HomeUiState(isLoading = false, heroItems = listOf(item)),
            posterCardStyle = PosterCardDefaults.Style,
            focusState = HomeScreenFocusState(),
            onNavigateToDetail = { _, _, _ -> },
            onContinueWatchingClick = {},
            onNavigateToCatalogSeeAll = { _, _, _ -> },
            onRemoveContinueWatching = { _, _, _, _ -> },
            onItemFocus = ::onFocus,
            detailStatusFor = { details.value[it] },
            onSaveFocusState = { _, _, _, _, _, _, _, _ -> }
        )
    }

    @Test
    fun gridHeroSwitchesToTheDetailsStatus() =
        assertHeroSwitches(hasContentDescription(item.name)) { Grid(GridItem.Hero(listOf(item)), divider) }

    @Test
    fun gridHeroBelowASectionSwitchesToTheDetailsStatus() =
        assertHeroSwitches(hasContentDescription(item.name)) { Grid(divider, GridItem.Hero(listOf(item))) }

    @Test
    fun modernHeroWithoutRowsSwitchesToTheDetailsStatus() =
        assertHeroSwitches(hasContentDescription(item.name)) {
            Modern(HomeUiState(isLoading = false, heroItems = listOf(item)), ModernHomePresentationState())
        }

    @Test
    fun modernHeroSwitchesToTheFocusedCardsDetailsStatus() {
        val presentation = buildModernHomePresentation(
            input = ModernHomePresentationInput(
                homeRows = emptyList(),
                catalogRows = listOf(row),
                continueWatchingItems = emptyList(),
                upcomingItems = emptyList(),
                useLandscapePosters = false,
                showCatalogTypeSuffix = false,
                showFullReleaseDate = true,
                localeTag = "en"
            ),
            cache = ModernCarouselRowBuildCache(),
            context = InstrumentationRegistry.getInstrumentation().targetContext
        )
        assertHeroSwitches(isFocusable() and hasClickAction()) {
            Modern(HomeUiState(isLoading = false, catalogRows = listOf(row)), presentation)
        }
    }

    @Composable
    private fun Grid(vararg gridItems: GridItem) = GridHomeContent(
        uiState = HomeUiState(isLoading = false, gridItems = gridItems.toList()),
        gridFocusState = HomeScreenFocusState(),
        onNavigateToDetail = { _, _, _ -> },
        onContinueWatchingClick = {},
        onNavigateToCatalogSeeAll = { _, _, _ -> },
        onRemoveContinueWatching = { _, _, _, _ -> },
        onItemFocus = ::onFocus,
        detailStatusFor = { details.value[it] },
        onSaveGridFocusState = { _, _, _ -> }
    )

    @Composable
    private fun Modern(uiState: HomeUiState, presentation: ModernHomePresentationState) = ModernHomeContent(
        uiState = uiState,
        modernPresentation = presentation,
        focusState = HomeScreenFocusState(),
        onNavigateToDetail = { _, _, _ -> },
        onContinueWatchingClick = {},
        onLoadMoreCatalog = { _, _, _ -> },
        onRemoveContinueWatching = { _, _, _, _ -> },
        onItemFocus = ::onFocus,
        detailStatusFor = { details.value[it] },
        onSaveFocusState = { _, _, _, _, _, _, _, _ -> }
    )

    private fun onFocus(item: MetaPreview) {
        focusedIds += item.id
    }

    private fun assertHeroSwitches(focusTarget: SemanticsMatcher, content: @Composable () -> Unit) {
        composeRule.setContent { NuvioTheme { content() } }

        composeRule.waitUntil(TIMEOUT_MS) { shows("CURRENTLY AIRING") }
        composeRule.onNode(focusTarget).requestFocus()
        composeRule.waitUntil(TIMEOUT_MS) { focusedIds.isNotEmpty() }
        assertEquals(setOf(item.id), focusedIds.toSet())

        details.value = mapOf(item.id to DetailReleaseStatus("Not yet aired", released = null, releaseInfo = null))

        composeRule.waitUntil(TIMEOUT_MS) { shows("NOT YET AIRED") && !shows("CURRENTLY AIRING") }
    }

    private fun shows(text: String) =
        composeRule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
