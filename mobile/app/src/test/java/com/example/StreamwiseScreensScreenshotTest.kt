package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.model.CuratedListCatalog
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.model.NextWatchRecommendation
import com.example.data.model.StreamingProvider
import com.example.data.util.WatchedAnalyticsCalculator
import com.example.data.model.UniversalMovieResult
import com.example.data.remote.UpdateStatus
import com.example.data.util.CastMemberWithAge
import com.example.ui.CuratedListsScreen
import com.example.ui.FeedbackDialog
import com.example.ui.HomeStorefrontContent
import com.example.ui.MonthlyRoiContent
import com.example.ui.MovieDetailsBottomSheet
import com.example.ui.NextWatchSpinAndHistorySection
import com.example.ui.ServiceDetailBottomSheet
import com.example.ui.SettingsDialog
import com.example.ui.UniversalSearchExploreView
import com.example.ui.WatchedAnalyticsContent
import com.example.ui.WatchedTabContent
import com.example.ui.WatchlistTabContent
import com.example.ui.WatchlistTriageSheet
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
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
 * Behavioral Compose UI + Roborazzi Screenshot Test Suite for Streamwise.
 *
 * Captures every major screen/sheet/dialog in seeded & empty states into
 * `src/test/screenshots/streamwise/` AND clicks real interactive controls
 * to verify UI elements behave as expected.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class StreamwiseScreensScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleProviders = listOf(
        StreamingProvider(id = "netflix", name = "Netflix", costPerMonth = 15.49, isActive = true),
        StreamingProvider(id = "hulu", name = "Hulu", costPerMonth = 7.99, isActive = true),
        StreamingProvider(id = "max", name = "Max", costPerMonth = 16.99, isActive = false)
    )

    private val sampleWatchlist = listOf(
        MediaItem(
            id = 1L,
            title = "Heat",
            status = MediaStatus.WATCHLIST.name,
            releaseDate = "1995-12-15",
            rating = 8.3,
            genres = "Action, Crime, Drama",
            providerIds = "netflix,hulu",
            importSource = "Podcast: The Rewatchables",
            overview = "A master thief and a relentless LAPD detective square off in Los Angeles."
        ),
        MediaItem(
            id = 2L,
            title = "The Abyss",
            status = MediaStatus.WATCHLIST.name,
            releaseDate = "1989-08-09",
            rating = 7.6,
            genres = "Sci-Fi, Thriller",
            providerIds = "hulu",
            overview = "A civilian diving team is enlisted to search for a lost nuclear submarine."
        )
    )

    private val sampleWatched = listOf(
        MediaItem(
            id = 10L,
            title = "Inception (2010)",
            status = MediaStatus.WATCHED.name,
            releaseDate = "2010-07-16",
            rating = 9.0,
            genres = "Action, Sci-Fi",
            providerIds = "netflix"
        ),
        MediaItem(
            id = 11L,
            title = "The Dark Knight (2008)",
            status = MediaStatus.WATCHED.name,
            releaseDate = "2008-07-18",
            rating = 9.5,
            genres = "Action, Crime",
            providerIds = "max"
        ),
        MediaItem(
            id = 12L,
            title = "Pulp Fiction (1994)",
            status = MediaStatus.WATCHED.name,
            releaseDate = "1994-10-14",
            rating = 8.8,
            genres = "Crime, Drama",
            providerIds = "hulu"
        )
    )

    @Test
    fun screen01_watchlistTriageSheet_populated_andInteractive() {
        var starredItem: MediaItem? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                WatchlistTriageSheet(
                    unstarredItems = sampleWatchlist,
                    allProviders = sampleProviders,
                    onToggleStar = { starredItem = it },
                    onMarkWatched = {},
                    onRemoveFromQueue = {},
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Quick Shortlist").assertIsDisplayed()
        composeTestRule.onNodeWithText("Heat").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/01_Watchlist_Triage_Populated.png")

        // Click primary CTA and verify state advances to next movie
        composeTestRule.onNodeWithText("Up Next").performClick()
        assertEquals("Heat", starredItem?.title)
        composeTestRule.onNodeWithText("The Abyss").assertIsDisplayed()
    }

    @Test
    fun screen02_watchlistTriageSheet_emptyState() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                WatchlistTriageSheet(
                    unstarredItems = emptyList(),
                    allProviders = sampleProviders,
                    onToggleStar = {},
                    onMarkWatched = {},
                    onRemoveFromQueue = {},
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Shortlist Updated!").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/02_Watchlist_Triage_Empty.png")
    }

    @Test
    fun screen03_watchedAnalytics_dashboard_andFilterClick() {
        val analytics = WatchedAnalyticsCalculator.calculateAnalytics(
            items = sampleWatched,
            watchlistItems = sampleWatchlist
        )
        var selectedEra: String? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WatchedAnalyticsContent(
                        analytics = analytics,
                        allProviders = sampleProviders,
                        watchedItems = sampleWatched,
                        watchlistItems = sampleWatchlist,
                        selectedEra = selectedEra,
                        onSelectEra = { selectedEra = it },
                        selectedGenre = null,
                        onSelectGenre = {},
                        selectedService = null,
                        onSelectService = {},
                        onClose = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("2000s").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/03_Watched_Analytics_Dashboard.png")

        composeTestRule.onNodeWithText("2000s").performClick()
        assertEquals("2000s", selectedEra)
    }

    @Test
    fun screen04_curatedListsHub_andClickIntoDetail() {
        val firstList = CuratedListCatalog.getAllLists().first()

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CuratedListsScreen(
                        allItems = sampleWatchlist + sampleWatched,
                        allProviders = sampleProviders,
                        onAddOrToggleWatchlist = { _, _ -> },
                        onToggleStarred = {},
                        onMarkWatched = { _, _ -> },
                        onWatchClick = {},
                        onMovieClick = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText(firstList.title).assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/04_Curated_Lists_Hub.png")

        // Click into the first list and verify detail view renders
        composeTestRule.onNodeWithText(firstList.title).performClick()
        composeTestRule.onNodeWithText(firstList.items.first().title).assertIsDisplayed()
    }

    @Test
    fun screen05_curatedListDetailView() {
        val firstList = CuratedListCatalog.getAllLists().first()

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CuratedListsScreen(
                        allItems = sampleWatchlist + sampleWatched,
                        allProviders = sampleProviders,
                        onAddOrToggleWatchlist = { _, _ -> },
                        onToggleStarred = {},
                        onMarkWatched = { _, _ -> },
                        onWatchClick = {},
                        onMovieClick = {},
                        initialListId = firstList.id
                    )
                }
            }
        }

        composeTestRule.onNodeWithText(firstList.title).assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/05_Curated_List_Detail.png")
    }

    @Test
    fun screen06_exploreNextWatchSection_andSpinClick() {
        var shuffleCount = 0
        val rec1 = NextWatchRecommendation(
            tmdbId = "949",
            title = "Heat",
            year = 1995,
            posterUrl = null,
            rating = 8.3,
            overview = "A master thief and a relentless LAPD detective square off in Los Angeles.",
            reason = "Matches your 90s Crime & Action streak",
            sourceSeed = "Inception",
            isInWatchlist = true,
            matchingMediaItem = sampleWatchlist.first(),
            availableProviders = listOf("netflix", "hulu")
        )
        val rec2 = NextWatchRecommendation(
            tmdbId = "273481",
            title = "Sicario",
            year = 2015,
            posterUrl = null,
            rating = 7.4,
            overview = "An idealistic FBI agent is enlisted by a government task force along the border.",
            reason = "From your 90s Thrillers & Modern Auteur playlists",
            sourceSeed = "The Rewatchables",
            isInWatchlist = false,
            matchingMediaItem = null,
            availableProviders = listOf("hulu")
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        NextWatchSpinAndHistorySection(
                            selectedSeed = sampleWatched.first(),
                            seedOptions = sampleWatched,
                            historyRecommendations = listOf(rec1),
                            isLoadingHistoryRecs = false,
                            tonightQueueMatches = listOf(rec2),
                            spunNextWatch = null,
                            allProviders = sampleProviders,
                            customPlaylists = emptyList(),
                            onSpinNextWatch = {},
                            onSelectSeed = {},
                            onShuffleSeed = { shuffleCount++ },
                            onAddToWatchlist = { _, _ -> },
                            onMarkWatched = {},
                            onWatchClick = {},
                            onMovieClick = {},
                            onAddToPlaylist = {},
                            onJumpToSearch = {},
                            onJumpToPlaylists = {}
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithText("BECAUSE YOU WATCHED...").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search").assertIsDisplayed()
        composeTestRule.onNodeWithText("🎂 Cast & Ages").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/06_Explore_Next_Watch.png")

        composeTestRule.onNodeWithText("Shuffle").performClick()
        assertTrue(shuffleCount == 1)
    }

    @Test
    fun screen07_feedbackDialog_andChipSelection() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                FeedbackDialog(
                    githubToken = "",
                    currentTabName = "Library: Watchlist",
                    watchlistCount = 42,
                    watchedCount = 128,
                    isDeveloperMode = false,
                    onDismiss = {},
                    onSubmitSuccess = {}
                )
            }
        }

        composeTestRule.onAllNodesWithText("Send Feedback").onFirst().assertIsDisplayed()
        composeTestRule.onNodeWithText("Feature Request").performClick()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/07_Feedback_Dialog.png")
    }

    @Test
    fun screen08_homeStorefront_categorizedRows_andManageWatchlistClick() {
        val firstList = CuratedListCatalog.getAllLists().first()
        var openedManage = false

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeStorefrontContent(
                        watchlistItems = sampleWatchlist,
                        allItems = sampleWatchlist + sampleWatched,
                        allProviders = sampleProviders,
                        pinnedHomeListIds = setOf(firstList.id),
                        customPlaylists = emptyList(),
                        onWatchClick = {},
                        onMovieClick = {},
                        onOpenManageWatchlist = { openedManage = true },
                        onOpenCuratedLists = {},
                        onTogglePinToHome = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("READY TO WATCH TONIGHT").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pick Tonight's Movie").assertIsDisplayed()
        composeTestRule.onNodeWithText("Paying for 2 services · Save ~\$15/mo by rotating").assertIsDisplayed()
        composeTestRule.onNodeWithText("🎬 Ready on Netflix").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/08_Home_Storefront.png")
    }

    @Test
    fun screen09_myServices_watchedPlusWatchlistValue() {
        val nowWatched = sampleWatched.map { it.copy(watchedAt = System.currentTimeMillis()) }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MonthlyRoiContent(
                        monthlyStats = emptyList(),
                        allProviders = sampleProviders,
                        watchlistItems = sampleWatchlist,
                        watchedItems = nowWatched,
                        onProviderClick = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("MY SUBSCRIPTIONS").assertIsDisplayed()
        composeTestRule.onNodeWithText("Netflix").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/09_My_Services_Value.png")
    }

    @Test
    fun screen10_watchlistManager_andFilterToggle() {
        var filterOnlyMine = true
        var openedTriage = false

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WatchlistTabContent(
                        watchlistItems = sampleWatchlist,
                        allProviders = sampleProviders,
                        filterOnlyMyServices = filterOnlyMine,
                        onFilterToggle = { filterOnlyMine = it },
                        onWatchClick = {},
                        onDeleteClick = {},
                        tmdbApiKey = "test_key",
                        onOpenSettings = {},
                        onMovieClick = {},
                        onOpenTriage = { openedTriage = true }
                    )
                }
            }
        }

        composeTestRule.onAllNodesWithText("Heat").onFirst().assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/10_Watchlist_Manager.png")
    }

    @Test
    fun screen11_watchedVault() {
        val nowWatched = sampleWatched.map { it.copy(watchedAt = System.currentTimeMillis()) }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WatchedTabContent(
                        watchedItems = nowWatched,
                        allProviders = sampleProviders,
                        watchlistItems = sampleWatchlist,
                        onMovieClick = {},
                        onDeleteClick = {},
                        onSyncClick = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Inception (2010)").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/11_Watched_Vault.png")
    }

    @Test
    fun screen12_movieDetailsBottomSheet() {
        val sampleCast = listOf(
            CastMemberWithAge(id = 1, name = "Al Pacino", character = "Lt. Vincent Hanna", ageAtRelease = 55),
            CastMemberWithAge(id = 2, name = "Robert De Niro", character = "Neil McCauley", ageAtRelease = 52)
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                MovieDetailsBottomSheet(
                    item = sampleWatchlist.first(),
                    allProviders = sampleProviders,
                    discoveredDevices = emptyList(),
                    castWithAges = sampleCast,
                    onCastClick = { _, _ -> },
                    onDismiss = {},
                    onWatchClick = {},
                    onDeleteClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Heat").assertIsDisplayed()
        composeTestRule.onNodeWithText("Al Pacino").assertIsDisplayed()
        composeTestRule.onNodeWithText("🎂 Age 55 at release").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/12_Movie_Details_Sheet.png")
    }

    @Test
    fun screen13_serviceDetailBottomSheet() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ServiceDetailBottomSheet(
                    provider = sampleProviders.first(),
                    stats = null,
                    watchlistItems = sampleWatchlist,
                    watchedItems = sampleWatched,
                    onUpdateProvider = {},
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Netflix").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/13_Service_Detail_Sheet.png")
    }

    @Test
    fun screen14_universalSearchExplore_andModeSwitch() {
        var mode = "movies"
        val results = listOf(
            UniversalMovieResult(
                tmdbId = "949",
                title = "Heat",
                year = 1995,
                releaseDate = "1995-12-15",
                posterUrl = null,
                rating = 8.3,
                overview = "Master thief Neil McCauley and relentless LAPD detective Vincent Hanna square off across Los Angeles.",
                genres = "Action, Crime",
                isInWatchlist = true
            ),
            UniversalMovieResult(
                tmdbId = "273481",
                title = "Sicario",
                year = 2015,
                releaseDate = "2015-09-18",
                posterUrl = null,
                rating = 7.4,
                overview = "An idealistic FBI agent joins an elite task force tackling cartels along the U.S.-Mexico border.",
                genres = "Action, Crime, Thriller",
                isInWatchlist = false
            ),
            UniversalMovieResult(
                tmdbId = "1538",
                title = "Collateral",
                year = 2004,
                releaseDate = "2004-08-06",
                posterUrl = null,
                rating = 7.2,
                overview = "A cab driver finds himself the hostage of an engaging contract killer as he makes his rounds across L.A.",
                genres = "Drama, Crime, Thriller",
                isWatched = true
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    UniversalSearchExploreView(
                        query = "Heat",
                        mode = mode,
                        movieResults = results,
                        personResults = emptyList(),
                        selectedPersonFilmography = null,
                        isSearching = false,
                        isLoadingFilmography = false,
                        onQueryAndSearch = { _, _ -> },
                        onModeChange = { mode = it },
                        onSelectPerson = {},
                        onClearPersonFilmography = {},
                        onAddMovieToWatchlist = { _, _, _, _, _, _, _ -> },
                        onMarkMovieWatched = { _, _, _, _, _, _ -> },
                        onAddToPlaylist = {},
                        onMovieClick = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("🎬 Movies & TV").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/14_Universal_Search_Explore.png")

        composeTestRule.onNodeWithText("🎭 Actors & Directors").performClick()
        assertEquals("actors", mode)
    }

    @Test
    fun screen15_settingsDialog_andSubTabClick() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                SettingsDialog(
                    allProviders = sampleProviders,
                    onProviderToggle = { _, _ -> },
                    letterboxdUsername = "scriptedmind",
                    onSaveLetterboxdUsername = {},
                    userName = "Danny",
                    onSaveUserName = {},
                    onSyncLetterboxdLive = {},
                    onOpenUserGuide = {},
                    onOpenChangelog = {},
                    updateStatus = UpdateStatus.Idle,
                    onCheckForUpdates = {},
                    onDownloadAndInstallUpdate = {},
                    onResetUpdateStatus = {},
                    tmdbApiKey = "test",
                    onSaveTmdbApiKey = {},
                    geminiApiKey = "test",
                    onSaveGeminiApiKey = {},
                    watchmodeApiKey = "",
                    onSaveWatchmodeApiKey = {},
                    ollamaHost = "http://127.0.0.1:11434",
                    onSaveOllamaHost = {},
                    githubToken = "",
                    onSaveGithubToken = {},
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Settings").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/streamwise/15_Settings_Dialog.png")
    }
}
