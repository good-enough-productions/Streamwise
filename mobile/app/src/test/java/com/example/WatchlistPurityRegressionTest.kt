package com.example

import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression guardrails preventing automated external feeds (podcasts, CSV seeds)
 * from silently flooding the user's personal Watchlist or surviving cleanup sweeps.
 */
class WatchlistPurityRegressionTest {

    @Test
    fun autoImportedPodcastItem_withTmdbProviders_isMarkedCleanable() {
        val autoPodcast = MediaItem(
            title = "Road House",
            status = MediaStatus.WATCHLIST.name,
            tmdbId = "10135",
            providerIds = "netflix,prime",
            importSource = "Podcast: The Rewatchables",
            userNotes = "[The Rewatchables] Ep. 120 (Recommend)",
            isStarred = false
        )
        assertTrue(
            "Auto-imported podcast title with only TMDB providers & tag notes must be cleanable",
            autoPodcast.isAutoPodcastCleanable
        )
    }

    @Test
    fun podcastItem_starredOrWithPersonalNotes_isNeverPurged() {
        val starredPodcast = MediaItem(
            title = "Heat",
            status = MediaStatus.WATCHLIST.name,
            providerIds = "netflix",
            importSource = "Podcast: The Rewatchables",
            userNotes = "[The Rewatchables] Ep. 1",
            isStarred = true
        )
        assertFalse(starredPodcast.isAutoPodcastCleanable)

        val personallyNotedPodcast = MediaItem(
            title = "Collateral",
            status = MediaStatus.WATCHLIST.name,
            providerIds = "max",
            importSource = "Podcast: The Big Picture",
            userNotes = "Watch with Danny this weekend",
            isStarred = false
        )
        assertFalse(personallyNotedPodcast.isAutoPodcastCleanable)
    }

    @Test
    fun manualEntryAndLetterboxdItems_areNeverAutoPurged() {
        val manual = MediaItem(
            title = "Past Lives",
            status = MediaStatus.WATCHLIST.name,
            importSource = "Manual Entry"
        )
        assertFalse(manual.isAutoPodcastCleanable)
        assertTrue(manual.isUserProtected)
    }
}
