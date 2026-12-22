package com.nuvio.tv.ui.navigation

/** The routes of the sidebar entries, top to bottom. */
internal fun sidebarRoutes(showDiscover: Boolean, showCalendar: Boolean): List<String> = buildList {
    add(Screen.Home.route)
    if (showDiscover) add(Screen.Discover.route)
    add(Screen.Search.route)
    if (showCalendar) add(Screen.Calendar.route)
    add(Screen.Settings.route)
}
