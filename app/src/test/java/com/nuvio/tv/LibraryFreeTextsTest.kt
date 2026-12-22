package com.nuvio.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** The status badge setting and the tracking add-on consent no longer talk about a library. */
class LibraryFreeTextsTest {
    private val keys = listOf(
        "layout_show_library_badge",
        "layout_show_library_badge_sub",
        "addon_tracking_consent_body",
        "addon_tracking_consent_checkbox"
    )

    // The word "library" as each translation of these texts spelled it.
    private val library = Regex(
        "librar|libreri|biblio|knižnic|kitaplı|kitaplığ|könyvtár|thư viện|βιβλιοθήκ|مكتبت|المكتبة|ספרי",
        RegexOption.IGNORE_CASE
    )

    private fun texts(folder: File): Map<String, String> {
        val xml = File(folder, "strings.xml").readText()
        return keys.mapNotNull { key ->
            Regex("""<string name="$key">(.*?)</string>""").find(xml)?.let { key to it.groupValues[1] }
        }.toMap()
    }

    @Test
    fun `no language mentions a library in the badge setting or the consent`() {
        val folders = File("src/main/res").listFiles { file -> File(file, "strings.xml").isFile }.orEmpty()
        val offenders = folders.flatMap { folder ->
            texts(folder).filterValues { library.containsMatchIn(it) }.keys.map { "${folder.name}/$it" }
        }

        assertEquals(emptyList<String>(), offenders.sorted())
    }

    @Test
    fun `the badge setting describes the AniList status badge`() {
        val english = texts(File("src/main/res/values"))

        assertEquals("Show AniList Status Badge", english["layout_show_library_badge"])
        assertEquals(
            "Mark posters with the title\\\'s status on your AniList list.",
            english["layout_show_library_badge_sub"]
        )
    }
}
