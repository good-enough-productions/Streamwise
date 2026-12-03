package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.model.StreamingProvider
import com.example.data.remote.ThrownTvItem
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.tv.TvCouchCompanionScreen
import com.example.ui.tv.TvCouchCuration
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 16:9 Living-Room TV Viewport (960x540dp / 1080p xhdpi) Behavioral + Roborazzi Test Suite
 * for Streamwise v2.2.0 Cinema-Grade Thin Couch Companion.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", sdk = [36])
class TvCouchCompanionScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleProviders = listOf(
        StreamingProvider(id = "netflix", name = "Netflix", costPerMonth = 15.49, isActive = true),
        StreamingProvider(id = "max", name = "Max", costPerMonth = 16.99, isActive = true),
        StreamingProvider(id = "hulu", name = "Hulu", costPerMonth = 9.99, isActive = true),
        StreamingProvider(id = "tubi", name = "Tubi", costPerMonth = 0.0, isActive = true)
    )

    private val sampleMedia = listOf(
        MediaItem(
            id = 1L,
            title = "Heat",
            status = MediaStatus.WATCHLIST.name,
            releaseDate = "1995-12-15",
            rating = 8.3,
            genres = "Action, Crime, Drama",
            providerIds = "netflix,max",
            isStarred = true,
            importSource = "Podcast: The Rewatchables",
            overview = "A master thief and a relentless LAPD detective square off across Los Angeles in Michael Mann's nocturnal epic."
        ),
        MediaItem(
            id = 2L,
            title = "Paddington",
            status = MediaStatus.WATCHLIST.name,
            releaseDate = "2014-11-28",
            rating = 7.9,
            genres = "Family, Comedy",
            providerIds = "max",
            isStarred = true,
            overview = "A young Peruvian bear travels to London in search of a home and finds kindness at Paddington Station."
        ),
        MediaItem(
            id = 3L,
            title = "The Thing",
            status = MediaStatus.WATCHLIST.name,
            releaseDate = "1982-06-25",
            rating = 8.2,
            genres = "Sci-Fi, Horror",
            providerIds = "tubi",
            isStarred = false,
            importSource = "Podcast: What Went Wrong",
            overview = "A research team in Antarctica is hunted by a shape-shifting alien that assumes the appearance of its victims."
        ),
        MediaItem(
            id = 4L,
            title = "Godzilla Minus One",
            status = MediaStatus.WATCHLIST.name,
            releaseDate = "2023-11-03",
            rating = 8.0,
            genres = "Sci-Fi, Action",
            providerIds = "netflix",
            isStarred = false,
            importSource = "Podcast: The Big Picture",
            overview = "Post-war Japan is at its lowest point when a new crisis emerges in the form of a giant monster."
        )
    )

    private val sampleThrown = listOf(
        ThrownTvItem(
            timestamp = "2026-11-21T20:15:00",
            title = "Heat",
            provider = "Netflix",
            providerId = "netflix"
        )
    )

    @Test
    fun tvCouchBrowse_rendersCinemaBackdropFilterBarAndGalleryRails() {
        val state = TvCouchCuration.buildCouchState(sampleMedia, sampleProviders, sampleThrown)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                TvCouchCompanionScreen(
                    couchState = state,
                    isSyncing = false,
                    onWatchProvider = { _, _ -> },
                    onSyncNow = {}
                )
            }
        }

        composeTestRule.onNodeWithText("STREAMWISE").assertIsDisplayed()
        composeTestRule.onNodeWithText("Surprise Me").assertIsDisplayed()
        composeTestRule.onNodeWithText("All Tonight").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tv_hero_spotlight").assertIsDisplayed()

        composeTestRule.onRoot().captureRoboImage(
            "src/test/screenshots/streamwise/15_TV_Couch_Browse.png"
        )
    }

    @Test
    fun tvMovieDetailOverlay_rendersFullBleedShowcaseAndTriggersWatchAndTrailer() {
        val state = TvCouchCuration.buildCouchState(sampleMedia, sampleProviders, sampleThrown)
        val firstCard = state.allReadyCards.first().copy(
            runtimeLabel = "2h 50m",
            tagline = "A Los Angeles Crime Saga"
        )
        var launchedPair: Pair<String, String?>? = null
        var trailerClicked = false

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                TvCouchCompanionScreen(
                    couchState = state,
                    isSyncing = false,
                    initialSelectedCard = firstCard,
                    onWatchProvider = { card, pid -> launchedPair = card.item.title to pid },
                    onWatchTrailer = { trailerClicked = true },
                    onSyncNow = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("tv_movie_detail_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tv_detail_primary_watch_btn").performClick()
        assertEquals("Heat" to "netflix", launchedPair)

        composeTestRule.onNodeWithTag("tv_detail_trailer_btn").performClick()
        assertTrue(trailerClicked)

        composeTestRule.onRoot().captureRoboImage(
            "src/test/screenshots/streamwise/16_TV_Movie_Detail_Launch.png"
        )
    }
}
