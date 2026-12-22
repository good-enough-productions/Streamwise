package com.example.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.webkit.WebViewClient
import com.example.data.local.ProviderUsageStats
import com.example.data.model.CuratedList
import com.example.data.model.CuratedListItem
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.model.NextWatchRecommendation
import com.example.data.model.PersonFilmographyResult
import com.example.data.model.PersonSearchCandidate
import com.example.data.model.PodcastEpisodeCatalog
import com.example.data.model.StreamingProvider
import com.example.data.model.UniversalMovieResult
import com.example.data.remote.LetterboxdSyncResult
import com.example.data.remote.LetterboxdFileImportResult
import com.example.data.remote.UpdateStatus
import com.example.data.util.CastMemberWithAge
import com.example.data.util.WatchedAnalytics
import com.example.data.util.WatchedAnalyticsCalculator
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.roundToInt
import com.example.BuildConfig
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: StreamViewModel,
    modifier: Modifier = Modifier,
    simulateForegroundReturn: () -> Unit = {}
) {
    val allItems by viewModel.allMediaItems.collectAsState()
    val newlyArrivedItems by viewModel.newlyArrivedItems.collectAsState()
    val watchlistItems = remember(allItems) { allItems.filter { it.status != MediaStatus.WATCHED.name } }
    val watchedItems = remember(allItems) { allItems.filter { it.status == MediaStatus.WATCHED.name } }
    val allProviders by viewModel.allProviders.collectAsState()
    val monthlyStats by viewModel.monthlyROIStats.collectAsState()
    val checkInItem by viewModel.activeCheckInItem.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val tmdbApiKey by viewModel.tmdbApiKey.collectAsState()
    val letterboxdUsername by viewModel.letterboxdUsername.collectAsState()
    val userName by viewModel.userName.collectAsState()
    val updateStatus by viewModel.updateStatus.collectAsState()
    val isSyncingLetterboxd by viewModel.isSyncingLetterboxd.collectAsState()
    val letterboxdSyncResult by viewModel.letterboxdSyncResult.collectAsState()
    val letterboxdFileImportResult by viewModel.letterboxdFileImportResult.collectAsState()
    val isSyncingPodcasts by viewModel.isSyncingPodcasts.collectAsState()
    val isBackfillingTmdb by viewModel.isBackfillingTmdb.collectAsState()
    val backfillProgress by viewModel.backfillProgress.collectAsState()
    val hasCompletedOnboarding by viewModel.hasCompletedOnboarding.collectAsState()
    val lastSeenVersionCode by viewModel.lastSeenVersionCode.collectAsState()
    val isDeveloperMode by viewModel.isDeveloperMode.collectAsState()
    val spunNextWatch by viewModel.spunNextWatch.collectAsState()

    val context = LocalContext.current
    val telemetry = remember(context) { com.example.util.TelemetryTracker.getInstance(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    // Unified 4-Tab Flywheel: 0 = Tonight, 1 = Explore, 2 = My Subs, 3 = Library (Watchlist | Watched | Stats)
    var selectedTab by remember { mutableStateOf(0) }
    var exploreSubTab by remember { mutableStateOf(0) } // 0: Playlists & Podcasts, 1: Search, 2: Because You Watched, 3: AI Companion
    var librarySubTab by remember { mutableStateOf(0) } // 0: Watchlist, 1: Watched, 2: Stats
    var filterOnlyMyServices by remember { mutableStateOf(true) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showOnboardingDialog by remember(hasCompletedOnboarding) { mutableStateOf(!hasCompletedOnboarding) }
    var showWhatsNewDialog by remember(hasCompletedOnboarding, lastSeenVersionCode) {
        mutableStateOf(hasCompletedOnboarding && lastSeenVersionCode < BuildConfig.VERSION_CODE)
    }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var detailMovieItem by remember { mutableStateOf<MediaItem?>(null) }
    var showServiceDetailProvider by remember { mutableStateOf<StreamingProvider?>(null) }
    var showLetterboxdSyncDialog by remember { mutableStateOf(false) }
    var showLetterboxdImportDialog by remember { mutableStateOf(false) }
    var showUserGuideDialog by remember { mutableStateOf(false) }
    var showChangelogDialog by remember { mutableStateOf(false) }
    var showArchitectureAtlasDialog by remember { mutableStateOf(false) }
    var showShareExportDialog by remember { mutableStateOf(false) }
    var itemPendingRemoval by remember { mutableStateOf<MediaItem?>(null) }
    var movieToMarkWatched by remember { mutableStateOf<MediaItem?>(null) }
    var showTriageSheet by remember { mutableStateOf(false) }
    var showCouchVoteDialog by remember { mutableStateOf(false) }
    var showShareStorefrontDialog by remember { mutableStateOf(false) }

    // Android Document Picker launcher for Letterboxd CSV/ZIP files
    val letterboxdFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLetterboxdFile(uri, context.contentResolver)
            showLetterboxdImportDialog = true
        }
    }

    // Export Watched history to standard Letterboxd import CSV
    val onExportForLetterboxd: () -> Unit = {
        coroutineScope.launch {
            val csvData = viewModel.exportLetterboxdCsv()
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "Letterboxd Import from Streamwise")
                putExtra(Intent.EXTRA_TEXT, csvData)
            }
            val chooser = Intent.createChooser(sendIntent, "Export Watched Movies for Letterboxd")
            context.startActivity(chooser)
        }
    }

    val isDark by viewModel.isDarkMode.collectAsState()
    val isGridView by viewModel.isGridView.collectAsState()
    val enableBetaFeedback by viewModel.enableBetaFeedback.collectAsState()
    val isSpotlightCollapsed by viewModel.isSpotlightCollapsed.collectAsState()
    val isSyncingToSheet by viewModel.isSyncingToSheet.collectAsState()
    val googleSheetWebhookUrl by viewModel.googleSheetWebhookUrl.collectAsState()

    // Clear and display Toast/Status banners beautifully
    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(selectedTab, exploreSubTab, librarySubTab) {
        val screenName = when (selectedTab) {
            0 -> "Tonight"
            1 -> when (exploreSubTab) {
                0 -> "Explore:Playlists"
                1 -> "Explore:Search"
                2 -> "Explore:TastePicks"
                else -> "Explore:AICompanion"
            }
            2 -> "MySubs"
            3 -> when (librarySubTab) {
                0 -> "Library:Watchlist"
                1 -> "Library:Watched"
                else -> "Library:Stats"
            }
            else -> "Tab:$selectedTab"
        }
        telemetry.trackScreen(screenName)
    }

    LaunchedEffect(selectedTab, exploreSubTab, watchedItems.size) {
        if (selectedTab == 1 && exploreSubTab == 2 && viewModel.historyRecommendations.value.isEmpty() && watchedItems.isNotEmpty()) {
            viewModel.loadRecommendationsForSeed()
        }
    }

    Scaffold(
        modifier = modifier.testTag("home_scaffold"),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Streamwise",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            when (selectedTab) {
                                0 -> "Tonight • ${allProviders.count { it.isActive }} active services"
                                1 -> "Explore • Playlists, Podcasts & Search"
                                2 -> "My Subs • ${allProviders.count { it.isActive }} active"
                                3 -> "Library • ${watchlistItems.size} saved · ${watchedItems.size} watched"
                                else -> ""
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    if (selectedTab == 3 && librarySubTab != 2) {
                        IconButton(
                            onClick = {
                                telemetry.trackClick("toggle_grid_view")
                                viewModel.toggleGridView()
                            },
                            modifier = Modifier.testTag("toggle_view_mode_button")
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.Default.ViewAgenda else Icons.Default.GridView,
                                contentDescription = if (isGridView) "Switch to Detailed Cards" else "Switch to Poster Grid",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            telemetry.trackClick("toggle_theme")
                            viewModel.toggleDarkMode()
                        },
                        modifier = Modifier.testTag("theme_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = if (isDark) "Switch to Light Theme" else "Switch to Dark Theme",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            telemetry.trackClick("open_share_export")
                            showShareExportDialog = true
                        },
                        modifier = Modifier.testTag("share_export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share and Export",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            telemetry.trackClick("open_settings")
                            showSettingsDialog = true
                        },
                        modifier = Modifier.testTag("settings_gear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp)
                )
            )
        },
        bottomBar = {
            val configuration = androidx.compose.ui.platform.LocalConfiguration.current
            val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
                modifier = Modifier
                    .testTag("main_navigation_bar")
                    .then(if (isLandscape) Modifier.height(56.dp) else Modifier)
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.PlayCircleOutline, contentDescription = "Tonight") },
                    label = { Text("Tonight", fontSize = if (isLandscape) 9.sp else 11.sp, maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("tab_home")
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Explore, contentDescription = "Explore") },
                    label = { Text("Explore", fontSize = if (isLandscape) 9.sp else 11.sp, maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("tab_agent")
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Subscriptions, contentDescription = "My Subs") },
                    label = { Text("My Subs", fontSize = if (isLandscape) 9.sp else 11.sp, maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("tab_services")
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.VideoLibrary, contentDescription = "Library") },
                    label = { Text("Library", fontSize = if (isLandscape) 9.sp else 11.sp, maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("tab_watchlist")
                )
            }
        },
        floatingActionButton = {
            val isChattingWithAi = selectedTab == 1 && exploreSubTab == 3
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.navigationBarsPadding()
            ) {
                if (enableBetaFeedback && !isChattingWithAi) {
                    FloatingFeedbackButton(
                        onClick = {
                            telemetry.trackClick("open_feedback_dialog")
                            showFeedbackDialog = true
                        }
                    )
                }

                if (selectedTab == 3 && librarySubTab != 2) {
                    ExtendedFloatingActionButton(
                        text = { Text("Add Movie") },
                        icon = { Icon(Icons.Default.Add, contentDescription = "Add movie") },
                        onClick = {
                            telemetry.trackClick("open_add_title_fab")
                            showAddDialog = true
                        },
                        modifier = Modifier
                            .testTag("add_item_fab"),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(animationSpec = spring()) togetherWith fadeOut(animationSpec = spring())
                },
                label = "tab_fade"
            ) { targetTab ->
                when (targetTab) {
                    // TAB 0: TONIGHT (Front Door)
                    0 -> {
                        val customPlaylists by viewModel.customPlaylists.collectAsState()
                        val pinnedHomeListIds by viewModel.pinnedHomeListIds.collectAsState()
                        val tonightVariant by viewModel.tonightVariant.collectAsState()
                        val isTonightVariantLocked by viewModel.isTonightVariantLocked.collectAsState()
                        val dealtThreeCards by viewModel.dealtThreeCards.collectAsState()
                        HomeStorefrontContent(
                            watchlistItems = watchlistItems,
                            allItems = allItems,
                            allProviders = allProviders,
                            pinnedHomeListIds = pinnedHomeListIds,
                            customPlaylists = customPlaylists,
                            onWatchClick = { viewModel.launchAndIntendToWatch(context, it) },
                            onMovieClick = { detailMovieItem = it },
                            onOpenManageWatchlist = {
                                librarySubTab = 0
                                selectedTab = 3
                            },
                            onOpenCuratedLists = {
                                exploreSubTab = 0
                                selectedTab = 1
                            },
                            onTogglePinToHome = { list -> viewModel.togglePinListToHome(list.id, list.title) },
                            spunNextWatch = spunNextWatch,
                            onSpinNextWatch = { onlySubs -> viewModel.spinNextWatch(onlySubs) },
                            onOpenQuickShortlist = { showTriageSheet = true },
                            onOpenMySubs = { selectedTab = 2 },
                            newlyArrivedItems = newlyArrivedItems,
                            onAcknowledgeNewlyArrived = { viewModel.acknowledgeNewlyArrived(it) },
                            onAcknowledgeAllNewlyArrived = { viewModel.acknowledgeAllNewlyArrived() },
                            tonightVariant = tonightVariant,
                            isTonightVariantLocked = isTonightVariantLocked,
                            onSelectTonightVariant = { viewModel.setTonightVariant(it) },
                            onLockTonightVariant = { viewModel.lockTonightVariant() },
                            dealtThreeCards = dealtThreeCards,
                            onDealThreeTonight = { viewModel.dealThreeTonight(true) },
                            onOpenCouchVote = { showCouchVoteDialog = true },
                            onSearchSubmit = { q ->
                                if (q.isNotBlank()) {
                                    viewModel.performUniversalSearch(q, "movies")
                                    exploreSubTab = 1
                                    selectedTab = 1
                                }
                            }
                        )
                    }
                    // TAB 1: EXPLORE (Playlists & Podcasts, Search, Taste Picks)
                    1 -> {
                        val chatMessages by viewModel.chatMessages.collectAsState()
                        val isChatLoading by viewModel.isChatLoading.collectAsState()
                        val geminiAnalysis by viewModel.geminiAnalysis.collectAsState()
                        val isGeminiAnalyzing by viewModel.isAnalyzingWithGemini.collectAsState()
                        val watchedItems by viewModel.watchedItems.collectAsState()
                        val customPlaylists by viewModel.customPlaylists.collectAsState()
                        val pinnedHomeListIds by viewModel.pinnedHomeListIds.collectAsState()
                        val selectedHistorySeed by viewModel.selectedHistorySeed.collectAsState()
                        val historySeedOptions by viewModel.historySeedOptions.collectAsState()
                        val historyRecommendations by viewModel.historyRecommendations.collectAsState()
                        val isLoadingHistoryRecs by viewModel.isLoadingHistoryRecs.collectAsState()
                        val tonightQueueMatches by viewModel.tonightQueueMatches.collectAsState()
                        val universalSearchQuery by viewModel.universalSearchQuery.collectAsState()
                        val universalSearchMode by viewModel.universalSearchMode.collectAsState()
                        val movieSearchResults by viewModel.movieSearchResults.collectAsState()
                        val personSearchResults by viewModel.personSearchResults.collectAsState()
                        val selectedPersonFilmography by viewModel.selectedPersonFilmography.collectAsState()
                        val isSearchingUniversal by viewModel.isSearchingUniversal.collectAsState()
                        val isLoadingPersonFilmography by viewModel.isLoadingPersonFilmography.collectAsState()

                        ExploreTabContent(
                            selectedSubTab = exploreSubTab,
                            onSubTabChange = { exploreSubTab = it },
                            isDeveloperMode = isDeveloperMode,
                            chatMessages = chatMessages,
                            isLoading = isChatLoading,
                            onSendMessage = { viewModel.sendChatMessage(it) },
                            geminiAnalysis = geminiAnalysis,
                            isGeminiAnalyzing = isGeminiAnalyzing,
                            onRefreshGeminiAnalysis = { viewModel.runGeminiProAnalysis() },
                            podcastEpisodes = viewModel.podcastEpisodes,
                            movieNews = viewModel.movieNews,
                            watchedItems = watchedItems,
                            isSyncingPodcasts = isSyncingPodcasts,
                            onSyncPodcastRecs = { viewModel.syncPodcastRecommendations() },
                            onAddRecommendation = { title, reason -> viewModel.addRecommendationToWatchlist(title, reason) },
                            allItems = allItems,
                            allProviders = allProviders,
                            onAddOrToggleWatchlist = { curated, media -> viewModel.addOrToggleCuratedItem(curated, media) },
                            onToggleStarred = { viewModel.toggleStarred(it) },
                            onMarkWatched = { curated, media -> viewModel.markCuratedItemWatched(curated, media) },
                            onWatchClick = { viewModel.launchAndIntendToWatch(context, it) },
                            onMovieClick = { detailMovieItem = it },
                            customPlaylists = customPlaylists,
                            pinnedHomeListIds = pinnedHomeListIds,
                            onTogglePinToHome = { list -> viewModel.togglePinListToHome(list.id, list.title) },
                            onCreateCustomPlaylist = { t, e, d, raw -> viewModel.createCustomPlaylist(t, "", e, d, raw) },
                            onDeleteCustomPlaylist = { viewModel.deleteCustomPlaylist(it) },
                            onAddItemToCustomPlaylist = { pid, cItem -> viewModel.addItemToCustomPlaylist(pid, cItem) },
                            onRemoveItemFromCustomPlaylist = { pid, title -> viewModel.removeItemFromCustomPlaylist(pid, title) },
                            onResetCustomPlaylists = { viewModel.resetCustomPlaylistsToDefaults() },
                            selectedHistorySeed = selectedHistorySeed,
                            historySeedOptions = historySeedOptions,
                            historyRecommendations = historyRecommendations,
                            isLoadingHistoryRecs = isLoadingHistoryRecs,
                            tonightQueueMatches = tonightQueueMatches,
                            spunNextWatch = spunNextWatch,
                            onSpinNextWatch = { onlySubs -> viewModel.spinNextWatch(onlySubs) },
                            onSelectHistorySeed = { viewModel.loadRecommendationsForSeed(it) },
                            onShuffleHistorySeed = { viewModel.shuffleNextWatchSeed() },
                            onAddNextWatchToWatchlist = { rec, star ->
                                viewModel.addUniversalMovieToWatchlist(
                                    title = rec.title,
                                    tmdbId = rec.tmdbId,
                                    posterUrl = rec.posterUrl,
                                    releaseDate = rec.year?.toString(),
                                    rating = rec.rating,
                                    overview = rec.overview,
                                    sourceTag = rec.reason,
                                    starPriority = star
                                )
                            },
                            onMarkNextWatchWatched = { rec ->
                                viewModel.markUniversalMovieWatched(
                                    title = rec.title,
                                    tmdbId = rec.tmdbId,
                                    posterUrl = rec.posterUrl,
                                    releaseDate = rec.year?.toString(),
                                    rating = rec.rating,
                                    overview = rec.overview
                                )
                            },
                            universalSearchQuery = universalSearchQuery,
                            universalSearchMode = universalSearchMode,
                            movieSearchResults = movieSearchResults,
                            personSearchResults = personSearchResults,
                            selectedPersonFilmography = selectedPersonFilmography,
                            isSearchingUniversal = isSearchingUniversal,
                            isLoadingPersonFilmography = isLoadingPersonFilmography,
                            onPerformUniversalSearch = { q, m -> viewModel.performUniversalSearch(q, m) },
                            onUniversalSearchModeChange = { viewModel.setUniversalSearchMode(it) },
                            onSelectPersonCandidate = { viewModel.loadPersonFilmography(it.id, it.name) },
                            onClearPersonFilmography = { viewModel.clearSelectedPersonFilmography() },
                            onAddUniversalMovieToWatchlist = { t, tid, p, rDate, rat, ov, star ->
                                viewModel.addUniversalMovieToWatchlist(t, tid, p, rDate, rat, ov, "Streamwise Search", star)
                            },
                            onMarkUniversalMovieWatched = { t, tid, p, rDate, rat, ov ->
                                viewModel.markUniversalMovieWatched(t, tid, p, rDate, rat, ov)
                            }
                        )
                    }
                    // TAB 2: MY SUBS (Zero-Math Rotation & Savings)
                    2 -> {
                        val watchedItems by viewModel.watchedItems.collectAsState()
                        MonthlyRoiContent(
                            monthlyStats = monthlyStats,
                            allProviders = allProviders,
                            watchlistItems = watchlistItems,
                            watchedItems = watchedItems,
                            onProviderClick = { showServiceDetailProvider = it },
                            onOpenShareAndPlus = { showShareStorefrontDialog = true }
                        )
                    }
                    // TAB 3: LIBRARY (Watchlist | Watched | Film Stats)
                    3 -> {
                        val watchedItems by viewModel.watchedItems.collectAsState()
                        val isEnrichingVault by viewModel.isEnrichingVault.collectAsState()
                        val vaultEnrichProgress by viewModel.vaultEnrichProgress.collectAsState()
                        val watchedAnalytics = remember(watchedItems, allProviders, watchlistItems) {
                            WatchedAnalyticsCalculator.calculateAnalytics(watchedItems, allProviders, watchlistItems)
                        }

                        LaunchedEffect(librarySubTab) {
                            if (librarySubTab == 1) {
                                viewModel.syncLetterboxdLive(silent = true)
                            }
                        }

                        Column(modifier = Modifier.fillMaxSize()) {
                            // Clean 3-segment Library switcher: Watchlist | Watched | Stats
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        Triple(0, "Watchlist", "${watchlistItems.size}"),
                                        Triple(1, "Watched", "${watchedItems.size}"),
                                        Triple(2, "Stats", "Wrapped")
                                    ).forEach { (idx, label, badge) ->
                                        val active = librarySubTab == idx
                                        FilterChip(
                                            selected = active,
                                            onClick = { librarySubTab = idx },
                                            label = {
                                                Text(
                                                    "$label · $badge",
                                                    fontSize = 11.sp,
                                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        )
                                    }
                                }
                            }

                            when (librarySubTab) {
                                0 -> WatchlistTabContent(
                                    watchlistItems = watchlistItems,
                                    allProviders = allProviders,
                                    filterOnlyMyServices = filterOnlyMyServices,
                                    onFilterToggle = { filterOnlyMyServices = it },
                                    onWatchClick = { viewModel.launchAndIntendToWatch(context, it) },
                                    onToggleStarred = { viewModel.toggleStarred(it) },
                                    onDeleteClick = { itemPendingRemoval = it },
                                    onMarkWatchedClick = { movieToMarkWatched = it },
                                    onSyncClick = { viewModel.triggerImmediateSync(force = true) },
                                    tmdbApiKey = tmdbApiKey,
                                    onOpenSettings = { showSettingsDialog = true },
                                    onMovieClick = { detailMovieItem = it },
                                    isSpotlightCollapsed = isSpotlightCollapsed,
                                    onToggleSpotlightCollapsed = { viewModel.toggleSpotlightCollapsed() },
                                    isGridView = isGridView,
                                    onToggleGridView = { viewModel.toggleGridView() },
                                    onAddTitleClick = { showAddDialog = true },
                                    onImportLetterboxdClick = {
                                        letterboxdFileLauncher.launch(arrayOf("*/*", "text/*", "text/csv", "application/zip"))
                                    },
                                    onStartOnboardingClick = { showOnboardingDialog = true },
                                    onOpenTriage = { showTriageSheet = true },
                                    onOpenNextWatch = {
                                        selectedTab = 0
                                    },
                                    onOpenSearch = {
                                        selectedTab = 1
                                        exploreSubTab = 1
                                    },
                                    onOpenCuratedLists = {
                                        selectedTab = 1
                                        exploreSubTab = 0
                                    }
                                )
                                1 -> WatchedTabContent(
                                    watchedItems = watchedItems,
                                    allProviders = allProviders,
                                    watchlistItems = watchlistItems,
                                    onMovieClick = { detailMovieItem = it },
                                    onProviderClick = { showServiceDetailProvider = it },
                                    onDeleteClick = { itemPendingRemoval = it },
                                    onSyncClick = {
                                        viewModel.syncLetterboxdLive(silent = false)
                                        viewModel.triggerImmediateSync(force = true)
                                    },
                                    isSyncingToSheet = isSyncingToSheet,
                                    onSyncLetterboxdToSheet = { viewModel.syncLetterboxdToGoogleSheet() },
                                    onSyncLetterboxdLive = {
                                        viewModel.syncLetterboxdLive(silent = false)
                                        showLetterboxdSyncDialog = true
                                    },
                                    onRewatchIntent = { viewModel.launchAndIntendToWatch(context, it) },
                                    onPickLetterboxdFile = { letterboxdFileLauncher.launch(arrayOf("*/*", "text/*", "text/csv", "application/zip")) },
                                    onExportLetterboxdCsv = onExportForLetterboxd,
                                    onEnrichVaultRatings = { viewModel.enrichWatchedVaultRatings() },
                                    isEnrichingVault = isEnrichingVault,
                                    vaultEnrichProgress = vaultEnrichProgress
                                )
                                else -> {
                                    val personTotalCredits by viewModel.personTotalCredits.collectAsState()
                                    LaunchedEffect(watchedAnalytics.topDirectors, watchedAnalytics.topActors) {
                                        val topNames = watchedAnalytics.topDirectors.map { it.name } + watchedAnalytics.topActors.map { it.name }
                                        viewModel.prefetchTopStatsFilmographyTotals(topNames)
                                    }
                                    WatchedAnalyticsContent(
                                        analytics = watchedAnalytics,
                                        allProviders = allProviders,
                                        watchedItems = watchedItems,
                                        watchlistItems = watchlistItems,
                                        selectedEra = null,
                                        onSelectEra = { librarySubTab = 1 },
                                        selectedGenre = null,
                                        onSelectGenre = { librarySubTab = 1 },
                                        selectedService = null,
                                        onSelectService = { librarySubTab = 1 },
                                        onMovieClick = { detailMovieItem = it },
                                        onProviderClick = { showServiceDetailProvider = it },
                                        personTotalCreditsCache = personTotalCredits,
                                        onPersonClick = { personName ->
                                            viewModel.openPersonFromStats(personName)
                                            exploreSubTab = 1
                                            selectedTab = 1
                                        },
                                        onViewInDiary = { librarySubTab = 1 },
                                        onEnrichVaultRatings = { viewModel.enrichWatchedVaultRatings() },
                                        isEnrichingVault = isEnrichingVault,
                                        vaultEnrichProgress = vaultEnrichProgress,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Add Dialog
        if (showAddDialog) {
            AddMediaDialog(
                allProviders = allProviders,
                onDismiss = { showAddDialog = false },
                onAdd = { titlesInput, selectedProviderIds, notes, source, targetStatus, isStarred ->
                    viewModel.addCustomWatchlistItemsBulk(titlesInput, selectedProviderIds, notes, source, targetStatus, isStarred)
                    showAddDialog = false
                }
            )
        }

        // Backlog Triage Mode (for taming 1k+ unstarred movies)
        if (showTriageSheet) {
            val unstarredBacklog = remember(watchlistItems) {
                watchlistItems.filter { !it.isStarred && it.status != MediaStatus.WATCHED.name }
            }
            WatchlistTriageSheet(
                unstarredItems = unstarredBacklog,
                allProviders = allProviders,
                onToggleStar = { viewModel.toggleStarred(it) },
                onMarkWatched = { viewModel.moveItemToWatched(it) },
                onRemoveFromQueue = { viewModel.deleteItem(it) },
                onDismiss = { showTriageSheet = false }
            )
        }

        // Removal & Watched Confirmation Dialog (Issue #20)
        if (itemPendingRemoval != null) {
            val itemToProcess = itemPendingRemoval!!
            RemoveOrWatchedConfirmationDialog(
                item = itemToProcess,
                onDismiss = { itemPendingRemoval = null },
                onMarkAsWatched = {
                    val target = itemToProcess
                    itemPendingRemoval = null
                    movieToMarkWatched = target
                },
                onMoveToWatchlist = {
                    viewModel.moveItemToWatchlist(itemToProcess)
                    itemPendingRemoval = null
                },
                onDeletePermanently = {
                    viewModel.deleteItem(itemToProcess)
                    itemPendingRemoval = null
                }
            )
        }

        // Mark as Watched & Watch Date Dialog
        if (movieToMarkWatched != null) {
            val itemToWatch = movieToMarkWatched!!
            MarkWatchedDialog(
                item = itemToWatch,
                allProviders = allProviders,
                onDismiss = { movieToMarkWatched = null },
                onConfirm = { rating, serviceUsed, watchedDate ->
                    if (itemToWatch.status == MediaStatus.WATCHED.name) {
                        viewModel.updateWatchDate(itemToWatch, watchedDate, rating)
                    } else {
                        viewModel.markItemAsWatched(
                            item = itemToWatch,
                            rating = rating,
                            serviceUsed = serviceUsed,
                            watchedDate = watchedDate
                        )
                    }
                    movieToMarkWatched = null
                }
            )
        }

        // Share & Export Dialog (Issue #18)
        if (showShareExportDialog) {
            ShareAndExportDialog(
                onDismiss = { showShareExportDialog = false },
                onShareWatchlist = {
                    coroutineScope.launch {
                        val shareText = viewModel.generateWatchlistShareText()
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "My Streamwise Recommendations")
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share Watchlist via"))
                        showShareExportDialog = false
                    }
                },
                onExportObsidian = {
                    viewModel.exportToObsidian()
                    showShareExportDialog = false
                },
                onExportLetterboxdCsv = {
                    onExportForLetterboxd()
                    showShareExportDialog = false
                },
                onCopyClipboard = {
                    coroutineScope.launch {
                        val shareText = viewModel.generateWatchlistShareText()
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Streamwise Recommendations", shareText))
                        snackbarHostState.showSnackbar("Watchlist recommendations copied to clipboard!")
                        showShareExportDialog = false
                    }
                }
            )
        }

        // Active check-in BottomSheet (Triggered on foreground return detect)
        if (checkInItem != null) {
            CheckInBottomSheet(
                item = checkInItem!!,
                allProviders = allProviders,
                onDismiss = { viewModel.clearIntentFlag(checkInItem!!) },
                onLoggedFinished = { duration, providerId, notes ->
                    viewModel.logSessionFinished(checkInItem!!, providerId, duration, notes)
                },
                onLoggedPartial = { duration, providerId, notes ->
                    viewModel.logSessionPartial(checkInItem!!, providerId, duration, notes)
                },
                onLoggedSomethingElse = { customTitle, duration, providerId ->
                    viewModel.watchedSomethingElse(checkInItem!!, customTitle, providerId, duration)
                },
                onLoggedNothing = {
                    viewModel.clearIntentFlag(checkInItem!!)
                }
            )
        }

        // Settings Dialog (Overlay)
        if (showSettingsDialog) {
            val ollamaHost by viewModel.ollamaHost.collectAsState()
            val meshPrimaryHost by viewModel.meshPrimaryHost.collectAsState()
            val meshSecondaryHost by viewModel.meshSecondaryHost.collectAsState()
            val meshPrimaryStatus by viewModel.meshPrimaryStatus.collectAsState()
            val meshSecondaryStatus by viewModel.meshSecondaryStatus.collectAsState()
            val isProbingMesh by viewModel.isProbingMesh.collectAsState()
            val githubToken by viewModel.githubToken.collectAsState()
            val watchmodeApiKey by viewModel.watchmodeApiKey.collectAsState()
            val geminiApiKey by viewModel.geminiApiKey.collectAsState()
            SettingsDialog(
                allProviders = allProviders,
                onProviderToggle = { id, active -> viewModel.toggleStreamingProvider(id, active) },
                letterboxdUsername = letterboxdUsername,
                onSaveLetterboxdUsername = { viewModel.saveLetterboxdUsername(it) },
                userName = userName,
                onSaveUserName = { viewModel.saveUserName(it) },
                onSyncLetterboxdLive = {
                    viewModel.syncLetterboxdLive()
                    showLetterboxdSyncDialog = true
                },
                onOpenUserGuide = { showUserGuideDialog = true },
                onOpenChangelog = { showChangelogDialog = true },
                onOpenArchitectureAtlas = { showArchitectureAtlasDialog = true },
                onOpenWhatsNew = { showWhatsNewDialog = true },
                updateStatus = updateStatus,
                onCheckForUpdates = { viewModel.checkForUpdates() },
                onDownloadAndInstallUpdate = { viewModel.downloadAndInstallUpdate(it) },
                onResetUpdateStatus = { viewModel.resetUpdateStatus() },
                tmdbApiKey = tmdbApiKey,
                onSaveTmdbApiKey = { viewModel.saveTmdbApiKey(it) },
                geminiApiKey = geminiApiKey,
                onSaveGeminiApiKey = { viewModel.saveGeminiApiKey(it) },
                watchmodeApiKey = watchmodeApiKey,
                onSaveWatchmodeApiKey = { viewModel.saveWatchmodeApiKey(it) },
                ollamaHost = ollamaHost,
                onSaveOllamaHost = { viewModel.saveOllamaHost(it) },
                meshPrimaryHost = meshPrimaryHost,
                onSaveMeshPrimaryHost = { viewModel.saveMeshPrimaryHost(it) },
                meshSecondaryHost = meshSecondaryHost,
                onSaveMeshSecondaryHost = { viewModel.saveMeshSecondaryHost(it) },
                meshPrimaryStatus = meshPrimaryStatus,
                meshSecondaryStatus = meshSecondaryStatus,
                isProbingMesh = isProbingMesh,
                onProbeMesh = { viewModel.probeAiMesh() },
                githubToken = githubToken,
                onSaveGithubToken = { viewModel.saveGithubToken(it) },
                googleSheetWebhookUrl = googleSheetWebhookUrl,
                onSaveGoogleSheetWebhookUrl = { viewModel.saveGoogleSheetWebhookUrl(it) },
                isSyncingToSheet = isSyncingToSheet,
                onSyncLetterboxdToSheet = { viewModel.syncLetterboxdToGoogleSheet() },
                isSyncingPodcasts = isSyncingPodcasts,
                onSyncPodcastRecs = { viewModel.syncPodcastRecommendations() },
                enableBetaFeedback = enableBetaFeedback,
                onToggleBetaFeedback = { viewModel.setEnableBetaFeedback(it) },
                onPickLetterboxdFile = { letterboxdFileLauncher.launch(arrayOf("*/*", "text/*", "text/csv", "application/zip")) },
                onExportLetterboxdCsv = onExportForLetterboxd,
                isBackfillingTmdb = isBackfillingTmdb,
                backfillProgress = backfillProgress,
                onBackfillTmdb = { viewModel.backfillTmdbMetadataForAll(forceAll = false) },
                onRestartOnboarding = { showOnboardingDialog = true },
                onReopenVariants = { viewModel.reopenVariantSwitchers() },
                isDeveloperMode = isDeveloperMode,
                onSetDeveloperMode = { viewModel.setDeveloperMode(it) },
                onDismiss = { showSettingsDialog = false }
            )
        }

        // First-Launch Onboarding Wizard Dialog (Overlay)
        if (showOnboardingDialog) {
            OnboardingDialog(
                allProviders = allProviders,
                onProviderToggle = { id, active -> viewModel.toggleStreamingProvider(id, active) },
                userName = userName,
                onSaveUserName = { viewModel.saveUserName(it) },
                letterboxdUsername = letterboxdUsername,
                onSaveLetterboxdUsername = { viewModel.saveLetterboxdUsername(it) },
                tmdbApiKey = tmdbApiKey,
                onSaveTmdbApiKey = { viewModel.saveTmdbApiKey(it) },
                onSyncLetterboxdLive = { viewModel.syncLetterboxdLive() },
                onPickLetterboxdFile = { letterboxdFileLauncher.launch(arrayOf("*/*", "text/*", "text/csv", "application/zip")) },
                onPinStarterPlaylists = { listIds -> viewModel.pinStarterPlaylists(listIds) },
                onComplete = {
                    viewModel.completeOnboarding()
                    viewModel.markVersionSeen()
                    showOnboardingDialog = false
                }
            )
        }

        // Post-Update What's New Changelog Dialog (once per version bump)
        if (showWhatsNewDialog && !showOnboardingDialog) {
            WhatsNewDialog(
                onOpenArchitectureAtlas = {
                    viewModel.markVersionSeen()
                    showWhatsNewDialog = false
                    showArchitectureAtlasDialog = true
                },
                onDismiss = {
                    viewModel.markVersionSeen()
                    showWhatsNewDialog = false
                }
            )
        }

        // Service Detail Bottom Sheet (View/Edit service, tenure, deal finder)
        if (showServiceDetailProvider != null) {
            val providerStats = monthlyStats.find { it.providerId == showServiceDetailProvider!!.id }
            ServiceDetailBottomSheet(
                provider = showServiceDetailProvider!!,
                stats = providerStats,
                watchlistItems = watchlistItems,
                watchedItems = watchedItems,
                onSelectMovie = { movie ->
                    detailMovieItem = movie
                },
                onWatchMovie = { movie ->
                    viewModel.launchAndIntendToWatch(context, movie)
                },
                onMarkWatched = { movie ->
                    movieToMarkWatched = movie
                },
                onToggleStarred = { movie ->
                    viewModel.toggleStarred(movie)
                },
                onUpdateProvider = { updated ->
                    viewModel.updateStreamingProvider(updated)
                    showServiceDetailProvider = null
                },
                onDismiss = { showServiceDetailProvider = null }
            )
        }

        // Live Letterboxd RSS Sync Dialog
        if (showLetterboxdSyncDialog || isSyncingLetterboxd) {
            LetterboxdSyncDialog(
                isSyncing = isSyncingLetterboxd,
                result = letterboxdSyncResult,
                onDismiss = {
                    showLetterboxdSyncDialog = false
                    viewModel.clearLetterboxdSyncResult()
                }
            )
        }

        // Letterboxd CSV/ZIP File Import Result Dialog
        if (showLetterboxdImportDialog && letterboxdFileImportResult != null) {
            val res = letterboxdFileImportResult!!
            AlertDialog(
                onDismissRequest = {
                    showLetterboxdImportDialog = false
                    viewModel.clearLetterboxdFileImportResult()
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (res.isSuccess) Icons.Default.CheckCircle else Icons.Default.Error,
                            contentDescription = null,
                            tint = if (res.isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        Text(if (res.isSuccess) "Letterboxd Import Summary" else "Import Failed")
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Source: ${res.sourceName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        if (res.isSuccess) {
                            Text("✓ Watchlist added: ${res.watchlistImported} titles", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text("✓ Watched Diary added: ${res.watchedImported} titles", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text("• Existing / Duplicates skipped: ${res.alreadyPresentCount}", style = MaterialTheme.typography.bodySmall)
                            if (res.sampleTitles.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Sample Titles:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                res.sampleTitles.take(5).forEach { t ->
                                    Text("• $t", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        } else {
                            Text(res.errorMessage ?: "Unknown error while reading Letterboxd file.", color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        showLetterboxdImportDialog = false
                        viewModel.clearLetterboxdFileImportResult()
                    }) {
                        Text("Done")
                    }
                }
            )
        }

        // In-App User Guide Dialog
        if (showUserGuideDialog) {
            HtmlAssetViewerDialog(
                title = "Streamwise User Guide",
                assetFileName = "user_guide.html",
                onDismiss = { showUserGuideDialog = false }
            )
        }

        // In-App Changelog Dialog
        if (showChangelogDialog) {
            HtmlAssetViewerDialog(
                title = "Streamwise Changelog",
                assetFileName = "changelog.html",
                onDismiss = { showChangelogDialog = false }
            )
        }

        // In-App Interactive SeeCode Architecture & Flow Atlas Dialog
        if (showArchitectureAtlasDialog) {
            HtmlAssetViewerDialog(
                title = "Streamwise Visual Architecture (SeeCode)",
                assetFileName = "architecture_atlas.html",
                onDismiss = { showArchitectureAtlasDialog = false }
            )
        }

        // Beta Feedback Dialog (Consumer-friendly by default; Dev/Jules controls only in Developer Mode)
        if (showFeedbackDialog) {
            val githubToken by viewModel.githubToken.collectAsState()
            val currentTabName = when (selectedTab) {
                0 -> "Tonight"
                1 -> "Explore"
                2 -> "My Subs"
                3 -> when (librarySubTab) {
                    0 -> "Library: Watchlist"
                    1 -> "Library: Watched"
                    else -> "Library: Stats"
                }
                else -> "Main"
            }
            FeedbackDialog(
                githubToken = githubToken,
                currentTabName = currentTabName,
                watchlistCount = watchlistItems.size,
                watchedCount = watchedItems.size,
                isDeveloperMode = isDeveloperMode,
                onDismiss = { showFeedbackDialog = false },
                onSubmitSuccess = { msg ->
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(msg)
                    }
                }
            )
        }

        // 2-Player Pass-the-Phone Couch Vote Dialog (Variant B)
        if (showCouchVoteDialog) {
            val activeIds = remember(allProviders) {
                allProviders.filter { it.isActive || it.costPerMonth == 0.0 }.map { it.id.lowercase() }.toSet()
            }
            val votePool = remember(watchlistItems, activeIds) {
                watchlistItems.filter { item ->
                    item.providersList.any { it.lowercase() in activeIds }
                }.ifEmpty { watchlistItems }.shuffled().take(5)
            }
            CouchVoteDialog(
                candidates = votePool,
                allProviders = allProviders,
                onWatchWinner = { winner ->
                    showCouchVoteDialog = false
                    viewModel.launchAndIntendToWatch(context, winner)
                },
                onInspectWinner = { winner ->
                    showCouchVoteDialog = false
                    detailMovieItem = winner
                },
                onDismiss = { showCouchVoteDialog = false }
            )
        }

        // Share & StreamWise Plus Storefront Dialog (Dual-Variant Model A <-> Model B)
        if (showShareStorefrontDialog) {
            val monetizationModel by viewModel.monetizationModel.collectAsState()
            val isMonetizationLocked by viewModel.isMonetizationLocked.collectAsState()
            val isPreviewPlusUnlocked by viewModel.isPreviewPlusUnlocked.collectAsState()
            val rotationPlan = remember(allProviders, watchlistItems) {
                com.example.data.util.ServiceValueCalculator.calculateRotationPlan(
                    allProviders = allProviders,
                    watchlistItems = watchlistItems
                )
            }
            ShareAndStorefrontDialog(
                model = monetizationModel,
                isLocked = isMonetizationLocked,
                isPreviewPlusUnlocked = isPreviewPlusUnlocked,
                monthlySavings = rotationPlan.potentialMonthlySavings,
                bestSwapName = rotationPlan.bestPausedSwap?.provider?.name,
                onSelectModel = { viewModel.setMonetizationModel(it) },
                onTogglePreviewPlus = { viewModel.togglePreviewPlusUnlocked() },
                onLockModel = { viewModel.lockMonetizationModel() },
                onShareText = {
                    coroutineScope.launch {
                        val msg = buildString {
                            append("🎬 Streamwise — Cut streaming waste & pick tonight's movie in <60s (0 ads, 100% private)\n")
                            if (rotationPlan.potentialMonthlySavings >= 1.0) {
                                append("💰 Projected savings: ~$${rotationPlan.potentialMonthlySavings.toInt()}/mo\n")
                            }
                            append("👉 Try in browser: https://dannyschmidgall.com/streamwise.html")
                        }
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Streamwise Movie & Sub Advisor")
                            putExtra(Intent.EXTRA_TEXT, msg)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share Streamwise"))
                    }
                },
                onDismiss = { showShareStorefrontDialog = false }
            )
        }

        // Expanded Movie Details Bottom Sheet
        if (detailMovieItem != null) {
            val discoveredDevices by viewModel.discoveredDevices.collectAsState()
            val castWithAges by viewModel.selectedMovieCast.collectAsState()
            val isLoadingCast by viewModel.isLoadingCast.collectAsState()

            LaunchedEffect(detailMovieItem?.id, detailMovieItem?.tmdbId, detailMovieItem?.title) {
                detailMovieItem?.let { viewModel.loadMovieCastWithAges(it) }
            }

            MovieDetailsBottomSheet(
                item = detailMovieItem!!,
                allProviders = allProviders,
                discoveredDevices = discoveredDevices,
                castWithAges = castWithAges,
                isLoadingCast = isLoadingCast,
                onRetryCast = { detailMovieItem?.let { viewModel.loadMovieCastWithAges(it) } },
                onCastClick = { device, item -> viewModel.castToDevice(device, item) },
                onDismiss = { detailMovieItem = null },
                onWatchClick = {
                    val m = detailMovieItem
                    detailMovieItem = null
                    if (m != null) viewModel.launchAndIntendToWatch(context, m)
                },
                onToggleStarred = { itemToToggle ->
                    detailMovieItem = itemToToggle.copy(isStarred = !itemToToggle.isStarred)
                    viewModel.toggleStarred(itemToToggle)
                },
                onDeleteClick = {
                    val m = detailMovieItem
                    detailMovieItem = null
                    itemPendingRemoval = m
                },
                onMarkWatchedClick = {
                    val m = detailMovieItem
                    detailMovieItem = null
                    movieToMarkWatched = m
                },
                onMoveToWatchlistClick = {
                    val m = detailMovieItem
                    detailMovieItem = null
                    if (m != null) viewModel.moveItemToWatchlist(m)
                },
                onEditWatchDateClick = {
                    val m = detailMovieItem
                    detailMovieItem = null
                    movieToMarkWatched = m
                },
                onDiscussInExplore = { prompt ->
                    detailMovieItem = null
                    exploreSubTab = 3
                    selectedTab = 1
                    viewModel.sendChatMessage(prompt)
                },
                onActorClick = { actor ->
                    detailMovieItem = null
                    selectedTab = 1
                    exploreSubTab = 1
                    viewModel.setUniversalSearchMode("actors")
                    viewModel.loadPersonFilmography(actor.id, actor.name)
                },
                onSetServiceUsed = { providerId ->
                    val current = detailMovieItem
                    if (current != null) {
                        val updated = current.copy(providerIds = providerId)
                        detailMovieItem = updated
                        viewModel.setServiceUsed(updated, providerId)
                    }
                },
                onSelectProvider = { provider ->
                    showServiceDetailProvider = provider
                }
            )
        }
    }
}

// ==========================================
// COMPOSABLE: Spotlight Discovery Card
// ==========================================
@Composable
fun SpotlightCard(
    item: MediaItem,
    allProviders: List<StreamingProvider>,
    onWatchClick: () -> Unit,
    onMovieClick: () -> Unit
) {
    val activeProvider = remember(item, allProviders) {
        item.providersList.mapNotNull { pId -> allProviders.find { it.id == pId } }
            .firstOrNull { it.isActive || it.costPerMonth == 0.0 }
    }

    Card(
        modifier = Modifier
            .width(135.dp)
            .clickable { onMovieClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        ),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            // Inset-bordered artwork with concentric radius: 16 - 8 = 8.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
            ) {
                if (!item.imageUrl.isNullOrEmpty()) {
                    coil.compose.AsyncImage(
                        model = item.imageUrl,
                        contentDescription = "Spotlight poster",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                }

                // Top floating rating badge with tabular numerals
                if (item.rating != null && item.rating > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.75f),
                        modifier = Modifier
                            .padding(6.dp)
                            .align(Alignment.TopEnd)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Star, null, tint = Color(0xFFFFD700), modifier = Modifier.size(10.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = String.format(Locale.US, "%.1f", item.rating),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp
                            )
                        }
                    }
                }

                // Top-left Priority badge
                if (item.isStarred) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFFFFB800),
                        modifier = Modifier
                            .padding(6.dp)
                            .align(Alignment.TopStart)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Star, null, tint = Color.Black, modifier = Modifier.size(9.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "PRIORITY",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.Black
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = item.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Streaming provider tag
            if (activeProvider != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier.padding(vertical = 3.dp)
                ) {
                    Text(
                        text = activeProvider.name,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(18.dp))
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Quick watch intent button with optically-centered play arrow
            Button(
                onClick = onWatchClick,
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier
                            .size(14.dp)
                            .offset(x = 1.dp) // Optical centroid alignment
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Watch", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Letterboxd-Style Poster Grid Item (Issue #2: Couch-First Poster Density)
// ==========================================
@Composable
fun PosterGridItem(
    item: MediaItem,
    allProviders: List<StreamingProvider>,
    onWatchClick: () -> Unit,
    onMovieClick: () -> Unit,
    activeOrFreeProviderIds: Set<String>? = null,
    providerMap: Map<String, StreamingProvider>? = null,
    onToggleStarred: () -> Unit = {}
) {
    val activeOrFreeProvider = remember(item.providerIds, allProviders) {
        val activeIds = activeOrFreeProviderIds ?: allProviders.filter { it.isActive || it.costPerMonth == 0.0 }.map { it.id }.toSet()
        val firstActiveId = item.providersList.firstOrNull { activeIds.contains(it) }
        val map = providerMap ?: allProviders.associateBy { it.id }
        firstActiveId?.let { map[it] } ?: item.providersList.firstOrNull()?.let { map[it] }
    }
    val podcastBadge = remember(item.title, item.importSource, item.userNotes) {
        PodcastEpisodeCatalog.getPodcastBadgesForMovie(item.title, item.importSource, item.userNotes).firstOrNull()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onMovieClick() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column {
            // 2:3 Poster aspect container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (!item.imageUrl.isNullOrBlank()) {
                    coil.compose.AsyncImage(
                        model = item.imageUrl,
                        contentDescription = item.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Top-left rating badge
                if (item.rating != null && item.rating > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color.Black.copy(alpha = 0.8f),
                        modifier = Modifier
                            .padding(4.dp)
                            .align(Alignment.TopStart)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Star, null, tint = Color(0xFFFFD700), modifier = Modifier.size(9.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = String.format(Locale.US, "%.1f", item.rating),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp
                            )
                        }
                    }
                }

                // Top-right quick action controls: Priority Star toggle + Direct TV/App Launch
                Row(
                    modifier = Modifier
                        .padding(4.dp)
                        .align(Alignment.TopEnd),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (item.isStarred) Color(0xFFFFB800) else Color.Black.copy(alpha = 0.65f),
                        contentColor = if (item.isStarred) Color.Black else Color.White,
                        modifier = Modifier
                            .size(26.dp)
                            .clickable { onToggleStarred() },
                        shadowElevation = 4.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (item.isStarred) Icons.Default.Star else Icons.Outlined.StarOutline,
                                contentDescription = if (item.isStarred) "Priority title" else "Mark as priority",
                                modifier = Modifier.size(15.dp),
                                tint = if (item.isStarred) Color.Black else Color(0xFFFFD700)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .size(26.dp)
                            .clickable { onWatchClick() },
                        shadowElevation = 4.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Watch now",
                                modifier = Modifier.size(15.dp).offset(x = 1.dp)
                            )
                        }
                    }
                }

                // Passive podcast badge (surfaces why a film is notable without digging into filters)
                if (podcastBadge != null) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = Color(0xCC1E1B4B),
                        border = BorderStroke(0.5.dp, Color(0x99A78BFA)),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 4.dp, end = 4.dp, bottom = if (activeOrFreeProvider != null) 20.dp else 4.dp)
                    ) {
                        Text(
                            text = "🎙️ ${podcastBadge.name.removePrefix("The ")}",
                            fontSize = 7.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE9D5FF),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                // Bottom streaming provider overlay pill
                if (activeOrFreeProvider != null) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
                        color = Color.Black.copy(alpha = 0.85f),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.15f)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = activeOrFreeProvider.name,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (activeOrFreeProvider.costPerMonth == 0.0) Color(0xFF10B981) else Color(0xFFF59E0B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 2.dp, horizontal = 2.dp)
                        )
                    }
                }
            }

            // Compact Title & Year
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 11.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val year = item.releaseYear ?: com.example.data.util.WatchedAnalyticsCalculator.extractReleaseYear(item)
                    Text(
                        text = if (year != null) "$year" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = 9.sp
                    )
                    if (!item.genres.isNullOrBlank()) {
                        val firstGenre = item.genres.split(",").firstOrNull()?.trim() ?: ""
                        Text(
                            text = firstGenre,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = 8.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Watchlist Screen
// ==========================================
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun WatchlistTabContent(
    watchlistItems: List<MediaItem>,
    allProviders: List<StreamingProvider>,
    filterOnlyMyServices: Boolean,
    onFilterToggle: (Boolean) -> Unit,
    onWatchClick: (MediaItem) -> Unit,
    onDeleteClick: (MediaItem) -> Unit,
    onMarkWatchedClick: ((MediaItem) -> Unit)? = null,
    onSyncClick: () -> Unit = {},
    tmdbApiKey: String,
    onOpenSettings: () -> Unit,
    onMovieClick: (MediaItem) -> Unit,
    isSpotlightCollapsed: Boolean = false,
    onToggleSpotlightCollapsed: () -> Unit = {},
    isGridView: Boolean = true,
    onToggleGridView: () -> Unit = {},
    onAddTitleClick: () -> Unit = {},
    onImportLetterboxdClick: () -> Unit = {},
    onStartOnboardingClick: () -> Unit = {},
    onToggleStarred: (MediaItem) -> Unit = {},
    onOpenTriage: () -> Unit = {},
    onOpenNextWatch: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenCuratedLists: () -> Unit = {}
) {
    val activeProviderIds = remember(allProviders) {
        allProviders.filter { it.isActive }.map { it.id }.toSet()
    }
    val freeProviderIds = remember(allProviders) {
        allProviders.filter { it.costPerMonth == 0.0 }.map { it.id }.toSet()
    }
    val activeOrFreeProviderIds = remember(allProviders) {
        allProviders.filter { it.isActive || it.costPerMonth == 0.0 }.map { it.id }.toSet()
    }
    val providerMap = remember(allProviders) {
        allProviders.associateBy { it.id }
    }

    // Letterboxd-Style Top Sub-Tabs (Ready on My Subs, All Saved, Priorities, Under 100m, Podcast Picks)
    var watchlistSubTab by remember { mutableStateOf("ready") } // "ready", "all", "starred", "short", "podcasts"

    val starredCount = remember(watchlistItems) {
        watchlistItems.count { item ->
            item.status != MediaStatus.WATCHED.name &&
            item.isStarred &&
            (item.isUserProtected || !com.example.data.util.MediaTitleSanitizer.isNonMovieEpisode(item.title))
        }
    }

    val readyCount = remember(watchlistItems, activeProviderIds, freeProviderIds) {
        watchlistItems.count { item ->
            item.status != MediaStatus.WATCHED.name &&
            (item.isUserProtected || !com.example.data.util.MediaTitleSanitizer.isNonMovieEpisode(item.title)) &&
            (item.tmdbId == null || item.providersList.any { activeProviderIds.contains(it) || freeProviderIds.contains(it) })
        }
    }
    val totalSavedCount = remember(watchlistItems) {
        watchlistItems.count { item ->
            item.status != MediaStatus.WATCHED.name &&
            (item.isUserProtected || !com.example.data.util.MediaTitleSanitizer.isNonMovieEpisode(item.title))
        }
    }
    val podcastCount = remember(watchlistItems) {
        watchlistItems.count { item ->
            item.status != MediaStatus.WATCHED.name &&
            (item.isUserProtected || !com.example.data.util.MediaTitleSanitizer.isNonMovieEpisode(item.title)) &&
            com.example.data.model.PodcastEpisodeCatalog.isCoveredOnAnyPodcast(item.title, item.importSource, item.userNotes)
        }
    }
    val allCuratedNormTitles = remember {
        com.example.data.model.CuratedListCatalog.getAllLists()
            .flatMap { it.items }
            .map { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }
            .toSet()
    }
    val curatedCount = remember(watchlistItems, allCuratedNormTitles) {
        watchlistItems.count { item ->
            item.status != MediaStatus.WATCHED.name &&
            (item.isUserProtected || !com.example.data.util.MediaTitleSanitizer.isNonMovieEpisode(item.title)) &&
            allCuratedNormTitles.contains(com.example.data.remote.TmdbMatchingHelper.normalizeTitle(item.title))
        }
    }

    // Multi-select filter states to widen search (OR logic)
    var selectedPlatforms by remember { mutableStateOf(emptySet<String>()) }
    var selectedGenres by remember { mutableStateOf(emptySet<String>()) }
    var selectedEras by remember { mutableStateOf(emptySet<String>()) }
    var minRating by remember { mutableStateOf(0.0) }
    var selectedPodcastId by remember { mutableStateOf<String?>(null) }
    var podcastMainSubjectOnly by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf("added") } // "added", "alpha", "rating"
    var showFreeOnly by remember { mutableStateOf(false) }
    var showTopRatedOnly by remember { mutableStateOf(false) }
    var showAdvancedFiltersSheet by remember { mutableStateOf(false) }

    val allGenres = remember(watchlistItems) {
        watchlistItems.flatMap { it.genres?.split(",")?.map { g -> g.trim() } ?: emptyList() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }

    // Curated Spotlight items available on active or free platforms
    val spotlightItems = remember(watchlistItems, activeProviderIds, freeProviderIds) {
        watchlistItems.filter { item ->
            item.status != MediaStatus.WATCHED.name &&
            item.providersList.any { activeProviderIds.contains(it) || freeProviderIds.contains(it) }
        }.distinctBy { com.example.data.util.MediaTitleSanitizer.cleanCandidateTitle(it.title).lowercase() }.sortedByDescending { it.rating ?: 0.0 }.take(8)
    }

    val activeAdvancedCount = selectedPlatforms.size + selectedGenres.size + selectedEras.size + (if (minRating > 0.0) 1 else 0) + (if (selectedPodcastId != null) 1 else 0)

    // Filter items according to state with OR widening logic for multi-selected chips
    val filteredItems = remember(
        watchlistItems,
        watchlistSubTab,
        filterOnlyMyServices,
        activeProviderIds,
        freeProviderIds,
        selectedPlatforms,
        showFreeOnly,
        showTopRatedOnly,
        selectedGenres,
        minRating,
        selectedEras,
        selectedPodcastId,
        podcastMainSubjectOnly
    ) {
        watchlistItems.filter { item ->
            // Exclude already watched from immediate watchlist
            if (item.status == MediaStatus.WATCHED.name) return@filter false

            // Reject non-movie episodes from ever showing in the watchlist feed (unless user-protected)
            if (!item.isUserProtected && com.example.data.util.MediaTitleSanitizer.isNonMovieEpisode(item.title)) {
                return@filter false
            }

            // Letterboxd Top Sub-Tab Filtering
            when (watchlistSubTab) {
                "ready" -> {
                    val provs = item.providersList
                    if (item.tmdbId != null && provs.none { activeProviderIds.contains(it) || freeProviderIds.contains(it) }) {
                        return@filter false
                    }
                }
                "starred" -> {
                    if (!item.isStarred) return@filter false
                }
                "short" -> {
                    // Under 100m runtime filter
                    val overview = item.overview ?: ""
                    val match = Regex("""\b(\d{2,3})\s*(?:mins?|minutes?|m)\b""", RegexOption.IGNORE_CASE).find(overview)
                    val mins = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                    val isShortGenre = item.genres?.contains("Animation", ignoreCase = true) == true ||
                                      item.genres?.contains("Comedy", ignoreCase = true) == true ||
                                      item.genres?.contains("Short", ignoreCase = true) == true
                    if (mins != null) {
                        if (mins > 105) return@filter false
                    } else if (!isShortGenre) {
                        val year = item.releaseYear ?: 2000
                        if (year >= 1960) return@filter false
                    }
                }
                "podcasts" -> {
                    val covered = com.example.data.model.PodcastEpisodeCatalog.isCoveredOnAnyPodcast(
                        movieTitle = item.title,
                        importSource = item.importSource,
                        notes = item.userNotes
                    )
                    if (!covered) return@filter false
                }
                "curated" -> {
                    val normTitle = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(item.title)
                    if (!allCuratedNormTitles.contains(normTitle)) return@filter false
                }
                "all" -> {
                    // All saved titles
                }
            }
            if (selectedPlatforms.isNotEmpty()) {
                val hasPlatform = item.providersList.any { selectedPlatforms.contains(it) }
                if (!hasPlatform) return@filter false
            }

            // Multi-select Genres (OR logic: widens search to any selected genre)
            if (selectedGenres.isNotEmpty()) {
                val itemGenres = item.genres?.split(",")?.map { it.trim().lowercase() } ?: emptyList()
                val hasGenre = selectedGenres.any { sg -> itemGenres.contains(sg.lowercase()) }
                if (!hasGenre) return@filter false
            }

            if (showFreeOnly) {
                val provs = item.providersList
                if (provs.none { freeProviderIds.contains(it) }) return@filter false
            }

            if (showTopRatedOnly || minRating > 0.0) {
                val threshold = if (showTopRatedOnly && minRating < 7.5) 7.5 else minRating
                if ((item.rating ?: 0.0) < threshold) return@filter false
            }


            // Multi-select Release Eras (OR logic: widens search to any selected era)
            if (selectedEras.isNotEmpty()) {
                val year = item.releaseYear
                    ?: com.example.data.util.WatchedAnalyticsCalculator.extractReleaseYear(item)
                if (year != null) {
                    val matchesAnyEra = selectedEras.any { era ->
                        when (era) {
                            "2020s" -> year >= 2020
                            "2010s" -> year in 2010..2019
                            "2000s" -> year in 2000..2009
                            "90s" -> year in 1990..1999
                            "Classic" -> year < 1990
                            else -> true
                        }
                    }
                    if (!matchesAnyEra) return@filter false
                } else {
                    return@filter false
                }
            }

            // Podcast Coverage Filter
            if (selectedPodcastId != null) {
                val matchesPodcast = com.example.data.model.PodcastEpisodeCatalog.isCoveredOnPodcast(
                    movieTitle = item.title,
                    podcastId = selectedPodcastId,
                    mainSubjectOnly = podcastMainSubjectOnly,
                    importSource = item.importSource,
                    notes = item.userNotes
                )
                if (!matchesPodcast) return@filter false
            }

            // Sub-tab controls active-sub gating ("ready" = On My Subs); other tabs show all matching items
            true
        }.distinctBy { com.example.data.util.MediaTitleSanitizer.cleanCandidateTitle(it.title).lowercase() }
    }

    val processedItems = remember(filteredItems, searchQuery, sortBy) {
        var items = filteredItems
        if (searchQuery.isNotBlank()) {
            items = items.filter { it.title.contains(searchQuery, ignoreCase = true) }
        }
        when (sortBy) {
            "priority" -> items.sortedWith(
                compareByDescending<MediaItem> { it.isStarred }
                    .thenByDescending { it.addedAt }
            )
            "alpha" -> items.sortedBy { it.title.lowercase() }
            "rating" -> items.sortedByDescending { it.rating ?: 0.0 }
            else -> items.sortedByDescending { it.addedAt }
        }
    }

    val gridRows = remember(processedItems) { processedItems.chunked(3) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)
        ) {
            // Sticky Header: Sub-Tabs, Search & Sort Bar, and Compact Filter Ribbon
            stickyHeader(key = "sticky_search_filter_bar") {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    tonalElevation = 2.dp,
                    shadowElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        // 2a. Clean Watchlist Sub-Tabs (On My Subs, Up Next, Podcasts, All Saved)
                        ScrollableTabRow(
                            selectedTabIndex = when (watchlistSubTab) {
                                "ready" -> 0
                                "starred" -> 1
                                "podcasts" -> 2
                                "all" -> 3
                                else -> 0
                            },
                            edgePadding = 0.dp,
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary,
                            divider = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            Tab(
                                selected = watchlistSubTab == "ready",
                                onClick = { watchlistSubTab = "ready" },
                                text = {
                                    Text(
                                        "On My Subs ($readyCount)",
                                        fontWeight = if (watchlistSubTab == "ready") FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.sp,
                                        color = if (watchlistSubTab == "ready") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            )
                            Tab(
                                selected = watchlistSubTab == "starred",
                                onClick = { watchlistSubTab = "starred" },
                                text = {
                                    Text(
                                        "⭐ Up Next ($starredCount)",
                                        fontWeight = if (watchlistSubTab == "starred") FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.sp,
                                        color = if (watchlistSubTab == "starred") Color(0xFFFFD700) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            )
                            Tab(
                                selected = watchlistSubTab == "podcasts",
                                onClick = { watchlistSubTab = "podcasts" },
                                text = {
                                    Text(
                                        "🎙️ Podcasts ($podcastCount)",
                                        fontWeight = if (watchlistSubTab == "podcasts") FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.sp,
                                        color = if (watchlistSubTab == "podcasts") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            )
                            Tab(
                                selected = watchlistSubTab == "all",
                                onClick = { watchlistSubTab = "all" },
                                text = {
                                    Text(
                                        "All Saved ($totalSavedCount)",
                                        fontWeight = if (watchlistSubTab == "all") FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.sp,
                                        color = if (watchlistSubTab == "all") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            )
                        }

                        // Search + Filters + Quick Shortlist Row (Decluttered single bar)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search movies...") },
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    focusedContainerColor = DarkInputBackground,
                                    unfocusedContainerColor = DarkInputBackground
                                ),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .height(50.dp),
                                textStyle = MaterialTheme.typography.bodyMedium,
                                shape = RoundedCornerShape(12.dp)
                            )

                            // Sort Selector Button
                            var sortExpanded by remember { mutableStateOf(false) }
                            Box(modifier = Modifier.weight(1.0f)) {
                                OutlinedButton(
                                    onClick = { sortExpanded = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    val sortLabel = when (sortBy) {
                                        "priority" -> "⭐ Up Next"
                                        "alpha" -> "A-Z"
                                        "rating" -> "Rating"
                                        else -> "Recent"
                                    }
                                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(sortLabel, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                DropdownMenu(
                                    expanded = sortExpanded,
                                    onDismissRequest = { sortExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("⭐ Up Next First") },
                                        onClick = {
                                            sortBy = "priority"
                                            sortExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Recently Added") },
                                        onClick = {
                                            sortBy = "added"
                                            sortExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Alphabetical A-Z") },
                                        onClick = {
                                            sortBy = "alpha"
                                            sortExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Highest Rated") },
                                        onClick = {
                                            sortBy = "rating"
                                            sortExpanded = false
                                        }
                                    )
                                }
                            }

                            // Quick Shortlist Button (5-card couch picker)
                            IconButton(
                                onClick = onOpenTriage,
                                modifier = Modifier.size(50.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Bolt, contentDescription = "Quick Shortlist", tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        }

                        // Compact Filter Ribbon (On My Subs is controlled by the segment tab above)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = showFreeOnly,
                                onClick = {
                                    showFreeOnly = !showFreeOnly
                                    if (showFreeOnly && watchlistSubTab == "ready") {
                                        watchlistSubTab = "all"
                                    }
                                },
                                label = { Text("Free", fontSize = 11.sp) },
                                leadingIcon = { if (showFreeOnly) Icon(Icons.Default.Check, null, modifier = Modifier.size(14.dp)) },
                                modifier = Modifier.testTag("filter_free_chip")
                            )

                            ElevatedFilterChip(
                                selected = activeAdvancedCount > 0,
                                onClick = { showAdvancedFiltersSheet = true },
                                label = {
                                    Text(
                                        if (activeAdvancedCount > 0) "Filters ($activeAdvancedCount)" else "Filters",
                                        fontSize = 11.sp,
                                        fontWeight = if (activeAdvancedCount > 0) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = "Filters",
                                        modifier = Modifier.size(14.dp),
                                        tint = if (activeAdvancedCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                }
                            )

                            if (activeAdvancedCount > 0) {
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        selectedPlatforms = emptySet()
                                        selectedGenres = emptySet()
                                        selectedEras = emptySet()
                                        minRating = 0.0
                                        selectedPodcastId = null
                                        podcastMainSubjectOnly = false
                                    },
                                    label = { Text("Clear ($activeAdvancedCount)", fontSize = 11.sp) },
                                    trailingIcon = { Icon(Icons.Default.Close, null, modifier = Modifier.size(12.dp)) }
                                )
                            }

                            IconButton(
                                onClick = onSyncClick,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("sync_providers_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh streaming availability",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Calm, uncluttered summary bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when (watchlistSubTab) {
                                    "starred" -> "${processedItems.size} in Up Next"
                                    "podcasts" -> "${processedItems.size} covered on movie podcasts"
                                    "ready" -> "${processedItems.size} ready on your services"
                                    else -> "${processedItems.size} movies"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                fontWeight = FontWeight.SemiBold
                            )
                            if (watchlistSubTab != "all" || activeAdvancedCount > 0 || filterOnlyMyServices) {
                                Text(
                                    text = "Show all",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        watchlistSubTab = "all"
                                        onFilterToggle(false)
                                        showFreeOnly = false
                                        selectedPlatforms = emptySet()
                                        selectedGenres = emptySet()
                                        selectedEras = emptySet()
                                        minRating = 0.0
                                        selectedPodcastId = null
                                        podcastMainSubjectOnly = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 3. Media Items List (or Empty State)
            if (processedItems.isEmpty()) {
                item(key = "watchlist_empty_state") {
                    if (watchlistItems.isEmpty()) {
                        // Welcoming Onboarding / Empty State Card for brand-new users
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(20.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(54.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Movie,
                                                contentDescription = null,
                                                modifier = Modifier.size(28.dp),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }

                                    Text(
                                        "Welcome to Streamwise! 🍿",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )

                                    Text(
                                        "Never waste time looking for what to watch. Streamwise checks where movies are streaming across your active services and syncs with your Letterboxd account.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Button(
                                        onClick = onImportLetterboxdClick,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("📥 Import Letterboxd Watchlist", fontWeight = FontWeight.SemiBold)
                                    }

                                    FilledTonalButton(
                                        onClick = onAddTitleClick,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("➕ Add Movie Manually")
                                    }

                                    if (tmdbApiKey.isBlank()) {
                                        OutlinedButton(
                                            onClick = onOpenSettings,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("🔑 Add Free TMDB Key (For Posters)", fontSize = 12.sp)
                                        }
                                    }

                                    TextButton(
                                        onClick = onStartOnboardingClick,
                                        modifier = Modifier.padding(top = 2.dp)
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("✨ Open 1-Minute Setup Guide", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    } else {
                        // Standard Filtered Empty State
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.List,
                                    contentDescription = "Empty list",
                                    modifier = Modifier.size(56.dp),
                                    tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    "No titles match your filters",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    if (filterOnlyMyServices) "Try switching to 'All Saved' or widening your platform/genre filters."
                                    else "Try clearing your search or active filters.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                if (isGridView) {
                    items(gridRows, key = { row -> row.first().id }) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (movie in row) {
                                Box(modifier = Modifier.weight(1f)) {
                                    PosterGridItem(
                                        item = movie,
                                        allProviders = allProviders,
                                        onWatchClick = { onWatchClick(movie) },
                                        onMovieClick = { onMovieClick(movie) },
                                        onToggleStarred = { onToggleStarred(movie) },
                                        activeOrFreeProviderIds = activeOrFreeProviderIds,
                                        providerMap = providerMap
                                    )
                                }
                            }
                            for (i in 0 until (3 - row.size)) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(processedItems, key = { it.id }) { item ->
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                            MediaItemCard(
                                item = item,
                                allProviders = allProviders,
                                onWatchClick = { onWatchClick(item) },
                                onToggleStarred = { onToggleStarred(item) },
                                onMarkWatchedClick = onMarkWatchedClick?.let { cb -> { cb(item) } },
                                onDeleteClick = { onDeleteClick(item) },
                                onMovieClick = { onMovieClick(item) }
                            )
                        }
                    }
                }
            }
        }

        // Advanced Filter Sheet (Multi-Select Enabled to Widen Search)
        if (showAdvancedFiltersSheet) {
            AdvancedFilterBottomSheet(
                allProviders = allProviders,
                allGenres = allGenres,
                selectedPlatforms = selectedPlatforms,
                onTogglePlatform = { pId ->
                    selectedPlatforms = if (selectedPlatforms.contains(pId)) selectedPlatforms - pId else selectedPlatforms + pId
                },
                onClearPlatforms = { selectedPlatforms = emptySet() },
                selectedGenres = selectedGenres,
                onToggleGenre = { genre ->
                    selectedGenres = if (selectedGenres.contains(genre)) selectedGenres - genre else selectedGenres + genre
                },
                onClearGenres = { selectedGenres = emptySet() },
                minRating = minRating,
                onSelectMinRating = { minRating = it },
                selectedEras = selectedEras,
                onToggleEra = { era ->
                    selectedEras = if (selectedEras.contains(era)) selectedEras - era else selectedEras + era
                },
                onClearEras = { selectedEras = emptySet() },
                selectedPodcastId = selectedPodcastId,
                onSelectPodcast = { selectedPodcastId = it },
                podcastMainSubjectOnly = podcastMainSubjectOnly,
                onTogglePodcastMainSubjectOnly = { podcastMainSubjectOnly = it },
                sortBy = sortBy,
                onSelectSortBy = { sortBy = it },
                matchingCount = processedItems.size,
                onResetAll = {
                    selectedPlatforms = emptySet()
                    selectedGenres = emptySet()
                    selectedEras = emptySet()
                    minRating = 0.0
                    selectedPodcastId = null
                    podcastMainSubjectOnly = false
                    showFreeOnly = false
                    onFilterToggle(true)
                },
                onDismiss = { showAdvancedFiltersSheet = false }
            )
        }
    }
}

// ==========================================
// COMPOSABLE: Advanced Filter Bottom Sheet (Multi-Select Enabled)
// ==========================================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdvancedFilterBottomSheet(
    allProviders: List<StreamingProvider>,
    allGenres: List<String>,
    selectedPlatforms: Set<String>,
    onTogglePlatform: (String) -> Unit,
    onClearPlatforms: () -> Unit,
    selectedGenres: Set<String>,
    onToggleGenre: (String) -> Unit,
    onClearGenres: () -> Unit,
    minRating: Double,
    onSelectMinRating: (Double) -> Unit,
    selectedEras: Set<String>,
    onToggleEra: (String) -> Unit,
    onClearEras: () -> Unit,
    selectedPodcastId: String?,
    onSelectPodcast: (String?) -> Unit,
    podcastMainSubjectOnly: Boolean,
    onTogglePodcastMainSubjectOnly: (Boolean) -> Unit,
    sortBy: String,
    onSelectSortBy: (String) -> Unit,
    matchingCount: Int,
    onResetAll: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Advanced Filters",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(onClick = onResetAll) {
                    Text("Reset All", color = MaterialTheme.colorScheme.error)
                }
            }

            Text(
                "Multi-select chips in any category to widen your search",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 2.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Section 1: Streaming Platforms (Multi-Select)
            Text(
                "Streaming Platform",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = selectedPlatforms.isEmpty(),
                    onClick = onClearPlatforms,
                    label = { Text("Any Platform", fontSize = 11.sp) },
                    leadingIcon = { if (selectedPlatforms.isEmpty()) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                )
                allProviders.filter { it.isActive || it.costPerMonth == 0.0 }.forEach { provider ->
                    val isSelected = selectedPlatforms.contains(provider.id)
                    FilterChip(
                        selected = isSelected,
                        onClick = { onTogglePlatform(provider.id) },
                        label = { Text(provider.name, fontSize = 11.sp) },
                        leadingIcon = { if (isSelected) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Section 2: Minimum Rating
            Text(
                "Minimum TMDB Rating",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                listOf(0.0 to "Any", 6.0 to "★ 6.0+", 7.0 to "★ 7.0+", 7.5 to "★ 7.5+", 8.0 to "★ 8.0+", 8.5 to "★ 8.5+").forEach { (rating, label) ->
                    val isSelected = minRating == rating
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectMinRating(if (minRating == rating) 0.0 else rating) },
                        label = { Text(label, fontSize = 11.sp) },
                        leadingIcon = { if (isSelected && rating > 0.0) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Section 3: Release Era / Decade (Multi-Select)
            Text(
                "Release Era",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = selectedEras.isEmpty(),
                    onClick = onClearEras,
                    label = { Text("All Eras", fontSize = 11.sp) },
                    leadingIcon = { if (selectedEras.isEmpty()) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                )
                listOf("2020s" to "2020s", "2010s" to "2010s", "2000s" to "2000s", "90s" to "90s", "Classic" to "Pre-1990").forEach { (eraKey, eraLabel) ->
                    val isSelected = selectedEras.contains(eraKey)
                    FilterChip(
                        selected = isSelected,
                        onClick = { onToggleEra(eraKey) },
                        label = { Text(eraLabel, fontSize = 11.sp) },
                        leadingIcon = { if (isSelected) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Section 4: Genres (Multi-Select)
            if (allGenres.isNotEmpty()) {
                Text(
                    "Genre",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = selectedGenres.isEmpty(),
                        onClick = onClearGenres,
                        label = { Text("All Genres", fontSize = 11.sp) },
                        leadingIcon = { if (selectedGenres.isEmpty()) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                    )
                    allGenres.forEach { genre ->
                        val isSelected = selectedGenres.contains(genre)
                        FilterChip(
                            selected = isSelected,
                            onClick = { onToggleGenre(genre) },
                            label = { Text(genre, fontSize = 11.sp) },
                            leadingIcon = { if (isSelected) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Section 5: Podcasts & Media Mentions
            Text(
                "Podcasts & Media Mentions",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                "Filter movies discussed on popular cinema podcasts",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = selectedPodcastId == null,
                    onClick = { onSelectPodcast(null) },
                    label = { Text("Any / All", fontSize = 11.sp) },
                    leadingIcon = { if (selectedPodcastId == null) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                )
                com.example.data.model.PodcastEpisodeCatalog.AVAILABLE_PODCASTS.forEach { pod ->
                    val isSelected = selectedPodcastId == pod.id
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectPodcast(if (isSelected) null else pod.id) },
                        label = { Text("${pod.emoji} ${pod.name}", fontSize = 11.sp) },
                        leadingIcon = { if (isSelected) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                    )
                }
            }

            if (selectedPodcastId != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = podcastMainSubjectOnly,
                        onClick = { onTogglePodcastMainSubjectOnly(true) },
                        label = { Text("Main Film / Featured Topic", fontSize = 10.sp) },
                        leadingIcon = { if (podcastMainSubjectOnly) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                    )
                    FilterChip(
                        selected = !podcastMainSubjectOnly,
                        onClick = { onTogglePodcastMainSubjectOnly(false) },
                        label = { Text("Any Mention (Inclusive)", fontSize = 10.sp) },
                        leadingIcon = { if (!podcastMainSubjectOnly) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Section 6: Sort Order
            Text(
                "Sort Order",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf("added" to "Recently Added", "rating" to "Highest Rated", "alpha" to "A-Z").forEach { (sortKey, sortLabel) ->
                    FilterChip(
                        selected = sortBy == sortKey,
                        onClick = { onSelectSortBy(sortKey) },
                        label = { Text(sortLabel, fontSize = 11.sp) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Show $matchingCount Titles", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
fun MediaItemCard(
    item: MediaItem,
    allProviders: List<StreamingProvider>,
    onWatchClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onMovieClick: () -> Unit,
    onMarkWatchedClick: (() -> Unit)? = null,
    onToggleStarred: () -> Unit = {}
) {
    val activeSubscribedIds = remember(allProviders) {
        allProviders.filter { it.isActive }.map { it.id }.toSet()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onMovieClick() }
            .testTag("media_item_${item.id}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                // TMDB Poster artwork with inset border to prevent perimeter bleeding
                if (!item.imageUrl.isNullOrEmpty()) {
                    coil.compose.AsyncImage(
                        model = item.imageUrl,
                        contentDescription = "Poster artwork",
                        modifier = Modifier
                            .size(width = 68.dp, height = 98.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp)),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onToggleStarred, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = if (item.isStarred) Icons.Default.Star else Icons.Outlined.StarOutline,
                                    contentDescription = if (item.isStarred) "Priority title" else "Mark as priority",
                                    tint = if (item.isStarred) Color(0xFFFFB800) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = onDeleteClick, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Delete item",
                                    tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Up Next + Passive Podcast Badges
                    val podcastBadges = remember(item.title, item.importSource, item.userNotes) {
                        PodcastEpisodeCatalog.getPodcastBadgesForMovie(item.title, item.importSource, item.userNotes)
                    }
                    if (item.isStarred || podcastBadges.isNotEmpty()) {
                        Row(
                            modifier = Modifier.padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.isStarred) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xFFFFB800).copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, Color(0xFFFFB800).copy(alpha = 0.35f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Star, null, tint = Color(0xFFFFB800), modifier = Modifier.size(10.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            "UP NEXT",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            color = Color(0xFFFFB800),
                                            letterSpacing = 0.5.sp
                                        )
                                    }
                                }
                            }
                            podcastBadges.firstOrNull()?.let { pod ->
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        "🎙️ ${pod.name}",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // TMDB Rating Display with Tabular Figures
                    if (item.rating != null && item.rating > 0.0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Rating",
                                tint = Color(0xFFFFD700), // Gold
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = String.format(Locale.US, "%.1f", item.rating),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )

                            if (!item.genres.isNullOrEmpty()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.genres,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else if (!item.genres.isNullOrEmpty()) {
                        Text(
                            text = item.genres,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }

                    if (item.status == MediaStatus.PENDING_METADATA.name) {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(10.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("matching", fontSize = 9.sp)
                            }
                        }
                    }

                    // Vibe Match & Source Badges
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val relevanceScore = remember(item.trivia) {
                            item.trivia?.lines()
                                ?.find { it.contains("personal_relevance_score:") }
                                ?.substringAfter(":")
                                ?.trim()
                                ?.replace("\"", "")
                                ?.replace("'", "")
                                ?.replace("[", "")
                                ?.replace("]", "")
                        }

                        if (!relevanceScore.isNullOrEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Favorite, null, modifier = Modifier.size(10.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        "Match: $relevanceScore/10",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }

                        if (!item.importSource.isNullOrEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = item.importSource,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (!item.overview.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = item.overview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val providers = item.providersList
                val freeProviderIds = remember(allProviders) {
                    allProviders.filter { it.costPerMonth == 0.0 }.map { it.id }.toSet()
                }
                val hasFree = remember(providers, freeProviderIds) {
                    providers.any { freeProviderIds.contains(it) }
                }

                // Streaming Providers availability badges with strict non-overlapping bounds
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    if (hasFree) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = FreeBadgeContainer,
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = "FREE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                fontSize = 9.sp,
                                color = OnFreeBadgeContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (providers.isEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            Text(
                                "No specified services",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        val maxDisplay = if (hasFree) 1 else 2
                        providers.take(maxDisplay).forEach { pId ->
                            val fullProvider = allProviders.find { it.id == pId }
                            val isSubscribed = activeSubscribedIds.contains(pId)

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isSubscribed) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                border = if (isSubscribed) {
                                    null
                                } else {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                },
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isSubscribed) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(10.dp)
                                            .then(if (!isSubscribed) Modifier.offset(x = 1.dp) else Modifier),
                                        tint = if (isSubscribed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = fullProvider?.name ?: pId.replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSubscribed) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                        fontWeight = if (isSubscribed) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 110.dp)
                                    )
                                }
                            }
                        }
                        if (providers.size > maxDisplay) {
                            Text(
                                text = "+${providers.size - maxDisplay} more",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(start = 2.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (onMarkWatchedClick != null && item.status != MediaStatus.WATCHED.name) {
                        FilledTonalIconButton(
                            onClick = onMarkWatchedClick,
                            modifier = Modifier.size(36.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Mark as Watched",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // INTENT TRIGGER: Watch now button with concentric radius (20 - 12 = 8dp) and optical centroid alignment
                    Button(
                        onClick = onWatchClick,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .offset(x = 1.dp) // Optical centroid alignment
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Watch", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Watched History & Cinephile Vault (Issue #9, #10 & #16)
// ==========================================
@Composable
fun WatchedVaultOverviewCard(
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    totalFilms: Int,
    estHours: Int,
    avgRating: Double,
    watchedAnalytics: WatchedAnalytics,
    topGenres: List<Pair<String, Int>>,
    onOpenAnalytics: () -> Unit,
    onPickLetterboxdFile: () -> Unit,
    onExportLetterboxdCsv: () -> Unit,
    onSyncLetterboxdLive: () -> Unit,
    onSyncLetterboxdToSheet: () -> Unit,
    isSyncingToSheet: Boolean
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggleExpand() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header Row (Always visible)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "WATCHED DIARY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = if (isExpanded) "Letterboxd Sync & Chronological Log"
                        else "$totalFilms ${if (totalFilms == 1) "Film" else "Films"} • ~${estHours}h • ★ ${String.format(Locale.US, "%.1f", avgRating)} • ~${String.format(Locale.US, "%.1f", watchedAnalytics.monthlyVelocity)}/mo",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onOpenAnalytics,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            Icons.Default.Analytics,
                            contentDescription = "Cinema Analytics",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleExpand,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isExpanded) "Collapse summary" else "Expand details",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(12.dp))

                // 4-KPI Stats Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            text = "$totalFilms",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text("Watched", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "~${estHours}h",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text("Screen Time", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "★ ${String.format(Locale.US, "%.1f", avgRating)}",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Black,
                            color = Color(0xFFFFD700)
                        )
                        Text("Avg Rating", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "~${String.format(Locale.US, "%.1f", watchedAnalytics.monthlyVelocity)}",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text("Films/Mo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Cinephile Analytics Banner
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAnalytics() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Insights, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Viewing Analytics & Eras",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = if (watchedAnalytics.topEra != null) "Top: ${watchedAnalytics.topEra} • ${watchedAnalytics.topGenre ?: "Cinema"} →" else "Explore trends →",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                // Top Genres Breakdown Chips
                if (topGenres.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        topGenres.forEach { (genre, count) ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Text(
                                    text = "$genre ($count)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Mini Decade Trend Capsules (Issue #9)
                if (watchedAnalytics.eraBreakdown.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (eraData in watchedAnalytics.eraBreakdown.take(5)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = eraData.eraLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${String.format(Locale.US, "%.0f", eraData.percentage)}%",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 1-Tap Letterboxd + Google Sheet Sync (Issue #10)
                Button(
                    onClick = {
                        onSyncLetterboxdLive()
                        onSyncLetterboxdToSheet()
                    },
                    enabled = !isSyncingToSheet,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(vertical = 10.dp, horizontal = 14.dp)
                ) {
                    if (isSyncingToSheet) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Syncing Letterboxd & Google Sheet...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sync Letterboxd & Google Sheet", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Collapsible File Tools for Import / Export (Issue #9 - declutter)
                var showFileTools by remember { mutableStateOf(false) }
                TextButton(
                    onClick = { showFileTools = !showFileTools },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        if (showFileTools) "Hide CSV File Tools ▲" else "CSV File Tools (Import / Export) ▼",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }

                if (showFileTools) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onPickLetterboxdFile,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Import CSV", fontSize = 11.sp)
                        }

                        FilledTonalButton(
                            onClick = onExportLetterboxdCsv,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export CSV", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WatchedTabContent(
    watchedItems: List<MediaItem>,
    allProviders: List<StreamingProvider>,
    watchlistItems: List<MediaItem> = emptyList(),
    onMovieClick: (MediaItem) -> Unit,
    onProviderClick: (StreamingProvider) -> Unit = {},
    onDeleteClick: (MediaItem) -> Unit,
    onSyncClick: () -> Unit,
    isSyncingToSheet: Boolean = false,
    onSyncLetterboxdToSheet: () -> Unit = {},
    onSyncLetterboxdLive: () -> Unit = {},
    onRewatchIntent: (MediaItem) -> Unit = {},
    onPickLetterboxdFile: () -> Unit = {},
    onExportLetterboxdCsv: () -> Unit = {},
    onEnrichVaultRatings: () -> Unit = {},
    isEnrichingVault: Boolean = false,
    vaultEnrichProgress: String = ""
) {
    var searchQuery by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf("timeline") } // "timeline", "alpha", "rating"
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    var selectedEra by remember { mutableStateOf<String?>(null) }
    var selectedService by remember { mutableStateOf<String?>(null) }
    var viewMode by remember { mutableStateOf("timeline") } // "timeline" or "grid"
    var isOverviewExpanded by remember { mutableStateOf(false) }

    val watchedAnalytics = remember(watchedItems, allProviders, watchlistItems) {
        WatchedAnalyticsCalculator.calculateAnalytics(watchedItems, allProviders, watchlistItems)
    }

    val allGenres = remember(watchedItems) {
        watchedItems.flatMap { it.genres?.split(",")?.map { g -> g.trim() } ?: emptyList() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }

    val filteredItems = remember(watchedItems, searchQuery, selectedGenre, selectedEra, selectedService) {
        watchedItems.filter { item ->
            val matchesSearch = item.title.contains(searchQuery, ignoreCase = true)
            val matchesGenre = selectedGenre == null || item.genres?.contains(selectedGenre!!, ignoreCase = true) == true
            val matchesEra = selectedEra == null || WatchedAnalyticsCalculator.determineEra(WatchedAnalyticsCalculator.extractReleaseYear(item)) == selectedEra
            val matchesService = selectedService == null || (
                if (selectedService == "other") item.providersList.isEmpty()
                else item.providersList.any { it.equals(selectedService, ignoreCase = true) }
            )
            matchesSearch && matchesGenre && matchesEra && matchesService
        }.distinctBy { it.title.trim().lowercase() }
    }

    val processedItems = remember(filteredItems, sortBy) {
        when (sortBy) {
            "alpha" -> filteredItems.sortedBy { it.title.lowercase() }
            "rating" -> filteredItems.sortedByDescending { WatchedAnalyticsCalculator.extractRating(it) ?: 0.0 }
            else -> filteredItems.sortedWith(
                compareByDescending<MediaItem> { it.watchedAt ?: 0L }
                    .thenByDescending { it.id }
            )
        }
    }

    // Group items by Year-Month for timeline diary
    val groupedItems = remember(processedItems) {
        val sdf = java.text.SimpleDateFormat("MMMM yyyy", Locale.US)
        processedItems.groupBy { item ->
            val ts = item.watchedAt
            if (ts != null && ts > 0L) sdf.format(java.util.Date(ts)) else "Undated Logs"
        }
    }

    // Cinephile Vault Stats
    val totalFilms = watchedItems.size
    val estHours = (totalFilms * 110) / 60
    val ratedFilms = remember(watchedItems) { watchedItems.filter { WatchedAnalyticsCalculator.extractRating(it) != null } }
    val avgRating = remember(ratedFilms) {
        if (ratedFilms.isNotEmpty()) ratedFilms.mapNotNull { WatchedAnalyticsCalculator.extractRating(it) }.average() else 0.0
    }
    val topGenres = remember(watchedItems) {
        watchedItems.flatMap { it.genres?.split(",")?.map { g -> g.trim() } ?: emptyList() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .toList()
            .sortedByDescending { it.second }
            .take(4)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Letterboxd Sub-Tabs for Watched Diary (Watched Diary, Highest Rated, Analytics)
        var watchedSubTab by remember { mutableStateOf("diary") } // "diary", "ranked", "analytics"

        ScrollableTabRow(
            selectedTabIndex = when (watchedSubTab) {
                "diary" -> 0
                "ranked" -> 1
                "analytics" -> 2
                else -> 0
            },
            edgePadding = 0.dp,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary,
            divider = {},
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
        ) {
            Tab(
                selected = watchedSubTab == "diary",
                onClick = { 
                    watchedSubTab = "diary"
                    sortBy = "timeline"
                },
                text = {
                    Text(
                        "Watched Diary ($totalFilms)",
                        fontWeight = if (watchedSubTab == "diary") FontWeight.Bold else FontWeight.Normal,
                        fontSize = 12.sp,
                        color = if (watchedSubTab == "diary") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
            Tab(
                selected = watchedSubTab == "ranked",
                onClick = { 
                    watchedSubTab = "ranked"
                    sortBy = "rating"
                },
                text = {
                    Text(
                        "Highest Rated",
                        fontWeight = if (watchedSubTab == "ranked") FontWeight.Bold else FontWeight.Normal,
                        fontSize = 12.sp,
                        color = if (watchedSubTab == "ranked") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
            Tab(
                selected = watchedSubTab == "analytics",
                onClick = { 
                    watchedSubTab = "analytics"
                },
                text = {
                    Text(
                        "Analytics",
                        fontWeight = if (watchedSubTab == "analytics") FontWeight.Bold else FontWeight.Normal,
                        fontSize = 12.sp,
                        color = if (watchedSubTab == "analytics") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        }

        if (watchedSubTab == "analytics") {
            WatchedAnalyticsContent(
                analytics = watchedAnalytics,
                allProviders = allProviders,
                watchedItems = watchedItems,
                watchlistItems = watchlistItems,
                selectedEra = selectedEra,
                onSelectEra = { era ->
                    selectedEra = if (selectedEra == era) null else era
                    if (selectedEra != null) watchedSubTab = "diary"
                },
                selectedGenre = selectedGenre,
                onSelectGenre = { genre ->
                    selectedGenre = if (selectedGenre == genre) null else genre
                    if (selectedGenre != null) watchedSubTab = "diary"
                },
                selectedService = selectedService,
                onSelectService = { service ->
                    selectedService = if (selectedService == service) null else service
                    if (selectedService != null) watchedSubTab = "diary"
                },
                onMovieClick = onMovieClick,
                onProviderClick = onProviderClick,
                onViewInDiary = { watchedSubTab = "diary" },
                onEnrichVaultRatings = onEnrichVaultRatings,
                isEnrichingVault = isEnrichingVault,
                vaultEnrichProgress = vaultEnrichProgress,
                onClose = { watchedSubTab = "diary" },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 4.dp)
            )
        } else {
        // Slim Sticky Top Bar: Search, Sort, View Switcher & Quick Analytics Button (Issue #16)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search vault...", fontSize = 13.sp) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                textStyle = MaterialTheme.typography.bodyMedium,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = DarkInputBackground,
                    unfocusedContainerColor = DarkInputBackground,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = DarkBorderOutline,
                    cursorColor = MaterialTheme.colorScheme.primary
                )
            )

            // Compact Sort Dropdown
            var sortExpanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(
                    onClick = { sortExpanded = true },
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    val sortLabel = when (sortBy) {
                        "alpha" -> "A-Z"
                        "rating" -> "Rating"
                        else -> "Timeline"
                    }
                    Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(sortLabel, fontSize = 12.sp)
                }
                DropdownMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                    DropdownMenuItem(text = { Text("Watched Timeline") }, onClick = { sortBy = "timeline"; sortExpanded = false })
                    DropdownMenuItem(text = { Text("Alphabetical A-Z") }, onClick = { sortBy = "alpha"; sortExpanded = false })
                    DropdownMenuItem(text = { Text("Highest Rated") }, onClick = { sortBy = "rating"; sortExpanded = false })
                }
            }

            // View Mode Switcher: Timeline vs Grid
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(2.dp)
            ) {
                IconButton(
                    onClick = { viewMode = "timeline" },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.DateRange,
                        contentDescription = "Timeline View",
                        tint = if (viewMode == "timeline") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { viewMode = "grid" },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.GridView,
                        contentDescription = "Poster Wall Grid",
                        tint = if (viewMode == "grid") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Quick Cinema Analytics Icon Button
            IconButton(
                onClick = {
                    watchedSubTab = if (watchedSubTab == "analytics") "diary" else "analytics"
                },
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
            ) {
                Icon(
                    Icons.Default.Analytics,
                    contentDescription = "Cinema Analytics",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Genre Horizontal Ribbon
        if (allGenres.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedGenre == null,
                    onClick = { selectedGenre = null },
                    label = { Text("All Genres", fontSize = 11.sp) }
                )
                allGenres.forEach { genre ->
                    FilterChip(
                        selected = selectedGenre == genre,
                        onClick = { selectedGenre = if (selectedGenre == genre) null else genre },
                        label = { Text(genre, fontSize = 11.sp) }
                    )
                }
            }
        }

        // Active Analytics Filters (Era & Service Used)
        if (selectedEra != null || selectedService != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Active:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                if (selectedEra != null) {
                    FilterChip(
                        selected = true,
                        onClick = { selectedEra = null },
                        label = { Text("Era: $selectedEra ✕", fontSize = 11.sp) }
                    )
                }
                if (selectedService != null) {
                    val sName = allProviders.find { it.id.equals(selectedService, ignoreCase = true) }?.name ?: selectedService
                    FilterChip(
                        selected = true,
                        onClick = { selectedService = null },
                        label = { Text("Service: $sName ✕", fontSize = 11.sp) }
                    )
                }
                TextButton(
                    onClick = {
                        selectedEra = null
                        selectedService = null
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("Clear All", fontSize = 11.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${processedItems.size} Titles in History",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = onSyncClick, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Enrich metadata", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }

        if (processedItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                if (watchedItems.isEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(20.dp)
                        ) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                modifier = Modifier.size(44.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Your Watched Diary is Empty",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "Import your Letterboxd watched history or diary to view your 3-column poster wall, platform analytics, and monthly viewing hours.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onPickLetterboxdFile,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import Letterboxd CSV/ZIP", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onSyncLetterboxdLive,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.RssFeed, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sync Letterboxd Live RSS", fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    Text("No logged titles match your active filters.", color = MaterialTheme.colorScheme.outline)
                }
            }
        } else if (viewMode == "grid") {
            // Poster Wall Grid View with Collapsible Header Card inside scrollable grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "vault_overview_card") {
                    WatchedVaultOverviewCard(
                        isExpanded = isOverviewExpanded,
                        onToggleExpand = { isOverviewExpanded = !isOverviewExpanded },
                        totalFilms = totalFilms,
                        estHours = estHours,
                        avgRating = avgRating,
                        watchedAnalytics = watchedAnalytics,
                        topGenres = topGenres,
                        onOpenAnalytics = { watchedSubTab = "analytics" },
                        onPickLetterboxdFile = onPickLetterboxdFile,
                        onExportLetterboxdCsv = onExportLetterboxdCsv,
                        onSyncLetterboxdLive = onSyncLetterboxdLive,
                        onSyncLetterboxdToSheet = onSyncLetterboxdToSheet,
                        isSyncingToSheet = isSyncingToSheet
                    )
                }

                items(processedItems, key = { it.id }) { item ->
                    WatchedGridPosterCard(
                        item = item,
                        onMovieClick = { onMovieClick(item) }
                    )
                }
            }
        } else {
            // Timeline Chronological Diary View with Collapsible Header Card inside scrollable list
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "vault_overview_card") {
                    WatchedVaultOverviewCard(
                        isExpanded = isOverviewExpanded,
                        onToggleExpand = { isOverviewExpanded = !isOverviewExpanded },
                        totalFilms = totalFilms,
                        estHours = estHours,
                        avgRating = avgRating,
                        watchedAnalytics = watchedAnalytics,
                        topGenres = topGenres,
                        onOpenAnalytics = { watchedSubTab = "analytics" },
                        onPickLetterboxdFile = onPickLetterboxdFile,
                        onExportLetterboxdCsv = onExportLetterboxdCsv,
                        onSyncLetterboxdLive = onSyncLetterboxdLive,
                        onSyncLetterboxdToSheet = onSyncLetterboxdToSheet,
                        isSyncingToSheet = isSyncingToSheet
                    )
                }

                groupedItems.forEach { (monthYear, itemsInMonth) ->
                    item(key = "header_$monthYear") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.DateRange,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = monthYear,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Text(
                                    text = "${itemsInMonth.size} ${if (itemsInMonth.size == 1) "film" else "films"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    items(itemsInMonth, key = { it.id }) { item ->
                        WatchedMediaCard(
                            item = item,
                            allProviders = allProviders,
                            onMovieClick = { onMovieClick(item) },
                            onDeleteClick = { onDeleteClick(item) },
                            onRewatchClick = { onRewatchIntent(item) }
                        )
                    }
                }
            }
        }
        }
    }
}

// ==========================================
// COMPOSABLE: Watched Media Item Card (Issue #9)
// ==========================================
@Composable
fun WatchedMediaCard(
    item: MediaItem,
    allProviders: List<StreamingProvider>,
    onMovieClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onRewatchClick: () -> Unit
) {
    val watchDateStr = remember(item.watchedAt) {
        val ts = item.watchedAt
        if (ts != null && ts > 0L) {
            val sdf = java.text.SimpleDateFormat("MMM d, yyyy", Locale.US)
            sdf.format(java.util.Date(ts))
        } else "Undated"
    }

    val releaseYear = remember(item) {
        item.releaseYear ?: WatchedAnalyticsCalculator.extractReleaseYear(item)
    }
    val titleDisplay = remember(item.title, releaseYear) {
        if (releaseYear != null && !item.title.contains("($releaseYear)")) {
            "${item.title} ($releaseYear)"
        } else {
            item.title
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onMovieClick() },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Movie Poster artwork
            if (!item.imageUrl.isNullOrEmpty()) {
                coil.compose.AsyncImage(
                    model = item.imageUrl,
                    contentDescription = "Poster",
                    modifier = Modifier
                        .size(width = 62.dp, height = 90.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp)),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )
                Spacer(modifier = Modifier.width(10.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = titleDisplay,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Remove",
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Rating & Genres (Robust Extraction)
                val ratingValue = remember(item) {
                    WatchedAnalyticsCalculator.extractRating(item)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 2.dp)
                ) {
                    if (ratingValue != null && ratingValue > 0.0) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFD700),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = String.format(Locale.US, "%.1f", ratingValue),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!item.genres.isNullOrEmpty()) {
                            Text(" • ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    if (!item.genres.isNullOrEmpty()) {
                        Text(
                            text = item.genres,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Badges Row: Watch Date & Service Used & Release Era
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 3.dp)
                ) {
                    // Formatted Watch Date Badge (Issue #9)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (watchDateStr == "Undated") "Undated" else "Watched $watchDateStr",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Service Used Badge (movies-dataset integration)
                    if (item.providersList.isNotEmpty()) {
                        val provName = allProviders.find { it.id == item.providersList.first() }?.name ?: item.providersList.first()
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = provName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Release Era Badge
                    val era = WatchedAnalyticsCalculator.determineEra(WatchedAnalyticsCalculator.extractReleaseYear(item))
                    if (era != "Unknown") {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                        ) {
                            Text(
                                text = era,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // User Notes / Letterboxd excerpt if available
                if (!item.userNotes.isNullOrBlank()) {
                    Text(
                        text = "\"${item.userNotes}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }

                // Quick Action Bar: Re-watch intent
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onRewatchClick,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = "Re-watch",
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Re-watch", fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Poster Wall Grid Card
// ==========================================
@Composable
fun WatchedGridPosterCard(
    item: MediaItem,
    onMovieClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .clickable { onMovieClick() },
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!item.imageUrl.isNullOrEmpty()) {
                coil.compose.AsyncImage(
                    model = item.imageUrl,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )
            }

            val releaseYear = remember(item) {
                item.releaseYear ?: WatchedAnalyticsCalculator.extractReleaseYear(item)
            }
            val ratingValue = remember(item) {
                WatchedAnalyticsCalculator.extractRating(item)
            }

            // Top year badge (TopStart)
            if (releaseYear != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.7f),
                    modifier = Modifier
                        .padding(4.dp)
                        .align(Alignment.TopStart)
                ) {
                    Text(
                        text = "$releaseYear",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            // Top rating badge (TopEnd)
            if (ratingValue != null && ratingValue > 0.0) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.75f),
                    modifier = Modifier
                        .padding(4.dp)
                        .align(Alignment.TopEnd)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Star, null, tint = Color(0xFFFFD700), modifier = Modifier.size(10.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = String.format(Locale.US, "%.1f", ratingValue),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp
                        )
                    }
                }
            }

            // Bottom title overlay gradient
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
// ==========================================
@Composable
fun MonthlyRoiContent(
    monthlyStats: List<ProviderUsageStats>,
    allProviders: List<StreamingProvider>,
    watchlistItems: List<MediaItem> = emptyList(),
    watchedItems: List<MediaItem> = emptyList(),
    onProviderClick: (StreamingProvider) -> Unit = {},
    onOpenShareAndPlus: () -> Unit = {}
) {
    val roiContext = LocalContext.current
    var showDetailedMath by remember { mutableStateOf(false) }

    val activeSubscribed = remember(allProviders) { allProviders.filter { it.isActive } }
    val rotationPlan = remember(allProviders, monthlyStats, watchedItems, watchlistItems) {
        com.example.data.util.ServiceValueCalculator.calculateRotationPlan(
            allProviders = allProviders,
            watchlistItems = watchlistItems,
            monthlySessions = monthlyStats,
            watchedItems = watchedItems
        )
    }
    val totalCost = rotationPlan.totalMonthlySpend

    // Monthly pace (for optional Detailed Math drawer)
    val monthlyPace = remember(watchedItems) {
        WatchedAnalyticsCalculator.calculateAnalytics(watchedItems).monthlyVelocity
    }
    val effectiveCostPerFilm = remember(totalCost, monthlyPace) {
        if (monthlyPace > 0f) totalCost / monthlyPace else 0.0
    }

    val rankedActive = rotationPlan.rankedActive
    val rankedPaused = rotationPlan.rankedPaused
    val paidActive = rotationPlan.paidActive
    val bestActive = rotationPlan.bestActiveToKeep
    val weakestActive = rotationPlan.weakestActiveToPause
    val bestPausedSwap = rotationPlan.bestPausedSwap
    val potentialMonthlySavings = rotationPlan.potentialMonthlySavings
    val annualSavings = rotationPlan.annualSavings
    val totalActiveQueued = rotationPlan.totalActiveQueued

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Clean Spend & Ready Count Headline Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "MY SUBSCRIPTIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "$${String.format(Locale.US, "%.2f", totalCost)}/mo",
                        style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "$totalActiveQueued movies from your watchlist ready across ${activeSubscribed.size} active services",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Tap any service to update price, pause in Streamwise, or open billing settings",
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // 2. Zero-Math "Next Month's Swap" Card
        if (paidActive.size > 1 || bestPausedSwap != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.38f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        "NEXT MONTH'S SWAP",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.sp,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        "Zero-math guide powered by your watchlist",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }

                            if (potentialMonthlySavings >= 1.0) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF16A34A).copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, Color(0xFF22C55E).copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        "SAVE ~$${String.format(Locale.US, "%.0f", potentialMonthlySavings)}/MO",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF4ADE80),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (bestActive != null) {
                                Text(
                                    "✅ Keep ${bestActive.provider.name} ($${String.format(Locale.US, "%.2f", bestActive.provider.costPerMonth)}): ${bestActive.totalQueueCount} watchlist movies ready right now",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (weakestActive != null && weakestActive.provider.id != bestActive?.provider?.id) {
                                Text(
                                    "⏸️ Safe to pause ${weakestActive.provider.name} ($${String.format(Locale.US, "%.2f", weakestActive.provider.costPerMonth)}): only ${weakestActive.totalQueueCount} ${if (weakestActive.totalQueueCount == 1) "movie" else "movies"} waiting",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (bestPausedSwap != null) {
                                Text(
                                    "🔥 Best swap next month: ${bestPausedSwap.provider.name} ($${String.format(Locale.US, "%.2f", bestPausedSwap.provider.costPerMonth)}) — ${bestPausedSwap.totalQueueCount} watchlist ${if (bestPausedSwap.totalQueueCount == 1) "movie" else "movies"} waiting",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Text(
                            "Streamwise tracks your rotation plan. Tap any service to open its billing page when you're ready to pause.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val targetProvider: com.example.data.model.StreamingProvider? = weakestActive?.provider ?: bestPausedSwap?.provider ?: paidActive.firstOrNull()?.provider
                                    val svcName = targetProvider?.name ?: "Streaming Service"
                                    val svcCost = targetProvider?.costPerMonth ?: 15.99
                                    val billingUrl = com.example.data.util.StreamingAppLauncher.getManageBillingUrl(targetProvider?.id ?: "", svcName)
                                    val startMs = System.currentTimeMillis() + (28L * 86400000L)
                                    val calIntent = Intent(Intent.ACTION_INSERT).apply {
                                        data = android.provider.CalendarContract.Events.CONTENT_URI
                                        putExtra(android.provider.CalendarContract.Events.TITLE, "Pause $svcName ($${String.format(Locale.US, "%.2f", svcCost)}/mo) · StreamWise Swap")
                                        putExtra(
                                            android.provider.CalendarContract.Events.DESCRIPTION,
                                            "48-hour renewal reminder from StreamWise. Save ~$${String.format(Locale.US, "%.0f", potentialMonthlySavings)}/mo by pausing $svcName. Billing: $billingUrl"
                                        )
                                        putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                                        putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, startMs + 30L * 60000L)
                                    }
                                    try {
                                        roiContext.startActivity(calIntent)
                                    } catch (_: Exception) {
                                        android.widget.Toast.makeText(roiContext, "No calendar app found to insert reminder", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text("📅 Add Swap Alert", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = onOpenShareAndPlus,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text("📤 Share / Plus", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        // 3. Active Subscriptions Ranked by Watchlist Depth
        item {
            Text(
                "Active Subscriptions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (rankedActive.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    Text(
                        "No active subscriptions yet. Tap any service below to turn it on.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(24.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        } else {
            items(rankedActive, key = { it.provider.id }) { summary ->
                val provider = summary.provider
                val isSafeToPause = provider.costPerMonth > 0.0 && summary.totalQueueCount <= 2 && summary.watchedTitleCount == 0
                val badgeText = when {
                    provider.costPerMonth <= 0.0 -> "Free"
                    isSafeToPause -> "Safe to Pause"
                    summary.totalQueueCount >= 10 || summary.priorityQueueCount >= 2 -> "Keep"
                    else -> "Active"
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onProviderClick(provider) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSafeToPause) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.22f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (isSafeToPause) MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
                        else Color.White.copy(alpha = 0.08f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    provider.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Badge(
                                    containerColor = if (isSafeToPause) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = if (isSafeToPause) MaterialTheme.colorScheme.onError
                                    else MaterialTheme.colorScheme.onSecondaryContainer
                                ) {
                                    Text(badgeText, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                                }
                            }

                            Text(
                                text = if (summary.totalQueueCount > 0)
                                    "🎬 ${summary.totalQueueCount} watchlist ${if (summary.totalQueueCount == 1) "movie" else "movies"} ready right now"
                                else
                                    "0 movies from your watchlist right now",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (summary.totalQueueCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (summary.priorityQueueCount > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFFFFD700).copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = "⭐ ${summary.priorityQueueCount} Up Next",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFFD700),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (summary.watchedTitleCount > 0) {
                                    Text(
                                        "${summary.watchedTitleCount} watched this month",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                if (provider.costPerMonth > 0.0) "$${String.format(Locale.US, "%.2f", provider.costPerMonth)}" else "Free",
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (provider.costPerMonth > 0.0) {
                                Text(
                                    "/ month",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Best Swaps Waiting (Paused Services Sorted by Watchlist Count Descending)
        if (rankedPaused.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Paused Services & Next Swaps",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            items(rankedPaused, key = { it.provider.id }) { candidate ->
                val provider = candidate.provider
                val upNextCount = candidate.priorityQueueCount
                val queueCount = candidate.totalQueueCount
                val isTopSwap = bestPausedSwap?.provider?.id == provider.id
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onProviderClick(provider) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isTopSwap) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isTopSwap) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        else Color.White.copy(alpha = 0.05f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(provider.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                if (isTopSwap) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            "Best Swap",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = if (queueCount > 0)
                                    "$queueCount watchlist ${if (queueCount == 1) "movie" else "movies"} waiting" +
                                        (if (upNextCount > 0) " · ⭐ $upNextCount Up Next" else "")
                                else "0 watchlist movies waiting",
                                fontSize = 12.sp,
                                fontWeight = if (queueCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (queueCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                            Text(
                                if (provider.costPerMonth > 0) "$${String.format(Locale.US, "%.2f", provider.costPerMonth)}/mo · Paused" else "Free Platform",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        OutlinedButton(
                            onClick = { onProviderClick(provider) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("View", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // 5. Collapsible Detailed Spend & Pace Drawer (optional power-user math)
        if (paidActive.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showDetailedMath = !showDetailedMath },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Detailed Spend & Pace", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    if (showDetailedMath) "Tap to hide cost-per-film math" else "Annual rotation savings & cost-per-film breakdown",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                            Icon(
                                imageVector = if (showDetailedMath) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }

                        if (showDetailedMath) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Cost / Film", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                        Text(
                                            if (effectiveCostPerFilm > 0.0) "$${String.format(Locale.US, "%.2f", effectiveCostPerFilm)}" else "—",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text("~${String.format(Locale.US, "%.1f", monthlyPace)} films/mo pace", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                    }
                                }
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Annual Savings", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                        Text(
                                            "$${String.format(Locale.US, "%.0f", annualSavings)}/yr",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF4CAF50)
                                        )
                                        Text("Rotating 1 sub/mo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(64.dp)) }
    }
}

// ==========================================
// COMPOSABLE: Manage Services Tab
// ==========================================
@Composable
fun ManageServicesTabContent(
    allProviders: List<StreamingProvider>,
    onProviderToggle: (String, Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            "My Subscriptions",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Toggle services you currently pay for. This optimizes the watchlist filtering and values calculations.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(allProviders) { provider ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onProviderToggle(provider.id, !provider.isActive) }
                        .testTag("provider_card_${provider.id}"),
                    colors = CardDefaults.cardColors(
                        containerColor = if (provider.isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (provider.isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (provider.isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (provider.isActive) Icons.Default.CheckCircle else Icons.Default.AddCircle,
                                contentDescription = null,
                                tint = if (provider.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "$${provider.costPerMonth}/mo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Switch(
                            checked = provider.isActive,
                            onCheckedChange = { onProviderToggle(provider.id, it) },
                            modifier = Modifier.testTag("switch_${provider.id}")
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Add Media Dialog
// ==========================================
@Composable
fun AddMediaDialog(
    allProviders: List<StreamingProvider>,
    onDismiss: () -> Unit,
    onAdd: (String, List<String>, String?, String?, String, Boolean) -> Unit
) {
    var titlesInput by remember { mutableStateOf("") }
    var userNotes by remember { mutableStateOf("") }
    var importSource by remember { mutableStateOf("") }
    var targetStatus by remember { mutableStateOf(MediaStatus.WATCHLIST.name) }
    var isStarred by remember { mutableStateOf(false) }
    val selectedProviders = remember { mutableStateListOf<String>() }
    val parsedTitles = remember(titlesInput) {
        titlesInput
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Title(s)", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Destination Selector: Watchlist vs Watched Diary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = targetStatus == MediaStatus.WATCHLIST.name,
                        onClick = { targetStatus = MediaStatus.WATCHLIST.name },
                        label = { Text("Watchlist", fontSize = 12.sp) },
                        leadingIcon = if (targetStatus == MediaStatus.WATCHLIST.name) {
                            { Icon(Icons.Default.Check, null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = targetStatus == MediaStatus.WATCHED.name,
                        onClick = { targetStatus = MediaStatus.WATCHED.name },
                        label = { Text("Watched Diary", fontSize = 12.sp) },
                        leadingIcon = if (targetStatus == MediaStatus.WATCHED.name) {
                            { Icon(Icons.Default.Check, null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Priority Star Toggle (Only for Watchlist)
                if (targetStatus == MediaStatus.WATCHLIST.name) {
                    FilterChip(
                        selected = isStarred,
                        onClick = { isStarred = !isStarred },
                        label = {
                            Text(
                                text = if (isStarred) "⭐ Tagged as Priority" else "⭐ Mark as Priority",
                                fontSize = 12.sp,
                                fontWeight = if (isStarred) FontWeight.Bold else FontWeight.Normal,
                                color = if (isStarred) Color(0xFFFFB800) else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        leadingIcon = if (isStarred) {
                            { Icon(Icons.Default.Star, null, tint = Color(0xFFFFB800), modifier = Modifier.size(14.dp)) }
                        } else null,
                        border = if (isStarred) BorderStroke(1.dp, Color(0xFFFFB800).copy(alpha = 0.5f)) else null,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = titlesInput,
                    onValueChange = { titlesInput = it },
                    label = { Text("Movie / Show Titles") },
                    placeholder = { Text("One title per line\nSeverance\nDune: Part Two\nThe Godfather") },
                    singleLine = false,
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("add_input_title"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = DarkInputBackground,
                        unfocusedContainerColor = DarkInputBackground,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = DarkBorderOutline,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )

                OutlinedTextField(
                    value = userNotes,
                    onValueChange = { userNotes = it },
                    label = { Text("Personal Notes (Optional)") },
                    placeholder = { Text("e.g. Recommended by a friend") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = DarkInputBackground,
                        unfocusedContainerColor = DarkInputBackground,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = DarkBorderOutline,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )

                OutlinedTextField(
                    value = importSource,
                    onValueChange = { importSource = it },
                    label = { Text("Source / Origins (Optional)") },
                    placeholder = { Text("e.g. Podcast: The Big Picture") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = DarkInputBackground,
                        unfocusedContainerColor = DarkInputBackground,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = DarkBorderOutline,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )

                Text(
                    text = if (parsedTitles.size == 1) {
                        "1 title ready to add"
                    } else {
                        "${parsedTitles.size} titles ready to add"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )

                Text("Available On Support Services:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                ) {
                    items(allProviders) { provider ->
                        val isSelected = selectedProviders.contains(provider.id)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isSelected) {
                                        selectedProviders.remove(provider.id)
                                    } else {
                                        selectedProviders.add(provider.id)
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked ->
                                        if (checked == true) {
                                            selectedProviders.add(provider.id)
                                        } else {
                                            selectedProviders.remove(provider.id)
                                        }
                                    },
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(provider.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedTitles.isNotEmpty()) {
                        onAdd(titlesInput, selectedProviders.toList(), userNotes, importSource, targetStatus, isStarred)
                    }
                },
                enabled = parsedTitles.isNotEmpty(),
                modifier = Modifier.testTag("add_dialog_confirm")
            ) {
                val dest = if (targetStatus == MediaStatus.WATCHED.name) "Watched Diary" else "Watchlist"
                val starPrefix = if (isStarred && targetStatus == MediaStatus.WATCHLIST.name) "⭐ " else ""
                Text(if (parsedTitles.size > 1) "Add ${parsedTitles.size} Titles to $dest" else "${starPrefix}Add to $dest")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

// ==========================================
// COMPOSABLE: Check-In Foreground Sheet
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckInBottomSheet(
    item: MediaItem,
    allProviders: List<StreamingProvider>,
    onDismiss: () -> Unit,
    onLoggedFinished: (duration: Int, providerId: String?, notes: String?) -> Unit,
    onLoggedPartial: (duration: Int, providerId: String?, notes: String?) -> Unit,
    onLoggedSomethingElse: (customTitle: String, duration: Int, providerId: String?) -> Unit,
    onLoggedNothing: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("check_in_bottom_sheet")
    ) {
        var flowStep by remember { mutableStateOf(0) } // 0: Question Menu, 1: Log Finished, 2: Log Partial, 3: Log Something Else

        // Inputs
        var durationInput by remember { mutableStateOf("120") }
        var notesInput by remember { mutableStateOf("") }
        var otherTitleInput by remember { mutableStateOf("") }
        var selectedProviderId by remember { 
            mutableStateOf(item.providersList.firstOrNull() ?: allProviders.firstOrNull { it.isActive }?.id) 
        }

        val focusManager = LocalFocusManager.current

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Text(
                "Quick Check-In",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedContent(
                targetState = flowStep,
                label = "check_in_step_transition"
            ) { step ->
                when (step) {
                    0 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Did you watch \"${item.title}\"?",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        )

                        // Instant 1-tap completion (zero stopwatch friction)
                        Button(
                            onClick = { onLoggedFinished(110, selectedProviderId, null) },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("check_in_yes"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Yes, Mark Watched", fontWeight = FontWeight.Bold)
                        }

                        FilledTonalButton(
                            onClick = onLoggedNothing,
                            modifier = Modifier.fillMaxWidth().height(44.dp).testTag("check_in_nothing"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Not Yet — Keep on Watchlist")
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            TextButton(
                                onClick = { flowStep = 2 },
                                modifier = Modifier.testTag("check_in_partial")
                            ) {
                                Text("Watched partially", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                            }
                            TextButton(
                                onClick = { flowStep = 3 },
                                modifier = Modifier.testTag("check_in_else")
                            ) {
                                Text("Watched something else", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }

                    1 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "Finished \"${item.title}\"",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = durationInput,
                            onValueChange = { durationInput = it.filter { char -> char.isDigit() } },
                            label = { Text("Duration Watched (Minutes)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().testTag("input_duration"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkInputBackground,
                                unfocusedContainerColor = DarkInputBackground,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = DarkBorderOutline,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        Text("Which service did you watch this on?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        ProviderSelector(
                            allProviders = allProviders,
                            selectedId = selectedProviderId,
                            onSelect = { selectedProviderId = it }
                        )

                        OutlinedTextField(
                            value = notesInput,
                            onValueChange = { notesInput = it },
                            label = { Text("Notes (Optional)") },
                            placeholder = { Text("e.g. Loved the plot twist!") },
                            modifier = Modifier.fillMaxWidth().height(80.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkInputBackground,
                                unfocusedContainerColor = DarkInputBackground,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = DarkBorderOutline,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { flowStep = 0 },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Back")
                            }
                            Button(
                                onClick = {
                                    val duration = durationInput.toIntOrNull() ?: 0
                                    onLoggedFinished(duration, selectedProviderId, notesInput)
                                },
                                enabled = durationInput.isNotBlank(),
                                modifier = Modifier.weight(1f).testTag("btn_save_finish")
                            ) {
                                Text("Save logs")
                            }
                        }
                    }

                    2 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "Partial watch feedback for \"${item.title}\"",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = durationInput,
                            onValueChange = { durationInput = it.filter { char -> char.isDigit() } },
                            label = { Text("Minutes Watched") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().testTag("input_duration_partial"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkInputBackground,
                                unfocusedContainerColor = DarkInputBackground,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = DarkBorderOutline,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        Text("Which service did you watch this on?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        ProviderSelector(
                            allProviders = allProviders,
                            selectedId = selectedProviderId,
                            onSelect = { selectedProviderId = it }
                        )

                        OutlinedTextField(
                            value = notesInput,
                            onValueChange = { notesInput = it },
                            label = { Text("Session notes") },
                            placeholder = { Text("e.g. Watched first 30 mins") },
                            modifier = Modifier.fillMaxWidth().height(80.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkInputBackground,
                                unfocusedContainerColor = DarkInputBackground,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = DarkBorderOutline,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { flowStep = 0 },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Back")
                            }
                            Button(
                                onClick = {
                                    val duration = durationInput.toIntOrNull() ?: 0
                                    onLoggedPartial(duration, selectedProviderId, notesInput)
                                },
                                enabled = durationInput.isNotBlank(),
                                modifier = Modifier.weight(1f).testTag("btn_save_partial")
                            ) {
                                Text("Log session")
                            }
                        }
                    }

                    3 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "What did you watch instead?",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = otherTitleInput,
                            onValueChange = { otherTitleInput = it },
                            label = { Text("What did you watch?") },
                            placeholder = { Text("Movie or Show Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("input_other_title"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkInputBackground,
                                unfocusedContainerColor = DarkInputBackground,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = DarkBorderOutline,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        OutlinedTextField(
                            value = durationInput,
                            onValueChange = { durationInput = it.filter { char -> char.isDigit() } },
                            label = { Text("Duration (Minutes)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkInputBackground,
                                unfocusedContainerColor = DarkInputBackground,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = DarkBorderOutline,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        Text("Which service did you watch this on?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        ProviderSelector(
                            allProviders = allProviders,
                            selectedId = selectedProviderId,
                            onSelect = { selectedProviderId = it }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { flowStep = 0 },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Back")
                            }
                            Button(
                                onClick = {
                                    val duration = durationInput.toIntOrNull() ?: 0
                                    onLoggedSomethingElse(otherTitleInput.trim(), duration, selectedProviderId)
                                },
                                enabled = otherTitleInput.isNotBlank() && durationInput.isNotBlank(),
                                modifier = Modifier.weight(1f).testTag("btn_save_else")
                            ) {
                                Text("Log session")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProviderSelector(
    allProviders: List<StreamingProvider>,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    val activeList = remember(allProviders) { 
        allProviders.filter { it.isActive || it.costPerMonth == 0.0 } 
    }
    
    if (activeList.isEmpty()) {
        Text("No active platforms configured. Setting log as standard watch time.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            activeList.forEach { provider ->
                val isSelected = provider.id == selectedId
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .clickable { onSelect(provider.id) }
                        .testTag("select_prov_${provider.id}")
                ) {
                    Text(
                        text = provider.name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Service Detail & Deal Finder BottomSheet
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceDetailBottomSheet(
    provider: StreamingProvider,
    stats: ProviderUsageStats?,
    watchlistItems: List<MediaItem> = emptyList(),
    watchedItems: List<MediaItem> = emptyList(),
    onSelectMovie: (MediaItem) -> Unit = {},
    onWatchMovie: ((MediaItem) -> Unit)? = null,
    onMarkWatched: ((MediaItem) -> Unit)? = null,
    onToggleStarred: ((MediaItem) -> Unit)? = null,
    onUpdateProvider: (StreamingProvider) -> Unit,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var costInput by remember(provider) { mutableStateOf(provider.costPerMonth.toString()) }
    var planNameInput by remember(provider) { mutableStateOf(provider.planName ?: "") }
    var renewalDayInput by remember(provider) { mutableStateOf(provider.renewalDayOfMonth?.toString() ?: "") }
    var isActive by remember(provider) { mutableStateOf(provider.isActive) }
    var subscribedSince by remember(provider) { mutableStateOf(provider.subscribedSince) }
    var libraryTab by remember { mutableStateOf(0) } // 0: Watchlist, 1: Watched History
    var librarySearchQuery by remember { mutableStateOf("") }
    var isLibraryExpanded by remember { mutableStateOf(false) }
    var showTenureAndDeals by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = provider.name.take(2).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Column {
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isActive) "Active (Tracked in Streamwise)" else "Inactive / Paused (Tracked in Streamwise)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                    }
                }

                Switch(
                    checked = isActive,
                    onCheckedChange = { isActive = it }
                )
            }

            Text(
                text = "Flipping this switch updates your Streamwise rotation plan. To pause or cancel billing, open ${provider.name}'s account settings below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )

            if (provider.costPerMonth > 0.0) {
                OutlinedButton(
                    onClick = {
                        try {
                            uriHandler.openUri(
                                com.example.data.util.StreamingAppLauncher.getManageBillingUrl(provider.id, provider.name)
                            )
                        } catch (_: Exception) {}
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Manage / Pause Billing on ${provider.name} ↗", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Plan & Cost Section
            Text(
                text = "Plan & Billing Details",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = planNameInput,
                    onValueChange = { planNameInput = it },
                    label = { Text("Plan Tier") },
                    placeholder = { Text("Standard, Ad-Free...") },
                    modifier = Modifier.weight(1.2f),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = DarkInputBackground,
                        unfocusedContainerColor = DarkInputBackground,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = DarkBorderOutline,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )

                OutlinedTextField(
                    value = costInput,
                    onValueChange = { costInput = it },
                    label = { Text("Cost ($/mo)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(0.8f),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = DarkInputBackground,
                        unfocusedContainerColor = DarkInputBackground,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = DarkBorderOutline,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            OutlinedTextField(
                value = renewalDayInput,
                onValueChange = { renewalDayInput = it },
                label = { Text("Billing Renewal Day (1 - 31)") },
                placeholder = { Text("e.g. 15") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = DarkInputBackground,
                    unfocusedContainerColor = DarkInputBackground,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = DarkBorderOutline,
                    cursorColor = MaterialTheme.colorScheme.primary
                )
            )

            // Service Library Section: Watchlist & Watched History with Search, Filter & Quick Actions
            val availableWatchlist = remember(watchlistItems, provider.id) {
                watchlistItems.filter { it.providersList.any { p -> p.equals(provider.id, ignoreCase = true) } }
            }
            val priorityWatchlistCount = remember(availableWatchlist) {
                availableWatchlist.count { it.isStarred }
            }
            var filterPrioritiesOnly by remember { mutableStateOf(false) }

            val availableWatched = remember(watchedItems, provider.id) {
                watchedItems.filter {
                    it.providersList.any { p -> p.equals(provider.id, ignoreCase = true) }
                }
            }

            val currentLibraryList = remember(libraryTab, availableWatchlist, availableWatched, filterPrioritiesOnly) {
                if (libraryTab == 0) {
                    if (filterPrioritiesOnly) availableWatchlist.filter { it.isStarred } else availableWatchlist
                } else availableWatched
            }
            val filteredLibraryList = remember(currentLibraryList, librarySearchQuery) {
                if (librarySearchQuery.isBlank()) currentLibraryList
                else currentLibraryList.filter {
                    it.title.contains(librarySearchQuery, ignoreCase = true) ||
                    it.genres?.contains(librarySearchQuery, ignoreCase = true) == true
                }
            }
            val displayedTitles = if (isLibraryExpanded || librarySearchQuery.isNotBlank()) {
                filteredLibraryList
            } else {
                filteredLibraryList.take(10)
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header & Library Tabs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(text = "🎬", fontSize = 16.sp)
                            Text(
                                text = "Library on ${provider.name}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "${currentLibraryList.size} Titles",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    // Segmented Tabs: Watchlist vs Watched
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (libraryTab == 0) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { libraryTab = 0 }
                        ) {
                            Text(
                                text = "Watchlist (${availableWatchlist.size})",
                                fontSize = 11.sp,
                                fontWeight = if (libraryTab == 0) FontWeight.Bold else FontWeight.Medium,
                                color = if (libraryTab == 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (libraryTab == 1) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { libraryTab = 1 }
                        ) {
                            Text(
                                text = "Watched (${availableWatched.size})",
                                fontSize = 11.sp,
                                fontWeight = if (libraryTab == 1) FontWeight.Bold else FontWeight.Medium,
                                color = if (libraryTab == 1) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    }

                    // Optional Priority Filter Chip
                    if (libraryTab == 0 && priorityWatchlistCount > 0) {
                        FilterChip(
                            selected = filterPrioritiesOnly,
                            onClick = { filterPrioritiesOnly = !filterPrioritiesOnly },
                            label = {
                                Text(
                                    "⭐ Priorities Only ($priorityWatchlistCount)",
                                    fontSize = 11.sp,
                                    fontWeight = if (filterPrioritiesOnly) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            leadingIcon = if (filterPrioritiesOnly) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFFFFD700).copy(alpha = 0.25f),
                                selectedLabelColor = Color(0xFFFFD700)
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = filterPrioritiesOnly,
                                borderColor = if (filterPrioritiesOnly) Color(0xFFFFD700) else MaterialTheme.colorScheme.outlineVariant
                            )
                        )
                    }

                    // Search input for service titles
                    if (currentLibraryList.isNotEmpty()) {
                        OutlinedTextField(
                            value = librarySearchQuery,
                            onValueChange = { librarySearchQuery = it },
                            placeholder = { Text("Filter ${provider.name} titles...", fontSize = 12.sp) },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            trailingIcon = {
                                if (librarySearchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { librarySearchQuery = "" },
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(14.dp))
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            textStyle = MaterialTheme.typography.bodySmall,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkInputBackground,
                                unfocusedContainerColor = DarkInputBackground,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = DarkBorderOutline,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }

                    if (filteredLibraryList.isEmpty()) {
                        Text(
                            text = if (librarySearchQuery.isNotBlank()) {
                                "No titles matching \"$librarySearchQuery\" found on ${provider.name}."
                            } else if (libraryTab == 0) {
                                "No movies currently on your watchlist are available to stream on ${provider.name}."
                            } else {
                                "No watched movies logged from ${provider.name} yet."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        displayedTitles.forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectMovie(item) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (!item.imageUrl.isNullOrBlank()) {
                                            coil.compose.AsyncImage(
                                                model = item.imageUrl,
                                                contentDescription = item.title,
                                                modifier = Modifier
                                                    .size(width = 28.dp, height = 40.dp)
                                                    .clip(RoundedCornerShape(4.dp)),
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val releaseYear = item.releaseYear ?: WatchedAnalyticsCalculator.extractReleaseYear(item)
                                            val genreSnippet = item.genres?.split(",")?.firstOrNull()?.trim()
                                            val metaStr = listOfNotNull(
                                                if (releaseYear != null && releaseYear > 0) "$releaseYear" else null,
                                                genreSnippet
                                            ).joinToString(" • ")
                                            if (metaStr.isNotEmpty()) {
                                                Text(
                                                    text = metaStr,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.outline,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        val rating = item.rating ?: WatchedAnalyticsCalculator.extractRating(item)
                                        if (rating != null && rating > 0.0) {
                                            Text(
                                                text = "★ ${String.format(Locale.US, "%.1f", rating)}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(end = 4.dp)
                                            )
                                        }

                                        if (onToggleStarred != null && libraryTab == 0) {
                                            IconButton(
                                                onClick = { onToggleStarred(item) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (item.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                                    contentDescription = if (item.isStarred) "Unstar priority" else "Mark priority",
                                                    tint = if (item.isStarred) Color(0xFFFFD700) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }

                                        if (onWatchMovie != null) {
                                            IconButton(
                                                onClick = { onWatchMovie(item) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = "Stream on ${provider.name}",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }

                                        if (libraryTab == 0 && onMarkWatched != null) {
                                            IconButton(
                                                onClick = { onMarkWatched(item) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Mark as Watched",
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredLibraryList.size > 10 && librarySearchQuery.isBlank()) {
                            TextButton(
                                onClick = { isLibraryExpanded = !isLibraryExpanded },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isLibraryExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isLibraryExpanded) "Show Less" else "Show All ${filteredLibraryList.size} Titles",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible Drawer: Subscription Tenure, Value Metrics & Live Deal Finder
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showTenureAndDeals = !showTenureAndDeals },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "More: Tenure, ROI & Deal Finder",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (showTenureAndDeals) "Tap to collapse optional tracking & promo finders"
                                else "Track subscription start date, cost/hour, and active deals",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        Icon(
                            imageVector = if (showTenureAndDeals) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (showTenureAndDeals) "Collapse" else "Expand",
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }

                    if (showTenureAndDeals) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        val now = System.currentTimeMillis()
                        val tenureDays = if (subscribedSince != null && subscribedSince!! > 0) {
                            ((now - subscribedSince!!) / (1000L * 60 * 60 * 24)).coerceAtLeast(0)
                        } else 0L
                        val tenureMonths = tenureDays / 30

                        val tenureString = if (subscribedSince != null && subscribedSince!! > 0) {
                            val dateFormatted = SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(subscribedSince!!))
                            if (tenureMonths > 0) "$tenureMonths months ($tenureDays days) • Since $dateFormatted"
                            else "$tenureDays days • Since $dateFormatted"
                        } else "Not specified"

                        Text(
                            text = "Subscription Tenure: $tenureString",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val presets = listOf(
                                "This Month" to 15L,
                                "3 Mos" to 90L,
                                "6 Mos" to 180L,
                                "1 Year" to 365L,
                                "2+ Years" to 730L
                            )
                            presets.forEach { (label, daysAgo) ->
                                AssistChip(
                                    onClick = {
                                        subscribedSince = now - (daysAgo * 24 * 60 * 60 * 1000L)
                                    },
                                    label = { Text(label, fontSize = 11.sp) }
                                )
                            }
                        }

                        if (stats != null) {
                            val cost = costInput.toDoubleOrNull() ?: provider.costPerMonth
                            val hours = stats.totalHours.toDouble()
                            val roiPerHr = if (hours > 0.0) cost / hours else cost

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Hours Watched", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                    Text(String.format(Locale.US, "%.1f hrs", hours), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                }
                                Column {
                                    Text("Minutes Streamed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                    Text("${stats.totalMinutes} min", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                }
                                Column {
                                    Text("Cost / Hour", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                    Text(
                                        text = String.format(Locale.US, "$%.2f/hr", roiPerHr),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (roiPerHr <= 2.50) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.LocalOffer, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Live Deal Finder & Aggregators",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val cleanSearchQuery = provider.name.replace("+", " Plus")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val url = "https://thestreamable.com/?s=" + java.net.URLEncoder.encode("$cleanSearchQuery deal", "UTF-8")
                                    uriHandler.openUri(url)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("The Streamable Deals ↗", fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    val url = "https://slickdeals.net/newsearch.php?q=" + java.net.URLEncoder.encode("$cleanSearchQuery deal", "UTF-8")
                                    uriHandler.openUri(url)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Slickdeals ↗", fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    val url = "https://www.doctorofcredit.com/?s=" + java.net.URLEncoder.encode("$cleanSearchQuery deal", "UTF-8")
                                    uriHandler.openUri(url)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Doctor of Credit ↗", fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    val url = "https://www.google.com/search?q=" + java.net.URLEncoder.encode("$cleanSearchQuery streaming promo discounts deals", "UTF-8")
                                    uriHandler.openUri(url)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Google Deals ↗", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Save & Close Button
            Button(
                onClick = {
                    val parsedCost = costInput.toDoubleOrNull() ?: provider.costPerMonth
                    val parsedRenewalDay = renewalDayInput.toIntOrNull()?.coerceIn(1, 31)
                    val updated = provider.copy(
                        costPerMonth = parsedCost,
                        isActive = isActive,
                        planName = planNameInput.trim().ifEmpty { null },
                        renewalDayOfMonth = parsedRenewalDay,
                        subscribedSince = subscribedSince
                    )
                    onUpdateProvider(updated)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Service Changes")
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Letterboxd Live RSS Sync Dialog
// ==========================================
@Composable
fun LetterboxdSyncDialog(
    isSyncing: Boolean,
    result: LetterboxdSyncResult?,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isSyncing) onDismiss() },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.RssFeed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Letterboxd Live RSS Sync", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isSyncing) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(36.dp))
                        Text(
                            "Pulling live RSS feed from letterboxd.com...",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            "Parsing diary entries, ratings, and watch dates",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.Center
                        )
                    }
                } else if (result != null) {
                    if (result.errorMessage != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Sync Error: ${result.errorMessage}",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                "Sync Complete!",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Text(
                            text = "Found ${result.totalFetched} items in RSS feed. Added ${result.newlyImportedCount} new movies to your Watched Diary.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Note: Letterboxd's live RSS feed only includes your 50 most recent diary entries. To import your full lifetime history & watchlist, use Import File (ZIP/CSV) in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )

                        if (result.newlyImportedItems.isNotEmpty()) {
                            Text(
                                "Newly Imported Diary Entries:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            ) {
                                LazyColumn(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(result.newlyImportedItems) { item ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (item.rating != null) {
                                                Text(
                                                    text = "★ ${String.format(Locale.US, "%.1f", item.rating / 2.0)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                "Your Watched Diary is already completely up to date with your Letterboxd diary!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                enabled = !isSyncing
            ) {
                Text("Done")
            }
        }
    )
}

// ==========================================
// COMPOSABLE: HTML Asset Viewer Dialog (User Guide & Changelog)
// ==========================================
@Composable
fun HtmlAssetViewerDialog(
    title: String,
    assetFileName: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }
        },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(480.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            webViewClient = WebViewClient()
                            loadUrl("file:///android_asset/$assetFileName")
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

// ==========================================
// COMPOSABLE: Onboarding Dialog (First-Launch 3-Step Wizard)
// ==========================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingDialog(
    allProviders: List<StreamingProvider>,
    onProviderToggle: (String, Boolean) -> Unit,
    userName: String,
    onSaveUserName: (String) -> Unit,
    letterboxdUsername: String,
    onSaveLetterboxdUsername: (String) -> Unit,
    tmdbApiKey: String,
    onSaveTmdbApiKey: (String) -> Unit,
    onSyncLetterboxdLive: () -> Unit,
    onPickLetterboxdFile: (() -> Unit)? = null,
    onPinStarterPlaylists: (Set<String>) -> Unit = {},
    onComplete: () -> Unit
) {
    var step by remember { mutableStateOf(1) } // 1: Welcome & Name, 2: Letterboxd or Podcasts, 3: Active Subscriptions
    var nameInput by remember(userName) { mutableStateOf(userName) }
    var lbInput by remember(letterboxdUsername) { mutableStateOf(letterboxdUsername) }
    var selectedStarterLists by remember { mutableStateOf(setOf("the_rewatchables", "nineties_thrillers_heists")) }

    val starterPacks = remember {
        listOf(
            "the_rewatchables" to "🍿 The Rewatchables",
            "the_big_picture" to "🎬 The Big Picture",
            "blank_check" to "🎟️ Blank Check",
            "nineties_thrillers_heists" to "🔥 90s Comfort Thrillers",
            "midnight_cult_horror" to "🌙 Late-Night Cult Horror",
            "criterion_essentials" to "🎞️ Criterion Essentials"
        )
    }

    AlertDialog(
        onDismissRequest = onComplete,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when (step) {
                        1 -> "Welcome to Streamwise 🍿"
                        2 -> "Bring Your Movie Taste 🎙️"
                        3 -> "What Do You Pay For? 📺"
                        else -> "Streamwise Setup"
                    },
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                ) {
                    Text(
                        "Step $step of 3",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (step) {
                    1 -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Pick tonight's movie & stop overpaying for streaming",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "• Tonight's Pick: Only see movies from your lists streaming right now on your active services.\n" +
                                    "• Zero-Math Swaps: See which subscription has the most movies waiting—and which to pause next month.\n" +
                                    "• Private & Free: Everything stays on your device with zero accounts or paywalls.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("What should we call you?", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = nameInput,
                                onValueChange = { nameInput = it },
                                placeholder = { Text("e.g. Danny") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = DarkInputBackground,
                                    unfocusedContainerColor = DarkInputBackground,
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = DarkBorderOutline
                                )
                            )
                        }
                    }

                    2 -> {
                        // Letterboxd username (optional, 1-step)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.RssFeed, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Text("On Letterboxd? (Optional)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    "Live RSS sync pulls your 50 most recent diary entries automatically. For your full lifetime history & watchlist, import your Letterboxd export ZIP/CSV below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                                OutlinedTextField(
                                    value = lbInput,
                                    onValueChange = { lbInput = it },
                                    label = { Text("Letterboxd Username") },
                                    placeholder = { Text("e.g. your_username") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = DarkInputBackground,
                                        unfocusedContainerColor = DarkInputBackground,
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = DarkBorderOutline
                                    )
                                )
                                if (onPickLetterboxdFile != null) {
                                    OutlinedButton(
                                        onClick = onPickLetterboxdFile,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Import Full Letterboxd ZIP / CSV", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        // Podcast & Mood Starter Packs (instant value without Letterboxd or API keys!)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Pin Starter Playlists & Podcasts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "Tap any podcast or vibe to pin its streamable picks right to your Tonight screen.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    starterPacks.forEach { (id, label) ->
                                        val picked = selectedStarterLists.contains(id)
                                        FilterChip(
                                            selected = picked,
                                            onClick = {
                                                selectedStarterLists = if (picked) selectedStarterLists - id else selectedStarterLists + id
                                            },
                                            label = { Text(label, fontSize = 11.sp, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        Text(
                            "Pick the streaming apps you currently pay for. Streamwise uses this to filter Tonight's Picks and suggest next month's money-saving swap.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )

                        allProviders.forEach { provider ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(provider.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            if (provider.costPerMonth > 0) "$${String.format(Locale.US, "%.2f", provider.costPerMonth)}/mo" else "Free",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                    Switch(
                                        checked = provider.isActive,
                                        onCheckedChange = { onProviderToggle(provider.id, it) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                1 -> {
                    Button(
                        onClick = {
                            if (nameInput.isNotBlank()) onSaveUserName(nameInput)
                            step = 2
                        }
                    ) {
                        Text("Next →")
                    }
                }
                2 -> {
                    Button(
                        onClick = {
                            if (lbInput.isNotBlank()) {
                                onSaveLetterboxdUsername(lbInput)
                                onSyncLetterboxdLive()
                            }
                            if (selectedStarterLists.isNotEmpty()) {
                                onPinStarterPlaylists(selectedStarterLists)
                            }
                            step = 3
                        }
                    ) {
                        Text("Next: Pick Services →")
                    }
                }
                3 -> {
                    Button(onClick = onComplete) {
                        Text("🍿 See Tonight's Picks")
                    }
                }
            }
        },
        dismissButton = {
            if (step > 1) {
                OutlinedButton(onClick = { step -= 1 }) {
                    Text("← Back")
                }
            } else {
                TextButton(onClick = onComplete) {
                    Text("Skip")
                }
            }
        }
    )
}

// ==========================================
// COMPOSABLE: Post-Update What's New Dialog
// ==========================================
@Composable
fun WhatsNewDialog(
    onOpenArchitectureAtlas: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("What's New in v${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Bold)
                    Text(
                        "Clickable Filmographies, Cast Ages & Dual Variants",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("1. 🎬 Deep-Clickable Directors & Body-of-Work %", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Tap any director or actor in Library → Stats to open their full filmography (Watched X of Y · Z%) and spot unseen gems instantly.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("2. 🃏 3-Card Tonight Deal & 👥 2-Player Couch Vote", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Compare Classic Spin vs. 3-Card Deal + Pass-the-Phone Couch Vote right on Tonight—plus 🎂 Cast & Age fixes on Explore.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("3. 📅 1-Tap Swap Calendar & Share / Plus", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Add a 48-hour subscription pause reminder directly to your calendar from My Subs and compare Open Indie Patron vs. StreamWise Plus.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Got It")
            }
        }
    )
}

// ==========================================
// COMPOSABLE: Settings Dialog (4-Tab Unified Hub)
// ==========================================
@Composable
fun SettingsDialog(
    allProviders: List<StreamingProvider>,
    onProviderToggle: (String, Boolean) -> Unit,
    letterboxdUsername: String,
    onSaveLetterboxdUsername: (String) -> Unit,
    userName: String,
    onSaveUserName: (String) -> Unit,
    onSyncLetterboxdLive: () -> Unit,
    onOpenUserGuide: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenArchitectureAtlas: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    updateStatus: UpdateStatus,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstallUpdate: (String) -> Unit,
    onResetUpdateStatus: () -> Unit,
    tmdbApiKey: String,
    onSaveTmdbApiKey: (String) -> Unit,
    geminiApiKey: String,
    onSaveGeminiApiKey: (String) -> Unit,
    watchmodeApiKey: String,
    onSaveWatchmodeApiKey: (String) -> Unit,
    ollamaHost: String,
    onSaveOllamaHost: (String) -> Unit,
    meshPrimaryHost: String = "",
    onSaveMeshPrimaryHost: (String) -> Unit = {},
    meshSecondaryHost: String = "",
    onSaveMeshSecondaryHost: (String) -> Unit = {},
    meshPrimaryStatus: com.example.data.remote.MeshNodeStatus? = null,
    meshSecondaryStatus: com.example.data.remote.MeshNodeStatus? = null,
    isProbingMesh: Boolean = false,
    onProbeMesh: () -> Unit = {},
    githubToken: String,
    onSaveGithubToken: (String) -> Unit,
    googleSheetWebhookUrl: String = "",
    onSaveGoogleSheetWebhookUrl: (String) -> Unit = {},
    isSyncingToSheet: Boolean = false,
    onSyncLetterboxdToSheet: () -> Unit = {},
    isSyncingPodcasts: Boolean = false,
    onSyncPodcastRecs: () -> Unit = {},
    enableBetaFeedback: Boolean = true,
    onToggleBetaFeedback: (Boolean) -> Unit = {},
    onPickLetterboxdFile: () -> Unit = {},
    onExportLetterboxdCsv: () -> Unit = {},
    isBackfillingTmdb: Boolean = false,
    backfillProgress: String = "",
    onBackfillTmdb: () -> Unit = {},
    onRestartOnboarding: () -> Unit = {},
    onReopenVariants: () -> Unit = {},
    isDeveloperMode: Boolean = false,
    onSetDeveloperMode: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    var activeSubTab by remember { mutableStateOf(0) } // 0: Profile, 1: Services, 2: About, 3: Developer (hidden until unlocked)
    var versionTapCount by remember { mutableStateOf(0) }
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(isDeveloperMode) {
        if (!isDeveloperMode && activeSubTab == 3) {
            activeSubTab = 2
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Settings", fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close Settings")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
            ) {
                ScrollableTabRow(
                    selectedTabIndex = activeSubTab.coerceAtMost(if (isDeveloperMode) 3 else 2),
                    containerColor = Color.Transparent,
                    edgePadding = 0.dp,
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Tab(
                        selected = activeSubTab == 0,
                        onClick = { activeSubTab = 0 },
                        text = { Text("Profile", fontSize = 12.sp, maxLines = 1) }
                    )
                    Tab(
                        selected = activeSubTab == 1,
                        onClick = { activeSubTab = 1 },
                        text = { Text("Services", fontSize = 12.sp, maxLines = 1) }
                    )
                    Tab(
                        selected = activeSubTab == 2,
                        onClick = { activeSubTab = 2 },
                        text = { Text("About", fontSize = 12.sp, maxLines = 1) }
                    )
                    if (isDeveloperMode) {
                        Tab(
                            selected = activeSubTab == 3,
                            onClick = { activeSubTab = 3 },
                            text = { Text("Developer", fontSize = 12.sp, maxLines = 1) }
                        )
                    }
                }

                when (activeSubTab) {
                    // TAB 0: PROFILE & LETTERBOXD
                    0 -> {
                        var nameInput by remember(userName) { mutableStateOf(userName) }
                        var lbInput by remember(letterboxdUsername) { mutableStateOf(letterboxdUsername) }
                        var showFileTools by remember { mutableStateOf(false) }
                        val scrollState = rememberScrollState()

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                        ) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Display Name", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = nameInput,
                                        onValueChange = { nameInput = it },
                                        label = { Text("Your Name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = DarkInputBackground,
                                            unfocusedContainerColor = DarkInputBackground,
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = DarkBorderOutline,
                                            cursorColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                    Button(
                                        onClick = { onSaveUserName(nameInput) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("Save Name", fontSize = 12.sp)
                                    }
                                }
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Letterboxd Sync", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                        if (lbInput.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                            ) {
                                                Text(
                                                    "@$lbInput",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        "Live RSS sync pulls your 50 most recent diary entries. For your full lifetime history & watchlist, use Import File (ZIP/CSV) below.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline
                                    )

                                    OutlinedTextField(
                                        value = lbInput,
                                        onValueChange = { lbInput = it },
                                        label = { Text("Letterboxd Username") },
                                        placeholder = { Text("e.g. your_username") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = DarkInputBackground,
                                            unfocusedContainerColor = DarkInputBackground,
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = DarkBorderOutline,
                                            cursorColor = MaterialTheme.colorScheme.primary
                                        )
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { onSaveLetterboxdUsername(lbInput) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Save", fontSize = 12.sp)
                                        }

                                        FilledTonalButton(
                                            onClick = onSyncLetterboxdLive,
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Sync Now", fontSize = 12.sp)
                                        }
                                    }

                                    // Collapsible CSV/ZIP power-user import/export
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showFileTools = !showFileTools }
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Import Full History (ZIP / CSV) & Export",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Icon(
                                            imageVector = if (showFileTools) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    if (showFileTools) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilledTonalButton(
                                                onClick = onPickLetterboxdFile,
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Import File", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                            FilledTonalButton(
                                                onClick = onExportLetterboxdCsv,
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Export File", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        val user = lbInput.trim()
                                        OutlinedButton(
                                            onClick = {
                                                try {
                                                    val url = if (user.isNotBlank()) "https://letterboxd.com/$user/watchlist/export/" else "https://letterboxd.com/settings/data/"
                                                    uriHandler.openUri(url)
                                                } catch (_: Exception) {}
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Download Full Watchlist from Letterboxd ↗", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // TAB 1: STREAMING SERVICES
                    1 -> {
                        val scrollState = rememberScrollState()
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                        ) {
                            Text(
                                "My Streaming Services (${allProviders.count { it.isActive }} active)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Turn on the services you currently pay for so Tonight's Pick and My Subs stay accurate.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                            Spacer(modifier = Modifier.height(4.dp))

                            allProviders.forEach { provider ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = provider.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = if (provider.costPerMonth > 0) "$${String.format(Locale.US, "%.2f", provider.costPerMonth)}/mo" + (provider.planName?.let { " • $it" } ?: "") else "Free",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                        Switch(
                                            checked = provider.isActive,
                                            onCheckedChange = { onProviderToggle(provider.id, it) },
                                            modifier = Modifier.testTag("dialog_switch_${provider.id}")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // TAB 2: ABOUT, GUIDES & UPDATES (5x version tap unlocks Developer Mode!)
                    2 -> {
                        val scrollState = rememberScrollState()
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                        ) {
                            // App Version + Hidden 5-Tap Developer Mode Trigger
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        versionTapCount++
                                        if (versionTapCount >= 5) {
                                            versionTapCount = 0
                                            val next = !isDeveloperMode
                                            onSetDeveloperMode(next)
                                            if (next) activeSubTab = 3
                                        }
                                    },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text("Streamwise", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                if (versionTapCount in 2..4)
                                                    "Version ${BuildConfig.VERSION_NAME} · ${5 - versionTapCount} more taps for Developer Mode"
                                                else
                                                    "Version ${BuildConfig.VERSION_NAME}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                        Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                            Text("v${BuildConfig.VERSION_NAME}", modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onPrimary)
                                        }
                                    }

                                    when (updateStatus) {
                                        is UpdateStatus.Checking -> {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                Text("Checking for updates...", style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                        is UpdateStatus.UpdateAvailable -> {
                                            Text("New update ready: ${updateStatus.tagName}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            Button(
                                                onClick = { onDownloadAndInstallUpdate(updateStatus.apkDownloadUrl) },
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Download & Install Update", fontSize = 12.sp)
                                            }
                                        }
                                        is UpdateStatus.Downloading -> {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text("Downloading update: ${updateStatus.progressPercent}%", style = MaterialTheme.typography.labelSmall)
                                                LinearProgressIndicator(progress = { updateStatus.progressPercent / 100f }, modifier = Modifier.fillMaxWidth())
                                            }
                                        }
                                        is UpdateStatus.ReadyToInstall -> {
                                            Text("Download complete! Opening installer...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                        is UpdateStatus.UpToDate -> {
                                            Text("✓ You're on the latest version.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                        is UpdateStatus.Error -> {
                                            Text("Couldn't check for updates right now.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                        }
                                        UpdateStatus.Idle -> {}
                                    }

                                    Button(
                                        onClick = onCheckForUpdates,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Check for Updates", fontSize = 12.sp)
                                    }
                                }
                            }

                            // Replay App Tour + What's New + User Guide
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Guides & App Tour", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    val tvPreviewContext = LocalContext.current
                                    FilledTonalButton(
                                        onClick = {
                                            val tvIntent = android.content.Intent(tvPreviewContext, com.example.TvCompanionActivity::class.java)
                                            tvPreviewContext.startActivity(tvIntent)
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("preview_tv_couch_mode_btn"),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("📺 Preview TV Couch Mode", fontSize = 12.sp)
                                    }
                                    Text(
                                        "Browser Couch Mode (streamwise-tv.html) runs in any Smart TV browser with zero install; installing this APK on Google TV/Fire TV opens Netflix, Max, Prime & Hulu apps directly.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        fontSize = 11.sp
                                    )
                                    OutlinedButton(
                                        onClick = onReopenVariants,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("🧪 Re-open Variant Switchers", fontSize = 12.sp)
                                    }
                                    FilledTonalButton(
                                        onClick = onRestartOnboarding,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("✨ Replay App Tour", fontSize = 12.sp)
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = onOpenWhatsNew,
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("What's New", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = onOpenUserGuide,
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("User Guide", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }

                            // Beta Feedback Toggle (Plain English)
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(
                                            "Enable Beta Feedback",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "Show a quick feedback button on screen to report bugs or suggest ideas.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                    Switch(
                                        checked = enableBetaFeedback,
                                        onCheckedChange = onToggleBetaFeedback,
                                        modifier = Modifier.testTag("enable_feedback_switch")
                                    )
                                }
                            }
                        }
                    }

                    // TAB 3: DEVELOPER TOOLS (Hidden until 5x version tap!)
                    3 -> {
                        var tmdbInput by remember(tmdbApiKey) { mutableStateOf(tmdbApiKey) }
                        var geminiInput by remember(geminiApiKey) { mutableStateOf(geminiApiKey) }
                        var wmInput by remember(watchmodeApiKey) { mutableStateOf(watchmodeApiKey) }
                        var hostInput by remember(ollamaHost) { mutableStateOf(ollamaHost) }
                        var primaryHostInput by remember(meshPrimaryHost) { mutableStateOf(meshPrimaryHost) }
                        var secondaryHostInput by remember(meshSecondaryHost) { mutableStateOf(meshSecondaryHost) }
                        var tokenInput by remember(githubToken) { mutableStateOf(githubToken) }
                        var sheetWebhookInput by remember(googleSheetWebhookUrl) { mutableStateOf(googleSheetWebhookUrl) }
                        var showTmdb by remember { mutableStateOf(false) }
                        var showGemini by remember { mutableStateOf(false) }
                        var showWm by remember { mutableStateOf(false) }
                        var showToken by remember { mutableStateOf(false) }
                        val scrollState = rememberScrollState()

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                        ) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Developer Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("Build ${BuildConfig.VERSION_CODE} · Unlocks API keys, Mesh & Jules", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                                    }
                                    Switch(
                                        checked = isDeveloperMode,
                                        onCheckedChange = { onSetDeveloperMode(it) }
                                    )
                                }
                            }

                            // TMDB API & Backfill
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("TMDB API & Metadata Backfill", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = tmdbInput,
                                        onValueChange = { tmdbInput = it },
                                        label = { Text("TMDB API Key") },
                                        singleLine = true,
                                        visualTransformation = if (showTmdb) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showTmdb = !showTmdb }) {
                                                Icon(imageVector = if (showTmdb) Icons.Default.Clear else Icons.Default.Search, contentDescription = null)
                                            }
                                        },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                            focusedContainerColor = DarkInputBackground,
                                            unfocusedContainerColor = DarkInputBackground
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(onClick = { onSaveTmdbApiKey(tmdbInput) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                                        Text("Save TMDB Key", fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = onBackfillTmdb,
                                        enabled = !isBackfillingTmdb && tmdbApiKey.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            if (isBackfillingTmdb) backfillProgress.ifBlank { "Backfilling TMDB IDs..." } else "Backfill TMDB IDs & Deduplicate",
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }

                            // Gemini API
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Gemini AI Key", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = geminiInput,
                                        onValueChange = { geminiInput = it },
                                        label = { Text("Gemini API Key") },
                                        singleLine = true,
                                        visualTransformation = if (showGemini) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showGemini = !showGemini }) {
                                                Icon(imageVector = if (showGemini) Icons.Default.Clear else Icons.Default.Search, contentDescription = null)
                                            }
                                        },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                            focusedContainerColor = DarkInputBackground,
                                            unfocusedContainerColor = DarkInputBackground
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(onClick = { onSaveGeminiApiKey(geminiInput) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                                        Text("Save Gemini Key", fontSize = 12.sp)
                                    }
                                }
                            }

                            // Watchmode + Google Sheets + AI Mesh + GitHub PAT + Atlas
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Watchmode, Sheet Webhook & Mesh", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = wmInput,
                                        onValueChange = { wmInput = it },
                                        label = { Text("Watchmode Key") },
                                        singleLine = true,
                                        visualTransformation = if (showWm) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showWm = !showWm }) {
                                                Icon(imageVector = if (showWm) Icons.Default.Clear else Icons.Default.Search, contentDescription = null)
                                            }
                                        },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = DarkInputBackground,
                                            unfocusedContainerColor = DarkInputBackground
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(onClick = { onSaveWatchmodeApiKey(wmInput) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                                        Text("Save Watchmode Key", fontSize = 12.sp)
                                    }

                                    OutlinedTextField(
                                        value = sheetWebhookInput,
                                        onValueChange = { sheetWebhookInput = it },
                                        label = { Text("Apps Script Webhook URL") },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = DarkInputBackground,
                                            unfocusedContainerColor = DarkInputBackground
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { onSaveGoogleSheetWebhookUrl(sheetWebhookInput) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                                            Text("Save URL", fontSize = 11.sp)
                                        }
                                        FilledTonalButton(onClick = onSyncLetterboxdToSheet, enabled = !isSyncingToSheet && sheetWebhookInput.isNotBlank(), modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                                            Text("Sync Sheet", fontSize = 11.sp)
                                        }
                                    }
                                    FilledTonalButton(onClick = onSyncPodcastRecs, enabled = !isSyncingPodcasts && sheetWebhookInput.isNotBlank(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                                        Text("🎙️ Sync Podcast Sheet Recs", fontSize = 11.sp)
                                    }

                                    OutlinedTextField(
                                        value = primaryHostInput,
                                        onValueChange = { primaryHostInput = it },
                                        label = { Text("Ollama / Mesh Primary Host") },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = DarkInputBackground, unfocusedContainerColor = DarkInputBackground),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = secondaryHostInput,
                                        onValueChange = { secondaryHostInput = it },
                                        label = { Text("Mesh Secondary Host") },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = DarkInputBackground, unfocusedContainerColor = DarkInputBackground),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                onSaveMeshPrimaryHost(primaryHostInput)
                                                onSaveMeshSecondaryHost(secondaryHostInput)
                                                onSaveOllamaHost(primaryHostInput)
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) { Text("Save Mesh", fontSize = 11.sp) }
                                        OutlinedButton(onClick = onProbeMesh, enabled = !isProbingMesh, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                                            Text(if (isProbingMesh) "Probing..." else "Test Mesh", fontSize = 11.sp)
                                        }
                                    }

                                    OutlinedTextField(
                                        value = tokenInput,
                                        onValueChange = { tokenInput = it },
                                        label = { Text("GitHub Token (PAT)") },
                                        singleLine = true,
                                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showToken = !showToken }) {
                                                Icon(imageVector = if (showToken) Icons.Default.Clear else Icons.Default.Search, contentDescription = null)
                                            }
                                        },
                                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = DarkInputBackground, unfocusedContainerColor = DarkInputBackground),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(onClick = { onSaveGithubToken(tokenInput) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                                        Text("Save GitHub Token", fontSize = 12.sp)
                                    }

                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = onOpenArchitectureAtlas, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                                            Text("📐 Architecture Atlas", fontSize = 11.sp)
                                        }
                                        OutlinedButton(onClick = onOpenChangelog, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                                            Text("Full Changelog", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {}
    )
}


// ==========================================
// COMPOSABLE: Synthesized Movie Insights
// ==========================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SynthesizedMovieInsights(
    trivia: String,
    movieTitle: String,
    onDiscussInExplore: ((String) -> Unit)? = null
) {
    val lines = remember(trivia) { trivia.lines() }
    
    val focusTopics = remember(trivia) { mutableListOf<String>() }
    val featuredCast = remember(trivia) { mutableListOf<String>() }
    var synthesisDate: String? by remember(trivia) { mutableStateOf(null) }
    val insightCards = remember(trivia) { mutableListOf<Pair<String, String>>() }

    LaunchedEffect(trivia) {
        var inYaml = false
        var afterYaml = false

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed == "---") {
                if (!inYaml && !afterYaml) {
                    inYaml = true
                } else if (inYaml) {
                    inYaml = false
                    afterYaml = true
                }
                continue
            }

            if (inYaml) {
                if (trimmed.startsWith("focus_topics:")) {
                    val value = trimmed.removePrefix("focus_topics:").trim().trim('"', '\'')
                    focusTopics.addAll(value.split(",").map { it.trim() }.filter { it.isNotEmpty() })
                } else if (trimmed.startsWith("featured_cast:")) {
                    val value = trimmed.removePrefix("featured_cast:").trim().trim('"', '\'')
                    featuredCast.addAll(value.split(",").map { it.trim() }.filter { it.isNotEmpty() })
                } else if (trimmed.startsWith("agent_synthesis_date:")) {
                    synthesisDate = trimmed.removePrefix("agent_synthesis_date:").trim().trim('"', '\'')
                }
            } else {
                if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                    val bullet = trimmed.substring(2).trim()
                    if (bullet.contains(":")) {
                        val split = bullet.split(":", limit = 2)
                        insightCards.add(split[0].trim() to split[1].trim())
                    } else {
                        insightCards.add("Key Insight" to bullet)
                    }
                } else if (!trimmed.startsWith("#") && trimmed.isNotBlank() && !trimmed.startsWith("---")) {
                    if (insightCards.isEmpty() && focusTopics.isEmpty()) {
                        insightCards.add("Cinephile Overview" to trimmed)
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "AGENTIC RESEARCH STRATEGY",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = if (!synthesisDate.isNullOrBlank()) "Curated by AI Companion • $synthesisDate" else "Synthesized by AI Companion",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }

        // Focus Topics & Mood
        if (focusTopics.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "THEMES & CINEMATIC MOOD",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.outline
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    focusTopics.forEach { topic ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                        ) {
                            Text(
                                text = topic,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Featured Cast & Talent
        if (featuredCast.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "FEATURED CAST & TALENT",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.outline
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    featuredCast.forEach { castMember ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = castMember,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sectioned Insight Cards
        if (insightCards.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                insightCards.forEach { (heading, body) ->
                    val icon = when {
                        heading.contains("Cultural", ignoreCase = true) || heading.contains("Impact", ignoreCase = true) -> Icons.Default.Public
                        heading.contains("Talent", ignoreCase = true) || heading.contains("Cast", ignoreCase = true) || heading.contains("Profile", ignoreCase = true) -> Icons.Default.People
                        heading.contains("Smart", ignoreCase = true) || heading.contains("Sourcing", ignoreCase = true) || heading.contains("Vault", ignoreCase = true) -> Icons.Default.AutoAwesome
                        else -> Icons.Default.Star
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = heading,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Graceful fallback for plain text
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = trivia,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Bridge to Explore Tab
        if (onDiscussInExplore != null) {
            OutlinedButton(
                onClick = {
                    onDiscussInExplore("Analyze the cinematic themes and director style of '$movieTitle', and recommend 3 similar movies streaming on my active services.")
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Discuss with AI Companion in Explore",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Movie Details Bottom Sheet
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovieDetailsBottomSheet(
    item: MediaItem,
    allProviders: List<StreamingProvider>,
    discoveredDevices: List<CastDevice>,
    castWithAges: List<CastMemberWithAge> = emptyList(),
    isLoadingCast: Boolean = false,
    onCastClick: (CastDevice, MediaItem) -> Unit,
    onDismiss: () -> Unit,
    onWatchClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onToggleStarred: ((MediaItem) -> Unit)? = null,
    onMarkWatchedClick: (() -> Unit)? = null,
    onMoveToWatchlistClick: (() -> Unit)? = null,
    onEditWatchDateClick: (() -> Unit)? = null,
    onDiscussInExplore: ((String) -> Unit)? = null,
    onActorClick: ((CastMemberWithAge) -> Unit)? = null,
    onRetryCast: (() -> Unit)? = null,
    onSetServiceUsed: ((String) -> Unit)? = null,
    onSelectProvider: ((StreamingProvider) -> Unit)? = null
) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("movie_details_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Row with poster and titles
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                if (!item.imageUrl.isNullOrEmpty()) {
                    coil.compose.AsyncImage(
                        model = item.imageUrl,
                        contentDescription = "Movie Poster",
                        modifier = Modifier
                            .size(width = 110.dp, height = 160.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (onToggleStarred != null) {
                            IconButton(
                                onClick = { onToggleStarred(item) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                    contentDescription = if (item.isStarred) "Remove Priority" else "Mark Priority",
                                    tint = if (item.isStarred) Color(0xFFFFD700) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(8.dp))

                    if (item.rating != null && item.rating > 0.0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Rating",
                                tint = Color(0xFFFFD700),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${String.format("%.1f", item.rating)}/10",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val statusLabel = when (item.status) {
                        MediaStatus.PENDING_METADATA.name -> "Matching TMDB..."
                        MediaStatus.WATCHLIST.name -> "In Watchlist"
                        MediaStatus.INTENDING_TO_WATCH.name -> "Watching Now"
                        MediaStatus.WATCHED.name -> "Watched!"
                        else -> item.status
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (item.isStarred) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xFFFFD700),
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = "⭐ UP NEXT",
                                    color = Color.Black,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    // Passive Podcast Context Badges (answers "Why did I save this movie?")
                    val detailPodcasts = remember(item.title, item.importSource, item.userNotes) {
                        PodcastEpisodeCatalog.getPodcastBadgesForMovie(item.title, item.importSource, item.userNotes)
                    }
                    if (detailPodcasts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            detailPodcasts.forEach { pod ->
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        text = "🎙️ ${pod.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Watch Date Banner (For Watched Diary Movies)
            if (item.status == MediaStatus.WATCHED.name) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DateRange,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val dateText = if (item.watchedAt != null && item.watchedAt > 0L) {
                                val sdf = java.text.SimpleDateFormat("MMMM d, yyyy", Locale.US)
                                sdf.format(java.util.Date(item.watchedAt))
                            } else {
                                "Undated (No date logged)"
                            }
                            Text(
                                text = "Watched: $dateText",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (onEditWatchDateClick != null) {
                            TextButton(
                                onClick = onEditWatchDateClick,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "Change",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            // --- UNIVERSAL CASTING ENGINE ---
            if (discoveredDevices.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Text(
                    text = "Cast to Living Room Device",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    discoveredDevices.forEach { device ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                            modifier = Modifier.clickable { onCastClick(device, item) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(device.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    Text(device.ip, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }
            }

            // Stream availability
            Text(
                text = "Currently Available On:",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            val providers = item.providersList
            if (providers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Not streaming on any tracked subscriptions or free channels.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    providers.forEach { pId ->
                        val provider = allProviders.find { it.id == pId }
                        val isSubscribed = provider?.isActive == true

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSubscribed) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = if (provider != null && onSelectProvider != null) {
                                Modifier.clickable { onSelectProvider(provider) }
                            } else Modifier
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isSubscribed) Icons.Default.Check else Icons.Default.Info,
                                    contentDescription = null,
                                    tint = if (isSubscribed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = provider?.name ?: pId.replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSubscribed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (provider != null && onSelectProvider != null) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = "Inspect ${provider.name}",
                                        tint = if (isSubscribed) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Service Used to Watch (Issue #10 / movies-dataset integration)
            if (item.status == MediaStatus.WATCHED.name && onSetServiceUsed != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Service Used to Watch:",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (item.providersList.isNotEmpty()) {
                            val activeName = allProviders.find { it.id == item.providersList.first() }?.name ?: item.providersList.first()
                            Text(
                                text = "Logged: $activeName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = "Tag which service you watched this film on to curate your viewing analytics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allProviders.forEach { prov ->
                            val isSelected = item.providersList.contains(prov.id)
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSetServiceUsed(prov.id) },
                                label = { Text(prov.name, fontSize = 12.sp) },
                                leadingIcon = if (isSelected) {
                                    { Icon(Icons.Default.Check, null, modifier = Modifier.size(14.dp)) }
                                } else null
                            )
                        }
                    }
                }
            }

            // Movie Plot / Overview
            Text(
                text = "Storyline / Overview",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            
            Text(
                text = item.overview ?: "No synopsis description fetched for this film.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp
            )

            // --- CAST & ACTOR AGES AT RELEASE ---
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Cake,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Cast & Age at Release",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (castWithAges.isNotEmpty()) {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Text(
                            text = "${castWithAges.size} Cast",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (isLoadingCast) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Calculating actor ages at premiere...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            } else if (castWithAges.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    castWithAges.forEach { actor ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
                            modifier = Modifier
                                .width(160.dp)
                                .then(
                                    if (actor.id > 0 && onActorClick != null) {
                                        Modifier.clickable { onActorClick(actor) }
                                    } else Modifier
                                )
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!actor.profilePath.isNullOrEmpty()) {
                                        coil.compose.AsyncImage(
                                            model = "https://image.tmdb.org/t/p/w185${actor.profilePath}",
                                            contentDescription = actor.name,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                    } else {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Default.Person,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = actor.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (actor.character.isNotBlank()) {
                                            Text(
                                                text = actor.character,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.outline,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (actor.ageAtRelease != null) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (actor.ageAtRelease != null) "🎂 Age ${actor.ageAtRelease} at release" else "Age unknown",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (actor.ageAtRelease != null) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp)
                                    )
                                }

                                if (actor.isDeceased && actor.deceasedLabel != null) {
                                    Text(
                                        text = "🕊️ ${actor.deceasedLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "No cast age data loaded yet (requires TMDB key).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (onRetryCast != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onRetryCast,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("🔄 Retry", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // User Personal Notes & Source Section
            if (!item.userNotes.isNullOrEmpty() || !item.importSource.isNullOrEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                
                Text(
                    text = "Personal Context & Origins",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                if (!item.userNotes.isNullOrEmpty()) {
                    Text(
                        text = "Notes: ${item.userNotes}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!item.importSource.isNullOrEmpty()) {
                    Text(
                        text = "Imported From: ${item.importSource}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Agent Research / Trivia Section
            if (!item.trivia.isNullOrEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                SynthesizedMovieInsights(
                    trivia = item.trivia,
                    movieTitle = item.title,
                    onDiscussInExplore = onDiscussInExplore
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

            // Action Items (2-row spacious layout ensuring zero text wrapping on all screens)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Row 1: Primary Intent Action (Honest app-launch label: "Open in Netflix" / "Search on Criterion")
                val watchContext = LocalContext.current
                val preferredProvider = remember(item.providerIds, allProviders) {
                    val activeIds = allProviders.filter { it.isActive }.map { it.id.lowercase() }.toSet()
                    val activeMatch = item.providersList.firstOrNull { it.lowercase() in activeIds }
                    val targetId = activeMatch ?: item.providersList.firstOrNull()
                    targetId?.let { tid -> allProviders.find { it.id.equals(tid, ignoreCase = true) } }
                }
                val watchButtonLabel = remember(preferredProvider, item.providerIds) {
                    com.example.data.util.StreamingAppLauncher.getWatchButtonLabel(
                        watchContext,
                        preferredProvider?.id ?: item.providersList.firstOrNull(),
                        preferredProvider?.name
                    )
                }
                Button(
                    onClick = onWatchClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("detail_watch_now_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = watchButtonLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Row 2: Secondary Controls (Watched/Watchlist, Letterboxd, Delete)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.status != MediaStatus.WATCHED.name && onMarkWatchedClick != null) {
                        FilledTonalButton(
                            onClick = onMarkWatchedClick,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Watched",
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    } else if (item.status == MediaStatus.WATCHED.name && onMoveToWatchlistClick != null) {
                        FilledTonalButton(
                            onClick = onMoveToWatchlistClick,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Watchlist",
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Letterboxd / Web Source link (Issue #10)
                    val letterboxdUrl = if (!item.sharedUrl.isNullOrEmpty()) {
                        item.sharedUrl
                    } else {
                        "https://letterboxd.com/search/${android.net.Uri.encode(item.title)}/"
                    }
                    OutlinedButton(
                        onClick = { uriHandler.openUri(letterboxdUrl) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Letterboxd",
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(44.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete title")
                    }
                }
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Explore Tab (AI & Cinematic Culture)
// ==========================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExploreTabContent(
    selectedSubTab: Int = 0,
    onSubTabChange: (Int) -> Unit = {},
    isDeveloperMode: Boolean = false,
    chatMessages: List<com.example.data.remote.OllamaChatMessage>,
    isLoading: Boolean,
    onSendMessage: (String) -> Unit,
    geminiAnalysis: com.example.data.model.GeminiAnalysisResult?,
    isGeminiAnalyzing: Boolean,
    onRefreshGeminiAnalysis: () -> Unit,
    podcastEpisodes: List<com.example.data.model.PodcastEpisode>,
    movieNews: List<com.example.data.model.MovieNewsItem>,
    watchedItems: List<MediaItem> = emptyList(),
    isSyncingPodcasts: Boolean = false,
    onSyncPodcastRecs: () -> Unit = {},
    onAddRecommendation: ((String, String) -> Unit)? = null,
    allItems: List<MediaItem> = emptyList(),
    allProviders: List<StreamingProvider> = emptyList(),
    onAddOrToggleWatchlist: (com.example.data.model.CuratedListItem, MediaItem?) -> Unit = { _, _ -> },
    onToggleStarred: (MediaItem) -> Unit = {},
    onMarkWatched: (com.example.data.model.CuratedListItem, MediaItem?) -> Unit = { _, _ -> },
    onWatchClick: (MediaItem) -> Unit = {},
    onMovieClick: (MediaItem) -> Unit = {},
    customPlaylists: List<CuratedList> = emptyList(),
    pinnedHomeListIds: Set<String> = emptySet(),
    onTogglePinToHome: (CuratedList) -> Unit = {},
    onCreateCustomPlaylist: (title: String, emoji: String, description: String, rawTitlesText: String) -> CuratedList? = { _, _, _, _ -> null },
    onDeleteCustomPlaylist: (String) -> Unit = {},
    onAddItemToCustomPlaylist: (String, CuratedListItem) -> Unit = { _, _ -> },
    onRemoveItemFromCustomPlaylist: (String, String) -> Unit = { _, _ -> },
    onResetCustomPlaylists: () -> Unit = {},
    selectedHistorySeed: MediaItem? = null,
    historySeedOptions: List<MediaItem> = emptyList(),
    historyRecommendations: List<NextWatchRecommendation> = emptyList(),
    isLoadingHistoryRecs: Boolean = false,
    tonightQueueMatches: List<NextWatchRecommendation> = emptyList(),
    spunNextWatch: NextWatchRecommendation? = null,
    onSpinNextWatch: (Boolean) -> Unit = {},
    onSelectHistorySeed: (MediaItem) -> Unit = {},
    onShuffleHistorySeed: () -> Unit = {},
    onAddNextWatchToWatchlist: (NextWatchRecommendation, Boolean) -> Unit = { _, _ -> },
    onMarkNextWatchWatched: (NextWatchRecommendation) -> Unit = {},
    universalSearchQuery: String = "",
    universalSearchMode: String = "movies",
    movieSearchResults: List<UniversalMovieResult> = emptyList(),
    personSearchResults: List<PersonSearchCandidate> = emptyList(),
    selectedPersonFilmography: PersonFilmographyResult? = null,
    isSearchingUniversal: Boolean = false,
    isLoadingPersonFilmography: Boolean = false,
    onPerformUniversalSearch: (String, String) -> Unit = { _, _ -> },
    onUniversalSearchModeChange: (String) -> Unit = {},
    onSelectPersonCandidate: (PersonSearchCandidate) -> Unit = {},
    onClearPersonFilmography: () -> Unit = {},
    onAddUniversalMovieToWatchlist: (String, String?, String?, String?, Double?, String?, Boolean) -> Unit = { _, _, _, _, _, _, _ -> },
    onMarkUniversalMovieWatched: (String, String?, String?, String?, Double?, String?) -> Unit = { _, _, _, _, _, _ -> }
) {
    var playlistPickerItem by remember { mutableStateOf<CuratedListItem?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("explore_tab_content")
    ) {
        // Streamlined Explore Switcher:
        // 0: 📜 Playlists (default), 1: 🔎 Search, 2: ✨ For You (Taste Picks), 3: 💬 AI (optional / Dev Mode)
        Surface(
            color = MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedSubTab == 0,
                    onClick = { onSubTabChange(0) },
                    label = { Text("📜 Playlists", fontWeight = FontWeight.Bold) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.FormatListNumbered,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("subtab_curated_lists"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                FilterChip(
                    selected = selectedSubTab == 1,
                    onClick = { onSubTabChange(1) },
                    label = { Text("🔎 Search", fontWeight = FontWeight.Bold) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("subtab_search"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                FilterChip(
                    selected = selectedSubTab == 2,
                    onClick = { onSubTabChange(2) },
                    label = { Text("✨ For You", fontWeight = FontWeight.Bold) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("subtab_taste"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                if (isDeveloperMode || chatMessages.isNotEmpty() || selectedSubTab == 3) {
                    FilterChip(
                        selected = selectedSubTab == 3,
                        onClick = { onSubTabChange(3) },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("💬 AI Chat", fontWeight = FontWeight.Bold)
                                if (chatMessages.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                "${chatMessages.size}",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.testTag("subtab_chat"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }

        when (selectedSubTab) {
            0 -> {
                // SubTab 0: 📜 Playlists & Podcast Lists Hub (default)
                CuratedListsScreen(
                    allItems = allItems,
                    allProviders = allProviders,
                    onAddOrToggleWatchlist = onAddOrToggleWatchlist,
                    onToggleStarred = onToggleStarred,
                    onMarkWatched = onMarkWatched,
                    onWatchClick = onWatchClick,
                    onMovieClick = onMovieClick,
                    customPlaylists = customPlaylists,
                    pinnedHomeListIds = pinnedHomeListIds,
                    onTogglePinToHome = onTogglePinToHome,
                    onCreateCustomPlaylist = onCreateCustomPlaylist,
                    onDeleteCustomPlaylist = onDeleteCustomPlaylist,
                    onRemoveItemFromCustomPlaylist = onRemoveItemFromCustomPlaylist,
                    onResetCustomPlaylists = onResetCustomPlaylists
                )
            }

            1 -> {
                // SubTab 1: 🔎 Movie & Actor/Director Search
                UniversalSearchExploreView(
                    query = universalSearchQuery,
                    mode = universalSearchMode,
                    movieResults = movieSearchResults,
                    personResults = personSearchResults,
                    selectedPersonFilmography = selectedPersonFilmography,
                    isSearching = isSearchingUniversal,
                    isLoadingFilmography = isLoadingPersonFilmography,
                    onQueryAndSearch = onPerformUniversalSearch,
                    onModeChange = onUniversalSearchModeChange,
                    onSelectPerson = onSelectPersonCandidate,
                    onClearPersonFilmography = onClearPersonFilmography,
                    onAddMovieToWatchlist = onAddUniversalMovieToWatchlist,
                    onMarkMovieWatched = onMarkUniversalMovieWatched,
                    onAddToPlaylist = { playlistPickerItem = it },
                    onMovieClick = onMovieClick
                )
            }

            2 -> {
                // SubTab 2: ✨ Because You Watched & Deduplicated Taste Picks
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    NextWatchSpinAndHistorySection(
                        selectedSeed = selectedHistorySeed,
                        seedOptions = historySeedOptions,
                        historyRecommendations = historyRecommendations,
                        isLoadingHistoryRecs = isLoadingHistoryRecs,
                        tonightQueueMatches = tonightQueueMatches,
                        spunNextWatch = spunNextWatch,
                        allProviders = allProviders,
                        customPlaylists = customPlaylists,
                        onSpinNextWatch = onSpinNextWatch,
                        onSelectSeed = onSelectHistorySeed,
                        onShuffleSeed = onShuffleHistorySeed,
                        onAddToWatchlist = onAddNextWatchToWatchlist,
                        onMarkWatched = onMarkNextWatchWatched,
                        onWatchClick = onWatchClick,
                        onMovieClick = onMovieClick,
                        onAddToPlaylist = { playlistPickerItem = it },
                        onJumpToSearch = { onSubTabChange(1) },
                        onJumpToPlaylists = { onSubTabChange(0) },
                        onJumpToCastAges = {
                            onUniversalSearchModeChange("actors")
                            onSubTabChange(1)
                        }
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }

            3 -> {
                // SubTab 3: AI Chat (opened from Movie Details "Ask AI" or Developer Mode)
                AgentChatTabContent(
                    chatMessages = chatMessages,
                    isLoading = isLoading,
                    onSendMessage = onSendMessage
                )
            }
        }
    }

    if (playlistPickerItem != null) {
        val targetItem = playlistPickerItem!!
        AddToPlaylistPickerDialog(
            item = targetItem,
            customPlaylists = customPlaylists,
            onSelectPlaylist = { pid ->
                onAddItemToCustomPlaylist(pid, targetItem)
                playlistPickerItem = null
            },
            onCreateNewPlaylistWithItem = { newTitle ->
                val formatted = if (targetItem.year != null) "${targetItem.title} (${targetItem.year})" else targetItem.title
                onCreateCustomPlaylist(newTitle, "🎞️", "Custom watch playlist", formatted)
                playlistPickerItem = null
            },
            onDismiss = { playlistPickerItem = null }
        )
    }
}

// ==========================================
// COMPOSABLE: Podcasts Explore View (SubTab 2)
// ==========================================
@Composable
fun PodcastsExploreView(
    podcastEpisodes: List<com.example.data.model.PodcastEpisode>,
    isSyncingPodcasts: Boolean = false,
    onSyncPodcastRecs: () -> Unit = {},
    onAskAi: (String) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var selectedShow by remember { mutableStateOf("All Shows") }

    val allShows = remember(podcastEpisodes) {
        listOf("All Shows") + podcastEpisodes.map { it.showTitle }.distinct()
    }
    val filteredEpisodes = remember(selectedShow, podcastEpisodes) {
        if (selectedShow == "All Shows") podcastEpisodes
        else podcastEpisodes.filter { it.showTitle.equals(selectedShow, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("podcasts_explore_view")
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Gemini Spark Podcast Recs Banner
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "Gemini Spark Tracker",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        "Sync new film recommendations from Google Sheet into Watchlist & Vault",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                    )
                }
                FilledTonalButton(
                    onClick = onSyncPodcastRecs,
                    enabled = !isSyncingPodcasts,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isSyncingPodcasts) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sync Recs", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Show Filter Row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(allShows) { show ->
                FilterChip(
                    selected = selectedShow == show,
                    onClick = { selectedShow = show },
                    label = {
                        Text(
                            show,
                            fontSize = 12.sp,
                            fontWeight = if (selectedShow == show) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
            }
        }

        // Subtitle row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "CINEMA PODCASTS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 0.5.sp
            )
            Text(
                "${filteredEpisodes.size} episodes available",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }

        // Episodes LazyColumn
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filteredEpisodes, key = { it.podcastUrl + it.episodeTitle }) { pod ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = pod.showTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = pod.duration,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.outline
                            )
                        }

                        Text(
                            text = pod.episodeTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Text(
                            text = pod.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    try {
                                        uriHandler.openUri(pod.podcastUrl)
                                    } catch (e: Exception) {}
                                },
                                modifier = Modifier.weight(1f).height(34.dp),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Listen", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    onAskAi("What do you think about the discussion in this episode: '${pod.showTitle} - ${pod.episodeTitle}'?")
                                },
                                modifier = Modifier.weight(1f).height(34.dp),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Ask AI", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Film News Explore View (SubTab 3)
// ==========================================
@Composable
fun NewsExploreView(
    movieNews: List<com.example.data.model.MovieNewsItem>,
    onDiscussWithAi: (String) -> Unit
) {
    var selectedCategory by remember { mutableStateOf("All News") }

    val allCategories = remember(movieNews) {
        listOf("All News") + movieNews.map { it.category }.distinct()
    }
    val filteredNews = remember(selectedCategory, movieNews) {
        if (selectedCategory == "All News") movieNews
        else movieNews.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("news_explore_view")
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Category Filter Row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(allCategories) { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = {
                        Text(
                            cat,
                            fontSize = 12.sp,
                            fontWeight = if (selectedCategory == cat) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                )
            }
        }

        // Subtitle row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "INDUSTRY DISPATCHES",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 0.5.sp
            )
            Text(
                "${filteredNews.size} dispatches",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }

        // News LazyColumn
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filteredNews, key = { it.title + it.date }) { news ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            ) {
                                Text(
                                    text = news.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "${news.source} • ${news.date}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }

                        Text(
                            text = news.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Text(
                            text = news.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    onDiscussWithAi("Tell me more about this news item: '${news.title}'")
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Discuss with AI", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

// COMPOSABLE: Agent Chat Tab
// ==========================================
@Composable
fun AgentChatTabContent(
    chatMessages: List<com.example.data.remote.OllamaChatMessage>,
    isLoading: Boolean,
    onSendMessage: (String) -> Unit
) {
    var inputMessage by remember { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(chatMessages.size) {
        if (chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(chatMessages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Welcome Card
        Card(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("AI Film Companion", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Ask me about your Vault, or ask for recommendations based on your history.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Chat History
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(chatMessages.filter { it.role != "system" }) { msg ->
                val isUser = msg.role == "user"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isUser) 16.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 16.dp
                        ),
                        color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.widthIn(max = 280.dp)
                    ) {
                        Text(
                            text = msg.content,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
            if (isLoading) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        Surface(
                            shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.widthIn(max = 280.dp)
                        ) {
                            Text(
                                "Thinking...",
                                color = MaterialTheme.colorScheme.outline,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Input Field
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputMessage,
                onValueChange = { inputMessage = it },
                placeholder = { Text("What should I watch tonight?") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = DarkInputBackground,
                    unfocusedContainerColor = DarkInputBackground
                ),
                maxLines = 4
            )
            FilledIconButton(
                onClick = {
                    if (inputMessage.isNotBlank()) {
                        onSendMessage(inputMessage)
                        inputMessage = ""
                    }
                },
                modifier = Modifier.size(52.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message", modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ==========================================
// COMPOSABLE: Remove or Watched Confirmation Dialog (Issue #20)
// ==========================================
@Composable
fun RemoveOrWatchedConfirmationDialog(
    item: MediaItem,
    onDismiss: () -> Unit,
    onMarkAsWatched: () -> Unit,
    onMoveToWatchlist: () -> Unit,
    onDeletePermanently: () -> Unit
) {
    val isWatched = item.status == MediaStatus.WATCHED.name
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isWatched) "Remove from Watched Diary?" else "Remove from Watchlist?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isWatched) {
                        "\"${item.title}\" will be removed from your Watched Diary. Would you like to move it back to your active Watchlist or delete it permanently from your library?"
                    } else {
                        "\"${item.title}\" will be removed from your Watchlist. Did you already watch this film, or would you like to delete it permanently?"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            if (!isWatched) {
                Button(
                    onClick = {
                        onMarkAsWatched()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Mark as Watched", maxLines = 1, softWrap = false)
                }
            } else {
                Button(
                    onClick = {
                        onMoveToWatchlist()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Move to Watchlist", maxLines = 1, softWrap = false)
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        onDeletePermanently()
                        onDismiss()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("Delete", maxLines = 1, softWrap = false)
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        }
    )
}

// ==========================================
// COMPOSABLE: Mark as Watched & Watch Date Dialog
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkWatchedDialog(
    item: MediaItem,
    allProviders: List<StreamingProvider>,
    onDismiss: () -> Unit,
    onConfirm: (rating: Double?, serviceUsed: String?, watchedDate: Long?) -> Unit
) {
    val context = LocalContext.current
    val isAlreadyWatched = item.status == MediaStatus.WATCHED.name

    // Date options
    // April 2025 anchor: where 610+ of the user's 1,108 watched movies are dated (April 15, 2025 12:00 UTC)
    val april2025Timestamp = remember {
        val cal = java.util.Calendar.getInstance()
        cal.set(2025, java.util.Calendar.APRIL, 15, 12, 0, 0)
        cal.timeInMillis
    }
    val todayTimestamp = remember { System.currentTimeMillis() }

    // Date Mode: "no_date" (default), "april_2025", "today", "custom"
    var selectedDateMode by remember(item) {
        mutableStateOf(
            if (isAlreadyWatched) {
                if (item.watchedAt == null || item.watchedAt == 0L) {
                    "no_date"
                } else {
                    val sdf = java.text.SimpleDateFormat("yyyy-MM", Locale.US)
                    if (sdf.format(java.util.Date(item.watchedAt)) == "2025-04") "april_2025" else "custom"
                }
            } else {
                "no_date" // Default to No Date as requested
            }
        )
    }
    var customDateMillis by remember(item) {
        mutableStateOf<Long?>(if (isAlreadyWatched && item.watchedAt != null && item.watchedAt > 0L) item.watchedAt else null)
    }

    val cal = remember { java.util.Calendar.getInstance() }
    val initialDate = customDateMillis ?: todayTimestamp
    cal.timeInMillis = initialDate

    val datePickerDialog = remember(context) {
        android.app.DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                val selectedCal = java.util.Calendar.getInstance()
                selectedCal.set(year, month, dayOfMonth, 12, 0, 0)
                customDateMillis = selectedCal.timeInMillis
                selectedDateMode = "custom"
            },
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH),
            cal.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }

    // Rating state
    var selectedRating by remember(item) { mutableStateOf(item.rating ?: 0.0) }

    // Service Used state
    var selectedService by remember(item) {
        mutableStateOf(item.providersList.firstOrNull() ?: "")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = if (isAlreadyWatched) "Edit Watch Details" else "Mark as Watched",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // SECTION 1: WATCH DATE SELECTION
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Watch Date",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Option 1: No Date (Default)
                        FilterChip(
                            selected = selectedDateMode == "no_date",
                            onClick = { selectedDateMode = "no_date" },
                            label = { Text("No Date (Default)", fontSize = 11.sp, maxLines = 1, softWrap = false) },
                            leadingIcon = {
                                if (selectedDateMode == "no_date") {
                                    Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp))
                                }
                            }
                        )

                        // Option 2: April 2025 (Bulk back-catalog)
                        FilterChip(
                            selected = selectedDateMode == "april_2025",
                            onClick = { selectedDateMode = "april_2025" },
                            label = { Text("April 2025", fontSize = 11.sp, maxLines = 1, softWrap = false) },
                            leadingIcon = {
                                if (selectedDateMode == "april_2025") {
                                    Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp))
                                }
                            }
                        )

                        // Option 3: Today
                        FilterChip(
                            selected = selectedDateMode == "today",
                            onClick = { selectedDateMode = "today" },
                            label = { Text("Today", fontSize = 11.sp, maxLines = 1, softWrap = false) },
                            leadingIcon = {
                                if (selectedDateMode == "today") {
                                    Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp))
                                }
                            }
                        )

                        // Option 4: Custom Date Picker
                        val customLabel = if (selectedDateMode == "custom" && customDateMillis != null) {
                            val sdf = java.text.SimpleDateFormat("MMM d, yyyy", Locale.US)
                            sdf.format(java.util.Date(customDateMillis!!))
                        } else {
                            "Pick Date..."
                        }
                        FilterChip(
                            selected = selectedDateMode == "custom",
                            onClick = {
                                datePickerDialog.show()
                            },
                            label = { Text(customLabel, fontSize = 11.sp, maxLines = 1, softWrap = false) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (selectedDateMode == "custom") Icons.Default.Check else Icons.Default.DateRange,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        )
                    }
                }

                // SECTION 2: RATING (1-5 STARS OR UNRATED)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Star Rating",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (selectedRating > 0.0) {
                            Text(
                                text = "${String.format(Locale.US, "%.1f", selectedRating)} ★",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFD700),
                                maxLines = 1,
                                softWrap = false
                            )
                        } else {
                            Text(
                                text = "Unrated",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        (1..5).forEach { starIndex ->
                            val starValue = starIndex.toDouble()
                            val isFilled = selectedRating >= starValue
                            IconButton(
                                onClick = {
                                    selectedRating = if (selectedRating == starValue) 0.0 else starValue
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "$starIndex Stars",
                                    tint = if (isFilled) Color(0xFFFFD700) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

                // SECTION 3: SERVICE USED / WATCH METHOD
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Where did you watch it?",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )

                    val availableServiceIds = remember(item, allProviders) {
                        val list = mutableListOf<Pair<String, String>>()
                        // Item providers
                        item.providersList.forEach { id ->
                            val name = allProviders.find { it.id == id }?.name ?: id.replaceFirstChar { it.uppercase() }
                            list.add(id to name)
                        }
                        // Active subscribed providers not in item list
                        allProviders.filter { it.isActive && !item.providersList.contains(it.id) }.forEach { p ->
                            list.add(p.id to p.name)
                        }
                        // Common viewing options
                        if (list.none { it.first == "cinema" }) list.add("cinema" to "Theater / Cinema")
                        if (list.none { it.first == "physical" }) list.add("physical" to "Blu-ray / Disc")
                        list
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedService.isEmpty(),
                            onClick = { selectedService = "" },
                            label = { Text("None / Other", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                        )
                        availableServiceIds.forEach { (id, name) ->
                            FilterChip(
                                selected = selectedService.equals(id, ignoreCase = true),
                                onClick = { selectedService = if (selectedService.equals(id, ignoreCase = true)) "" else id },
                                label = { Text(name, fontSize = 11.sp, maxLines = 1, softWrap = false) },
                                leadingIcon = {
                                    if (selectedService.equals(id, ignoreCase = true)) {
                                        Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalDate = when (selectedDateMode) {
                        "no_date" -> null
                        "april_2025" -> april2025Timestamp
                        "today" -> todayTimestamp
                        "custom" -> customDateMillis
                        else -> null
                    }
                    val finalService = if (selectedService.isNotBlank()) selectedService else null
                    val finalRating = if (selectedRating > 0.0) selectedRating else null
                    onConfirm(finalRating, finalService, finalDate)
                },
                modifier = Modifier.padding(start = 4.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isAlreadyWatched) "Save Details" else "Move to Watched",
                    maxLines = 1,
                    softWrap = false
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

// ==========================================
// COMPOSABLE: Share and Export Dialog (Issue #18)
// ==========================================
@Composable
fun ShareAndExportDialog(
    onDismiss: () -> Unit,
    onShareWatchlist: () -> Unit,
    onExportObsidian: () -> Unit,
    onExportLetterboxdCsv: () -> Unit,
    onCopyClipboard: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("Share & Export", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Select an export format or share recommendations with friends:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )

                // Option 1: Share Watchlist via Android system sheet
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onShareWatchlist() }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Share, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Share Recommendations", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Send formatted watchlist picks via Messages, WhatsApp, etc.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }

                // Option 2: Export for Obsidian
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onExportObsidian() }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Description, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Export Markdown (Obsidian)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Saves .md notes with YAML frontmatter to Downloads/StreamwiseVault", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }

                // Option 3: Export Letterboxd CSV
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onExportLetterboxdCsv() }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.FileDownload, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Export Letterboxd CSV", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Official diary CSV ready for direct Letterboxd account import", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }

                // Option 4: Copy to Clipboard
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCopyClipboard() }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.ContentCopy, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Copy Picks to Clipboard", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Quickly copy movie list text for pasting into messages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

// ==========================================
// COMPOSABLE: 2-Player Pass-the-Phone Couch Vote (Variant B)
// ==========================================
@Composable
fun CouchVoteDialog(
    candidates: List<MediaItem>,
    allProviders: List<StreamingProvider>,
    onWatchWinner: (MediaItem) -> Unit,
    onInspectWinner: (MediaItem) -> Unit,
    onDismiss: () -> Unit
) {
    var phase by remember { mutableStateOf("p1") } // "p1", "handoff", "p2", "done"
    var idx by remember { mutableStateOf(0) }
    val p1Likes = remember { mutableStateListOf<MediaItem>() }
    val p2Likes = remember { mutableStateListOf<MediaItem>() }
    val providerNames = remember(allProviders) { allProviders.associate { it.id.lowercase() to it.name } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (phase) {
                    "p1" -> "👤 Player 1 · Pick ${idx + 1}/${candidates.size.coerceAtLeast(1)}"
                    "handoff" -> "📱 Pass to Player 2"
                    "p2" -> "👤 Player 2 · Pick ${idx + 1}/${candidates.size.coerceAtLeast(1)}"
                    else -> "🎉 Tonight's Couch Result"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (candidates.isEmpty()) {
                Text("Add at least 2 movies to your watchlist to run a 2-player Couch Vote.", style = MaterialTheme.typography.bodySmall)
            } else {
                when (phase) {
                    "handoff" -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Player 1 locked ${p1Likes.size} pick(s).", fontWeight = FontWeight.Bold)
                            Text("Hand the phone to Player 2 to vote on the same ${candidates.size} movies.", style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { idx = 0; phase = "p2" }) {
                                Text("Start Player 2 Turn →")
                            }
                        }
                    }
                    "done" -> {
                        val p1Ids = p1Likes.map { it.title.lowercase() }.toSet()
                        val matches = p2Likes.filter { it.title.lowercase() in p1Ids }
                        val winner = matches.firstOrNull() ?: p1Likes.firstOrNull() ?: p2Likes.firstOrNull() ?: candidates.first()
                        val provLabel = winner.providersList.firstOrNull()?.let { providerNames[it.lowercase()] ?: it } ?: "Streaming"
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                if (matches.isNotEmpty()) "You both agreed on ${matches.size} movie(s)!"
                                else "No exact overlap — here is your smart tie-breaker pick:",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(winner.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    winner.releaseYear?.let { Text("Released $it · $provLabel", style = MaterialTheme.typography.labelSmall) }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { onWatchWinner(winner) }) {
                                            Text("▶ Watch on $provLabel", fontSize = 11.sp)
                                        }
                                        OutlinedButton(onClick = { onInspectWinner(winner) }) {
                                            Text("Details", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val current = candidates.getOrNull(idx)
                        if (current != null) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (!current.imageUrl.isNullOrBlank()) {
                                    coil.compose.AsyncImage(
                                        model = current.imageUrl,
                                        contentDescription = current.title,
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 120.dp, height = 180.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                }
                                Text(
                                    text = current.releaseYear?.let { "${current.title} ($it)" } ?: current.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(onClick = {
                                        if (idx + 1 >= candidates.size) {
                                            phase = if (phase == "p1") "handoff" else "done"
                                        } else {
                                            idx++
                                        }
                                    }) {
                                        Text("👎 Skip")
                                    }
                                    Button(onClick = {
                                        if (phase == "p1") p1Likes.add(current) else p2Likes.add(current)
                                        if (idx + 1 >= candidates.size) {
                                            phase = if (phase == "p1") "handoff" else "done"
                                        } else {
                                            idx++
                                        }
                                    }) {
                                        Text("👍 Watch!")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

// ==========================================
// COMPOSABLE: Share & StreamWise Plus Storefront Dialog (Model A <-> Model B)
// ==========================================
@Composable
fun ShareAndStorefrontDialog(
    model: String,
    isLocked: Boolean,
    isPreviewPlusUnlocked: Boolean,
    monthlySavings: Double,
    bestSwapName: String?,
    onSelectModel: (String) -> Unit,
    onTogglePreviewPlus: () -> Unit,
    onLockModel: () -> Unit,
    onShareText: () -> Unit,
    onDismiss: () -> Unit
) {
    val isPlus = model == "plus"
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("📤 Share & Storefront Model", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onShareText, modifier = Modifier.fillMaxWidth()) {
                    Text("📤 Share Streamwise (~$${monthlySavings.toInt()}/mo saved)")
                }
                if (bestSwapName != null) {
                    Text("Next suggested swap: $bestSwapName", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }

                if (!isLocked) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = !isPlus,
                            onClick = { onSelectModel("patron") },
                            label = { Text("A: 🎁 Patron", fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = isPlus,
                            onClick = { onSelectModel("plus") },
                            label = { Text("B: 💎 Plus", fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onLockModel) { Text("✓ Lock", fontSize = 11.sp) }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isPlus) {
                            Text("💎 StreamWise Plus ($12/yr or $29 Lifetime)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Free Core Forever (Watchlist, Picker, Starter Packs) + Plus Automation (Diff Alerts, 12-Month Calendar, Unlimited Couch Votes, Cloud Sync).", style = MaterialTheme.typography.bodySmall)
                            FilledTonalButton(onClick = onTogglePreviewPlus, modifier = Modifier.fillMaxWidth()) {
                                Text(if (isPreviewPlusUnlocked) "✓ Previewing Plus Unlocked" else "🔓 Preview Plus Unlocked", fontSize = 11.sp)
                            }
                        } else {
                            Text("🎁 Open Indie + Popcorn Tip Jar", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("100% Free Forever — zero ads, zero paywalls, zero tracking. Voluntary Patron tips fund indie development.", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(
                                onClick = { uriHandler.openUri("https://github.com/sponsors/good-enough-productions") },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("🍿 Support Indie Builder ↗", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}


