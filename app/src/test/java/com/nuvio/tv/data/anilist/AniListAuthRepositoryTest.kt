package com.nuvio.tv.data.anilist

import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AniListAuthRepositoryTest {
    private val storage = InMemoryAniListAuthStorage()
    private val api = FakeViewerApi()
    private val activeProfile = MutableStateFlow(1)
    private var now = 1_000_000L

    private fun newRepository(scope: CoroutineScope) =
        DefaultAniListAuthRepository(api, storage, activeProfile, scope, nowEpochMs = { now })

    @Test
    fun `saveToken trims, validates once, stores under the profile and returns Connected with JWT exp`() = runTest {
        val repository = newRepository(backgroundScope)
        val token = jwt(exp = 2_000_000_000L)
        api.viewers[token] = AniListViewer(42, "neo")

        val result = repository.saveToken(1, "  $token \n")

        assertEquals(AniListAuthState.Connected(42, "neo", 2_000_000_000_000L), result.getOrThrow())
        assertEquals(listOf(token), api.calls)
        assertEquals(token, storage.read(1)?.accessToken)
        assertEquals(AniListAuthState.Connected(42, "neo", 2_000_000_000_000L), repository.state(1).first())
    }

    @Test
    fun `empty token fails without a call and leaves state as it was`() = runTest {
        val repository = newRepository(backgroundScope)
        val token = jwt(exp = 2_000_000_000L)
        api.viewers[token] = AniListViewer(42, "neo")
        repository.saveToken(1, token)
        api.calls.clear()

        val result = repository.saveToken(1, "   ")

        assertTrue(result.isFailure)
        assertTrue(api.calls.isEmpty())
        assertEquals(token, storage.read(1)?.accessToken)
        assertEquals(AniListAuthState.Connected(42, "neo", 2_000_000_000_000L), repository.state(1).first())
    }

    @Test
    fun `Unauthorized viewer fails and keeps the stored token`() = runTest {
        val repository = newRepository(backgroundScope)
        val good = jwt(exp = 2_000_000_000L)
        api.viewers[good] = AniListViewer(42, "neo")
        repository.saveToken(1, good)
        val bad = jwt(exp = 2_100_000_000L)

        val result = repository.saveToken(1, bad)

        assertTrue(result.exceptionOrNull() is AniListApiException.Unauthorized)
        assertEquals(good, storage.read(1)?.accessToken)
        assertEquals(AniListAuthState.Connected(42, "neo", 2_000_000_000_000L), repository.state(1).first())
    }

    @Test
    fun `Unauthorized viewer on a disconnected profile leaves it Disconnected`() = runTest {
        val repository = newRepository(backgroundScope)

        val result = repository.saveToken(1, jwt(exp = 2_000_000_000L))

        assertTrue(result.isFailure)
        assertNull(storage.read(1))
        assertEquals(AniListAuthState.Disconnected, repository.state(1).first())
    }

    @Test
    fun `a token of profile 1 is not visible to profile 2`() = runTest {
        val repository = newRepository(backgroundScope)
        val token = jwt(exp = 2_000_000_000L)
        api.viewers[token] = AniListViewer(42, "neo")
        repository.saveToken(1, token)

        assertEquals(AniListAuthState.Disconnected, repository.state(2).first())
        assertNull(repository.authScope(2))
        assertEquals(AniListAuthScope(1, 42, token), repository.authScope(1))
    }

    @Test
    fun `markNeedsReconnection keeps the token, survives restart and saveToken reconnects`() = runTest {
        val repository = newRepository(backgroundScope)
        val token = jwt(exp = 2_000_000_000L)
        api.viewers[token] = AniListViewer(42, "neo")
        repository.saveToken(1, token)

        repository.markNeedsReconnection(1)

        assertEquals(AniListAuthState.NeedsReconnection(42, "neo", 2_000_000_000_000L), repository.state(1).first())
        assertEquals(token, repository.authScope(1)?.accessToken)
        val restarted = newRepository(backgroundScope)
        assertEquals(AniListAuthState.NeedsReconnection(42, "neo", 2_000_000_000_000L), restarted.state(1).first())
        assertEquals(AniListAuthState.NeedsReconnection(42, "neo", 2_000_000_000_000L), restarted.state.value)

        val fresh = jwt(exp = 2_100_000_000L)
        api.viewers[fresh] = AniListViewer(42, "neo")
        restarted.saveToken(1, fresh)

        assertEquals(AniListAuthState.Connected(42, "neo", 2_100_000_000_000L), restarted.state(1).first())
    }

    @Test
    fun `an expired stored token is NeedsReconnection without any HTTP call`() = runTest {
        storage.write(1, AniListStoredAuth("tok", 42, "neo", expiresAtEpochMs = 999_999L))
        val repository = newRepository(backgroundScope)

        assertEquals(AniListAuthState.NeedsReconnection(42, "neo", 999_999L), repository.state(1).first())
        assertEquals(AniListAuthState.NeedsReconnection(42, "neo", 999_999L), repository.state.value)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `disconnect deletes the token and moves to Disconnected`() = runTest {
        val repository = newRepository(backgroundScope)
        val token = jwt(exp = 2_000_000_000L)
        api.viewers[token] = AniListViewer(42, "neo")
        repository.saveToken(1, token)

        repository.disconnect(1)

        assertNull(storage.read(1))
        assertEquals(AniListAuthState.Disconnected, repository.state(1).first())
    }

    @Test
    fun `removeProfile deletes that profile's token only`() = runTest {
        val repository = newRepository(backgroundScope)
        val token = jwt(exp = 2_000_000_000L)
        api.viewers[token] = AniListViewer(42, "neo")
        repository.saveToken(1, token)
        repository.saveToken(2, token)

        repository.removeProfile(1)

        assertNull(storage.read(1))
        assertEquals(AniListAuthState.Disconnected, repository.state(1).first())
        assertEquals(token, storage.read(2)?.accessToken)
    }

    @Test
    fun `isCurrent turns false after disconnect or reconnect to another user`() = runTest {
        val repository = newRepository(backgroundScope)
        val token = jwt(exp = 2_000_000_000L)
        api.viewers[token] = AniListViewer(42, "neo")
        repository.saveToken(1, token)
        val scope = repository.authScope(1)!!
        assertTrue(repository.isCurrent(scope))

        repository.disconnect(1)
        assertFalse(repository.isCurrent(scope))

        repository.saveToken(1, token)
        val again = repository.authScope(1)!!
        val other = jwt(exp = 2_100_000_000L)
        api.viewers[other] = AniListViewer(77, "trinity")
        repository.saveToken(1, other)
        assertFalse(repository.isCurrent(again))
    }

    @Test
    fun `active state follows the active profile`() = runTest(UnconfinedTestDispatcher()) {
        val repository = newRepository(backgroundScope)
        val token = jwt(exp = 2_000_000_000L)
        api.viewers[token] = AniListViewer(42, "neo")
        repository.saveToken(2, token)
        assertEquals(AniListAuthState.Disconnected, repository.state.value)

        activeProfile.value = 2

        assertEquals(AniListAuthState.Connected(42, "neo", 2_000_000_000_000L), repository.state.value)
    }

    @Test
    fun `jwtExpiryEpochMs reads exp and rejects non JWTs`() {
        assertEquals(1_700_000_000_000L, jwtExpiryEpochMs(jwt(exp = 1_700_000_000L)))
        assertNull(jwtExpiryEpochMs("not-a-jwt"))
    }

    private fun jwt(exp: Long): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val payload = encoder.encodeToString("""{"aud":"1","exp":$exp,"sub":"42"}""".toByteArray())
        return "$header.$payload.signature"
    }

    private class FakeViewerApi : AniListApi {
        val viewers = mutableMapOf<String, AniListViewer>()
        val calls = mutableListOf<String>()

        override suspend fun viewer(token: String): AniListViewer {
            calls += token
            return viewers[token] ?: throw AniListApiException.Unauthorized()
        }

        override suspend fun animeListCollection(token: String, userId: Long) = error("unused")
        override suspend fun mediaWithListEntry(token: String, key: AniListMediaKey) = error("unused")
        override suspend fun deleteEntry(token: String, listEntryId: Long) = error("unused")
        override suspend fun saveEntry(
            token: String, mediaId: Long, progress: Int, status: AniListStatus, startedAt: AniListDate?,
            repeat: Int?
        ) =
            error("unused")
    }
}

internal class InMemoryAniListAuthStorage : AniListAuthStorage {
    private val records = mutableMapOf<Int, AniListStoredAuth>()

    override fun read(profileId: Int): AniListStoredAuth? = records[profileId]
    override fun write(profileId: Int, auth: AniListStoredAuth) {
        records[profileId] = auth
    }
    override fun delete(profileId: Int) {
        records.remove(profileId)
    }
    override fun deleteAll() = records.clear()
}
