package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * A rail entry that holds several pages: a short list of them, and the chosen one in its place.
 * Back from a page returns to the list with focus on the row it came from.
 */
@Composable
internal fun SettingsPageList(
    category: SettingsCategory,
    pages: List<SettingsPage>,
    initialFocusRequester: FocusRequester?,
    pageContent: @Composable (SettingsPage, FocusRequester) -> Unit
) {
    var activeName by rememberSaveable(category) { mutableStateOf<String?>(null) }
    var lastName by rememberSaveable(category) { mutableStateOf<String?>(null) }
    var returning by remember { mutableStateOf(false) }
    val activePage = activeName?.let { name -> pages.firstOrNull { it.name == name } }
    val lastPage = lastName?.let { name -> pages.firstOrNull { it.name == name } } ?: pages.first()
    val ownRequester = remember { FocusRequester() }
    val pageRequester = initialFocusRequester ?: ownRequester
    val rowRequester = remember { FocusRequester() }

    BackHandler(enabled = activePage != null) {
        activeName = null
        returning = true
    }

    LaunchedEffect(activePage, returning) {
        val target = when {
            activePage != null -> pageRequester
            returning -> rowRequester
            else -> return@LaunchedEffect
        }
        repeat(SETTINGS_PAGE_FOCUS_RETRY_FRAMES) {
            if (runCatching { target.requestFocus() }.getOrDefault(false)) {
                returning = false
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
        returning = false
    }

    if (activePage != null) {
        pageContent(activePage, pageRequester)
        return
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(category.titleRes()),
            subtitle = stringResource(category.subtitleRes())
        )
        SettingsGroupCard(modifier = Modifier.fillMaxSize()) {
            pages.forEach { page ->
                val isEntry = page == lastPage
                SettingsActionRow(
                    title = stringResource(page.titleRes()),
                    subtitle = null,
                    leadingIcon = page.icon(),
                    onClick = {
                        lastName = page.name
                        activeName = page.name
                    },
                    modifier = Modifier
                        .then(
                            if (isEntry) {
                                Modifier
                                    .focusRequester(rowRequester)
                                    .then(initialFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}

private fun SettingsCategory.titleRes(): Int = when (this) {
    SettingsCategory.APPEARANCE -> R.string.appearance_title
    SettingsCategory.PLAYBACK -> R.string.settings_watching
    else -> R.string.settings_advanced
}

private fun SettingsCategory.subtitleRes(): Int = when (this) {
    SettingsCategory.APPEARANCE -> R.string.settings_appearance_hub_subtitle
    SettingsCategory.PLAYBACK -> R.string.settings_watching_subtitle
    else -> R.string.settings_advanced_hub_subtitle
}

private fun SettingsPage.titleRes(): Int = when (this) {
    SettingsPage.THEME -> R.string.settings_page_theme
    SettingsPage.LAYOUT -> R.string.settings_layout
    SettingsPage.PLAYBACK -> R.string.settings_playback
    SettingsPage.CONTENT_DISCOVERY -> R.string.settings_content_discovery
    SettingsPage.ADVANCED -> R.string.settings_page_general
    SettingsPage.ABOUT -> R.string.about_title
    SettingsPage.DEBUG -> R.string.settings_debug
    SettingsPage.ANIME_SKIP -> R.string.animeskip_title
}

private fun SettingsPage.icon(): ImageVector = when (this) {
    SettingsPage.THEME -> Icons.Default.Palette
    SettingsPage.LAYOUT -> Icons.Default.GridView
    SettingsPage.PLAYBACK -> Icons.Rounded.PlayArrow
    SettingsPage.CONTENT_DISCOVERY -> Icons.Default.Explore
    SettingsPage.ADVANCED, SettingsPage.ANIME_SKIP -> Icons.Default.Tune
    SettingsPage.ABOUT -> Icons.Default.Info
    SettingsPage.DEBUG -> Icons.Default.BugReport
}
