package com.nuvio.tv.domain.model

enum class AppTheme(val displayName: String) {
    CRIMSON("Crimson"),
    OCEAN("Ocean"),
    VIOLET("Violet"),
    EMERALD("Emerald"),
    AMBER("Amber"),
    ROSE("Rose"),
    WHITE("White");

    companion object {
        val Default = WHITE

        /** The theme picker's order: the default first, then the colour themes. */
        val pickerOrder: List<AppTheme> = listOf(Default) + entries.filterNot { it == Default }

        /** A stored theme name that is removed (a supporter theme, Custom) or unknown reads as the default. */
        fun fromStoredName(name: String?): AppTheme =
            entries.firstOrNull { it.name == name } ?: Default
    }
}
