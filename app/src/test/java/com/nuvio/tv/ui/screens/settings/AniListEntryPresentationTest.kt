package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.data.anilist.AniListAuthState
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The AniList row as the screen renders it, built from the real default strings in
 * `values/strings.xml` (there is no Robolectric to load resources).
 */
class AniListEntryPresentationTest {
    private val expiry = 1_798_761_600_000L
    private val texts = defaultTexts()

    private fun present(state: AniListSettingsUiState) =
        aniListEntryPresentation(state, texts) { formatAniListExpiryDate(it, Locale.UK) }

    @Test
    fun `disconnected shows the description and the connect action`() {
        val entry = present(AniListSettingsUiState())

        assertEquals(AniListEntryStatus.CONNECT, entry.status)
        assertEquals(listOf("Connect AniList to track the anime you watch."), entry.subtitleLines)
    }

    @Test
    fun `connected shows the user name and the expiry date`() {
        val entry = present(AniListSettingsUiState(authState = AniListAuthState.Connected(7L, "Mira", expiry)))

        assertEquals(AniListEntryStatus.CONNECTED, entry.status)
        assertEquals(listOf("Connected as Mira", "Expires 1 January 2027"), entry.subtitleLines)
    }

    @Test
    fun `three pending writes add the pending line`() {
        val entry = present(
            AniListSettingsUiState(authState = AniListAuthState.Connected(7L, "Mira", expiry), pendingCount = 3)
        )

        assertEquals(
            listOf("Connected as Mira", "Expires 1 January 2027", "3 changes waiting to sync to AniList"),
            entry.subtitleLines
        )
    }

    @Test
    fun `one pending write uses the singular`() {
        val entry = present(
            AniListSettingsUiState(authState = AniListAuthState.Connected(7L, "Mira", expiry), pendingCount = 1)
        )

        assertEquals("1 change waiting to sync to AniList", entry.subtitleLines.last())
    }

    @Test
    fun `no pending writes show no pending line`() {
        val entry = present(
            AniListSettingsUiState(authState = AniListAuthState.Connected(7L, "Mira", expiry), pendingCount = 0)
        )

        assertTrue(entry.subtitleLines.none { "waiting to sync" in it })
    }

    @Test
    fun `needs reconnection shows reconnect with the expiry date`() {
        val entry = present(
            AniListSettingsUiState(authState = AniListAuthState.NeedsReconnection(7L, "Mira", expiry))
        )

        assertEquals(AniListEntryStatus.RECONNECT, entry.status)
        assertEquals(listOf("Connected as Mira", "Expires 1 January 2027"), entry.subtitleLines)
    }

    @Test
    fun `needs reconnection without a known expiry shows no date`() {
        val entry = present(
            AniListSettingsUiState(authState = AniListAuthState.NeedsReconnection(7L, "Mira", null))
        )

        assertEquals(AniListEntryStatus.RECONNECT, entry.status)
        assertEquals(listOf("Connected as Mira"), entry.subtitleLines)
    }

    @Test
    fun `the toggle is hidden while disconnected and shown when linked`() {
        assertFalse(showsAniListToggle(AniListSettingsUiState()))
        assertTrue(showsAniListToggle(AniListSettingsUiState(authState = AniListAuthState.Connected(7L, "Mira", expiry))))
        assertTrue(
            showsAniListToggle(AniListSettingsUiState(authState = AniListAuthState.NeedsReconnection(7L, "Mira", null)))
        )
    }

    @Test
    fun `a connected row asks to disconnect and other rows open the QR page`() {
        assertEquals(
            AniListEntryAction.CONFIRM_DISCONNECT,
            aniListEntryAction(AniListAuthState.Connected(7L, "Mira", expiry))
        )
        assertEquals(AniListEntryAction.START_CONNECT, aniListEntryAction(AniListAuthState.Disconnected))
        assertEquals(
            AniListEntryAction.START_CONNECT,
            aniListEntryAction(AniListAuthState.NeedsReconnection(7L, "Mira", expiry))
        )
    }

    private fun defaultTexts(): AniListEntryTexts {
        val file = listOf("src/main/res/values/strings.xml", "app/src/main/res/values/strings.xml")
            .map(::File)
            .first { it.exists() }
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        fun string(name: String): String {
            val nodes = document.getElementsByTagName("string")
            return (0 until nodes.length).map { nodes.item(it) as Element }
                .first { it.getAttribute("name") == name }.textContent
        }
        fun plural(name: String, quantity: String): String {
            val plurals = document.getElementsByTagName("plurals")
            val element = (0 until plurals.length).map { plurals.item(it) as Element }
                .first { it.getAttribute("name") == name }
            val items = element.getElementsByTagName("item")
            return (0 until items.length).map { items.item(it) as Element }
                .first { it.getAttribute("quantity") == quantity }.textContent
        }
        return AniListEntryTexts(
            description = string("anilist_description"),
            connectedAs = { String.format(Locale.UK, string("anilist_connected_as"), it) },
            expires = { String.format(Locale.UK, string("anilist_expires"), it) },
            pendingChanges = { count ->
                String.format(Locale.UK, plural("anilist_pending_changes", if (count == 1) "one" else "other"), count)
            }
        )
    }
}
