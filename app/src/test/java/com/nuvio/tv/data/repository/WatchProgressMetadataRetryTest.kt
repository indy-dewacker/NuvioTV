package com.nuvio.tv.data.repository

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingHistoryWriterRegistry
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import com.nuvio.tv.domain.repository.MetaRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WatchProgressMetadataRetryTest {

    @Test
    fun `failed metadata fetch is retried without a profile change`() = runBlocking {
        val contentId = "tt-retry"
        val progress = watchProgress(contentId)
        val localProgress = MutableStateFlow(listOf(progress))
        val activeProfile = MutableStateFlow(1)
        val attempts = AtomicInteger()

        val profileManager = mockk<ProfileManager> {
            every { activeProfileId } returns activeProfile
        }
        val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true) {
            every { observeAllProgress(1) } returns localProgress
            coEvery { saveProgress(any(), any()) } answers { localProgress.value = listOf(firstArg()) }
        }
        val metaRepository = mockk<MetaRepository>(relaxed = true) {
            every { getMetaFromPrimaryAddon(any(), contentId) } answers {
                if (attempts.incrementAndGet() == 1) {
                    flowOf<NetworkResult<Meta>>(NetworkResult.Error("offline"))
                } else {
                    flowOf(NetworkResult.Success(meta(contentId)))
                }
            }
        }

        val repository = WatchProgressRepositoryImpl(
            watchProgressPreferences = progressPreferences,
            watchProgressSettingsDataStore = mockk<com.nuvio.tv.data.local.WatchProgressSettingsDataStore>(relaxed = true),
            watchedItemsPreferences = mockk<WatchedItemsPreferences>(relaxed = true),
            metaRepository = metaRepository,
            profileManager = profileManager,
            trackingProgressProviders = TrackingProgressProviderRegistry(emptySet()),
            trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
            serverWatched = mockk(relaxed = true),
            addonEventDispatcher = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership()
        )
        repository.metadataRetryWindowMs = 0L

        val emissions = Channel<List<WatchProgress>>(Channel.UNLIMITED)
        val collection = launch(Dispatchers.Default) {
            repository.allProgress.collect { emissions.send(it) }
        }
        try {
            var initial: List<WatchProgress>? = null
            withTimeout(5_000) {
                while (initial.isNullOrEmpty()) initial = emissions.receive()
            }
            assertNull(initial!!.single().poster)
            withTimeout(5_000) {
                while (attempts.get() < 1) delay(10)
            }

            var enriched: WatchProgress? = null
            var lastWatched = 101L
            withTimeout(5_000) {
                while (enriched == null) {
                    localProgress.value = listOf(progress.copy(lastWatched = lastWatched++))
                    enriched = emissions.receive().firstOrNull { it.poster == "poster.jpg" }
                    if (enriched == null) delay(25)
                }
            }

            assertNotNull(enriched)
            assertEquals(2, attempts.get())
        } finally {
            collection.cancel()
        }
    }

    @Test
    fun `repeated metadata failures stop retrying after reaching attempt cap`() = runBlocking {
        val failId = "tt-fail"
        val successId = "tt-success"
        val failProgress = watchProgress(failId)
        val successProgress = watchProgress(successId)
        val localProgress = MutableStateFlow(listOf(failProgress, successProgress))
        val activeProfile = MutableStateFlow(1)
        val failAttempts = AtomicInteger()
        val successAttempts = AtomicInteger()

        val profileManager = mockk<ProfileManager> {
            every { activeProfileId } returns activeProfile
        }
        val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true) {
            every { observeAllProgress(1) } returns localProgress
        }
        val metaRepository = mockk<MetaRepository>(relaxed = true) {
            every { getMetaFromPrimaryAddon(any(), failId) } answers {
                failAttempts.incrementAndGet()
                flowOf<NetworkResult<Meta>>(NetworkResult.Error("permanent failure"))
            }
            every { getMetaFromPrimaryAddon(any(), successId) } answers {
                successAttempts.incrementAndGet()
                flowOf(NetworkResult.Success(meta(successId)))
            }
        }

        val repository = WatchProgressRepositoryImpl(
            watchProgressPreferences = progressPreferences,
            watchProgressSettingsDataStore = mockk<com.nuvio.tv.data.local.WatchProgressSettingsDataStore>(relaxed = true),
            watchedItemsPreferences = mockk<WatchedItemsPreferences>(relaxed = true),
            metaRepository = metaRepository,
            profileManager = profileManager,
            trackingProgressProviders = TrackingProgressProviderRegistry(emptySet()),
            trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
            serverWatched = mockk(relaxed = true),
            addonEventDispatcher = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership()
        )
        repository.metadataRetryWindowMs = 0L

        val emissions = Channel<List<WatchProgress>>(Channel.UNLIMITED)
        val collection = launch(Dispatchers.Default) {
            repository.allProgress.collect { emissions.send(it) }
        }
        try {
            withTimeout(5_000) {
                while (failAttempts.get() < 1 || successAttempts.get() < 1) delay(10)
            }

            for (i in 2..6) {
                localProgress.value = listOf(
                    failProgress.copy(lastWatched = 100L + i),
                    successProgress.copy(lastWatched = 100L + i)
                )
                delay(30)
            }

            assertEquals(3, failAttempts.get())
            assertEquals(1, successAttempts.get())
        } finally {
            collection.cancel()
        }
    }

    @Test
    fun `an entry with no artwork anywhere is saved without a poster or backdrop`() = runBlocking {
        val saved = hydrate(
            progress = watchProgress("tt-bare"),
            meta = meta("tt-bare", poster = null)
        )

        assertNull(saved.poster)
        assertNull(saved.backdrop)
    }

    @Test
    fun `a stored poster is kept unchanged and never replaced by addon artwork`() = runBlocking {
        val progress = watchProgress("tt-stored", poster = "stored.jpg")
        val localProgress = MutableStateFlow(listOf(progress))
        val profileManager = mockk<ProfileManager> {
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true) {
            every { observeAllProgress(1) } returns localProgress
        }
        val metaRepository = mockk<MetaRepository>(relaxed = true) {
            every { getMetaFromPrimaryAddon(any(), "tt-stored") } returns
                flowOf(NetworkResult.Success(meta("tt-stored", poster = "addon.jpg")))
        }
        val repository = WatchProgressRepositoryImpl(
            watchProgressPreferences = progressPreferences,
            watchProgressSettingsDataStore = mockk<com.nuvio.tv.data.local.WatchProgressSettingsDataStore>(relaxed = true),
            watchedItemsPreferences = mockk<WatchedItemsPreferences>(relaxed = true),
            metaRepository = metaRepository,
            profileManager = profileManager,
            trackingProgressProviders = TrackingProgressProviderRegistry(emptySet()),
            trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
            serverWatched = mockk(relaxed = true),
            addonEventDispatcher = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership()
        )

        val emitted = withTimeout(5_000) { repository.allProgress.first() }
        delay(200)

        assertEquals("stored.jpg", emitted.single().poster)
        io.mockk.coVerify(exactly = 0) { progressPreferences.saveProgress(any(), any()) }
    }

    private suspend fun hydrate(progress: WatchProgress, meta: Meta): WatchProgress {
        val localProgress = MutableStateFlow(listOf(progress))
        val profileManager = mockk<ProfileManager> {
            every { activeProfileId } returns MutableStateFlow(1)
        }
        val savedProgress = Channel<WatchProgress>(Channel.UNLIMITED)
        val progressPreferences = mockk<WatchProgressPreferences>(relaxed = true) {
            every { observeAllProgress(1) } returns localProgress
            coEvery { saveProgress(any(), any()) } answers { savedProgress.trySend(firstArg()) }
        }
        val metaRepository = mockk<MetaRepository>(relaxed = true) {
            every { getMetaFromPrimaryAddon(any(), progress.contentId) } returns
                flowOf(NetworkResult.Success(meta))
        }
        val repository = WatchProgressRepositoryImpl(
            watchProgressPreferences = progressPreferences,
            watchProgressSettingsDataStore = mockk<com.nuvio.tv.data.local.WatchProgressSettingsDataStore>(relaxed = true),
            watchedItemsPreferences = mockk<WatchedItemsPreferences>(relaxed = true),
            metaRepository = metaRepository,
            profileManager = profileManager,
            trackingProgressProviders = TrackingProgressProviderRegistry(emptySet()),
            trackingHistoryWriters = TrackingHistoryWriterRegistry(emptySet()),
            serverWatched = mockk(relaxed = true),
            addonEventDispatcher = mockk(relaxed = true),
            aniListOwnership = com.nuvio.tv.data.anilist.FakeAniListOwnership()
        )
        return kotlinx.coroutines.coroutineScope {
            val collection = launch(Dispatchers.Default) { repository.allProgress.collect { } }
            try {
                withTimeout(5_000) { savedProgress.receive() }
            } finally {
                collection.cancel()
            }
        }
    }

    private fun watchProgress(contentId: String, poster: String? = null) = WatchProgress(
        contentId = contentId,
        contentType = "movie",
        name = contentId,
        poster = poster,
        backdrop = null,
        logo = null,
        videoId = contentId,
        season = null,
        episode = null,
        episodeTitle = null,
        position = 30_000L,
        duration = 100_000L,
        lastWatched = 100L
    )

    private fun meta(contentId: String, poster: String? = "poster.jpg") = Meta(
        id = contentId,
        type = ContentType.MOVIE,
        name = "Retried Movie",
        poster = poster,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        genres = emptyList(),
        runtime = null,
        director = emptyList(),
        cast = emptyList(),
        videos = emptyList(),
        country = null,
        awards = null,
        language = null,
        links = emptyList()
    )
}
