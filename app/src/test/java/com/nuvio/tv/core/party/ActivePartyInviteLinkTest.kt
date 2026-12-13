package com.nuvio.tv.core.party

import org.junit.Assert.assertEquals
import org.junit.Test

class ActivePartyInviteLinkTest {
    @Test
    fun `default invite link uses the nuvioanime scheme`() {
        val party = ActiveParty(
            id = "p1",
            code = "ABC234",
            memberId = "m1",
            hostMemberId = "m1",
            members = emptyList(),
            presence = emptyMap(),
            media = PartyMedia(type = "movie", metaId = "tt1", metaType = "movie"),
            maxMembers = 4,
            connected = true,
        )

        assertEquals("nuvioanime://party/ABC234", party.inviteLink)
    }
}
