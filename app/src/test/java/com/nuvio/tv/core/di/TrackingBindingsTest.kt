package com.nuvio.tv.core.di

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tracking port sets are filled by Hilt `@IntoSet` bindings, and the generated graph cannot be built
 * in a JVM test, so this reads the binding declarations themselves.
 */
class TrackingBindingsTest {
    private val setBindings: List<String> = (File("src/main/java/com/nuvio/tv/core/di").listFiles().orEmpty())
        .filter { it.extension == "kt" }
        .flatMap { file ->
            Regex("""@IntoSet\s+(?:@\w+(?:\([^)]*\))?\s+)*(?:abstract\s+)?fun\s+\w+\([^)]*\)[^\n]*""")
                .findAll(file.readText()).map { it.value }.toList()
        }

    @Test
    fun `no tracking set binding mentions Simkl`() {
        assertTrue(setBindings.size >= 5)
        assertTrue(setBindings.none { it.contains("Simkl", ignoreCase = true) })
    }

    @Test
    fun `no tracking set binding mentions MDBList`() {
        assertTrue(setBindings.size >= 5)
        assertTrue(setBindings.none { it.contains("MdbList", ignoreCase = true) })
    }

    @Test
    fun `SimklIdResolver is not bound into any set`() {
        assertFalse(setBindings.any { it.contains("SimklIdResolver") })
    }

    @Test
    fun `AniList stays in the provider and credential store sets`() {
        assertTrue(setBindings.any { it.contains("AniListTrackingProvider") && it.contains("TrackingProvider") })
        assertTrue(setBindings.any { it.contains("ProfileScopedCredentialStore") && it.contains("AniList") })
    }
}
