package com.example

import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.model.StreamingProvider
import com.example.data.remote.ThrownTvItem
import com.example.data.remote.TvQueueBridgeClient
import com.example.data.util.StreamingAppLauncher
import com.example.ui.tv.TvCouchCuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TvCouchCurationTest {

    private val providers = listOf(
        StreamingProvider(id = "netflix", name = "Netflix", costPerMonth = 15.49, isActive = true),
        StreamingProvider(id = "max", name = "Max", costPerMonth = 16.99, isActive = true),
        StreamingProvider(id = "disney", name = "Disney+", costPerMonth = 13.99, isActive = false),
        StreamingProvider(id = "tubi", name = "Tubi", costPerMonth = 0.0, isActive = true)
    )

    private val mediaItems = listOf(
        MediaItem(
            id = 1L,
            title = "Heat",
            status = MediaStatus.WATCHLIST.name,
            providerIds = "netflix,max",
            releaseDate = "1995-12-15",
            genres = "Crime, Thriller, Action",
            rating = 8.3,
            isStarred = true,
            importSource = "Podcast: The Rewatchables"
        ),
        MediaItem(
            id = 2L,
            title = "Andor Movie",
            status = MediaStatus.WATCHLIST.name,
            providerIds = "disney",
            releaseDate = "2024-01-01",
            genres = "Sci-Fi",
            rating = 8.5,
            isStarred = true
        ),
        MediaItem(
            id = 3L,
            title = "Paddington",
            status = MediaStatus.WATCHLIST.name,
            providerIds = "max",
            releaseDate = "2014-11-28",
            genres = "Comedy, Family",
            rating = 7.9,
            isStarred = false
        ),
        MediaItem(
            id = 4L,
            title = "The Thing",
            status = MediaStatus.WATCHLIST.name,
            providerIds = "tubi",
            releaseDate = "1982-06-25",
            genres = "Horror, Sci-Fi",
            rating = 8.2,
            isStarred = false
        ),
        MediaItem(
            id = 5L,
            title = "Already Watched Classic",
            status = MediaStatus.WATCHED.name,
            providerIds = "netflix",
            releaseDate = "1999-03-31",
            rating = 8.7
        )
    )

    @Test
    fun buildCouchState_filtersStrictlyToActiveAndFreeUnwatched() {
        val state = TvCouchCuration.buildCouchState(mediaItems, providers)

        assertEquals(2, state.activePaidCount)
        assertEquals(3, state.readyTonightCount)
        val readyTitles = state.allReadyCards.map { it.item.title }.toSet()
        assertTrue(readyTitles.contains("Heat"))
        assertTrue(readyTitles.contains("Paddington"))
        assertTrue(readyTitles.contains("The Thing"))
        // Inactive paid service (Disney+) and already-watched items must be excluded
        assertTrue(!readyTitles.contains("Andor Movie"))
        assertTrue(!readyTitles.contains("Already Watched Classic"))
    }

    @Test
    fun buildCouchState_createsSentToTvUpNextPodcastServiceAndFreeRows() {
        val thrown = listOf(
            ThrownTvItem(
                timestamp = "2026-11-21T20:00:00",
                title = "Heat",
                provider = "Netflix",
                providerId = "netflix"
            ),
            ThrownTvItem(
                timestamp = "2026-11-21T19:50:00",
                title = "Zodiac",
                provider = "Max",
                providerId = "max"
            )
        )

        val state = TvCouchCuration.buildCouchState(mediaItems, providers, thrown)
        val rowIds = state.rows.map { it.id }

        assertEquals("sent_to_tv", rowIds.first())
        assertTrue(rowIds.contains("up_next"))
        assertTrue(rowIds.contains("podcast_picks"))
        assertTrue(rowIds.contains("genre_thriller"))
        assertTrue(rowIds.contains("genre_comedy"))
        assertTrue(rowIds.contains("free_services"))
        assertTrue(!rowIds.contains("service_disney"))
        // Top-bar pills use living-room browsing categories instead of raw provider names
        val pillIds = state.filterOptions.map { it.id }
        assertTrue(pillIds.contains(TvCouchCuration.FILTER_ALL))
        assertTrue(pillIds.contains(TvCouchCuration.FILTER_WHATS_NEW))
        assertTrue(pillIds.contains(TvCouchCuration.FILTER_PODCASTS))
        assertTrue(pillIds.contains("genre_thriller"))
        assertTrue(!pillIds.contains("netflix"))
    }

    @Test
    fun pickRandomCouchMovie_avoidsImmediateRepeatWhenMultipleExist() {
        val state = TvCouchCuration.buildCouchState(mediaItems, providers)
        repeat(15) {
            val pick = TvCouchCuration.pickRandomCouchMovie(state.allReadyCards, excludeTitle = "Heat")
            assertNotNull(pick)
            assertTrue(pick!!.item.title != "Heat")
        }
    }

    @Test
    fun streamingAppLauncher_prioritizesLivingRoomPackagesOnTv() {
        val netflix = StreamingAppLauncher.findConfig("netflix")!!
        val tvOrder = StreamingAppLauncher.getOrderedPackagesForDevice(netflix, isTv = true)
        val phoneOrder = StreamingAppLauncher.getOrderedPackagesForDevice(netflix, isTv = false)

        assertEquals("com.netflix.ninja", tvOrder.first())
        assertEquals("com.netflix.mediaclient", phoneOrder.first())

        val hulu = StreamingAppLauncher.findConfig("hulu")!!
        assertEquals("com.hulu.livingroomplus", StreamingAppLauncher.getOrderedPackagesForDevice(hulu, isTv = true).first())
    }

    @Test
    fun tvQueueBridgeClient_normalizesHostAndParsesDeduplicatedQueue() {
        assertEquals("http://192.168.86.25:8787", TvQueueBridgeClient.normalizeBridgeBaseUrl("192.168.86.25:11434"))
        assertEquals("http://192.168.86.25:8787", TvQueueBridgeClient.normalizeBridgeBaseUrl("http://192.168.86.25"))

        val json = """
            {
              "items": [
                {"timestamp":"2026-11-21T20:00:00","title":"Heat","provider":"Netflix","provider_id":"netflix"},
                {"timestamp":"2026-11-21T19:00:00","title":"heat","provider":"Netflix","provider_id":"netflix"},
                {"timestamp":"2026-11-21T18:00:00","title":"Jaws","provider":"Prime Video","provider_id":"prime"}
              ]
            }
        """.trimIndent()

        val parsed = TvQueueBridgeClient.parseQueueJson(json)
        assertEquals(2, parsed.size)
        assertEquals("Heat", parsed[0].title)
        assertEquals("Jaws", parsed[1].title)
    }
}
