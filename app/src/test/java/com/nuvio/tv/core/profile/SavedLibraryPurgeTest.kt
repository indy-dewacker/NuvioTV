package com.nuvio.tv.core.profile

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SavedLibraryPurgeTest {

    private lateinit var filesDir: File
    private val datastoreDir get() = File(filesDir, "datastore")

    @Before
    fun setUp() {
        filesDir = Files.createTempDirectory("saved_library_purge").toFile()
    }

    @After
    fun tearDown() {
        filesDir.deleteRecursively()
    }

    private fun write(vararg names: String) {
        datastoreDir.mkdirs()
        names.forEach { File(datastoreDir, it).writeText("saved:$it") }
    }

    private fun contents(): Map<String, String> =
        datastoreDir.listFiles().orEmpty().associate { it.name to it.readText() }

    private fun purge() = SavedLibraryPurge({ datastoreDir })

    @Test
    fun `saved titles of every profile are deleted with their copies`() {
        write(
            "library_preferences.preferences_pb",
            "library_preferences.preferences_pb.bak",
            "library_preferences_p2.preferences_pb",
            "library_preferences_p2.preferences_pb.bak",
            "library_preferences_p12.preferences_pb"
        )

        purge().purge()

        assertEquals(emptyMap<String, String>(), contents())
    }

    @Test
    fun `purge runs when the old server data cleanup already finished`() {
        write("library_preferences.preferences_pb")
        val done = mockk<SharedPreferences> { every { getBoolean(any(), any()) } returns true }
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns filesDir
        every { context.getSharedPreferences(any(), any()) } returns done

        SavedLibraryPurge(context).purge()

        assertEquals(emptyMap<String, String>(), contents())
    }

    @Test
    fun `a purge cut short is finished by the next one`() {
        // What a kill leaves behind: profile 1 already gone, a shadow copy and a half-written file.
        write("library_preferences.preferences_pb.bak", "library_preferences_p2.preferences_pb.tmp")

        purge().purge()

        assertEquals(emptyMap<String, String>(), contents())
    }

    @Test
    fun `a failure for one profile leaves the others purged and is retried`() = runTest {
        write("library_preferences.preferences_pb", "library_preferences_p2.preferences_pb")
        var broken = true
        val purge = SavedLibraryPurge({ datastoreDir }) { file ->
            if (broken && file.name == "library_preferences.preferences_pb") error("locked")
            file.delete()
        }

        purge.start(this)
        advanceUntilIdle()
        assertEquals(setOf("library_preferences.preferences_pb"), contents().keys)

        broken = false
        purge.start(this)
        advanceUntilIdle()
        assertEquals(emptyMap<String, String>(), contents())
    }

    @Test
    fun `a delete that reports failure does not stop the pass`() {
        write("library_preferences.preferences_pb", "library_preferences_p2.preferences_pb")

        SavedLibraryPurge({ datastoreDir }) { file ->
            file.name != "library_preferences.preferences_pb" && file.delete()
        }.purge()

        assertEquals(setOf("library_preferences.preferences_pb"), contents().keys)
    }

    @Test
    fun `a fresh install creates nothing`() {
        purge().purge()

        assertFalse(datastoreDir.exists())

        // The same purge does work once there is something to delete.
        write("library_preferences.preferences_pb")
        purge().purge()
        assertEquals(emptyMap<String, String>(), contents())
    }

    @Test
    fun `other data of every profile is unchanged`() {
        val others = arrayOf(
            "watch_progress_preferences.preferences_pb",
            "watch_progress_recent_preferences_p2.preferences_pb",
            "watched_items_preferences.preferences_pb",
            "watched_items_preferences_p2.preferences_pb.bak",
            "layout_settings.preferences_pb",
            "anilist_auth_store_p2.preferences_pb",
            "anilist_collection.preferences_pb"
        )
        write(*others, "library_preferences.preferences_pb")

        purge().purge()

        assertEquals(others.associateWith { "saved:$it" }, contents())
    }
}
