package com.nuvio.tv.domain.model

enum class AppTheme(val displayName: String) {
    WHITE("White"),
    CRIMSON("Crimson"),
    OCEAN("Ocean"),
    VIOLET("Violet"),
    EMERALD("Emerald"),
    AMBER("Amber"),
    ROSE("Rose");

    companion object {
        val Default = WHITE

        /** A stored theme name that is removed (a supporter theme, Custom) or unknown reads as the default. */
        fun fromStoredName(name: String?): AppTheme =
            entries.firstOrNull { it.name == name } ?: Default
    }
}
