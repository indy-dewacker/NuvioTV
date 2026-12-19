package com.nuvio.tv.core.device

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncClientIdentityTest {

    @Test
    fun `a device ID stored before the move is kept`() {
        val preferences = mockk<SharedPreferences> {
            every { getString("client_instance_id", null) } returns "a1b2c3"
        }
        val context = mockk<Context> {
            every { getSharedPreferences("nuvio_sync_client_identity", Context.MODE_PRIVATE) } returns preferences
        }

        val identity = SyncClientIdentity(context)

        assertEquals("a1b2c3", identity.currentClientId())
        verify(exactly = 0) { preferences.edit() }
    }
}
