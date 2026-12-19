package com.nuvio.tv.data.local

import com.nuvio.tv.core.di.NetworkModule
import com.nuvio.tv.domain.model.UserProfile
import com.squareup.moshi.Types
import org.junit.Assert.assertEquals
import org.junit.Test

/** Profiles saved by versions that still had avatars and profile backgrounds. */
class ProfileDataStoreLegacyJsonTest {

    private val adapter = NetworkModule.provideMoshi().adapter<List<ProfileJson>>(
        Types.newParameterizedType(List::class.java, ProfileJson::class.java)
    )

    private fun load(json: String): List<UserProfile> = adapter.fromJson(json)!!.map { it.toDomain() }

    @Test
    fun `a profile with avatar and background ids keeps its id, name and colour`() {
        val profiles = load(
            """[{"id":2,"name":"Mika","avatarColorHex":"#E91E63","avatarId":"anime_07","profileBackgroundId":"bg_3"}]"""
        )

        assertEquals(listOf(UserProfile(id = 2, name = "Mika", avatarColorHex = "#E91E63")), profiles)
    }

    @Test
    fun `a profile with the removed keys set to null loads`() {
        val profiles = load(
            """[{"id":3,"name":"Ren","avatarColorHex":"#1E88E5","avatarId":null,"profileBackgroundUrl":null}]"""
        )

        assertEquals(listOf(UserProfile(id = 3, name = "Ren", avatarColorHex = "#1E88E5")), profiles)
    }
}
