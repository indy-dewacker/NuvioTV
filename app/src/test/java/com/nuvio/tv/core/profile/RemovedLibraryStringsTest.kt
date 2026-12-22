package com.nuvio.tv.core.profile

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class RemovedLibraryStringsTest {

    private val locales: Map<String, Map<String, String>> =
        File("src/main/res").listFiles().orEmpty()
            .filter { File(it, "strings.xml").exists() }
            .associate { folder ->
                folder.name to STRING.findAll(File(folder, "strings.xml").readText())
                    .associate { it.groupValues[1] to it.groupValues[2] }
            }

    @Test
    fun `labels the web page and shuffle preview use stay in every language that had them`() {
        val counts = SHARED_LABELS.map { key -> key to locales.values.count { key in it } }

        assertEquals(
            listOf(
                "library_filter_type" to 38,
                "library_filter_sort" to 38,
                "library_filter_watched" to 29,
                "library_watched_filter_unwatched" to 29
            ),
            counts
        )
    }

    @Test
    fun `no string of the removed library is left in any language`() {
        val left = locales.values.flatMap { it.keys }.toSet().filter { name ->
            name !in SHARED_LABELS && (name.startsWith("library_") || name in OTHER_REMOVED)
        }

        assertEquals(emptyList<String>(), left)
    }

    @Test
    fun `profile delete and copy dialogs do not speak of a library`() {
        val dialogs = locales.flatMap { (locale, strings) ->
            strings.filterKeys { it in PROFILE_DIALOGS }.map { (key, text) -> Triple(locale, key, text) }
        }

        assertEquals(38, dialogs.count { it.second == "profile_delete_confirm_subtitle" })
        assertEquals(
            emptyList<Triple<String, String, String>>(),
            dialogs.filter { LIBRARY_WORD.containsMatchIn(it.third) }
        )
    }

    private companion object {
        val STRING = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        val SHARED_LABELS = listOf(
            "library_filter_type",
            "library_filter_sort",
            "library_filter_watched",
            "library_watched_filter_unwatched"
        )
        val OTHER_REMOVED = setOf(
            "nav_library",
            "hero_add_to_library",
            "hero_remove_from_library",
            "detail_added_to_library",
            "detail_removed_from_library",
            "detail_error_update_library_failed",
            "debug_section_library",
            "tracking_sources_subtitle",
            "watchlist_added",
            "watchlist_removed",
            "tracking_removal_title"
        )
        val PROFILE_DIALOGS = setOf(
            "profile_delete_confirm_subtitle",
            "profile_copy_settings_details",
            "profile_copy_settings_exclusions"
        )
        val LIBRARY_WORD = Regex(
            "librar|bibliot|biblioth|libreria|knihov|knižni|knjižni|könyvtár|kütüphane|библиот|бібліот|" +
                "βιβλιοθ|ספרי|مكتب|ライブラリ|媒体库|媒體庫|thư viện|pustaka|लाइब्रेरी|লাইব্রেরি|நூலக",
            RegexOption.IGNORE_CASE
        )
    }
}
