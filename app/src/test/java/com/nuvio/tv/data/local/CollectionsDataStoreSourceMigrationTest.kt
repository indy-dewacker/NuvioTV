package com.nuvio.tv.data.local

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionsDataStoreSourceMigrationTest {
    private val context = mockk<Context>(relaxed = true)
    private val store = CollectionsDataStore(
        appContext = context,
        factory = mockk<ProfileDataStoreFactory>(relaxed = true),
        profileManager = mockk<ProfileManager>(relaxed = true)
    )

    @Test
    fun `import converts legacy catalogSources to addon sources`() {
        val json = """
            [
              {
                "id": "collection",
                "title": "Legacy",
                "folders": [
                  {
                    "id": "folder",
                    "title": "Movies",
                    "catalogSources": [
                      {
                        "addonId": "addon",
                        "type": "movie",
                        "catalogId": "popular",
                        "genre": "Action"
                      }
                    ]
                  }
                ]
              }
            ]
        """.trimIndent()

        val source = store.importFromJson(json).single().folders.single().sources.single()

        assertTrue(source is AddonCatalogCollectionSource)
        source as AddonCatalogCollectionSource
        assertEquals("addon", source.addonId)
        assertEquals("movie", source.type)
        assertEquals("popular", source.catalogId)
        assertEquals("Action", source.genre)
    }

    @Test
    fun `import drops a tmdb source and keeps the addon catalog source`() {
        val json = """
            [{"id":"c","title":"Mixed","folders":[{"id":"f","title":"Mixed","sources":[
              {"provider":"tmdb","tmdbSourceType":"LIST","title":"My list","tmdbId":1,"mediaType":"MOVIE"},
              {"provider":"addon","addonId":"addon","type":"movie","catalogId":"top"}
            ]}]}]
        """.trimIndent()

        val sources = store.importFromJson(json).single().folders.single().sources

        assertEquals(
            listOf(AddonCatalogCollectionSource(addonId = "addon", type = "movie", catalogId = "top")),
            sources
        )
    }

    @Test
    fun `a folder with only tmdb sources is dropped while its sibling folder stays`() {
        val json = """
            [{"id":"c","title":"Two","folders":[
              {"id":"tmdbOnly","title":"Marvel","sources":[
                {"provider":"tmdb","tmdbSourceType":"COMPANY","title":"Marvel Studios","tmdbId":420}
              ]},
              {"id":"addonFolder","title":"Anime","sources":[
                {"provider":"addon","addonId":"addon","type":"series","catalogId":"airing"}
              ]}
            ]}]
        """.trimIndent()

        val folders = store.importFromJson(json).single().folders

        assertEquals(listOf("addonFolder"), folders.map { it.id })
    }

    @Test
    fun `a stored list holding only tmdb sources loads as no collections`() {
        val json = """
            [{"id":"c","title":"Old","folders":[{"id":"f","title":"Lists","sources":[
              {"provider":"tmdb","tmdbSourceType":"NETWORK","title":"Netflix","tmdbId":213,"mediaType":"TV"}
            ]}]}]
        """.trimIndent()

        assertTrue(store.importFromJson(json).isEmpty())
    }

    @Test
    fun `validation accepts a tmdb source so it can be dropped on load`() {
        val json = """
            [{"id":"c","title":"Old","folders":[{"id":"f","title":"Lists","sources":[
              {"provider":"tmdb","tmdbSourceType":"LIST","title":"X","tmdbId":1}
            ]}]}]
        """.trimIndent()

        assertTrue(store.validateCollectionsJson(json).valid)
    }

    @Test
    fun `import skips a removed trakt list source and keeps the catalog source`() {
        val json = """
            [
              {
                "id": "collection",
                "title": "Old",
                "folders": [
                  {
                    "id": "folder",
                    "title": "Mixed",
                    "sources": [
                      {
                        "provider": "trakt",
                        "title": "Criterion Movies",
                        "traktListId": 123456,
                        "mediaType": "MOVIE",
                        "sortBy": "added",
                        "sortHow": "desc"
                      },
                      {
                        "provider": "addon",
                        "addonId": "addon",
                        "type": "movie",
                        "catalogId": "top"
                      }
                    ]
                  }
                ]
              }
            ]
        """.trimIndent()

        val sources = store.importFromJson(json).single().folders.single().sources

        assertEquals(
            listOf(AddonCatalogCollectionSource(addonId = "addon", type = "movie", catalogId = "top")),
            sources
        )
    }

    @Test
    fun `import and export preserve folder hero video url`() {
        val collection = com.nuvio.tv.domain.model.Collection(
            id = "collection",
            title = "Videos",
            folders = listOf(
                com.nuvio.tv.domain.model.CollectionFolder(
                    id = "folder",
                    title = "Featured",
                    heroBackdropUrl = "https://example.com/backdrop.jpg",
                    heroVideoUrl = "https://example.com/hero.mp4",
                    sources = listOf(
                        AddonCatalogCollectionSource(
                            addonId = "addon",
                            type = "movie",
                            catalogId = "popular"
                        )
                    )
                )
            )
        )

        val json = store.exportToJson(listOf(collection))
        val folder = store.importFromJson(json).single().folders.single()

        assertTrue(json.contains("\"heroVideoUrl\":\"https://example.com/hero.mp4\""))
        assertEquals("https://example.com/hero.mp4", folder.heroVideoUrl)
    }
}
