package com.nuvio.tv.launcher

import android.content.Context
import com.nuvio.tv.domain.model.AppIconOption
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LauncherAliasManifestTest {
    private data class LauncherEntry(
        val tag: String,
        val target: String,
        val icon: String,
        val banner: String,
        val label: String,
        val exported: String,
        val enabled: Boolean,
        val actions: Set<String>,
        val categories: Set<String>
    )

    private val launcherCategories = setOf(
        "android.intent.category.LAUNCHER",
        "android.intent.category.LEANBACK_LAUNCHER"
    )

    /** Every activity or alias that a launcher can show, by full class name. */
    private val launcherEntries: Map<String, LauncherEntry> = run {
        val manifest = DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
            .documentElement
        listOf("activity", "activity-alias")
            .flatMap { manifest.elements(it) }
            .map { element ->
                fullName(element.android("name")) to LauncherEntry(
                    tag = element.tagName,
                    target = fullName(element.android("targetActivity")),
                    icon = element.android("icon"),
                    banner = element.android("banner"),
                    label = element.android("label"),
                    exported = element.android("exported"),
                    enabled = element.android("enabled") != "false",
                    actions = element.elements("action").map { it.android("name") }.toSet(),
                    categories = element.elements("category").map { it.android("name") }.toSet()
                )
            }
            .filter { (_, entry) -> entry.categories.any { it in launcherCategories } }
            .toMap()
    }

    private val launcherClasses = AppIconManager(mockk<Context>(relaxed = true)).launcherClasses

    @Test
    fun `the launcher entries are exactly the aliases the icon manager switches`() {
        assertEquals(AppIconOption.entries.toSet(), launcherClasses.keys)
        assertEquals(launcherClasses.values.toSet(), launcherEntries.keys)
    }

    @Test
    fun `each launcher entry is an alias of MainActivity with its own icon and only violet enabled`() {
        launcherClasses.forEach { (option, className) ->
            val suffix = if (option == AppIconOption.ORIGINAL) "" else "_${option.name.lowercase()}"
            val expected = LauncherEntry(
                tag = "activity-alias",
                target = "com.nuvio.tv.MainActivity",
                icon = "@mipmap/ic_launcher$suffix",
                banner = "@mipmap/banner$suffix",
                label = "@string/app_name",
                exported = "true",
                enabled = option == AppIconOption.VIOLET,
                actions = setOf("android.intent.action.MAIN"),
                categories = launcherCategories
            )
            assertEquals(className, expected, launcherEntries[className])
        }
    }

    private fun Element.android(name: String): String =
        getAttributeNS("http://schemas.android.com/apk/res/android", name)

    private fun Element.elements(tag: String): List<Element> =
        getElementsByTagName(tag).let { nodes -> List(nodes.length) { nodes.item(it) as Element } }

    private fun fullName(name: String): String = if (name.startsWith(".")) "com.nuvio.tv$name" else name
}
