package com.example.ui

import android.app.Application
import android.net.Uri
import org.json.JSONObject
import org.json.JSONArray
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import android.content.ContentResolver
import android.provider.OpenableColumns
import android.util.Log
import com.example.BuildConfig
import com.example.data.local.UserPreferencesManager
import com.example.data.local.ProviderUsageStats
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.model.StreamingProvider
import com.example.data.model.WatchSession
import com.example.data.model.GeminiAnalysisResult
import com.example.data.model.PodcastEpisode
import com.example.data.model.PodcastEpisodeCatalog
import com.example.data.model.MovieNewsItem
import com.example.data.model.CuratedList
import com.example.data.model.CuratedListCatalog
import com.example.data.model.CuratedListCategory
import com.example.data.model.CuratedListItem
import com.example.data.model.NextWatchRecommendation
import com.example.data.model.UniversalMovieResult
import com.example.data.model.PersonSearchCandidate
import com.example.data.model.PersonFilmographyItem
import com.example.data.model.PersonFilmographyResult
import com.example.data.remote.GeminiClient
import com.example.data.remote.GeminiGenerateRequest
import com.example.data.remote.GeminiContent
import com.example.data.remote.GeminiPart
import com.example.data.remote.GeminiGenerationConfig
import com.example.data.remote.GitHubUpdateManager
import com.example.data.remote.UpdateStatus
import com.example.data.remote.LetterboxdSyncManager
import com.example.data.remote.LetterboxdSyncResult
import com.example.data.remote.LetterboxdFileImportResult
import com.example.data.repository.MediaRepository
import com.example.data.worker.AvailabilitySyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import com.example.data.util.CastMemberWithAge
import com.example.data.util.ActorAgeCalculator
import com.example.data.remote.TmdbPersonDetails
import com.example.data.remote.TmdbClient
import com.example.data.util.MediaTitleSanitizer
import java.util.concurrent.ConcurrentHashMap

class StreamViewModel(
    application: Application,
    private val repository: MediaRepository,
    private val userPreferences: UserPreferencesManager
) : AndroidViewModel(application) {

    init {
        com.example.data.model.PodcastEpisodeCatalog.initialize(application.applicationContext)
        val isTv = com.example.data.util.StreamingAppLauncher.isTelevisionDevice(application)
        viewModelScope.launch(Dispatchers.IO) {
            if (!isTv) {
                repository.deduplicateMediaItems()
                val key = userPreferences.tmdbApiKey.ifEmpty { BuildConfig.TMDB_API_KEY }
                if (key.isNotEmpty() && key != "MY_TMDB_API_KEY") {
                    val unlinked = repository.mediaDao.getAllMediaItemsList().count { it.tmdbId.isNullOrBlank() }
                    if (unlinked > 0) {
                        backfillTmdbMetadataForAll(forceAll = false)
                    }
                }
            }
        }
    }

    private val TAG = "StreamViewModel"

    // --- State Expositions ---

    // All registered media items
    // Watchlist items (PENDING_METADATA or WATCHLIST or INTENDING_TO_WATCH)
    val allMediaItems: StateFlow<List<MediaItem>> = repository.allMediaItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Watched history items (WATCHED)
    val watchedItems: StateFlow<List<MediaItem>> = repository.allMediaItems
        .map { items -> items.filter { it.status == MediaStatus.WATCHED.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Watchlist items that newly arrived on the user's active streaming services
    val newlyArrivedItems: StateFlow<List<MediaItem>> = repository.newlyArrivedWatchlistItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun acknowledgeNewlyArrived(id: Long) {
        viewModelScope.launch {
            repository.acknowledgeNewlyArrived(id)
        }
    }

    fun acknowledgeAllNewlyArrived() {
        viewModelScope.launch {
            repository.acknowledgeAllNewlyArrived()
        }
    }

    // All streaming providers
    val allProviders: StateFlow<List<StreamingProvider>> = repository.allStreamingProviders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Current month's subscription usage and ROI insights
    val monthlyROIStats: StateFlow<List<ProviderUsageStats>> = repository.getCurrentMonthUsageStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // State for managing foreground check-in flow targeting items marked "INTENDING_TO_WATCH"
    private val _activeCheckInItem = MutableStateFlow<MediaItem?>(null)
    val activeCheckInItem: StateFlow<MediaItem?> = _activeCheckInItem.asStateFlow()

    // Status UI messages or toast triggers
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Persisted TMDB API key (user-configurable at runtime)
    private val _tmdbApiKey = MutableStateFlow(userPreferences.tmdbApiKey)
    val tmdbApiKey: StateFlow<String> = _tmdbApiKey.asStateFlow()

    // Persisted Gemini API key (user-configurable at runtime, falls back to BuildConfig)
    private val _geminiApiKey = MutableStateFlow(
        userPreferences.geminiApiKey.ifEmpty {
            if (BuildConfig.GEMINI_API_KEY != "MY_GEMINI_API_KEY") BuildConfig.GEMINI_API_KEY else ""
        }
    )
    val geminiApiKey: StateFlow<String> = _geminiApiKey.asStateFlow()

    // Persisted Watchmode API key
    private val _watchmodeApiKey = MutableStateFlow(userPreferences.watchmodeApiKey)
    val watchmodeApiKey: StateFlow<String> = _watchmodeApiKey.asStateFlow()

    // Persisted Ollama Host
    private val _ollamaHost = MutableStateFlow(userPreferences.ollamaHost)
    val ollamaHost: StateFlow<String> = _ollamaHost.asStateFlow()

    // AI Mesh Coordinator State
    private val _meshPrimaryHost = MutableStateFlow(userPreferences.meshPrimaryHost)
    val meshPrimaryHost: StateFlow<String> = _meshPrimaryHost.asStateFlow()

    private val _meshSecondaryHost = MutableStateFlow(userPreferences.meshSecondaryHost)
    val meshSecondaryHost: StateFlow<String> = _meshSecondaryHost.asStateFlow()

    private val _meshPrimaryStatus = MutableStateFlow<com.example.data.remote.MeshNodeStatus?>(null)
    val meshPrimaryStatus: StateFlow<com.example.data.remote.MeshNodeStatus?> = _meshPrimaryStatus.asStateFlow()

    private val _meshSecondaryStatus = MutableStateFlow<com.example.data.remote.MeshNodeStatus?>(null)
    val meshSecondaryStatus: StateFlow<com.example.data.remote.MeshNodeStatus?> = _meshSecondaryStatus.asStateFlow()

    private val _isProbingMesh = MutableStateFlow(false)
    val isProbingMesh: StateFlow<Boolean> = _isProbingMesh.asStateFlow()

    // Persisted GitHub Token
    private val _githubToken = MutableStateFlow(userPreferences.githubToken)
    val githubToken: StateFlow<String> = _githubToken.asStateFlow()

    // Beta Feedback FAB Setting
    private val _enableBetaFeedback = MutableStateFlow(userPreferences.enableBetaFeedback)
    val enableBetaFeedback: StateFlow<Boolean> = _enableBetaFeedback.asStateFlow()

    // Hidden Developer Mode (toggled via 5x version tap in Settings)
    private val _isDeveloperMode = MutableStateFlow(userPreferences.isDeveloperMode)
    val isDeveloperMode: StateFlow<Boolean> = _isDeveloperMode.asStateFlow()

    fun setDeveloperMode(enabled: Boolean) {
        userPreferences.isDeveloperMode = enabled
        _isDeveloperMode.value = enabled
        _statusMessage.value = if (enabled) "Developer Mode enabled" else "Developer Mode hidden"
    }

    // Dual-Variant Tonight & Storefront State (v2.6.0)
    private val _tonightVariant = MutableStateFlow(userPreferences.tonightVariant)
    val tonightVariant: StateFlow<String> = _tonightVariant.asStateFlow()

    private val _isTonightVariantLocked = MutableStateFlow(userPreferences.isTonightVariantLocked)
    val isTonightVariantLocked: StateFlow<Boolean> = _isTonightVariantLocked.asStateFlow()

    private val _monetizationModel = MutableStateFlow(userPreferences.monetizationModel)
    val monetizationModel: StateFlow<String> = _monetizationModel.asStateFlow()

    private val _isMonetizationLocked = MutableStateFlow(userPreferences.isMonetizationLocked)
    val isMonetizationLocked: StateFlow<Boolean> = _isMonetizationLocked.asStateFlow()

    private val _isPreviewPlusUnlocked = MutableStateFlow(userPreferences.isPreviewPlusUnlocked)
    val isPreviewPlusUnlocked: StateFlow<Boolean> = _isPreviewPlusUnlocked.asStateFlow()

    private val _dealtThreeCards = MutableStateFlow<List<Pair<String, NextWatchRecommendation>>>(emptyList())
    val dealtThreeCards: StateFlow<List<Pair<String, NextWatchRecommendation>>> = _dealtThreeCards.asStateFlow()

    private val _personTotalCredits = MutableStateFlow(parsePersonTotalsJson(userPreferences.personTotalCreditsJson))
    val personTotalCredits: StateFlow<Map<String, Int>> = _personTotalCredits.asStateFlow()

    fun setTonightVariant(variant: String) {
        val clean = if (variant == "B") "B" else "A"
        userPreferences.tonightVariant = clean
        _tonightVariant.value = clean
        if (clean == "B" && _dealtThreeCards.value.isEmpty()) {
            dealThreeTonight(onlyMyServices = true)
        }
    }

    fun lockTonightVariant() {
        userPreferences.isTonightVariantLocked = true
        _isTonightVariantLocked.value = true
        _statusMessage.value = "Locked Tonight Flow (${if (_tonightVariant.value == "B") "3-Card Deal" else "Classic Spin"})."
    }

    fun setMonetizationModel(model: String) {
        val clean = if (model == "plus") "plus" else "patron"
        userPreferences.monetizationModel = clean
        _monetizationModel.value = clean
    }

    fun togglePreviewPlusUnlocked() {
        val next = !_isPreviewPlusUnlocked.value
        userPreferences.isPreviewPlusUnlocked = next
        _isPreviewPlusUnlocked.value = next
    }

    fun lockMonetizationModel() {
        userPreferences.isMonetizationLocked = true
        _isMonetizationLocked.value = true
        _statusMessage.value = "Locked Storefront (${if (_monetizationModel.value == "plus") "StreamWise Plus" else "Open Indie + Patron"})."
    }

    fun reopenVariantSwitchers() {
        userPreferences.isTonightVariantLocked = false
        userPreferences.isMonetizationLocked = false
        _isTonightVariantLocked.value = false
        _isMonetizationLocked.value = false
        _statusMessage.value = "Variant switchers re-enabled."
    }

    private fun parsePersonTotalsJson(raw: String): Map<String, Int> {
        return try {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, Int>()
            obj.keys().forEach { k ->
                val v = obj.optInt(k, 0)
                if (v > 0) map[k] = v
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun savePersonTotalCredit(name: String, total: Int) {
        if (name.isBlank() || total <= 0) return
        val key = name.trim().lowercase()
        val updated = _personTotalCredits.value.toMutableMap()
        updated[key] = total
        _personTotalCredits.value = updated
        try {
            val obj = JSONObject()
            updated.forEach { (k, v) -> obj.put(k, v) }
            userPreferences.personTotalCreditsJson = obj.toString()
        } catch (_: Exception) {}
    }

    fun pinStarterPlaylists(listIds: Set<String>) {
        if (listIds.isEmpty()) return
        val updated = (_pinnedHomeListIds.value + listIds).toSet()
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        userPreferences.pinnedHomeListIdsJson = arr.toString()
        _pinnedHomeListIds.value = updated
    }

    // Spotlight Collapsed Setting
    private val _isSpotlightCollapsed = MutableStateFlow(userPreferences.isSpotlightCollapsed)
    val isSpotlightCollapsed: StateFlow<Boolean> = _isSpotlightCollapsed.asStateFlow()

    // TMDB ID Backfill State
    private val _isBackfillingTmdb = MutableStateFlow(false)
    val isBackfillingTmdb: StateFlow<Boolean> = _isBackfillingTmdb.asStateFlow()

    private val _backfillProgress = MutableStateFlow("")
    val backfillProgress: StateFlow<String> = _backfillProgress.asStateFlow()

    fun toggleSpotlightCollapsed() {
        val newVal = !_isSpotlightCollapsed.value
        _isSpotlightCollapsed.value = newVal
        userPreferences.isSpotlightCollapsed = newVal
    }

    // View Mode (Grid vs List) Setting
    private val _isGridView = MutableStateFlow(userPreferences.isGridView)
    val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

    fun toggleGridView() {
        val newVal = !_isGridView.value
        _isGridView.value = newVal
        userPreferences.isGridView = newVal
    }

    // First-Launch Onboarding State
    private val _hasCompletedOnboarding = MutableStateFlow(userPreferences.hasCompletedOnboarding)
    val hasCompletedOnboarding: StateFlow<Boolean> = _hasCompletedOnboarding.asStateFlow()

    fun completeOnboarding() {
        userPreferences.hasCompletedOnboarding = true
        _hasCompletedOnboarding.value = true
    }

    fun resetOnboarding() {
        userPreferences.hasCompletedOnboarding = false
        _hasCompletedOnboarding.value = false
    }

    // Post-Update What's New Version Tracking
    private val _lastSeenVersionCode = MutableStateFlow(userPreferences.lastSeenVersionCode)
    val lastSeenVersionCode: StateFlow<Int> = _lastSeenVersionCode.asStateFlow()

    fun markVersionSeen(versionCode: Int = BuildConfig.VERSION_CODE) {
        userPreferences.lastSeenVersionCode = versionCode
        _lastSeenVersionCode.value = versionCode
    }

    // Google Sheet Webhook Setting
    private val _googleSheetWebhookUrl = MutableStateFlow(userPreferences.googleSheetWebhookUrl)
    val googleSheetWebhookUrl: StateFlow<String> = _googleSheetWebhookUrl.asStateFlow()

    fun saveGoogleSheetWebhookUrl(url: String) {
        val trimmed = url.trim()
        userPreferences.googleSheetWebhookUrl = trimmed
        _googleSheetWebhookUrl.value = trimmed
        _statusMessage.value = "Google Sheet webhook URL saved."
    }

    // Google Sheet Sync in Progress State
    private val _isSyncingToSheet = MutableStateFlow(false)
    val isSyncingToSheet: StateFlow<Boolean> = _isSyncingToSheet.asStateFlow()

    // Podcast Recommendations Sync State
    private val _isSyncingPodcasts = MutableStateFlow(false)
    val isSyncingPodcasts: StateFlow<Boolean> = _isSyncingPodcasts.asStateFlow()

    // Letterboxd Profile Settings
    private val _letterboxdUsername = MutableStateFlow(userPreferences.letterboxdUsername)
    val letterboxdUsername: StateFlow<String> = _letterboxdUsername.asStateFlow()

    fun saveLetterboxdUsername(username: String) {
        val clean = username.trim()
        userPreferences.letterboxdUsername = clean
        _letterboxdUsername.value = clean
        _statusMessage.value = "Letterboxd username updated."
    }

    // User Profile Display Name
    private val _userName = MutableStateFlow(userPreferences.userName)
    val userName: StateFlow<String> = _userName.asStateFlow()

    fun saveUserName(name: String) {
        val clean = name.trim()
        userPreferences.userName = clean
        _userName.value = clean
        _statusMessage.value = "User name updated."
    }

    // Live Letterboxd RSS Sync
    private val _isSyncingLetterboxd = MutableStateFlow(false)
    val isSyncingLetterboxd: StateFlow<Boolean> = _isSyncingLetterboxd.asStateFlow()

    // Vault TMDB Rating Enrichment State
    private val _isEnrichingVault = MutableStateFlow(false)
    val isEnrichingVault: StateFlow<Boolean> = _isEnrichingVault.asStateFlow()

    private val _vaultEnrichProgress = MutableStateFlow("")
    val vaultEnrichProgress: StateFlow<String> = _vaultEnrichProgress.asStateFlow()

    private val _letterboxdSyncResult = MutableStateFlow<LetterboxdSyncResult?>(null)
    val letterboxdSyncResult: StateFlow<LetterboxdSyncResult?> = _letterboxdSyncResult.asStateFlow()

    fun clearLetterboxdSyncResult() {
        _letterboxdSyncResult.value = null
    }

    // Cast members with ages for currently inspected movie in MovieDetailsBottomSheet
    private val _selectedMovieCast = MutableStateFlow<List<CastMemberWithAge>>(emptyList())
    val selectedMovieCast: StateFlow<List<CastMemberWithAge>> = _selectedMovieCast.asStateFlow()

    private val _isLoadingCast = MutableStateFlow(false)
    val isLoadingCast: StateFlow<Boolean> = _isLoadingCast.asStateFlow()

    private val personCache = ConcurrentHashMap<Int, TmdbPersonDetails>()

    fun loadMovieCastWithAges(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingCast.value = true
            _selectedMovieCast.value = emptyList()
            try {
                val apiKey = resolveTmdbKey()
                if (apiKey.isBlank() || apiKey == "MY_TMDB_API_KEY") {
                    _isLoadingCast.value = false
                    return@launch
                }

                var movieId = item.tmdbId?.toIntOrNull()
                var releaseDate: String? = item.releaseDate?.takeIf { it.isNotBlank() }
                var useTvCredits = false

                if (movieId == null) {
                    val smartMovie = com.example.data.remote.TmdbMatchingHelper.searchMovieSmart(
                        TmdbClient.tmdbApiService,
                        apiKey,
                        item.title,
                        item.releaseDate
                    )
                    if (smartMovie != null) {
                        movieId = smartMovie.id
                        if (releaseDate.isNullOrBlank()) releaseDate = smartMovie.releaseDate
                    } else {
                        val tvResp = try {
                            TmdbClient.tmdbApiService.searchTv(
                                apiKey,
                                com.example.data.util.MediaTitleSanitizer.cleanCandidateTitle(item.title)
                            )
                        } catch (_: Exception) { null }
                        val bestTv = tvResp?.results?.firstOrNull()
                        if (bestTv != null) {
                            movieId = bestTv.id
                            if (releaseDate.isNullOrBlank()) releaseDate = bestTv.firstAirDate
                            useTvCredits = true
                        }
                    }
                }

                if (movieId == null) {
                    _isLoadingCast.value = false
                    return@launch
                }

                val credits = try {
                    if (useTvCredits) {
                        TmdbClient.tmdbApiService.getTvCredits(movieId, apiKey)
                    } else {
                        TmdbClient.tmdbApiService.getCredits(movieId, apiKey)
                    }
                } catch (_: Exception) {
                    try {
                        useTvCredits = !useTvCredits
                        if (useTvCredits) TmdbClient.tmdbApiService.getTvCredits(movieId, apiKey)
                        else TmdbClient.tmdbApiService.getCredits(movieId, apiKey)
                    } catch (_: Exception) {
                        null
                    }
                }

                if (releaseDate.isNullOrBlank()) {
                    try {
                        releaseDate = if (useTvCredits) {
                            TmdbClient.tmdbApiService.getTvDetails(movieId, apiKey).firstAirDate
                        } else {
                            TmdbClient.tmdbApiService.getMovieDetails(movieId, apiKey).releaseDate
                        }
                    } catch (e: Exception) {
                        val match = Regex("\\b(19\\d\\d|20\\d\\d)\\b").find(item.title)
                        releaseDate = match?.value
                    }
                }

                val topCast = (credits?.cast ?: emptyList()).take(8)

                val castWithAges = topCast.map { castMember ->
                    async {
                        val person = if (castMember.id > 0) {
                            personCache.getOrPut(castMember.id) {
                                try {
                                    TmdbClient.tmdbApiService.getPersonDetails(castMember.id, apiKey)
                                } catch (e: Exception) {
                                    TmdbPersonDetails(
                                        id = castMember.id,
                                        name = castMember.name
                                    )
                                }
                            }
                        } else null

                        val age = ActorAgeCalculator.calculateAgeAtRelease(
                            birthday = person?.birthday,
                            releaseDate = releaseDate
                        )
                        val isDeceased = !person?.deathday.isNullOrBlank()
                        val deathAge = if (isDeceased) {
                            ActorAgeCalculator.calculateDeathAge(person?.birthday, person?.deathday)
                        } else null

                        CastMemberWithAge(
                            id = castMember.id,
                            name = castMember.name,
                            character = castMember.character,
                            profilePath = castMember.profilePath ?: person?.profilePath,
                            birthday = person?.birthday,
                            deathday = person?.deathday,
                            ageAtRelease = age,
                            isDeceased = isDeceased,
                            deathAge = deathAge
                        )
                    }
                }.awaitAll()

                _selectedMovieCast.value = castWithAges
            } catch (e: Exception) {
                Log.e(TAG, "Error loading movie cast with ages: ${e.message}", e)
            } finally {
                _isLoadingCast.value = false
            }
        }
    }

    init {
        // Automatically sync Letterboxd live diary in background on app startup
        val lbUser = userPreferences.letterboxdUsername.trim()
        if (lbUser.isNotBlank()) {
            val forceFirstSync = userPreferences.lastLetterboxdSyncTime == 0L
            syncLetterboxdLive(lbUser, silent = !forceFirstSync)
        }
        syncServicesWithCloud()
    }

    fun syncServicesWithCloud() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val webhookUrl = userPreferences.googleSheetWebhookUrl
                val remoteServices = com.example.data.remote.TvQueueBridgeClient.fetchCloudServices(webhookUrl)
                if (remoteServices.isEmpty()) return@launch
                val localById = repository.mediaDao.getAllStreamingProviders().associateBy { it.id.lowercase() }
                for (r in remoteServices) {
                    val local = localById[r.id.lowercase()]
                    if (local != null) {
                        if (r.updatedAt > local.updatedAt || (local.updatedAt == 0L && r.updatedAt > 0L)) {
                            repository.updateStreamingProvider(
                                local.copy(
                                    isActive = r.active,
                                    costPerMonth = if (r.monthlyPrice >= 0.0) r.monthlyPrice else local.costPerMonth,
                                    updatedAt = r.updatedAt
                                )
                            )
                        }
                    } else {
                        repository.mediaDao.insertStreamingProvider(
                            StreamingProvider(
                                id = r.id,
                                name = r.name,
                                costPerMonth = r.monthlyPrice,
                                isActive = r.active,
                                updatedAt = r.updatedAt
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "syncServicesWithCloud skipped: ${e.message}")
            }
        }
    }

    fun syncLetterboxdLive(username: String? = null, silent: Boolean = false) {
        val targetUser = (username ?: userPreferences.letterboxdUsername).trim()
        if (targetUser.isBlank()) {
            if (!silent) _statusMessage.value = "Please enter a Letterboxd username."
            return
        }
        val now = System.currentTimeMillis()
        val lastSync = userPreferences.lastLetterboxdSyncTime
        val fifteenMinutesMs = 15 * 60 * 1000L
        if (silent && lastSync > 0L && (now - lastSync) < fifteenMinutesMs) {
            android.util.Log.d(TAG, "syncLetterboxdLive: Skipped silent sync (synced ${(now - lastSync) / 60000}m ago)")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isSyncingLetterboxd.value = true
            if (!silent) _statusMessage.value = "Syncing diary from Letterboxd for @$targetUser..."
            val syncManager = LetterboxdSyncManager(repository.mediaDao)
            val result = syncManager.syncUserDiary(targetUser)
            _letterboxdSyncResult.value = result
            _isSyncingLetterboxd.value = false
            if (result.isSuccess) {
                userPreferences.lastLetterboxdSyncTime = System.currentTimeMillis()
                if (!silent) {
                    _statusMessage.value = "Letterboxd sync complete: ${result.newlyImportedCount} new titles imported!"
                }
            } else {
                if (!silent) {
                    _statusMessage.value = "Letterboxd sync: ${result.errorMessage}"
                }
            }
        }
    }

    // Letterboxd File (CSV/ZIP) Import
    private val _letterboxdFileImportResult = MutableStateFlow<LetterboxdFileImportResult?>(null)
    val letterboxdFileImportResult: StateFlow<LetterboxdFileImportResult?> = _letterboxdFileImportResult.asStateFlow()

    fun clearLetterboxdFileImportResult() {
        _letterboxdFileImportResult.value = null
    }

    fun importLetterboxdFile(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch(Dispatchers.IO) {
            _isSyncingLetterboxd.value = true
            _statusMessage.value = "Importing Letterboxd file..."
            try {
                var filename = "letterboxd_data.csv"
                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && cursor.moveToFirst()) {
                        filename = cursor.getString(nameIndex) ?: filename
                    }
                }

                contentResolver.openInputStream(uri)?.use { stream ->
                    val syncManager = LetterboxdSyncManager(repository.mediaDao)
                    val result = syncManager.importFileStream(stream, filename)
                    _letterboxdFileImportResult.value = result
                    if (result.isSuccess) {
                        val totalImported = result.watchlistImported + result.watchedImported
                        _statusMessage.value = "✓ Imported $totalImported titles from $filename (${result.watchlistImported} watchlist, ${result.watchedImported} watched)"
                        userPreferences.lastLetterboxdSyncTime = System.currentTimeMillis()
                    } else {
                        _statusMessage.value = "Import error: ${result.errorMessage ?: "Unknown error"}"
                    }
                } ?: run {
                    _statusMessage.value = "Could not open selected file."
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error importing Letterboxd file: ${e.message}", e)
                _statusMessage.value = "Error: ${e.localizedMessage ?: "Failed to read file"}"
            } finally {
                _isSyncingLetterboxd.value = false
            }
        }
    }

    /**
     * Generates a Letterboxd-compatible CSV string (Title,Year,Rating10,WatchedDate)
     * for all watched items logged in Streamwise.
     */
    suspend fun exportLetterboxdCsv(): String = withContext(Dispatchers.IO) {
        val watched = repository.allMediaItems.first().filter { it.status == MediaStatus.WATCHED.name }
        val syncManager = LetterboxdSyncManager(repository.mediaDao)
        syncManager.generateLetterboxdExportCsv(watched)
    }

    // Update Streaming Provider (cost, plan name, active status, tenure)
    fun updateStreamingProvider(provider: StreamingProvider) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = provider.copy(updatedAt = System.currentTimeMillis())
            repository.updateStreamingProvider(updated)
            _statusMessage.value = "${updated.name} updated."
            com.example.data.remote.TvQueueBridgeClient.pushCloudServices(
                userPreferences.googleSheetWebhookUrl,
                listOf(
                    com.example.data.remote.CloudServiceState(
                        id = updated.id,
                        name = updated.name,
                        monthlyPrice = updated.costPerMonth,
                        active = updated.isActive,
                        free = updated.costPerMonth == 0.0,
                        color = "#38bdf8",
                        updatedAt = updated.updatedAt
                    )
                )
            )
        }
    }

    // GitHub OTA Auto-Updater
    val gitHubUpdateManager = GitHubUpdateManager(getApplication())
    val updateStatus: StateFlow<UpdateStatus> = gitHubUpdateManager.updateStatus

    fun checkForUpdates() {
        viewModelScope.launch {
            gitHubUpdateManager.checkForUpdates(BuildConfig.VERSION_NAME, githubToken.value)
        }
    }

    fun downloadAndInstallUpdate(downloadUrl: String) {
        viewModelScope.launch {
            gitHubUpdateManager.downloadAndInstallApk(downloadUrl)
        }
    }

    fun resetUpdateStatus() {
        gitHubUpdateManager.resetStatus()
    }


    /**
     * 1-Tap Letterboxd Sync: Sends Watched Diary and Watchlist data directly to the Google Sheet backend.
     */
    fun syncLetterboxdToGoogleSheet() {
        viewModelScope.launch(Dispatchers.IO) {
            val webhookUrl = userPreferences.googleSheetWebhookUrl
            if (webhookUrl.isBlank()) {
                _statusMessage.value = "Please configure Google Sheet Webhook URL in Settings first."
                return@launch
            }

            _isSyncingToSheet.value = true
            _statusMessage.value = "Syncing Letterboxd archive to Google Sheet backend..."
            try {
                val allItems = repository.allMediaItems.first()
                val watched = allItems.filter { it.status == MediaStatus.WATCHED.name }
                val watchlist = allItems.filter { it.status != MediaStatus.WATCHED.name }

                val watchedArray = JSONArray()
                watched.take(600).forEach { item ->
                    val obj = JSONObject().apply {
                        put("title", item.title)
                        put("rating", item.rating ?: JSONObject.NULL)
                        put("watchedAt", item.watchedAt ?: item.addedAt)
                        put("genres", item.genres ?: "")
                        put("notes", item.userNotes ?: "")
                        put("providers", (item.providerIds ?: "").let { if (it == "none") "" else it })
                    }
                    watchedArray.put(obj)
                }

                val watchlistArray = JSONArray()
                watchlist.take(300).forEach { item ->
                    val obj = JSONObject().apply {
                        put("title", item.title)
                        put("rating", item.rating ?: JSONObject.NULL)
                        put("addedAt", item.addedAt)
                        put("genres", item.genres ?: "")
                        put("providers", (item.providerIds ?: "").let { if (it == "none") "" else it })
                    }
                    watchlistArray.put(obj)
                }

                val payload = JSONObject().apply {
                    put("action", "syncLetterboxd")
                    put("app", "Streamwise")
                    put("timestamp", System.currentTimeMillis())
                    put("totalWatchedCount", watched.size)
                    put("totalWatchlistCount", watchlist.size)
                    put("watched", watchedArray)
                    put("watchlist", watchlistArray)
                }

                var currentUrl = webhookUrl
                var conn: HttpURLConnection? = null
                var redirects = 0
                var code = 0

                // Follow potential HTTP 302 redirects commonly returned by Google Apps Script web apps
                while (redirects < 5) {
                    val url = URL(currentUrl)
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 25000
                        instanceFollowRedirects = false
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("Accept", "application/json")
                    }
                    conn.outputStream.use { os ->
                        os.write(payload.toString().toByteArray(Charsets.UTF_8))
                    }
                    code = conn.responseCode
                    if (code == HttpURLConnection.HTTP_MOVED_TEMP || code == HttpURLConnection.HTTP_MOVED_PERM || code == 307 || code == 308) {
                        val newLocation = conn.getHeaderField("Location")
                        if (!newLocation.isNullOrBlank()) {
                            currentUrl = newLocation
                            redirects++
                            conn.disconnect()
                            continue
                        }
                    }
                    break
                }

                if (code in 200..302) {
                    _statusMessage.value = "✓ Synced ${watched.size} watched & ${watchlist.size} watchlist titles to Google Sheet!"
                } else {
                    _statusMessage.value = "Google Sheet sync finished with code $code"
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Failed to sync to Google Sheet", e)
                _statusMessage.value = "Sync error: ${e.localizedMessage ?: "Network failed"}"
            } finally {
                _isSyncingToSheet.value = false
            }
        }
    }

    private val podcastSyncMutex = Mutex()

    suspend fun syncPodcastRecommendationsInternal(): Int = podcastSyncMutex.withLock {
        val webhookUrl = userPreferences.googleSheetWebhookUrl
        var currentUrl = if (webhookUrl.contains("?")) "$webhookUrl&action=getPodcastRecs" else "$webhookUrl?action=getPodcastRecs"

        var conn: HttpURLConnection? = null
        var redirects = 0
        var code = 0

        while (redirects < 5) {
            val url = URL(currentUrl)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 25000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
            }
            code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_TEMP || code == HttpURLConnection.HTTP_MOVED_PERM || code == 307 || code == 308) {
                val newLocation = conn.getHeaderField("Location")
                if (!newLocation.isNullOrBlank()) {
                    currentUrl = newLocation
                    redirects++
                    conn.disconnect()
                    continue
                }
            }
            break
        }

        if (code in 200..299 && conn != null) {
            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(responseText)
            if (json.optBoolean("success", false)) {
                val recs = json.optJSONArray("recommendations") ?: JSONArray()
                val allItems = repository.mediaDao.getAllMediaItemsList()
                val existingByNormTitle = allItems.associateBy { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }.toMutableMap()
                val existingByTmdbId = allItems.filter { !it.tmdbId.isNullOrBlank() }.associateBy { it.tmdbId!!.trim() }.toMutableMap()

                val runtimeKey = userPreferences.tmdbApiKey
                val buildTimeKey = com.example.BuildConfig.TMDB_API_KEY
                val key = if (runtimeKey.isNotEmpty() && runtimeKey != "MY_TMDB_API_KEY") runtimeKey else buildTimeKey

                val genreMap = if (key.isNotEmpty() && key != "MY_TMDB_API_KEY") {
                    try {
                        com.example.data.remote.TmdbClient.tmdbApiService.getGenreList(key).genres.associate { it.id to it.name }
                    } catch (e: Exception) { emptyMap() }
                } else emptyMap()

                var addedCount = 0
                var updatedCount = 0

                for (i in 0 until recs.length()) {
                    val obj = recs.getJSONObject(i)
                    val rawTitle = obj.optString("title").trim()
                    if (rawTitle.isBlank()) continue

                    // 1. Strict non-movie rejection
                    if (MediaTitleSanitizer.isNonMovieEpisode(rawTitle)) continue

                    val cleanTitle = MediaTitleSanitizer.cleanCandidateTitle(rawTitle)
                    if (cleanTitle.isBlank() || MediaTitleSanitizer.isNonMovieEpisode(cleanTitle)) continue

                    val podcast = obj.optString("podcast")
                    val episode = obj.optString("episode")
                    val airDate = obj.optString("airDate")
                    val by = obj.optString("recommendedBy")
                    val verdict = obj.optString("verdict")
                    val context = obj.optString("context")

                    val sourceTag = if (podcast.isNotBlank()) "Podcast: $podcast" else "Podcast Rec"
                    val tagNotes = buildString {
                        if (podcast.isNotBlank()) append("[$podcast] ")
                        if (episode.isNotBlank()) append(episode)
                        if (verdict.isNotBlank()) append(" ($verdict)")
                    }.trim()

                    val normKey = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(cleanTitle)
                    val existing = existingByNormTitle[normKey] ?: existingByNormTitle[com.example.data.remote.TmdbMatchingHelper.normalizeTitle(rawTitle)]
                    if (existing != null) {
                        val currentNotes = existing.userNotes ?: ""
                        if (!currentNotes.contains(podcast) && podcast.isNotBlank()) {
                            val newNotes = if (currentNotes.isBlank()) tagNotes else "$currentNotes • $tagNotes"
                            val updated = existing.copy(
                                importSource = existing.importSource ?: sourceTag,
                                userNotes = newNotes.take(400),
                                updatedAt = System.currentTimeMillis()
                            )
                            repository.updateMediaItem(updated)
                            existingByNormTitle[normKey] = updated
                            if (!updated.tmdbId.isNullOrBlank()) existingByTmdbId[updated.tmdbId!!.trim()] = updated
                            updatedCount++
                        }
                    } else {
                        // Gating requirement: Must be verified on TMDB before adding as a movie
                        if (key.isNotEmpty() && key != "MY_TMDB_API_KEY") {
                            val match = com.example.data.remote.TmdbMatchingHelper.searchMovieSmart(
                                com.example.data.remote.TmdbClient.tmdbApiService,
                                key,
                                cleanTitle,
                                null
                            )

                            if (match != null) {
                                val tmdbId = match.id.toString()
                                val canonicalNorm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(match.title)
                                val existingMatch = existingByTmdbId[tmdbId] ?: existingByNormTitle[canonicalNorm]

                                if (existingMatch != null) {
                                    // Movie is ALREADY in the library!
                                    // If already WATCHED, do NOT add to watchlist, just enrich notes & TMDB metadata!
                                    val currentNotes = existingMatch.userNotes ?: ""
                                    val newNotes = if (currentNotes.contains(podcast) && podcast.isNotBlank()) currentNotes
                                                   else if (currentNotes.isBlank()) tagNotes else "$currentNotes • $tagNotes"
                                    val poster = match.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" } ?: existingMatch.imageUrl
                                    val genres = match.genreIds?.mapNotNull { genreMap[it] }?.joinToString(", ") ?: existingMatch.genres
                                    val updated = existingMatch.copy(
                                        title = match.title,
                                        tmdbId = tmdbId,
                                        imageUrl = poster,
                                        rating = match.voteAverage ?: existingMatch.rating,
                                        overview = (match.overview?.ifBlank { existingMatch.overview } ?: existingMatch.overview)?.take(300),
                                        genres = genres,
                                        releaseDate = match.releaseDate ?: existingMatch.releaseDate,
                                        userNotes = newNotes.take(300),
                                        importSource = existingMatch.importSource ?: sourceTag,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                    repository.updateMediaItem(updated)
                                    existingByTmdbId[tmdbId] = updated
                                    existingByNormTitle[canonicalNorm] = updated
                                    updatedCount++
                                } else {
                                    // NEVER auto-insert external podcast recs directly into the user's personal Watchlist!
                                    // Users explicitly add titles from Explore / Podcasts or Curated Lists.
                                }
                            }
                            // If match == null, DISCARD! Never insert unmatched podcast episodes!
                        }
                    }
                }

                repository.deduplicateMediaItems()

                _statusMessage.value = "✓ Synced ${recs.length()} podcast recs: ~$updatedCount existing library items enriched!"
                return@withLock updatedCount
            } else {
                _statusMessage.value = "Podcast sync error: ${json.optString("error", "Unknown error")}"
            }
        } else {
            _statusMessage.value = "Podcast sync returned HTTP $code"
        }
        return@withLock 0
    }

    suspend fun scrubAndEnrichUnmatchedTitles(): Pair<Int, Int> {
        val runtimeKey = userPreferences.tmdbApiKey
        val buildTimeKey = com.example.BuildConfig.TMDB_API_KEY
        val key = if (runtimeKey.isNotEmpty() && runtimeKey != "MY_TMDB_API_KEY") runtimeKey else buildTimeKey

        val allItems = repository.mediaDao.getAllMediaItemsList()
        val watchlistItems = allItems.filter { it.status == MediaStatus.WATCHLIST.name }

        val genreMap = if (key.isNotEmpty() && key != "MY_TMDB_API_KEY") {
            try {
                com.example.data.remote.TmdbClient.tmdbApiService.getGenreList(key).genres.associate { it.id to it.name }
            } catch (e: Exception) { emptyMap() }
        } else emptyMap()

        val itemsToDelete = mutableListOf<MediaItem>()
        var enrichedCount = 0

        for (item in watchlistItems) {
            // 1. User-created and user-curated items are strictly protected from background purges
            if (item.isUserProtected) {
                continue
            }

            // 2. Immediately delete confirmed non-movie episode patterns from legacy podcast sync
            if (item.tmdbId.isNullOrBlank() && MediaTitleSanitizer.isNonMovieEpisode(item.title)) {
                itemsToDelete.add(item)
                continue
            }

            // 3. If unlinked item has no TMDB ID or image:
            if (item.tmdbId.isNullOrEmpty() || item.imageUrl.isNullOrEmpty()) {
                val cleaned = MediaTitleSanitizer.cleanCandidateTitle(item.title)
                if (item.tmdbId.isNullOrBlank() && MediaTitleSanitizer.isNonMovieEpisode(cleaned)) {
                    itemsToDelete.add(item)
                    continue
                }

                if (key.isNotEmpty() && key != "MY_TMDB_API_KEY") {
                    try {
                        val match = com.example.data.remote.TmdbMatchingHelper.searchMovieSmart(
                            com.example.data.remote.TmdbClient.tmdbApiService,
                            key,
                            cleaned,
                            item.releaseDate
                        )

                        if (match != null) {
                            val poster = match.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
                            val genres = match.genreIds?.mapNotNull { genreMap[it] }?.joinToString(", ") ?: item.genres
                            val updated = item.copy(
                                title = match.title,
                                tmdbId = match.id.toString(),
                                imageUrl = poster ?: item.imageUrl,
                                releaseDate = match.releaseDate ?: item.releaseDate,
                                rating = match.voteAverage ?: item.rating,
                                overview = (match.overview?.ifBlank { item.overview } ?: item.overview)?.take(300),
                                genres = genres,
                                updatedAt = System.currentTimeMillis()
                            )
                            repository.updateMediaItem(updated)
                            enrichedCount++
                        }
                        // If no match found: NEVER delete! Retain item gracefully in the database.
                    } catch (e: Exception) {
                        android.util.Log.w(TAG, "Startup enrichment failed for ${item.title}: ${e.message}")
                    }
                }
            }
        }

        if (itemsToDelete.isNotEmpty()) {
            itemsToDelete.map { it.id }.chunked(500).forEach { chunk ->
                repository.deleteMediaItemsByIdList(chunk)
            }
        }

        if (itemsToDelete.isNotEmpty() || enrichedCount > 0) {
            android.util.Log.d(TAG, "Data integrity scrub: Purged ${itemsToDelete.size} non-movies, enriched $enrichedCount titles.")
        }
        return Pair(itemsToDelete.size, enrichedCount)
    }

    fun syncPodcastRecommendations() {
        if (_isSyncingPodcasts.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isSyncingPodcasts.value = true
            try {
                _statusMessage.value = "Fetching Gemini Spark podcast recommendations..."
                val added = syncPodcastRecommendationsInternal()
                if (added > 0) {
                    repository.deduplicateMediaItems()
                    syncWatchlistMetadata(forceAll = false)
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Podcast recommendations sync failed", e)
                _statusMessage.value = "Podcast sync failed: ${e.localizedMessage ?: "Network error"}"
            } finally {
                _isSyncingPodcasts.value = false
            }
        }
    }

    suspend fun purgeAutoImportedPodcastWatchlistIfNeeded(): Int {
        if (userPreferences.hasPurgedAutoPodcastWatchlist) return 0
        val allItems = repository.mediaDao.getAllMediaItemsList()
        val toPurge = allItems.filter { item ->
            item.status == MediaStatus.WATCHLIST.name && item.isAutoPodcastCleanable
        }
        if (toPurge.isNotEmpty()) {
            toPurge.map { it.id }.chunked(500).forEach { chunk ->
                repository.deleteMediaItemsByIdList(chunk)
            }
            android.util.Log.d(TAG, "Purged ${toPurge.size} auto-imported podcast items from Watchlist (protected starred/noted items kept).")
        }
        userPreferences.hasPurgedAutoPodcastWatchlist = true
        return toPurge.size
    }

    init {
        // Run database deduplication on startup to eliminate any duplicate entries
        viewModelScope.launch(Dispatchers.IO) {
            val purgedAuto = purgeAutoImportedPodcastWatchlistIfNeeded()
            val removed = repository.deduplicateMediaItems()
            if (removed > 0 || purgedAuto > 0) {
                android.util.Log.d(TAG, "Startup cleanup: -$purgedAuto auto-podcast, -$removed duplicates.")
            }
            // Scrub and enrich unmatched non-movie podcast episodes
            try {
                val (purged, enriched) = scrubAndEnrichUnmatchedTitles()
                if (purged > 0 || enriched > 0) {
                    android.util.Log.d(TAG, "Startup integrity check: -${purged} non-movies, +${enriched} enriched.")
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Startup scrub failed: ${e.message}")
            }
            // Auto-sync TMDB metadata on launch if items are unpopulated
            kotlinx.coroutines.delay(500)
            syncWatchlistMetadata(forceAll = false)
        }
    }

    fun setEnableBetaFeedback(enabled: Boolean) {
        userPreferences.enableBetaFeedback = enabled
        _enableBetaFeedback.value = enabled
        _statusMessage.value = if (enabled) "Beta feedback button enabled" else "Beta feedback button hidden"
    }

    fun saveGeminiApiKey(key: String) {
        userPreferences.geminiApiKey = key
        _geminiApiKey.value = key.trim()
        _statusMessage.value = if (key.isBlank()) "Gemini API key cleared." else "Gemini API key saved."
        if (key.isNotBlank()) {
            runGeminiProAnalysis()
        }
    }

    fun saveTmdbApiKey(key: String) {
        userPreferences.tmdbApiKey = key
        _tmdbApiKey.value = key.trim()
        _statusMessage.value = if (key.isBlank()) "TMDB API key cleared." else "TMDB API key saved."
        if (key.isNotBlank()) {
            syncWatchlistMetadata(forceAll = false)
        }
    }

    fun saveWatchmodeApiKey(key: String) {
        userPreferences.watchmodeApiKey = key
        _watchmodeApiKey.value = key.trim()
        _statusMessage.value = if (key.isBlank()) "Watchmode API key cleared." else "Watchmode API key saved."
    }

    fun saveOllamaHost(host: String) {
        userPreferences.ollamaHost = host
        _ollamaHost.value = host.trim()
        _statusMessage.value = "Local Ollama host updated: $host"
    }

    fun saveMeshPrimaryHost(host: String) {
        userPreferences.meshPrimaryHost = host
        _meshPrimaryHost.value = host.trim()
        _statusMessage.value = "AI Mesh Primary Node updated: $host"
    }

    fun saveMeshSecondaryHost(host: String) {
        userPreferences.meshSecondaryHost = host
        _meshSecondaryHost.value = host.trim()
        _statusMessage.value = "AI Mesh Secondary Node updated: $host"
    }

    fun probeAiMesh() {
        viewModelScope.launch {
            _isProbingMesh.value = true
            try {
                val (primary, secondary) = com.example.data.remote.AiMeshCoordinator.probeEntireMesh(
                    _meshPrimaryHost.value,
                    _meshSecondaryHost.value
                )
                _meshPrimaryStatus.value = primary
                _meshSecondaryStatus.value = secondary
            } catch (e: Exception) {
                // Ignore probe errors
            } finally {
                _isProbingMesh.value = false
            }
        }
    }

    fun saveGithubToken(token: String) {
        userPreferences.githubToken = token
        _githubToken.value = token.trim()
        _statusMessage.value = "GitHub token saved for Self-Evolving workflows."
    }

    // Theme Management (Supports immediate Dark / Light mode switching)
    private val _isDarkMode = MutableStateFlow(userPreferences.isDarkMode)
    val isDarkMode: StateFlow<Boolean> = _isDarkMode.asStateFlow()

    fun toggleDarkMode() {
        val next = !_isDarkMode.value
        userPreferences.isDarkMode = next
        _isDarkMode.value = next
    }

    // Explore: Gemini Pro Custom Analysis & Curated Content
    private val _geminiAnalysis = MutableStateFlow<GeminiAnalysisResult?>(null)
    val geminiAnalysis: StateFlow<GeminiAnalysisResult?> = _geminiAnalysis.asStateFlow()

    private val _isAnalyzingWithGemini = MutableStateFlow(false)
    val isAnalyzingWithGemini: StateFlow<Boolean> = _isAnalyzingWithGemini.asStateFlow()

    // Curated Podcasts linked to Cinephile Vault
    val podcastEpisodes: List<PodcastEpisode> = listOf(
        PodcastEpisode(
            id = "pod_1",
            showTitle = "The Big Picture",
            episodeTitle = "The Modern Sci-Fi Renaissance: Denis Villeneuve & Beyond",
            duration = "1h 14m",
            description = "Sean Fennessey and Amanda Dobbins break down the resurgence of big-canvas auteur cinema and thematic ambition in modern filmmaking.",
            date = "Recent Release",
            podcastUrl = "https://open.spotify.com/search/The%20Big%20Picture%20Denis%20Villeneuve"
        ),
        PodcastEpisode(
            id = "pod_2",
            showTitle = "The Rewatchables",
            episodeTitle = "Michael Mann's 'Heat': The Masterpiece Breakdown",
            duration = "1h 48m",
            description = "Bill Simmons, Chris Ryan, and Andy Greenwald dive into Mann's definitive LA crime saga, Pacino vs. De Niro, and untouchable cinematography.",
            date = "Classic Deep Dive",
            podcastUrl = "https://open.spotify.com/search/The%20Rewatchables%20Heat%20Michael%20Mann"
        ),
        PodcastEpisode(
            id = "pod_3",
            showTitle = "Blank Check with Griffin & David",
            episodeTitle = "Christopher Nolan: The Non-Linear Epic & 65mm IMAX Craft",
            duration = "2h 18m",
            description = "A deep examination of practical IMAX craft, non-linear narrative architecture, and intense editing rhythms from Memento to Oppenheimer.",
            date = "Director Retrospective",
            podcastUrl = "https://open.spotify.com/search/Blank%20Check%20Christopher%20Nolan"
        ),
        PodcastEpisode(
            id = "pod_4",
            showTitle = "Filmspotting",
            episodeTitle = "Criterion & MUBI: Essential Restorations & Hidden Gems",
            duration = "1h 05m",
            description = "Adam Kempenaar and Josh Larsen highlight overlooked psychological thrillers and foreign language classics worth prioritizing on boutique services.",
            date = "Curation Special",
            podcastUrl = "https://open.spotify.com/search/Filmspotting%20Criterion%20MUBI"
        )
    )

    // Curated Movie News & Industry Trends
    val movieNews: List<MovieNewsItem> = listOf(
        MovieNewsItem(
            id = "news_1",
            title = "Auteur Renaissance: 4K Restorations Announced for 70s Neo-Noirs",
            category = "Restorations",
            summary = "Janus Films and The Criterion Collection unveil new 4K digital transfers with original magnetic audio stems for seminal American New Wave thrillers.",
            source = "Criterion Daily",
            date = "Today"
        ),
        MovieNewsItem(
            id = "news_2",
            title = "Cannes & Venice Festival Laureates Arriving on Premium Streaming",
            category = "Festivals",
            summary = "Boutique curators Neon and MUBI secure exclusive windowing rights for festival standouts ahead of the upcoming awards season.",
            source = "IndieWire",
            date = "Yesterday"
        ),
        MovieNewsItem(
            id = "news_3",
            title = "Physical Media & High-Bitrate Streaming Surge Among Cinephiles",
            category = "Industry",
            summary = "New telemetry reveals viewers watching dense cinematography are migrating toward dedicated high-bitrate streaming and offline local vaults.",
            source = "Variety",
            date = "This Week"
        )
    )

    init {
        runGeminiProAnalysis()
    }

    fun runGeminiProAnalysis() {
        viewModelScope.launch(Dispatchers.IO) {
            _isAnalyzingWithGemini.value = true
            try {
                val watched = watchedItems.value
                val sampleWatched = watched.take(25).map { item ->
                    val genrePart = if (!item.genres.isNullOrEmpty()) " [${item.genres}]" else ""
                    "${item.title}$genrePart"
                }
                val watchlist = allMediaItems.value.filter { it.status == MediaStatus.WATCHLIST.name }.take(15).map { it.title }
                
                // Real-time top genres from the user's watched vault
                val topGenres = watched.mapNotNull { it.genres }
                    .flatMap { it.split(",", "/").map { g -> g.trim() } }
                    .filter { it.isNotEmpty() }
                    .groupingBy { it }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }
                    .take(6)
                    .joinToString { "${it.key} (${it.value})" }

                val userContext = buildString {
                    append("Total watched movies in cinephile vault: ${watched.size}\n")
                    if (topGenres.isNotEmpty()) {
                        append("Dominant vault genres: $topGenres\n")
                    }
                    append("Sample recent titles: ")
                    append(if (sampleWatched.isNotEmpty()) sampleWatched.joinToString(", ") else "Inception, Heat, Blade Runner 2049, Arrival, Oppenheimer")
                    append("\nCurrent watchlist queue: ")
                    append(if (watchlist.isNotEmpty()) watchlist.joinToString(", ") else "Dune: Part Two, Chinatown, Memories of Murder, The Master")
                }

                val prompt = """
                    You are a world-class film scholar and cinema curator analyzing a cinephile's personal movie vault.
                    
                    $userContext
                    
                    Please provide an insightful, highly engaging cinema analysis in valid JSON format with these exact keys:
                    {
                      "headline": "A bold, stylish 3-6 word theme headline capturing their taste profile",
                      "narrative": "A rich 2-3 sentence paragraph analyzing the recurring cinematic aesthetics, themes, existential questions, or visual styles across their titles.",
                      "themes": ["Theme 1", "Theme 2", "Theme 3", "Theme 4"],
                      "auteurConnections": ["Connection/Director 1", "Connection/Director 2"],
                      "recommendations": [
                        {"title": "Film Title 1", "reason": "Specific 1-sentence reason why it connects to their vault"},
                        {"title": "Film Title 2", "reason": "Specific 1-sentence reason why it connects to their vault"},
                        {"title": "Film Title 3", "reason": "Specific 1-sentence reason why it connects to their vault"}
                      ]
                    }
                    Respond ONLY with the JSON object.
                """.trimIndent()

                val apiKey = _geminiApiKey.value.ifEmpty { BuildConfig.GEMINI_API_KEY }
                var analysisResult: GeminiAnalysisResult? = null

                if (apiKey.isNotEmpty() && apiKey != "MY_GEMINI_API_KEY") {
                    try {
                        val request = GeminiGenerateRequest(
                            contents = listOf(
                                GeminiContent(parts = listOf(GeminiPart(text = prompt)))
                            ),
                            generationConfig = GeminiGenerationConfig(temperature = 0.4f)
                        )
                        val response = GeminiClient.apiService.generateContent(apiKey, request)
                        val text = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                        if (!text.isNullOrBlank()) {
                            val cleanJson = text.trim()
                                .removePrefix("```json")
                                .removePrefix("```")
                                .removeSuffix("```")
                                .trim()
                            val json = JSONObject(cleanJson)
                            val headline = json.optString("headline", "Atmospheric Neo-Noir & High-Concept Precision")
                            val narrative = json.optString("narrative", "Your vault reveals a distinct gravitation toward atmospheric tension, morally ambiguous protagonists, and meticulous director-driven visual storytelling.")
                            
                            val themesList = mutableListOf<String>()
                            json.optJSONArray("themes")?.let { arr ->
                                for (i in 0 until arr.length()) themesList.add(arr.getString(i))
                            }
                            if (themesList.isEmpty()) {
                                themesList.addAll(listOf("Neo-Noir Atmosphere", "Existential Sci-Fi", "Moral Ambiguity"))
                            }

                            val auteursList = mutableListOf<String>()
                            json.optJSONArray("auteurConnections")?.let { arr ->
                                for (i in 0 until arr.length()) auteursList.add(arr.getString(i))
                            }
                            if (auteursList.isEmpty()) {
                                auteursList.addAll(listOf("Denis Villeneuve ↔ Christopher Nolan", "Michael Mann ↔ David Fincher"))
                            }

                            val recsList = mutableListOf<Pair<String, String>>()
                            json.optJSONArray("recommendations")?.let { arr ->
                                for (i in 0 until arr.length()) {
                                    val obj = arr.getJSONObject(i)
                                    recsList.add(obj.optString("title") to obj.optString("reason"))
                                }
                            }

                            analysisResult = GeminiAnalysisResult(
                                headline = headline,
                                narrative = narrative,
                                themes = themesList,
                                auteurConnections = auteursList,
                                recommendations = recsList
                            )
                        }
                    } catch (e: Exception) {
                        android.util.Log.e(TAG, "Gemini API call error, applying intelligent vault synthesis", e)
                    }
                }

                if (analysisResult == null) {
                    analysisResult = synthesizeVaultAnalysis(watched.map { it.title }, watchlist)
                }

                _geminiAnalysis.value = analysisResult
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Error running Gemini analysis", e)
            } finally {
                _isAnalyzingWithGemini.value = false
            }
        }
    }

    private fun synthesizeVaultAnalysis(watched: List<String>, watchlist: List<String>): GeminiAnalysisResult {
        val sampleTitles = (watched + watchlist).take(4)
        val titleHighlight = if (sampleTitles.isNotEmpty()) sampleTitles.joinToString(", ") else "Heat, Inception, Blade Runner 2049"
        return GeminiAnalysisResult(
            headline = "Atmospheric Neo-Noir & High-Concept Precision",
            narrative = "Curating across titles like $titleHighlight, your cinematic vault highlights a distinct taste for deliberate pacing, high-stakes moral conflict, and world-building directed by visionary auteurs.",
            themes = listOf("Psychological Thriller", "Auteur Sci-Fi", "Cerebral Crime", "65mm/IMAX Aesthetics"),
            auteurConnections = listOf(
                "Michael Mann ↔ Denis Villeneuve (Tactile, atmospheric realism)",
                "Christopher Nolan ↔ David Fincher (Obsessive structural precision)"
            ),
            recommendations = listOf(
                "Memories of Murder (2003)" to "Masterful investigative tension mirroring your affinity for atmospheric procedural drama.",
                "Thief (1981)" to "The pinnacle of existential neon-lit noir that directly influenced your modern crime favorites.",
                "Solaris (1972)" to "Slow-burn philosophical science fiction expanding on the existential themes in your watchlist."
            )
        )
    }

    /**
     * 1-Tap Watchlist addition directly from Gemini / Explore recommendations.
     * Inserts the title under PENDING_METADATA and immediately triggers TMDB metadata enrichment.
     */
    fun addRecommendationToWatchlist(title: String, reason: String = "") {
        viewModelScope.launch {
            val cleanTitle = title.replace(Regex("\\s*\\(\\d{4}\\)$"), "").trim()
            val item = MediaItem(
                title = cleanTitle,
                userNotes = if (reason.isNotBlank()) "Gemini Recommendation: $reason" else "Recommended by Gemini Pro",
                importSource = "Gemini Pro Explore",
                status = MediaStatus.PENDING_METADATA.name
            )
            repository.insertMediaItem(item)
            _statusMessage.value = "Added \"$cleanTitle\" to your Watchlist!"
            syncWatchlistMetadata(forceAll = false)
        }
    }

    // Casting State
    val discoveredDevices: StateFlow<List<CastDevice>> = CastingManager.discoveredDevices

    // Chatbot State
    private val _chatMessages = MutableStateFlow<List<com.example.data.remote.OllamaChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<com.example.data.remote.OllamaChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatLoading = MutableStateFlow(false)
    val isChatLoading: StateFlow<Boolean> = _isChatLoading.asStateFlow()

    fun sendChatMessage(userMessage: String) {
        if (userMessage.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            _isChatLoading.value = true
            
            // Append user message
            val currentChat = _chatMessages.value.toMutableList()
            currentChat.add(com.example.data.remote.OllamaChatMessage("user", userMessage))
            _chatMessages.value = currentChat

            try {
                // Fetch context
                val watchHistory = watchedItems.value.take(20).joinToString(", ") { it.title }
                val watchlist = allMediaItems.value.filter { it.status == MediaStatus.WATCHLIST.name }.take(20).joinToString(", ") { it.title }

                val systemPrompt = """
                    You are a knowledgeable cinematic research assistant and film companion.
                    
                    USER DATA:
                    - History: ${watchHistory}
                    - Watchlist: ${watchlist}
                    
                    AGENTIC PROTOCOL:
                    1. BE CONVERSATIONAL: Answer questions about movies, give recommendations, and analyze trends.
                    2. PRECISE FEEDBACK: Only if the user explicitly asks for an app change, reports a bug, or suggests a specific new feature, you must trigger a GitHub Issue.
                    3. TRIGGER FORMAT: To trigger an issue, your response MUST conclude with exactly this block:
                       <github_issue>
                       {
                         "title": "[FEATURE/BUG]: Brief Title",
                         "body": "Clear description of the requested change for the Android codebase."
                       }
                       </github_issue>
                       
                    Avoid triggering issues for casual praise or general movie questions.
                """.trimIndent()

                val meshResult = com.example.data.remote.AiMeshCoordinator.resolveActiveNode(
                    primaryHost = meshPrimaryHost.value,
                    secondaryHost = meshSecondaryHost.value
                )

                val (api, modelToUse, nodeName) = if (meshResult != null) {
                    Triple(meshResult.apiService, meshResult.model, meshResult.node.name)
                } else {
                    Triple(com.example.data.remote.OllamaClient.getApiService(ollamaHost.value), "gemma4:e2b", "Local Ollama (${ollamaHost.value.ifBlank { "Local" }})")
                }

                val requestMessages = mutableListOf(com.example.data.remote.OllamaChatMessage("system", systemPrompt))
                requestMessages.addAll(currentChat)

                val request = com.example.data.remote.OllamaChatRequest(
                    model = modelToUse,
                    messages = requestMessages
                )
                val response = api.chat(request)
                
                var replyContent = response.message.content
                
                // --- Agentic Log Persistence (Local Sync) ---
                logConversationLocally(userMessage, replyContent)

                // Intercept Self-Evolution Request
                if (replyContent.contains("<github_issue>")) {
                    val jsonStr = replyContent.substringAfter("<github_issue>").substringBefore("</github_issue>").trim()
                    replyContent = replyContent.replace(Regex("<github_issue>.*</github_issue>", RegexOption.DOT_MATCHES_ALL), "").trim()
                    
                    if (githubToken.value.isNotEmpty()) {
                        createGithubIssue(jsonStr)
                        replyContent += "\n\n*(Agentic Protocol: I have submitted this feature request directly to the GitHub repository to trigger the autonomous coding pipeline.)*"
                    } else {
                        replyContent += "\n\n*(Agentic Protocol: I generated the feature request, but your GitHub Token is missing in Settings. Please add it to enable Self-Evolving capabilities.)*"
                    }
                }

                replyContent += "\n\n*(Synthesized by AI Companion via $nodeName [$modelToUse])*"

                currentChat.add(com.example.data.remote.OllamaChatMessage("assistant", replyContent))
                _chatMessages.value = currentChat
            } catch (e: Exception) {
                val errorMsg = if (e is java.net.ConnectException || e is java.net.SocketTimeoutException || e is java.net.UnknownHostException) {
                    val hostInfo = listOf(meshPrimaryHost.value, meshSecondaryHost.value, ollamaHost.value).filter { it.isNotBlank() }.joinToString(", ")
                    if (hostInfo.isBlank()) {
                        "No local AI host is configured. Please go to Settings (⚙️ > Updates & System) and enter the IP address of your computer running Ollama."
                    } else {
                        "Unable to connect to local AI hosts ($hostInfo). Please ensure your computer is running Ollama on your home Wi-Fi network."
                    }
                } else {
                    "Error connecting to local AI: ${e.message}"
                }
                currentChat.add(com.example.data.remote.OllamaChatMessage("assistant", errorMsg))
                _chatMessages.value = currentChat
            } finally {
                _isChatLoading.value = false
            }
        }
    }

    private fun logConversationLocally(user: String, assistant: String) {
        try {
            val downloadsDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            val logFile = File(downloadsDir, "agent_conversations.jsonl")
            val entry = JSONObject().apply {
                put("timestamp", System.currentTimeMillis())
                put("user", user)
                put("assistant", assistant)
            }
            logFile.appendText(entry.toString() + "\n")
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to log conversation", e)
        }
    }

    private fun createGithubIssue(jsonPayload: String) {
        try {
            val url = URL("https://api.github.com/repos/good-enough-productions/Streamwise/issues")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Authorization", "Bearer ${githubToken.value}")
            connection.setRequestProperty("Accept", "application/vnd.github.v3+json")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true

            connection.outputStream.use { os ->
                val input = jsonPayload.toByteArray(Charsets.UTF_8)
                os.write(input, 0, input.size)
            }

            val responseCode = connection.responseCode
            android.util.Log.d(TAG, "GitHub Issue Creation Response: $responseCode")
            if (responseCode in 200..299) {
                _statusMessage.value = "Feature request submitted to GitHub successfully!"
            } else {
                _statusMessage.value = "Failed to create GitHub issue: $responseCode"
            }
            connection.disconnect()
        } catch (e: Exception) {
            android.util.Log.e(TAG, "GitHub Issue Error", e)
        }
    }

    fun exportToObsidian() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val allItems = repository.allMediaItems.first()
                val downloadsDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                val exportDir = File(downloadsDir, "StreamwiseVault")
                if (!exportDir.exists()) exportDir.mkdirs()

                allItems.forEach { item ->
                    val safeTitle = item.title.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    val file = File(exportDir, "$safeTitle.md")
                    
                    val content = java.lang.StringBuilder().apply {
                        appendLine("---")
                        appendLine("title: \"${item.title}\"")
                        appendLine("status: \"${item.status}\"")
                        if (item.rating != null) appendLine("rating: ${item.rating}")
                        if (!item.genres.isNullOrEmpty()) appendLine("genres: \"${item.genres}\"")
                        if (!item.importSource.isNullOrEmpty()) appendLine("source: \"${item.importSource}\"")
                        appendLine("---")
                        appendLine()
                        appendLine("# ${item.title}")
                        appendLine()
                        if (!item.overview.isNullOrEmpty()) {
                            appendLine("## Overview")
                            appendLine(item.overview)
                            appendLine()
                        }
                        if (!item.userNotes.isNullOrEmpty()) {
                            appendLine("## Personal Notes")
                            appendLine(item.userNotes)
                            appendLine()
                        }
                        if (!item.trivia.isNullOrEmpty()) {
                            appendLine(item.trivia)
                        }
                    }
                    file.writeText(content.toString())
                }
                
                _statusMessage.value = "Exported ${allItems.size} titles to Downloads/StreamwiseVault"
            } catch (e: Exception) {
                _statusMessage.value = "Export failed: ${e.message}"
            }
        }
    }

    fun startDeviceDiscovery() {
        viewModelScope.launch {
            CastingManager.discoverDevices(getApplication())
        }
    }

    fun castToDevice(device: CastDevice, mediaItem: MediaItem) {
        viewModelScope.launch {
            val url = mediaItem.sharedUrl ?: return@launch
            CastingManager.castUrl(device, url)
            _statusMessage.value = "Casting \"${mediaItem.title}\" to ${device.name}..."
        }
    }

    /**
     * Scans Room database when app lifecycle resumes.
     * If an item is in "INTENDING_TO_WATCH" status, triggers check-in bottom sheet configuration.
     */
    fun checkForIntendingToWatchOnResume() {
        viewModelScope.launch {
            val intendingItems = repository.getIntendingToWatchItems()
            if (intendingItems.isNotEmpty()) {
                // Select the most recent intending watch item to prompt
                _activeCheckInItem.value = intendingItems.first()
            }
        }
    }

    /**
     * User clicks a title to signify intent to start watching.
     * Prompts foreground watcher to monitor their status next time they open the app.
     */
    fun startIntendingToWatch(item: MediaItem) {
        viewModelScope.launch {
            val updated = item.copy(status = MediaStatus.INTENDING_TO_WATCH.name, updatedAt = System.currentTimeMillis())
            repository.updateMediaItem(updated)
            _statusMessage.value = "Watching instruction initialized: Let's check in after!"
        }
    }

    /**
     * User clicks "Watch" to signify intent and directly launch into the streaming service.
     * Marks intent for post-watch check-in and triggers native app deep-link or universal search.
     */
    fun launchAndIntendToWatch(context: android.content.Context, item: MediaItem) {
        viewModelScope.launch {
            val updated = item.copy(status = MediaStatus.INTENDING_TO_WATCH.name, updatedAt = System.currentTimeMillis())
            repository.updateMediaItem(updated)

            // Resolve primary available provider
            val allProv = allProviders.value
            val activeOrFreeIds = allProv.filter { it.isActive || it.costPerMonth == 0.0 }.map { it.id }.toSet()
            val primaryProviderId = item.providersList.firstOrNull { activeOrFreeIds.contains(it) } 
                ?: item.providersList.firstOrNull()

            val result = com.example.data.util.StreamingAppLauncher.launchStreamingApp(
                context = context,
                providerId = primaryProviderId,
                movieTitle = item.title,
                fallbackWebUrl = item.sharedUrl
            )
            _statusMessage.value = result.message
        }
    }

    /**
     * Action 1: User finished the movie/show successfully on a provider.
     * Log the watch duration to aggregate exact monthly analytics.
     */
    fun logSessionFinished(item: MediaItem, providerId: String?, durationMinutes: Int, notes: String?) {
        viewModelScope.launch {
            repository.addWatchSession(
                mediaItemId = item.id,
                mediaItemTitle = item.title,
                providerId = providerId,
                durationMinutes = durationMinutes,
                notes = notes
            )
            _activeCheckInItem.value = null
            _statusMessage.value = "Spectacular! \"${item.title}\" logged to History."
        }
    }

    /**
     * Action 2: User watched some of it but did not finish yet.
     * Keeps item in local watchlist, but logs the logged partial watch time.
     */
    fun logSessionPartial(item: MediaItem, providerId: String?, durationMinutes: Int, notes: String?) {
        viewModelScope.launch {
            // Add session log representing partial time
            repository.addWatchSession(
                mediaItemId = item.id,
                mediaItemTitle = item.title,
                providerId = providerId,
                durationMinutes = durationMinutes,
                notes = notes ?: "Partial viewing check-in log."
            )
            // Revert state back to Active Watchlist so user can watch again later
            val updated = item.copy(status = MediaStatus.WATCHLIST.name, updatedAt = System.currentTimeMillis())
            repository.updateMediaItem(updated)
            _activeCheckInItem.value = null
            _statusMessage.value = "logged partial $durationMinutes mins. Active in Watchlist."
        }
    }

    /**
     * Action 3: User watched something else instead.
     * Encourages manual entry of that custom item, and reverts current item to standard watchlist state.
     */
    fun watchedSomethingElse(item: MediaItem, customTitle: String, providerId: String?, durationMinutes: Int) {
        viewModelScope.launch {
            // Revert original item status to standard watchlist state
            val updatedOriginal = item.copy(status = MediaStatus.WATCHLIST.name, updatedAt = System.currentTimeMillis())
            repository.updateMediaItem(updatedOriginal)

            // Add the new title directly as a completed item in one-click history log
            val customItem = MediaItem(
                title = customTitle,
                status = MediaStatus.WATCHED.name,
                providerIds = providerId
            )
            val newId = repository.insertMediaItem(customItem)

            repository.addWatchSession(
                mediaItemId = newId,
                mediaItemTitle = customTitle,
                providerId = providerId,
                durationMinutes = durationMinutes,
                notes = "Ad-hoc entry logged from Check-In feedback loop."
            )

            _activeCheckInItem.value = null
            _statusMessage.value = "Logged standard session for \"$customTitle\"!"
        }
    }

    /**
     * Action 4: User didn't watch anything.
     * Simply returns the item to normal Watchlist state and clears check-in.
     */
    fun clearIntentFlag(item: MediaItem) {
        viewModelScope.launch {
            val updated = item.copy(status = MediaStatus.WATCHLIST.name, updatedAt = System.currentTimeMillis())
            repository.updateMediaItem(updated)
            _activeCheckInItem.value = null
            _statusMessage.value = "Intent checked off. Watchlist restored."
        }
    }

    /**
     * Handles ACTION_SEND Intent shares imported from Safari, Chrome, IMDB or letterboxd.
     * Cleans titles and inserts into database under PENDING_METADATA.
     */
    fun handleAddSharedContent(sharedText: String) {
        viewModelScope.launch {
            val potentialTitle = try {
                extractMovieTitleFromSharedText(sharedText)
            } catch (e: Exception) {
                "Shared Item (${System.currentTimeMillis() % 100})"
            }

            val item = MediaItem(
                title = potentialTitle,
                sharedUrl = extractUrlFromText(sharedText),
                status = MediaStatus.PENDING_METADATA.name
            )
            repository.insertMediaItem(item)
            enqueueTmdbSync(showMessage = false)
            _statusMessage.value = "\"$potentialTitle\" successfully added via Quick Share!"
        }
    }

    /**
     * Inserts standard custom entries manually from inside the App home view.
     */
    fun addCustomWatchlistItem(title: String, associatedProviders: List<String>) {
        viewModelScope.launch {
            if (title.isBlank()) return@launch
            val extractedYear = Regex("""\b(19\d\d|20\d\d)\b""").find(title)?.groupValues?.get(1)
            val cleanTitle = title.replace(Regex("""\s*\(\s*(?:19|20)\d\d\s*\)\s*$"""), "").trim()
            val providerString = if (associatedProviders.isEmpty()) null else associatedProviders.joinToString(",")
            val item = MediaItem(
                title = cleanTitle.ifBlank { title.trim() },
                status = MediaStatus.WATCHLIST.name,
                providerIds = providerString,
                importSource = "Manual Entry",
                releaseDate = extractedYear
            )
            repository.insertMediaItem(item)
            enqueueTmdbSync(showMessage = false)
            _statusMessage.value = "\"${title.trim()}\" added to watchlist!"
        }
    }

    /**
     * Supports multiline add where each non-empty line is treated as one title.
     * Can add to either WATCHLIST or WATCHED vault.
     */
    fun addCustomWatchlistItemsBulk(
        multilineTitles: String, 
        associatedProviders: List<String>,
        userNotes: String? = null,
        importSource: String? = null,
        targetStatus: String = MediaStatus.WATCHLIST.name,
        isStarred: Boolean = false
    ) {
        viewModelScope.launch {
            val titles = multilineTitles
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .toList()

            if (titles.isEmpty()) return@launch

            val providerString = if (associatedProviders.isEmpty()) null else associatedProviders.joinToString(",")
            val isWatched = targetStatus == MediaStatus.WATCHED.name
            val resolvedSource = importSource?.trim()?.ifBlank { null } ?: "Manual Entry"
            val now = System.currentTimeMillis()

            titles.forEach { title ->
                val extractedYear = Regex("""\b(19\d\d|20\d\d)\b""").find(title)?.groupValues?.get(1)
                val cleanTitle = title.replace(Regex("""\s*\(\s*(?:19|20)\d\d\s*\)\s*$"""), "").trim()
                val item = MediaItem(
                    title = cleanTitle.ifBlank { title },
                    status = if (isWatched) MediaStatus.WATCHED.name else MediaStatus.WATCHLIST.name,
                    providerIds = providerString,
                    userNotes = userNotes?.trim()?.ifBlank { null },
                    importSource = resolvedSource,
                    releaseDate = extractedYear,
                    watchedAt = if (isWatched) now else null,
                    isStarred = if (isWatched) false else isStarred
                )
                val newId = repository.insertMediaItem(item)
                if (isWatched) {
                    repository.mediaDao.insertWatchSession(
                        WatchSession(
                            mediaItemId = newId,
                            mediaItemTitle = cleanTitle.ifBlank { title },
                            providerId = associatedProviders.firstOrNull(),
                            durationMinutes = 110,
                            watchedAt = now,
                            notes = userNotes?.trim()?.ifBlank { null }
                        )
                    )
                }
            }

            val destName = if (isWatched) "Watched Diary" else "Watchlist"
            _statusMessage.value = if (titles.size == 1) {
                val displayTitle = titles.first()
                if (!isWatched && associatedProviders.isEmpty()) {
                    "\"$displayTitle\" added to $destName (viewable in All Saved)!"
                } else {
                    "\"$displayTitle\" added to $destName!"
                }
            } else {
                "Added ${titles.size} titles to $destName."
            }

            if (!isWatched) {
                enqueueTmdbSync(showMessage = false)
            }
        }
    }

    /**
     * 1-Tap Watchlist toggle for items viewed inside 3rd-party/curated lists.
     * If the item is already in the database:
     *   - If in watchlist, toggle star priority.
     *   - If in watched, notify user.
     * If not in database:
     *   - Inserts as new Watchlist item with TMDB release date and import source badge.
     */
    fun addOrToggleCuratedItem(curatedItem: com.example.data.model.CuratedListItem, existingMedia: MediaItem?) {
        viewModelScope.launch {
            if (existingMedia != null) {
                if (existingMedia.status != MediaStatus.WATCHED.name) {
                    val newStarred = !existingMedia.isStarred
                    repository.updateStarredStatus(existingMedia.id, newStarred)
                    _statusMessage.value = if (newStarred) {
                        "⭐ Added \"${existingMedia.title}\" to Focus Queue!"
                    } else {
                        "Removed star from \"${existingMedia.title}\"."
                    }
                } else {
                    _statusMessage.value = "\"${existingMedia.title}\" is already in your Watched Diary!"
                }
            } else {
                val item = MediaItem(
                    title = curatedItem.title,
                    status = MediaStatus.WATCHLIST.name,
                    releaseDate = curatedItem.year?.toString(),
                    importSource = curatedItem.badge ?: "Curated List",
                    userNotes = curatedItem.note,
                    isStarred = true,
                    addedAt = System.currentTimeMillis()
                )
                repository.insertMediaItem(item)
                enqueueTmdbSync(showMessage = false)
                _statusMessage.value = "⭐ Added \"${curatedItem.title}\" to Focus Queue & Watchlist!"
            }
        }
    }

    /**
     * 1-Tap mark watched for items viewed inside 3rd-party/curated lists.
     */
    fun markCuratedItemWatched(curatedItem: com.example.data.model.CuratedListItem, existingMedia: MediaItem?, rating: Double? = null) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (existingMedia != null) {
                val updated = existingMedia.copy(
                    status = MediaStatus.WATCHED.name,
                    watchedAt = now,
                    rating = rating ?: existingMedia.rating ?: 7.0,
                    updatedAt = now
                )
                repository.updateMediaItem(updated)
                repository.mediaDao.insertWatchSession(
                    WatchSession(
                        mediaItemId = existingMedia.id,
                        mediaItemTitle = existingMedia.title,
                        providerId = existingMedia.providersList.firstOrNull(),
                        durationMinutes = 110,
                        watchedAt = now
                    )
                )
                _statusMessage.value = "✓ Logged \"${existingMedia.title}\" in Watched Diary!"
            } else {
                val item = MediaItem(
                    title = curatedItem.title,
                    status = MediaStatus.WATCHED.name,
                    releaseDate = curatedItem.year?.toString(),
                    importSource = curatedItem.badge ?: "Curated List",
                    userNotes = curatedItem.note,
                    rating = rating ?: 7.0,
                    watchedAt = now,
                    addedAt = now
                )
                val newId = repository.insertMediaItem(item)
                repository.mediaDao.insertWatchSession(
                    WatchSession(
                        mediaItemId = newId,
                        mediaItemTitle = curatedItem.title,
                        providerId = null,
                        durationMinutes = 110,
                        watchedAt = now
                    )
                )
                enqueueTmdbSync(showMessage = false)
                _statusMessage.value = "✓ Logged \"${curatedItem.title}\" in Watched Diary!"
            }
        }
    }

    /**
     * Moves an existing Watchlist item directly into the Watched Diary (e.g. from Triage Sheet).
     */
    fun moveItemToWatched(item: MediaItem, rating: Double? = null) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = item.copy(
                status = MediaStatus.WATCHED.name,
                watchedAt = now,
                rating = rating ?: item.rating ?: 7.0,
                updatedAt = now
            )
            repository.updateMediaItem(updated)
            repository.mediaDao.insertWatchSession(
                WatchSession(
                    mediaItemId = item.id,
                    mediaItemTitle = item.title,
                    providerId = item.providersList.firstOrNull(),
                    durationMinutes = 110,
                    watchedAt = now
                )
            )
            _statusMessage.value = "✓ Logged \"${item.title}\" to Watched Diary!"
        }
    }

    /**
     * Toggles subscription activity states in Settings/Budget panels to filter lists dynamically.
     */
    fun toggleStreamingProvider(providerId: String, isActive: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val provider = allProviders.value.find { it.id == providerId } ?: return@launch
            val updated = provider.copy(isActive = isActive, updatedAt = System.currentTimeMillis())
            repository.updateStreamingProvider(updated)
            com.example.data.remote.TvQueueBridgeClient.pushCloudServices(
                userPreferences.googleSheetWebhookUrl,
                listOf(
                    com.example.data.remote.CloudServiceState(
                        id = updated.id,
                        name = updated.name,
                        monthlyPrice = updated.costPerMonth,
                        active = updated.isActive,
                        free = updated.costPerMonth == 0.0,
                        color = "#38bdf8",
                        updatedAt = updated.updatedAt
                    )
                )
            )
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private var isSyncing = false

    private fun mapTmdbProviders(providers: List<com.example.data.remote.TmdbProvider>): String? {
        val localIds = mutableListOf<String>()
        for (p in providers) {
            val name = p.providerName.lowercase()
            when {
                name.contains("netflix") -> localIds.add("netflix")
                name.contains("hulu") -> localIds.add("hulu")
                name.contains("max") || name.contains("hbo") -> localIds.add("max")
                name.contains("disney") -> localIds.add("disney")
                name.contains("amazon") || name.contains("prime video") -> localIds.add("prime")
                name.contains("apple tv") || name.contains("apple") -> localIds.add("apple")
                name.contains("criterion") -> localIds.add("criterion")
                name.contains("peacock") -> localIds.add("peacock")
                name.contains("paramount") -> localIds.add("paramount")
                name.contains("mubi") -> localIds.add("mubi")
                name.contains("shudder") -> localIds.add("shudder")
                name.contains("starz") -> localIds.add("starz")
                name.contains("amc") -> localIds.add("amc_plus")
                name.contains("britbox") -> localIds.add("britbox")
                name.contains("tubi") -> localIds.add("tubi")
                name.contains("freevee") -> localIds.add("freevee")
                name.contains("pluto") -> localIds.add("pluto")
                name.contains("kanopy") -> localIds.add("kanopy")
                name.contains("hoopla") -> localIds.add("hoopla")
            }
        }
        val result = localIds.distinct().joinToString(",")
        return result.ifEmpty { "none" }
    }

    fun syncWatchlistMetadata(forceAll: Boolean = false) {
        if (isSyncing) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                isSyncing = true
                val runtimeKey = userPreferences.tmdbApiKey
                val buildTimeKey = com.example.BuildConfig.TMDB_API_KEY
                val key = if (runtimeKey.isNotEmpty() && runtimeKey != "MY_TMDB_API_KEY") runtimeKey else buildTimeKey
                if (key.isEmpty() || key == "MY_TMDB_API_KEY") {
                    _statusMessage.value = "Please configure your TMDB API Key in Settings."
                    return@launch
                }

                val allItems = repository.allMediaItems.first()
                val targetItems = if (forceAll) {
                    allItems.filter { it.status == MediaStatus.WATCHLIST.name || it.status == MediaStatus.PENDING_METADATA.name }
                } else {
                    allItems.filter { 
                        (it.status == MediaStatus.PENDING_METADATA.name) ||
                        ((it.status == MediaStatus.WATCHLIST.name) &&
                        (it.tmdbId.isNullOrEmpty() || it.imageUrl.isNullOrEmpty()))
                    }
                }

                if (targetItems.isEmpty()) {
                    _statusMessage.value = "Watchlist availability is up to date."
                    return@launch
                }

                _statusMessage.value = "Syncing ${targetItems.size} titles from TMDB..."

                val genreMap = try {
                    val resp = com.example.data.remote.TmdbClient.tmdbApiService.getGenreList(key)
                    resp.genres.associate { it.id to it.name }
                } catch (e: Exception) {
                    emptyMap<Int, String>()
                }

                var updatedCount = 0
                for (item in targetItems) {
                    if (!item.isUserProtected && (MediaTitleSanitizer.isNonMovieEpisode(item.title) ||
                        MediaTitleSanitizer.isNonMovieEpisode(MediaTitleSanitizer.cleanCandidateTitle(item.title)))) {
                        repository.deleteMediaItem(item)
                        continue
                    }

                    val cleanTitle = MediaTitleSanitizer.cleanCandidateTitle(item.title)
                    try {
                        val existingMovieId = item.tmdbId?.toIntOrNull()
                        val match: com.example.data.remote.TmdbSearchResult? = if (existingMovieId != null && existingMovieId > 0) {
                            try {
                                val details = com.example.data.remote.TmdbClient.tmdbApiService.getMovieDetails(existingMovieId, key)
                                val normClean = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(cleanTitle)
                                val normDetails = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(details.title ?: "")
                                if (normClean == normDetails || normDetails.contains(normClean) || normClean.contains(normDetails)) {
                                    com.example.data.remote.TmdbSearchResult(
                                        id = details.id,
                                        title = details.title ?: item.title,
                                        overview = details.overview ?: item.overview,
                                        posterPath = details.posterPath,
                                        voteAverage = details.voteAverage ?: item.rating,
                                        releaseDate = details.releaseDate ?: item.releaseDate,
                                        genreIds = details.genres?.map { it.id }
                                    )
                                } else {
                                    // Mismatched TMDB ID (e.g. "Network" wrongly had "The Social Network"): re-search smartly
                                    com.example.data.remote.TmdbMatchingHelper.searchMovieSmart(
                                        com.example.data.remote.TmdbClient.tmdbApiService,
                                        key,
                                        cleanTitle,
                                        item.releaseDate
                                    )
                                }
                            } catch (e: Exception) {
                                com.example.data.remote.TmdbMatchingHelper.searchMovieSmart(
                                    com.example.data.remote.TmdbClient.tmdbApiService,
                                    key,
                                    cleanTitle,
                                    item.releaseDate
                                )
                            }
                        } else {
                            com.example.data.remote.TmdbMatchingHelper.searchMovieSmart(
                                com.example.data.remote.TmdbClient.tmdbApiService,
                                key,
                                cleanTitle,
                                item.releaseDate
                            )
                        }

                        if (match != null) {
                            val movieId = match.id
                            var providersString: String? = null
                            try {
                                val provResp = com.example.data.remote.TmdbClient.tmdbApiService.getWatchProviders(movieId, key)
                                val us = provResp.results?.get("US")
                                val list = mutableListOf<com.example.data.remote.TmdbProvider>()
                                us?.flatrate?.let { list.addAll(it) }
                                us?.free?.let { list.addAll(it) }
                                us?.ads?.let { list.addAll(it) }
                                providersString = mapTmdbProviders(list)
                            } catch (e: Exception) {
                                android.util.Log.w(TAG, "Provider fetch failed for ${item.title}: ${e.message}")
                            }

                            val genres = match.genreIds?.mapNotNull { genreMap[it] }?.joinToString(", ") ?: item.genres
                            val poster = match.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" } ?: item.imageUrl
                            val rating = match.voteAverage ?: item.rating
                            val overview = match.overview?.ifBlank { item.overview } ?: item.overview

                            val resolvedProviders = if (providersString == null || providersString == "none") {
                                if (!item.providerIds.isNullOrBlank() && item.providerIds != "none") item.providerIds else "none"
                            } else {
                                val existingList = item.providersList
                                val tmdbList = providersString.split(",").map { it.trim() }.filter { it.isNotEmpty() && it != "none" }
                                (existingList + tmdbList).distinct().joinToString(",").ifEmpty { "none" }
                            }

                            val updated = item.copy(
                                title = match.title,
                                tmdbId = movieId.toString(),
                                providerIds = resolvedProviders,
                                imageUrl = poster,
                                rating = rating,
                                overview = overview?.take(300),
                                genres = genres,
                                releaseDate = match.releaseDate ?: item.releaseDate,
                                status = if (item.status == MediaStatus.PENDING_METADATA.name) MediaStatus.WATCHLIST.name else item.status,
                                updatedAt = System.currentTimeMillis()
                            )
                            repository.updateMediaItem(updated)
                            updatedCount++
                        } else {
                            // Try TV search if not found in movies
                            try {
                                val tvMatch = com.example.data.remote.TmdbMatchingHelper.searchTvSmart(
                                    com.example.data.remote.TmdbClient.tmdbApiService,
                                    key,
                                    cleanTitle,
                                    item.releaseDate
                                )
                                if (tvMatch != null) {
                                    val tvId = tvMatch.id
                                    var tvProvString: String? = null
                                    try {
                                        val tvProvResp = com.example.data.remote.TmdbClient.tmdbApiService.getTvWatchProviders(tvId, key)
                                        val us = tvProvResp.results?.get("US")
                                        val list = mutableListOf<com.example.data.remote.TmdbProvider>()
                                        us?.flatrate?.let { list.addAll(it) }
                                        us?.free?.let { list.addAll(it) }
                                        us?.ads?.let { list.addAll(it) }
                                        tvProvString = mapTmdbProviders(list)
                                    } catch (e: Exception) {
                                        android.util.Log.w(TAG, "TV provider fetch failed for ${item.title}: ${e.message}")
                                    }

                                    val tvGenres = tvMatch.genreIds?.mapNotNull { genreMap[it] }?.joinToString(", ") ?: item.genres
                                    val tvPoster = tvMatch.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" } ?: item.imageUrl

                                    val resolvedTvProviders = if (tvProvString == null || tvProvString == "none") {
                                        if (!item.providerIds.isNullOrBlank() && item.providerIds != "none") item.providerIds else "none"
                                    } else {
                                        val existingList = item.providersList
                                        val tmdbList = tvProvString.split(",").map { it.trim() }.filter { it.isNotEmpty() && it != "none" }
                                        (existingList + tmdbList).distinct().joinToString(",").ifEmpty { "none" }
                                    }

                                    val updated = item.copy(
                                        title = tvMatch.name,
                                        tmdbId = tvId.toString(),
                                        providerIds = resolvedTvProviders,
                                        imageUrl = tvPoster,
                                        rating = tvMatch.voteAverage ?: item.rating,
                                        overview = (tvMatch.overview?.ifBlank { item.overview } ?: item.overview)?.take(300),
                                        genres = tvGenres,
                                        releaseDate = tvMatch.firstAirDate ?: item.releaseDate,
                                        status = if (item.status == MediaStatus.PENDING_METADATA.name) MediaStatus.WATCHLIST.name else item.status,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                    repository.updateMediaItem(updated)
                                    updatedCount++
                                } else {
                                    // Could not match to TMDB movie or TV:
                                    // NEVER delete user items or unmatchable titles!
                                    // Gracefully preserve them in the watchlist with fallback status.
                                    val fallback = item.copy(
                                        status = MediaStatus.WATCHLIST.name,
                                        providerIds = item.providerIds ?: "none",
                                        updatedAt = System.currentTimeMillis()
                                    )
                                    repository.updateMediaItem(fallback)
                                }
                            } catch (e: Exception) {
                                android.util.Log.w(TAG, "TV search failed for ${item.title}: ${e.message}")
                                val fallback = item.copy(
                                    status = MediaStatus.WATCHLIST.name,
                                    providerIds = item.providerIds ?: "none",
                                    updatedAt = System.currentTimeMillis()
                                )
                                repository.updateMediaItem(fallback)
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.e(TAG, "Failed syncing item ${item.title}: ${e.message}")
                    }
                    kotlinx.coroutines.delay(120)
                }

                repository.deduplicateMediaItems()
                _statusMessage.value = "Synced $updatedCount titles with TMDB streaming availability!"
            } catch (e: Exception) {
                _statusMessage.value = "Sync error: ${e.message}"
            } finally {
                isSyncing = false
            }
        }
    }

    /**
     * Sweeps the entire library (including all WATCHED history) to ensure every item has a
     * verified TMDB ID, canonical title, poster, rating, and genres, then deduplicates.
     */
    fun backfillTmdbMetadataForAll(forceAll: Boolean = false) {
        if (_isBackfillingTmdb.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isBackfillingTmdb.value = true
            try {
                val runtimeKey = userPreferences.tmdbApiKey
                val buildTimeKey = com.example.BuildConfig.TMDB_API_KEY
                val key = if (runtimeKey.isNotEmpty() && runtimeKey != "MY_TMDB_API_KEY") runtimeKey else buildTimeKey

                if (key.isEmpty() || key == "MY_TMDB_API_KEY") {
                    _statusMessage.value = "Please configure your TMDB API Key in Settings first."
                    return@launch
                }

                val allItems = repository.mediaDao.getAllMediaItemsList()
                val targetItems = if (forceAll) {
                    allItems
                } else {
                    allItems.filter { 
                        it.tmdbId.isNullOrBlank() || 
                        it.imageUrl.isNullOrBlank() ||
                        (it.status == MediaStatus.WATCHLIST.name && it.importSource?.contains("Podcast") == true)
                    }
                }

                if (targetItems.isEmpty()) {
                    _statusMessage.value = "All library titles already linked with TMDB IDs."
                    return@launch
                }

                _statusMessage.value = "Enriching TMDB IDs for ${targetItems.size} titles..."
                var enriched = 0
                val genreMap = try {
                    com.example.data.remote.TmdbClient.tmdbApiService.getGenreList(key).genres.associate { it.id to it.name }
                } catch (e: Exception) {
                    emptyMap()
                }

                for ((idx, item) in targetItems.withIndex()) {
                    if (idx % 20 == 0 || idx == targetItems.size - 1) {
                        _backfillProgress.value = "TMDB Linking: ${idx + 1}/${targetItems.size}"
                    }

                    kotlinx.coroutines.delay(60)

                    try {
                        val match = com.example.data.remote.TmdbMatchingHelper.searchMovieSmart(
                            com.example.data.remote.TmdbClient.tmdbApiService,
                            key,
                            item.title,
                            item.releaseDate
                        )

                        if (match != null) {
                            val poster = match.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
                            val genres = match.genreIds?.mapNotNull { genreMap[it] }?.joinToString(", ") ?: item.genres
                            val updated = item.copy(
                                title = match.title,
                                tmdbId = match.id.toString(),
                                imageUrl = poster ?: item.imageUrl,
                                rating = match.voteAverage ?: item.rating,
                                overview = (match.overview?.ifBlank { item.overview } ?: item.overview)?.take(300),
                                genres = genres,
                                releaseDate = match.releaseDate ?: item.releaseDate,
                                updatedAt = System.currentTimeMillis()
                            )
                            repository.updateMediaItem(updated)
                            enriched++
                        } else {
                            val tvMatch = com.example.data.remote.TmdbMatchingHelper.searchTvSmart(
                                com.example.data.remote.TmdbClient.tmdbApiService,
                                key,
                                item.title,
                                item.releaseDate
                            )
                            if (tvMatch != null) {
                                val tvPoster = tvMatch.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
                                val tvGenres = tvMatch.genreIds?.mapNotNull { genreMap[it] }?.joinToString(", ") ?: item.genres
                                val updated = item.copy(
                                    title = tvMatch.name,
                                    tmdbId = tvMatch.id.toString(),
                                    imageUrl = tvPoster ?: item.imageUrl,
                                    rating = tvMatch.voteAverage ?: item.rating,
                                    overview = (tvMatch.overview?.ifBlank { item.overview } ?: item.overview)?.take(300),
                                    genres = tvGenres,
                                    releaseDate = tvMatch.firstAirDate ?: item.releaseDate,
                                    updatedAt = System.currentTimeMillis()
                                )
                                repository.updateMediaItem(updated)
                                enriched++
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.w(TAG, "Backfill error on ${item.title}: ${e.message}")
                    }
                }

                val removed = repository.deduplicateMediaItems()
                _statusMessage.value = "✓ TMDB sync complete: $enriched linked, $removed duplicates cleaned into Watched!"
            } finally {
                _isBackfillingTmdb.value = false
                _backfillProgress.value = ""
            }
        }
    }

    fun triggerImmediateSync(force: Boolean = false) {
        val now = System.currentTimeMillis()
        val lastSync = userPreferences.lastImmediateSyncTime
        val thirtyMinutesMs = 30 * 60 * 1000L
        if (!force && (now - lastSync) < thirtyMinutesMs) {
            android.util.Log.d(TAG, "triggerImmediateSync: Throttled (last synced ${(now - lastSync) / 60000}m ago)")
            return
        }
        userPreferences.lastImmediateSyncTime = now
        syncPodcastRecommendations()
        syncWatchlistMetadata(forceAll = false)
        enqueueTmdbSync(showMessage = false)
    }

    private fun enqueueTmdbSync(showMessage: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<AvailabilitySyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(getApplication()).enqueueUniqueWork(
            AvailabilitySyncWorker.ONE_TIME_WORK_NAME,
            androidx.work.ExistingWorkPolicy.REPLACE,
            request
        )
        if (showMessage) {
            _statusMessage.value = "Fetching streaming availability from TMDB\u2026"
        }
    }

    fun markItemAsWatched(
        item: MediaItem,
        rating: Double? = null,
        serviceUsed: String? = null,
        watchedDate: Long? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val chosenProvider = serviceUsed ?: item.providersList.firstOrNull()
            val now = System.currentTimeMillis()
            val updated = item.copy(
                status = MediaStatus.WATCHED.name,
                watchedAt = watchedDate,
                rating = rating ?: item.rating,
                updatedAt = now
            )
            repository.updateMediaItem(updated)
            repository.mediaDao.insertWatchSession(
                WatchSession(
                    mediaItemId = item.id,
                    mediaItemTitle = item.title,
                    providerId = chosenProvider,
                    durationMinutes = 110,
                    watchedAt = watchedDate ?: now,
                    notes = if (rating != null && rating > 0.0) "Rated ${String.format(java.util.Locale.US, "%.1f", rating)}★ via Streamwise" else null
                )
            )
            _statusMessage.value = "Moved \"${item.title}\" to Watched Diary."
        }
    }

    fun updateWatchDate(item: MediaItem, newWatchedAt: Long?, rating: Double? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = repository.mediaDao.getMediaItemById(item.id) ?: item
            val updated = current.copy(
                watchedAt = newWatchedAt,
                rating = rating ?: current.rating,
                updatedAt = System.currentTimeMillis()
            )
            repository.updateMediaItem(updated)
            _statusMessage.value = "Updated watch details for \"${item.title}\"."
        }
    }

    fun moveItemToWatchlist(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = repository.mediaDao.getMediaItemById(item.id) ?: item
            val updated = current.copy(
                status = MediaStatus.WATCHLIST.name,
                watchedAt = null,
                updatedAt = System.currentTimeMillis()
            )
            repository.updateMediaItem(updated)
            _statusMessage.value = "Moved \"${item.title}\" back to Watchlist."
        }
    }

    suspend fun generateWatchlistShareText(maxCount: Int = 10): String = withContext(Dispatchers.IO) {
        val all = repository.allMediaItems.first()
        val watchlist = all.filter { it.status == MediaStatus.WATCHLIST.name }
        if (watchlist.isEmpty()) {
            return@withContext "🍿 Check out Streamwise — my personal streaming watchlist companion!"
        }
        val sb = StringBuilder()
        sb.appendLine("🍿 Streamwise Watchlist Picks:")
        val sample = watchlist.take(maxCount)
        sample.forEachIndexed { idx, item ->
            val provs = item.providersList.joinToString(", ").ifEmpty { "On Demand" }
            val ratingStr = item.rating?.let { " (${String.format(java.util.Locale.US, "%.1f", it)}★)" } ?: ""
            sb.appendLine("${idx + 1}. ${item.title}$ratingStr — $provs")
        }
        sb.appendLine()
        sb.append("Tracked with Streamwise: Smart Couch-First Movie Vault")
        sb.toString()
    }

    fun deleteItem(item: MediaItem) {
        viewModelScope.launch {
            repository.deleteMediaItem(item)
            _statusMessage.value = "\"${item.title}\" deleted."
        }
    }

    // --- Helper Utilities for Title/Url Extractor Parsing ---

    private fun extractMovieTitleFromSharedText(text: String): String {
        // Standard shared texts: "The Godfather (1972) - IMDb https://www.imdb.com/title/..." 
        // Or simple: "https://www.imdb.com/title/tt0068646/"
        val lines = text.split("\n", "\r").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return "Shared Stream Title"

        val firstLine = lines.first()
        // If first line is a pure URL, try to parse its end path, otherwise use it
        if (firstLine.startsWith("http://") || firstLine.startsWith("https://")) {
            val uri = Uri.parse(firstLine)
            val pathSegments = uri.pathSegments
            return if (pathSegments.isNotEmpty()) {
                val lastSeg = pathSegments.last().replace("-", " ").capitalizeWords()
                if (lastSeg.matches(Regex("[A-Za-z0-9 ]+"))) lastSeg else "Shared Link Title"
            } else {
                "Shared Online Media"
            }
        }

        // Often shares come with title first, and links at the end
        // e.g. "Take a look at Severance on IMDb: https://..."
        var parsed = firstLine
        val imdbPrefix = "Check out "
        if (parsed.startsWith(imdbPrefix, ignoreCase = true)) {
            parsed = parsed.substring(imdbPrefix.length)
        }
        val onImdbIdx = parsed.indexOf(" on IMDb", ignoreCase = true)
        if (onImdbIdx != -1) {
            parsed = parsed.substring(0, onImdbIdx)
        }

        // Strip years or URLs at the end
        val urlIdx = parsed.indexOf("http")
        if (urlIdx != -1) {
            parsed = parsed.substring(0, urlIdx).trim()
        }

        return parsed.trim()
    }

    private fun extractUrlFromText(text: String): String? {
        val words = text.split(Regex("\\s+"))
        return words.find { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
    }

    fun updateMediaItem(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateMediaItem(item)
        }
    }

    /**
     * Toggles priority star status for a media item.
     * Updates Room datastore and delivers an immediate reactive feedback toast.
     */
    fun toggleStarred(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val newStarred = !item.isStarred
            val updated = item.copy(
                isStarred = newStarred,
                updatedAt = System.currentTimeMillis()
            )
            repository.updateMediaItem(updated)
            _statusMessage.value = if (newStarred) "⭐ Tagged \"${item.title}\" as Priority" else "Removed \"${item.title}\" from Priorities"
        }
    }

    fun setServiceUsed(item: MediaItem, providerId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = item.copy(
                providerIds = providerId,
                updatedAt = System.currentTimeMillis()
            )
            repository.updateMediaItem(updated)
        }
    }

    /**
     * Enriches logged watched films with official TMDB ratings, release dates, and genres.
     */
    fun enrichWatchedVaultRatings(batchLimit: Int = 150) {
        if (_isEnrichingVault.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isEnrichingVault.value = true
            _vaultEnrichProgress.value = "Preparing vault enrichment..."
            try {
                val runtimeKey = userPreferences.tmdbApiKey
                val buildTimeKey = com.example.BuildConfig.TMDB_API_KEY
                val key = if (runtimeKey.isNotEmpty() && runtimeKey != "MY_TMDB_API_KEY") runtimeKey else buildTimeKey
                if (key.isEmpty() || key == "MY_TMDB_API_KEY") {
                    _statusMessage.value = "Please configure your TMDB API Key in Settings to enrich ratings."
                    _isEnrichingVault.value = false
                    return@launch
                }

                val allItems = repository.allMediaItems.first()
                val unratedWatched = allItems.filter { 
                    it.status == MediaStatus.WATCHED.name && ((it.rating ?: 0.0) <= 0.0) 
                }.take(batchLimit)

                if (unratedWatched.isEmpty()) {
                    _statusMessage.value = "All watched films are rated!"
                    _vaultEnrichProgress.value = "Vault ratings are fully enriched."
                    _isEnrichingVault.value = false
                    return@launch
                }

                _vaultEnrichProgress.value = "Enriching ${unratedWatched.size} films with TMDB ratings..."

                val genreMap = try {
                    val resp = com.example.data.remote.TmdbClient.tmdbApiService.getGenreList(key)
                    resp.genres.associate { it.id to it.name }
                } catch (e: Exception) {
                    emptyMap<Int, String>()
                }

                var enrichedCount = 0
                val updatedList = mutableListOf<MediaItem>()

                for ((idx, item) in unratedWatched.withIndex()) {
                    _vaultEnrichProgress.value = "Enriching ${idx + 1}/${unratedWatched.size}: ${item.title}"
                    // Respect TMDB rate-limiting
                    delay(250)

                    val cleanTitle = MediaTitleSanitizer.cleanCandidateTitle(item.title)
                    try {
                        val searchResp = com.example.data.remote.TmdbClient.tmdbApiService.searchMovie(key, cleanTitle)
                        val match = searchResp.results.firstOrNull() ?: if (cleanTitle.contains(":")) {
                            val prefix = cleanTitle.substringBefore(":").trim()
                            if (prefix.length >= 3) {
                                com.example.data.remote.TmdbClient.tmdbApiService.searchMovie(key, prefix).results.firstOrNull()
                            } else null
                        } else null

                        if (match != null && match.voteAverage != null && match.voteAverage > 0.0) {
                            val genres = match.genreIds?.mapNotNull { genreMap[it] }?.joinToString(", ")
                            val poster = match.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
                            val updated = item.copy(
                                rating = match.voteAverage,
                                genres = item.genres ?: genres,
                                imageUrl = item.imageUrl ?: poster,
                                tmdbId = item.tmdbId ?: match.id.toString(),
                                releaseDate = item.releaseDate ?: match.releaseDate,
                                updatedAt = System.currentTimeMillis()
                            )
                            updatedList.add(updated)
                            enrichedCount++
                        }
                    } catch (e: Exception) {
                        Log.e("StreamViewModel", "Error enriching ${item.title}", e)
                    }

                    if (updatedList.size >= 25) {
                        repository.updateMediaItems(updatedList.toList())
                        updatedList.clear()
                    }
                }

                if (updatedList.isNotEmpty()) {
                    repository.updateMediaItems(updatedList.toList())
                    updatedList.clear()
                }

                _statusMessage.value = "Enriched $enrichedCount watched films with TMDB ratings."
                _vaultEnrichProgress.value = "Enriched $enrichedCount films."
            } catch (e: Exception) {
                Log.e("StreamViewModel", "Error during vault rating enrichment", e)
                _statusMessage.value = "Enrichment error: ${e.message}"
            } finally {
                _isEnrichingVault.value = false
            }
        }
    }

    // =========================================================================
    // PHASE 2: CUSTOM PLAYLISTS, HISTORY RECOMMENDATIONS & UNIVERSAL SEARCH
    // =========================================================================

    private val _pinnedHomeListIds = MutableStateFlow(loadPinnedHomeListIdsFromPrefs())
    val pinnedHomeListIds: StateFlow<Set<String>> = _pinnedHomeListIds.asStateFlow()

    private fun loadPinnedHomeListIdsFromPrefs(): Set<String> {
        return try {
            val arr = JSONArray(userPreferences.pinnedHomeListIdsJson)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { id -> id.isNotBlank() } }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun togglePinListToHome(listId: String, title: String) {
        val current = _pinnedHomeListIds.value.toMutableSet()
        val pinnedNow = if (current.contains(listId)) {
            current.remove(listId)
            false
        } else {
            current.add(listId)
            true
        }
        val arr = JSONArray()
        current.forEach { arr.put(it) }
        userPreferences.pinnedHomeListIdsJson = arr.toString()
        _pinnedHomeListIds.value = current
        _statusMessage.value = if (pinnedNow) {
            "📌 Pinned \"$title\" to Tonight!"
        } else {
            "Removed \"$title\" from Home page."
        }
    }

    private val _customPlaylists = MutableStateFlow(loadCustomPlaylistsFromPrefs())
    val customPlaylists: StateFlow<List<CuratedList>> = _customPlaylists.asStateFlow()

    private fun loadCustomPlaylistsFromPrefs(): List<CuratedList> {
        return try {
            val raw = userPreferences.customPlaylistsJson
            val arr = JSONArray(raw)
            val list = mutableListOf<CuratedList>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val itemsArr = obj.optJSONArray("items") ?: JSONArray()
                val items = mutableListOf<CuratedListItem>()
                for (j in 0 until itemsArr.length()) {
                    val itemObj = itemsArr.getJSONObject(j)
                    items.add(
                        CuratedListItem(
                            title = itemObj.optString("title"),
                            year = itemObj.optInt("year", 0).takeIf { it > 1800 },
                            badge = itemObj.optString("badge").takeIf { it.isNotBlank() },
                            director = itemObj.optString("director").takeIf { it.isNotBlank() },
                            note = itemObj.optString("note").takeIf { it.isNotBlank() },
                            tmdbId = itemObj.optString("tmdbId").takeIf { it.isNotBlank() }
                        )
                    )
                }
                list.add(
                    CuratedList(
                        id = obj.optString("id"),
                        title = obj.optString("title"),
                        subtitle = obj.optString("subtitle", "${items.size} Titles"),
                        category = CuratedListCategory.CUSTOM,
                        emoji = obj.optString("emoji", "🎞️"),
                        description = obj.optString("description", "Custom Streamwise playlist"),
                        items = items,
                        isCustom = true
                    )
                )
            }
            list
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing custom playlists JSON: ${e.message}")
            emptyList()
        }
    }

    private fun persistCustomPlaylists(lists: List<CuratedList>) {
        val arr = JSONArray()
        lists.forEach { pl ->
            val itemsArr = JSONArray()
            pl.items.forEach { it ->
                itemsArr.put(
                    JSONObject().apply {
                        put("title", it.title)
                        if (it.year != null) put("year", it.year)
                        if (!it.badge.isNullOrBlank()) put("badge", it.badge)
                        if (!it.director.isNullOrBlank()) put("director", it.director)
                        if (!it.note.isNullOrBlank()) put("note", it.note)
                        if (!it.tmdbId.isNullOrBlank()) put("tmdbId", it.tmdbId)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", pl.id)
                    put("title", pl.title)
                    put("subtitle", "${pl.items.size} ${if (pl.items.size == 1) "Title" else "Titles"}")
                    put("emoji", pl.emoji)
                    put("description", pl.description)
                    put("items", itemsArr)
                }
            )
        }
        userPreferences.customPlaylistsJson = arr.toString()
        _customPlaylists.value = lists
    }

    fun createCustomPlaylist(
        title: String,
        subtitle: String = "",
        emoji: String = "🎞️",
        description: String = "",
        rawTitlesText: String = ""
    ): CuratedList? {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return null
        val parsed = if (rawTitlesText.isNotBlank()) {
            CuratedListCatalog.parseAdHocList(rawTitlesText, cleanTitle)
        } else {
            CuratedList(
                id = "custom_${System.currentTimeMillis()}",
                title = cleanTitle,
                subtitle = "0 Titles",
                category = CuratedListCategory.CUSTOM,
                emoji = emoji.ifBlank { "🎞️" },
                description = description.ifBlank { "Custom watch playlist" },
                items = emptyList(),
                isCustom = true
            )
        }
        val finalList = parsed.copy(
            id = "custom_${System.currentTimeMillis()}",
            title = cleanTitle,
            subtitle = subtitle.trim().ifBlank { "${parsed.items.size} ${if (parsed.items.size == 1) "Title" else "Titles"}" },
            emoji = emoji.ifBlank { "🎞️" },
            description = description.trim().ifBlank { "Personal Streamwise playlist" },
            isCustom = true
        )
        persistCustomPlaylists(_customPlaylists.value + finalList)
        _statusMessage.value = "Created playlist \"${finalList.title}\" (${finalList.items.size} films)"
        return finalList
    }

    fun addItemToCustomPlaylist(playlistId: String, item: CuratedListItem) {
        val current = _customPlaylists.value.toMutableList()
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val target = current[idx]
        val normNew = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(item.title)
        if (target.items.any { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) == normNew }) {
            _statusMessage.value = "\"${item.title}\" is already in \"${target.title}\""
            return
        }
        val updatedItems = target.items + item.copy(badge = item.badge ?: "#${target.items.size + 1}")
        current[idx] = target.copy(
            items = updatedItems,
            subtitle = "${updatedItems.size} ${if (updatedItems.size == 1) "Title" else "Titles"}"
        )
        persistCustomPlaylists(current)
        _statusMessage.value = "Added \"${item.title}\" to \"${target.title}\""
    }

    fun removeItemFromCustomPlaylist(playlistId: String, title: String) {
        val current = _customPlaylists.value.toMutableList()
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val target = current[idx]
        val normTarget = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(title)
        val updatedItems = target.items.filterNot {
            com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) == normTarget
        }
        current[idx] = target.copy(
            items = updatedItems,
            subtitle = "${updatedItems.size} ${if (updatedItems.size == 1) "Title" else "Titles"}"
        )
        persistCustomPlaylists(current)
        _statusMessage.value = "Removed \"$title\" from \"${target.title}\""
    }

    fun deleteCustomPlaylist(playlistId: String) {
        val target = _customPlaylists.value.find { it.id == playlistId }
        persistCustomPlaylists(_customPlaylists.value.filterNot { it.id == playlistId })
        if (target != null) {
            _statusMessage.value = "Deleted playlist \"${target.title}\""
        }
    }

    fun resetCustomPlaylistsToDefaults() {
        persistCustomPlaylists(emptyList())
        _statusMessage.value = "Custom playlists reset to built-in catalog."
    }

    // --- Watch-History Recommendation Engine ("Finding Your Next Watch") ---

    private val _selectedHistorySeed = MutableStateFlow<MediaItem?>(null)
    val selectedHistorySeed: StateFlow<MediaItem?> = _selectedHistorySeed.asStateFlow()

    private val _historyRecommendations = MutableStateFlow<List<NextWatchRecommendation>>(emptyList())
    val historyRecommendations: StateFlow<List<NextWatchRecommendation>> = _historyRecommendations.asStateFlow()

    private val _isLoadingHistoryRecs = MutableStateFlow(false)
    val isLoadingHistoryRecs: StateFlow<Boolean> = _isLoadingHistoryRecs.asStateFlow()

    private val _spunNextWatch = MutableStateFlow<NextWatchRecommendation?>(null)
    val spunNextWatch: StateFlow<NextWatchRecommendation?> = _spunNextWatch.asStateFlow()

    val historySeedOptions: StateFlow<List<MediaItem>> = watchedItems
        .map { watched ->
            val recent = watched.sortedByDescending { it.watchedAt ?: 0L }.take(8)
            val topRated = watched.filter { (it.rating ?: 0.0) >= 8.0 }.sortedByDescending { it.rating ?: 0.0 }.take(6)
            (recent + topRated).distinctBy { it.title.trim().lowercase() }.take(12)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tonightQueueMatches: StateFlow<List<NextWatchRecommendation>> = combine(
        allMediaItems,
        allProviders,
        customPlaylists
    ) { items, providers, customLists ->
        computeTonightMatches(items, providers, customLists)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun computeTonightMatches(
        items: List<MediaItem>,
        providers: List<StreamingProvider>,
        customLists: List<CuratedList>
    ): List<NextWatchRecommendation> {
        val watched = items.filter { it.status == MediaStatus.WATCHED.name }
        val watchlist = items.filter { it.status != MediaStatus.WATCHED.name }
        val watchedNorms = watched.map { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }.toSet()
        val watchlistMap = watchlist.associateBy { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }
        val activeIds = providers.filter { it.isActive || it.costPerMonth == 0.0 }.map { it.id }.toSet()

        val topGenreScores = watched.flatMap { it.genres?.split(",", "/") ?: emptyList() }
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()

        val candidates = mutableListOf<Pair<Double, NextWatchRecommendation>>()

        // 1. Score unwatched items already on user's Watchlist
        watchlist.forEach { item ->
            var score = 0.0
            val reasons = mutableListOf<String>()
            if (item.isStarred) {
                score += 4.0
                reasons.add("Priority Pick")
            }
            val matchingActive = item.providersList.filter { activeIds.contains(it) }
            if (matchingActive.isNotEmpty()) {
                score += 3.5
                val pName = providers.find { it.id == matchingActive.first() }?.name ?: matchingActive.first()
                reasons.add("On $pName")
            }
            val genreMatches = (item.genres ?: "").split(",", "/")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .sortedByDescending { topGenreScores[it.lowercase()] ?: 0 }
            val topHit = genreMatches.firstOrNull { (topGenreScores[it.lowercase()] ?: 0) > 0 }
            if (topHit != null) {
                score += 2.0 + ((topGenreScores[topHit.lowercase()] ?: 0) * 0.02)
                reasons.add("Matches your $topHit taste")
            }
            if ((item.rating ?: 0.0) >= 7.0) {
                score += (item.rating ?: 0.0) * 0.2
            }
            if (!item.importSource.isNullOrBlank() && item.importSource.contains("Podcast", ignoreCase = true)) {
                score += 1.5
                reasons.add(item.importSource)
            }

            candidates.add(
                score to NextWatchRecommendation(
                    tmdbId = item.tmdbId,
                    title = item.title,
                    year = item.releaseYear,
                    posterUrl = item.imageUrl,
                    rating = item.rating,
                    overview = item.overview,
                    reason = reasons.take(2).joinToString(" • ").ifBlank { "From your Watchlist" },
                    sourceSeed = "Your Queue & Taste",
                    isInWatchlist = true,
                    isWatched = false,
                    isStarred = item.isStarred,
                    matchingMediaItem = item,
                    availableProviders = item.providersList
                )
            )
        }

        // 2. Surface unwatched highlights from playlists that aren't in Watchlist yet
        val allPlaylists = CuratedListCatalog.getAllLists() + customLists
        allPlaylists.take(8).forEach { pl ->
            pl.items.forEach { cItem ->
                val norm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(cItem.title)
                if (norm.isNotBlank() && !watchedNorms.contains(norm) && !watchlistMap.containsKey(norm)) {
                    val existing = candidates.any { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.second.title) == norm }
                    if (!existing) {
                        val score = if (pl.category == CuratedListCategory.VIBES || pl.category == CuratedListCategory.RECENT) 2.5 else 1.5
                        candidates.add(
                            score to NextWatchRecommendation(
                                tmdbId = cItem.tmdbId,
                                title = cItem.title,
                                year = cItem.year,
                                posterUrl = null,
                                rating = null,
                                overview = cItem.note ?: cItem.director?.let { "Directed by $it" },
                                reason = "From ${pl.emoji} ${pl.title}",
                                sourceSeed = pl.title,
                                isInWatchlist = false,
                                isWatched = false,
                                isStarred = false
                            )
                        )
                    }
                }
            }
        }

        return candidates.sortedByDescending { it.first }.map { it.second }.take(18)
    }

    private fun resolveTmdbKey(): String {
        val runtimeKey = _tmdbApiKey.value
        val buildTimeKey = BuildConfig.TMDB_API_KEY
        return if (runtimeKey.isNotEmpty() && runtimeKey != "MY_TMDB_API_KEY") runtimeKey else buildTimeKey
    }

    fun shuffleNextWatchSeed() {
        val watched = watchedItems.value
        if (watched.isEmpty()) return
        val pool = watched.filter { !it.tmdbId.isNullOrBlank() || it.watchedAt != null }.ifEmpty { watched }
        val currentId = _selectedHistorySeed.value?.id
        val next = pool.filter { it.id != currentId }.randomOrNull() ?: pool.first()
        loadRecommendationsForSeed(next)
    }

    fun spinNextWatch(onlyMyServices: Boolean = true) {
        val pool = if (onlyMyServices) {
            val activeIds = allProviders.value.filter { it.isActive || it.costPerMonth == 0.0 }.map { it.id }.toSet()
            tonightQueueMatches.value.filter { rec -> rec.availableProviders.any { activeIds.contains(it) } }
                .ifEmpty { tonightQueueMatches.value }
        } else {
            (_historyRecommendations.value + tonightQueueMatches.value).distinctBy {
                com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title)
            }
        }
        val currentTitle = _spunNextWatch.value?.title
        val pick = pool.filter { it.title != currentTitle }.randomOrNull() ?: pool.firstOrNull()
        _spunNextWatch.value = pick
        if (pick != null) {
            _statusMessage.value = "🎲 Tonight's Pick: ${pick.title}"
        }
    }

    fun dealThreeTonight(onlyMyServices: Boolean = true) {
        val activeIds = allProviders.value.filter { it.isActive || it.costPerMonth == 0.0 }.map { it.id }.toSet()
        val rawPool = if (onlyMyServices) {
            tonightQueueMatches.value.filter { rec -> rec.availableProviders.any { activeIds.contains(it) } }
                .ifEmpty { tonightQueueMatches.value }
        } else {
            (_historyRecommendations.value + tonightQueueMatches.value).distinctBy {
                com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title)
            }
        }
        val pool = rawPool.ifEmpty {
            allMediaItems.value.filter { it.status != MediaStatus.WATCHED.name }.take(25).map { item ->
                NextWatchRecommendation(
                    tmdbId = item.tmdbId,
                    title = item.title,
                    year = item.releaseYear,
                    posterUrl = item.imageUrl,
                    rating = item.rating,
                    overview = item.overview,
                    reason = "From your saved queue",
                    sourceSeed = item.importSource ?: "Watchlist",
                    isInWatchlist = true,
                    isWatched = false,
                    isStarred = item.isStarred,
                    matchingMediaItem = item,
                    availableProviders = item.providersList
                )
            }
        }
        if (pool.isEmpty()) return

        val used = mutableSetOf<String>()
        fun takeOne(predicate: (NextWatchRecommendation) -> Boolean): NextWatchRecommendation? {
            val hits = pool.filter { rec ->
                val norm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(rec.title)
                !used.contains(norm) && predicate(rec)
            }
            val chosen = hits.take(12).randomOrNull() ?: return null
            used.add(com.example.data.remote.TmdbMatchingHelper.normalizeTitle(chosen.title))
            return chosen
        }

        val slot1 = takeOne { it.isStarred } ?: takeOne { true }
        val slot2 = takeOne { PodcastEpisodeCatalog.getPodcastBadgesForMovie(it.title).isNotEmpty() } ?: takeOne { true }
        val slot3 = takeOne { (it.rating ?: 0.0) >= 7.0 } ?: takeOne { true }

        val dealt = listOfNotNull(
            slot1?.let { "⭐ Top Priority" to it },
            slot2?.let { "🎙️ Podcast Pick" to it },
            slot3?.let { "⚡ Crowd-Pleaser" to it }
        )
        _dealtThreeCards.value = dealt
        if (slot1 != null) {
            _spunNextWatch.value = slot1
        }
    }

    fun openPersonFromStats(personName: String) {
        val clean = personName.trim()
        if (clean.isBlank()) return
        _universalSearchQuery.value = clean
        _universalSearchMode.value = "actors"
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingPersonFilmography.value = true
            try {
                val apiKey = resolveTmdbKey()
                if (apiKey.isBlank() || apiKey == "MY_TMDB_API_KEY") {
                    _statusMessage.value = "Add your TMDB API key in Settings to inspect full filmographies."
                    return@launch
                }
                val resp = TmdbClient.tmdbApiService.searchPerson(apiKey, clean)
                val top = resp.results.firstOrNull()
                if (top != null) {
                    loadPersonFilmography(top.id, top.name)
                } else {
                    _statusMessage.value = "No TMDB credits found for \"$clean\"."
                }
            } catch (e: Exception) {
                _statusMessage.value = "Could not load $clean's filmography: ${e.localizedMessage}"
            } finally {
                _isLoadingPersonFilmography.value = false
            }
        }
    }

    fun prefetchTopStatsFilmographyTotals(names: List<String>) {
        val missing = names.map { it.trim() }.filter { it.isNotBlank() && !_personTotalCredits.value.containsKey(it.lowercase()) }.distinct().take(6)
        if (missing.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val apiKey = resolveTmdbKey()
            if (apiKey.isBlank() || apiKey == "MY_TMDB_API_KEY") return@launch
            for (name in missing) {
                try {
                    val sp = TmdbClient.tmdbApiService.searchPerson(apiKey, name)
                    val top = sp.results.firstOrNull() ?: continue
                    val credits = TmdbClient.tmdbApiService.getPersonMovieCredits(top.id, apiKey)
                    val distinctIds = (credits.cast.map { it.id } + credits.crew.filter { it.job.equals("Director", ignoreCase = true) }.map { it.id }).toSet()
                    if (distinctIds.isNotEmpty()) {
                        savePersonTotalCredit(name, distinctIds.size)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun loadRecommendationsForSeed(seedItem: MediaItem? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingHistoryRecs.value = true
            try {
                val watched = watchedItems.value.ifEmpty { repository.mediaDao.getAllMediaItemsList().filter { it.status == MediaStatus.WATCHED.name } }
                val chosenSeed = seedItem
                    ?: _selectedHistorySeed.value
                    ?: watched.sortedByDescending { it.watchedAt ?: 0L }.firstOrNull()
                if (chosenSeed == null) {
                    _historyRecommendations.value = emptyList()
                    return@launch
                }
                _selectedHistorySeed.value = chosenSeed

                val apiKey = resolveTmdbKey()
                if (apiKey.isBlank() || apiKey == "MY_TMDB_API_KEY") {
                    // Offline taste fallback: match by seed genres & exclude top tonight matches so cards never duplicate
                    val seedGenres = (chosenSeed.genres ?: "").split(",", "/").map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
                    val topTonightNorms = tonightQueueMatches.value.take(6).map {
                        com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title)
                    }.toSet()
                    val allDb = allMediaItems.value.ifEmpty { repository.mediaDao.getAllMediaItemsList() }
                    val watchedNorms = allDb.filter { it.status == MediaStatus.WATCHED.name }
                        .map { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }.toSet()
                    val localSimilar = allDb
                        .filter { it.status != MediaStatus.WATCHED.name }
                        .filter {
                            val norm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title)
                            !topTonightNorms.contains(norm) && !watchedNorms.contains(norm)
                        }
                        .sortedByDescending { item ->
                            val itemGenres = (item.genres ?: "").split(",", "/").map { g -> g.trim().lowercase() }.toSet()
                            val overlap = itemGenres.intersect(seedGenres).size
                            (overlap * 10.0) + (item.rating ?: 0.0)
                        }
                        .take(10)
                        .map { item ->
                            NextWatchRecommendation(
                                tmdbId = item.tmdbId,
                                title = item.title,
                                year = item.releaseYear,
                                posterUrl = item.imageUrl,
                                rating = item.rating,
                                overview = item.overview,
                                reason = "Because you watched ${chosenSeed.title}",
                                sourceSeed = chosenSeed.title,
                                isInWatchlist = true,
                                isWatched = false,
                                isStarred = item.isStarred,
                                matchingMediaItem = item,
                                availableProviders = item.providersList
                            )
                        }
                    _historyRecommendations.value = localSimilar
                    return@launch
                }

                var seedMovieId = chosenSeed.tmdbId?.toIntOrNull()
                if (seedMovieId == null || seedMovieId <= 0) {
                    val match = com.example.data.remote.TmdbMatchingHelper.searchMovieSmart(
                        TmdbClient.tmdbApiService,
                        apiKey,
                        chosenSeed.title,
                        chosenSeed.releaseDate
                    )
                    seedMovieId = match?.id
                }
                if (seedMovieId == null || seedMovieId <= 0) {
                    _historyRecommendations.value = emptyList()
                    return@launch
                }

                val recsDeferred = async {
                    try { TmdbClient.tmdbApiService.getMovieRecommendations(seedMovieId, apiKey).results } catch (_: Exception) { emptyList() }
                }
                val simDeferred = async {
                    try { TmdbClient.tmdbApiService.getSimilarMovies(seedMovieId, apiKey).results } catch (_: Exception) { emptyList() }
                }
                val combined = (recsDeferred.await() + simDeferred.await()).distinctBy { it.id }

                val allDb = allMediaItems.value.ifEmpty { repository.mediaDao.getAllMediaItemsList() }
                val watchedNorms = allDb.filter { it.status == MediaStatus.WATCHED.name }
                    .map { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }.toSet()
                val watchedTmdbIds = allDb.filter { it.status == MediaStatus.WATCHED.name && !it.tmdbId.isNullOrBlank() }
                    .map { it.tmdbId!!.trim() }.toSet()
                val watchlistByNorm = allDb.filter { it.status != MediaStatus.WATCHED.name }
                    .associateBy { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }

                val mapped = combined.filter { res ->
                    val norm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(res.title)
                    !watchedTmdbIds.contains(res.id.toString()) && !watchedNorms.contains(norm)
                }.take(18).map { res ->
                    val norm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(res.title)
                    val wlMatch = watchlistByNorm[norm]
                    NextWatchRecommendation(
                        tmdbId = res.id.toString(),
                        title = res.title,
                        year = res.releaseDate?.take(4)?.toIntOrNull(),
                        posterUrl = res.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" },
                        rating = res.voteAverage,
                        overview = res.overview,
                        reason = "Because you watched ${chosenSeed.title}",
                        sourceSeed = chosenSeed.title,
                        isInWatchlist = wlMatch != null,
                        isWatched = false,
                        isStarred = wlMatch?.isStarred == true,
                        matchingMediaItem = wlMatch,
                        availableProviders = wlMatch?.providersList ?: emptyList()
                    )
                }

                _historyRecommendations.value = mapped
            } catch (e: Exception) {
                Log.e(TAG, "Failed loading watch-history recommendations: ${e.message}", e)
            } finally {
                _isLoadingHistoryRecs.value = false
            }
        }
    }

    // --- Outright Universal Movie & Actor/Director Search ---

    private val _universalSearchQuery = MutableStateFlow("")
    val universalSearchQuery: StateFlow<String> = _universalSearchQuery.asStateFlow()

    private val _universalSearchMode = MutableStateFlow("movies") // "movies" | "actors"
    val universalSearchMode: StateFlow<String> = _universalSearchMode.asStateFlow()

    private val _movieSearchResults = MutableStateFlow<List<UniversalMovieResult>>(emptyList())
    val movieSearchResults: StateFlow<List<UniversalMovieResult>> = _movieSearchResults.asStateFlow()

    private val _personSearchResults = MutableStateFlow<List<PersonSearchCandidate>>(emptyList())
    val personSearchResults: StateFlow<List<PersonSearchCandidate>> = _personSearchResults.asStateFlow()

    private val _selectedPersonFilmography = MutableStateFlow<PersonFilmographyResult?>(null)
    val selectedPersonFilmography: StateFlow<PersonFilmographyResult?> = _selectedPersonFilmography.asStateFlow()

    private val _isSearchingUniversal = MutableStateFlow(false)
    val isSearchingUniversal: StateFlow<Boolean> = _isSearchingUniversal.asStateFlow()

    private val _isLoadingPersonFilmography = MutableStateFlow(false)
    val isLoadingPersonFilmography: StateFlow<Boolean> = _isLoadingPersonFilmography.asStateFlow()

    fun setUniversalSearchMode(mode: String) {
        _universalSearchMode.value = mode
        if (_universalSearchQuery.value.isNotBlank()) {
            performUniversalSearch(_universalSearchQuery.value, mode)
        }
    }

    fun clearSelectedPersonFilmography() {
        _selectedPersonFilmography.value = null
    }

    fun performUniversalSearch(query: String, mode: String = _universalSearchMode.value) {
        _universalSearchQuery.value = query
        _universalSearchMode.value = mode
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) {
            _movieSearchResults.value = emptyList()
            _personSearchResults.value = emptyList()
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            _isSearchingUniversal.value = true
            try {
                val apiKey = resolveTmdbKey()
                val allDb = allMediaItems.value.ifEmpty { repository.mediaDao.getAllMediaItemsList() }
                val dbByTmdb = allDb.filter { !it.tmdbId.isNullOrBlank() }.associateBy { it.tmdbId!!.trim() }
                val dbByNorm = allDb.associateBy { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }

                if (mode == "actors") {
                    _selectedPersonFilmography.value = null
                    if (apiKey.isBlank() || apiKey == "MY_TMDB_API_KEY") {
                        _personSearchResults.value = emptyList()
                        _statusMessage.value = "Configure your TMDB API key in Settings to search actors & directors."
                        return@launch
                    }
                    val resp = TmdbClient.tmdbApiService.searchPerson(apiKey, cleanQuery)
                    val candidates = resp.results.take(12).map { p ->
                        val known = p.knownFor?.mapNotNull { it.title ?: it.name }?.take(3)?.joinToString(", ") ?: ""
                        PersonSearchCandidate(
                            id = p.id,
                            name = p.name,
                            profileUrl = p.profilePath?.let { "https://image.tmdb.org/t/p/w185$it" },
                            department = p.knownForDepartment,
                            knownForSummary = known
                        )
                    }
                    _personSearchResults.value = candidates
                    if (candidates.size == 1) {
                        loadPersonFilmography(candidates.first().id, candidates.first().name)
                    }
                } else {
                    // Movies & TV mode: combine local matches + live TMDB results
                    val localMatches = allDb.filter { it.title.contains(cleanQuery, ignoreCase = true) }
                        .take(10)
                        .map { item ->
                            UniversalMovieResult(
                                tmdbId = item.tmdbId,
                                title = item.title,
                                year = item.releaseYear,
                                releaseDate = item.releaseDate,
                                posterUrl = item.imageUrl,
                                rating = item.rating,
                                overview = item.overview,
                                genres = item.genres,
                                isInWatchlist = item.status != MediaStatus.WATCHED.name,
                                isWatched = item.status == MediaStatus.WATCHED.name,
                                isStarred = item.isStarred,
                                matchingMediaItem = item,
                                mediaType = "Library"
                            )
                        }

                    if (apiKey.isBlank() || apiKey == "MY_TMDB_API_KEY") {
                        _movieSearchResults.value = localMatches
                        return@launch
                    }

                    val movieDeferred = async {
                        try { TmdbClient.tmdbApiService.searchMovie(apiKey, cleanQuery).results } catch (_: Exception) { emptyList() }
                    }
                    val tvDeferred = async {
                        try { TmdbClient.tmdbApiService.searchTv(apiKey, cleanQuery).results } catch (_: Exception) { emptyList() }
                    }

                    val remoteMovies = movieDeferred.await().take(15).map { m ->
                        val existing = dbByTmdb[m.id.toString()] ?: dbByNorm[com.example.data.remote.TmdbMatchingHelper.normalizeTitle(m.title)]
                        UniversalMovieResult(
                            tmdbId = m.id.toString(),
                            title = m.title,
                            year = m.releaseDate?.take(4)?.toIntOrNull(),
                            releaseDate = m.releaseDate,
                            posterUrl = m.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" } ?: existing?.imageUrl,
                            rating = m.voteAverage,
                            overview = m.overview,
                            genres = existing?.genres,
                            isInWatchlist = existing != null && existing.status != MediaStatus.WATCHED.name,
                            isWatched = existing?.status == MediaStatus.WATCHED.name,
                            isStarred = existing?.isStarred == true,
                            matchingMediaItem = existing,
                            mediaType = "Movie"
                        )
                    }

                    val remoteTv = tvDeferred.await().take(5).map { tv ->
                        val existing = dbByTmdb[tv.id.toString()] ?: dbByNorm[com.example.data.remote.TmdbMatchingHelper.normalizeTitle(tv.name)]
                        UniversalMovieResult(
                            tmdbId = tv.id.toString(),
                            title = tv.name,
                            year = tv.firstAirDate?.take(4)?.toIntOrNull(),
                            releaseDate = tv.firstAirDate,
                            posterUrl = tv.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" } ?: existing?.imageUrl,
                            rating = tv.voteAverage,
                            overview = tv.overview,
                            genres = existing?.genres,
                            isInWatchlist = existing != null && existing.status != MediaStatus.WATCHED.name,
                            isWatched = existing?.status == MediaStatus.WATCHED.name,
                            isStarred = existing?.isStarred == true,
                            matchingMediaItem = existing,
                            mediaType = "TV"
                        )
                    }

                    val merged = (remoteMovies + remoteTv + localMatches)
                        .distinctBy { (it.tmdbId ?: "") + "|" + com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }
                    _movieSearchResults.value = merged
                }
            } catch (e: Exception) {
                Log.e(TAG, "Universal search failed: ${e.message}", e)
            } finally {
                _isSearchingUniversal.value = false
            }
        }
    }

    fun loadPersonFilmography(personId: Int, personNameHint: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingPersonFilmography.value = true
            try {
                val apiKey = resolveTmdbKey()
                if (apiKey.isBlank() || apiKey == "MY_TMDB_API_KEY") {
                    _statusMessage.value = "Configure your TMDB API key in Settings to view filmographies."
                    return@launch
                }

                val detailsDeferred = async {
                    try { TmdbClient.tmdbApiService.getPersonDetails(personId, apiKey) }
                    catch (_: Exception) { TmdbPersonDetails(id = personId, name = personNameHint ?: "Actor / Director") }
                }
                val creditsDeferred = async {
                    TmdbClient.tmdbApiService.getPersonMovieCredits(personId, apiKey)
                }

                val person = detailsDeferred.await()
                val credits = creditsDeferred.await()

                val allDb = allMediaItems.value.ifEmpty { repository.mediaDao.getAllMediaItemsList() }
                val dbByTmdb = allDb.filter { !it.tmdbId.isNullOrBlank() }.associateBy { it.tmdbId!!.trim() }
                val dbByNorm = allDb.associateBy { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }

                val castEntries = credits.cast.map { it to (it.character?.takeIf { c -> c.isNotBlank() } ?: "Actor") }
                val directorEntries = credits.crew.filter { it.job.equals("Director", ignoreCase = true) }
                    .map { it to "Director" }

                val mergedCredits = (castEntries + directorEntries)
                    .filter { !it.first.title.isNullOrBlank() }
                    .groupBy { it.first.id }
                    .map { (_, group) ->
                        val credit = group.first().first
                        val roleLabel = group.map { it.second }.distinct().joinToString(" • ")
                        credit to roleLabel
                    }
                    .sortedWith(
                        compareByDescending<Pair<com.example.data.remote.TmdbPersonCreditItem, String>> {
                            (it.first.popularity ?: 0.0) + ((it.first.voteCount ?: 0) * 0.01)
                        }.thenByDescending { it.first.releaseDate ?: "" }
                    )

                savePersonTotalCredit(person.name, mergedCredits.size)
                if (!personNameHint.isNullOrBlank() && !personNameHint.equals(person.name, ignoreCase = true)) {
                    savePersonTotalCredit(personNameHint, mergedCredits.size)
                }

                val items = mergedCredits.take(80).map { (credit, role) ->
                    val title = credit.title ?: "Untitled"
                    val norm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(title)
                    val existing = dbByTmdb[credit.id.toString()] ?: dbByNorm[norm]
                    val age = ActorAgeCalculator.calculateAgeAtRelease(
                        birthday = person.birthday,
                        releaseDate = credit.releaseDate
                    )
                    PersonFilmographyItem(
                        tmdbId = credit.id.toString(),
                        title = title,
                        releaseDate = credit.releaseDate,
                        year = credit.releaseDate?.take(4)?.toIntOrNull(),
                        posterUrl = credit.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" } ?: existing?.imageUrl,
                        rating = credit.voteAverage,
                        overview = credit.overview,
                        roleLabel = role,
                        actorAgeAtRelease = age,
                        isWatched = existing?.status == MediaStatus.WATCHED.name,
                        isInWatchlist = existing != null && existing.status != MediaStatus.WATCHED.name,
                        isStarred = existing?.isStarred == true,
                        matchingMediaItem = existing
                    )
                }

                val watchedCount = items.count { it.isWatched }
                _selectedPersonFilmography.value = PersonFilmographyResult(
                    personId = person.id,
                    name = person.name,
                    department = if (directorEntries.size > castEntries.size) "Directing" else "Acting",
                    birthday = person.birthday,
                    deathday = person.deathday,
                    placeOfBirth = person.placeOfBirth,
                    profileUrl = person.profilePath?.let { "https://image.tmdb.org/t/p/w185$it" },
                    items = items,
                    watchedCount = watchedCount,
                    totalCount = items.size
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed loading filmography for $personId: ${e.message}", e)
                _statusMessage.value = "Could not load filmography: ${e.localizedMessage}"
            } finally {
                _isLoadingPersonFilmography.value = false
            }
        }
    }

    fun addUniversalMovieToWatchlist(
        title: String,
        tmdbId: String? = null,
        posterUrl: String? = null,
        releaseDate: String? = null,
        rating: Double? = null,
        overview: String? = null,
        sourceTag: String = "Streamwise Explore",
        starPriority: Boolean = false
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val allDb = repository.mediaDao.getAllMediaItemsList()
            val norm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(title)
            val existing = (if (!tmdbId.isNullOrBlank()) allDb.find { it.tmdbId == tmdbId } else null)
                ?: allDb.find { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) == norm }

            if (existing != null) {
                if (existing.status == MediaStatus.WATCHED.name) {
                    _statusMessage.value = "\"${existing.title}\" is already in your Watched Diary!"
                } else {
                    val newStarred = if (starPriority) !existing.isStarred else true
                    repository.updateStarredStatus(existing.id, newStarred)
                    _statusMessage.value = if (newStarred) "⭐ Tagged \"${existing.title}\" as Priority!" else "Removed priority from \"${existing.title}\"."
                }
            } else {
                val item = MediaItem(
                    title = title,
                    tmdbId = tmdbId,
                    imageUrl = posterUrl,
                    releaseDate = releaseDate,
                    rating = rating,
                    overview = overview?.take(300),
                    importSource = sourceTag,
                    status = MediaStatus.WATCHLIST.name,
                    isStarred = starPriority,
                    addedAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
                repository.insertMediaItem(item)
                _statusMessage.value = "Added \"$title\" to Watchlist!"
                syncWatchlistMetadata(forceAll = false)
            }
            refreshSearchResultFlags()
        }
    }

    fun markUniversalMovieWatched(
        title: String,
        tmdbId: String? = null,
        posterUrl: String? = null,
        releaseDate: String? = null,
        rating: Double? = null,
        overview: String? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val allDb = repository.mediaDao.getAllMediaItemsList()
            val norm = com.example.data.remote.TmdbMatchingHelper.normalizeTitle(title)
            val existing = (if (!tmdbId.isNullOrBlank()) allDb.find { it.tmdbId == tmdbId } else null)
                ?: allDb.find { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) == norm }

            if (existing != null) {
                val updated = existing.copy(
                    status = MediaStatus.WATCHED.name,
                    watchedAt = now,
                    tmdbId = existing.tmdbId ?: tmdbId,
                    imageUrl = existing.imageUrl ?: posterUrl,
                    rating = existing.rating ?: rating,
                    updatedAt = now
                )
                repository.updateMediaItem(updated)
                repository.mediaDao.insertWatchSession(
                    WatchSession(
                        mediaItemId = existing.id,
                        mediaItemTitle = existing.title,
                        providerId = existing.providersList.firstOrNull(),
                        durationMinutes = 110,
                        watchedAt = now
                    )
                )
            } else {
                val item = MediaItem(
                    title = title,
                    tmdbId = tmdbId,
                    imageUrl = posterUrl,
                    releaseDate = releaseDate,
                    rating = rating,
                    overview = overview?.take(300),
                    importSource = "Streamwise Explore",
                    status = MediaStatus.WATCHED.name,
                    watchedAt = now,
                    addedAt = now,
                    updatedAt = now
                )
                val newId = repository.insertMediaItem(item)
                repository.mediaDao.insertWatchSession(
                    WatchSession(
                        mediaItemId = newId,
                        mediaItemTitle = title,
                        providerId = null,
                        durationMinutes = 110,
                        watchedAt = now
                    )
                )
            }
            _statusMessage.value = "✓ Logged \"$title\" to Watched Diary!"
            refreshSearchResultFlags()
        }
    }

    private suspend fun refreshSearchResultFlags() {
        val allDb = repository.mediaDao.getAllMediaItemsList()
        val dbByTmdb = allDb.filter { !it.tmdbId.isNullOrBlank() }.associateBy { it.tmdbId!!.trim() }
        val dbByNorm = allDb.associateBy { com.example.data.remote.TmdbMatchingHelper.normalizeTitle(it.title) }

        _movieSearchResults.value = _movieSearchResults.value.map { r ->
            val m = (if (!r.tmdbId.isNullOrBlank()) dbByTmdb[r.tmdbId] else null)
                ?: dbByNorm[com.example.data.remote.TmdbMatchingHelper.normalizeTitle(r.title)]
            r.copy(
                isInWatchlist = m != null && m.status != MediaStatus.WATCHED.name,
                isWatched = m?.status == MediaStatus.WATCHED.name,
                isStarred = m?.isStarred == true,
                matchingMediaItem = m
            )
        }

        _historyRecommendations.value = _historyRecommendations.value.map { r ->
            val m = (if (!r.tmdbId.isNullOrBlank()) dbByTmdb[r.tmdbId] else null)
                ?: dbByNorm[com.example.data.remote.TmdbMatchingHelper.normalizeTitle(r.title)]
            r.copy(
                isInWatchlist = m != null && m.status != MediaStatus.WATCHED.name,
                isWatched = m?.status == MediaStatus.WATCHED.name,
                isStarred = m?.isStarred == true,
                matchingMediaItem = m
            )
        }

        _selectedPersonFilmography.value?.let { pf ->
            val updatedItems = pf.items.map { item ->
                val m = dbByTmdb[item.tmdbId] ?: dbByNorm[com.example.data.remote.TmdbMatchingHelper.normalizeTitle(item.title)]
                item.copy(
                    isWatched = m?.status == MediaStatus.WATCHED.name,
                    isInWatchlist = m != null && m.status != MediaStatus.WATCHED.name,
                    isStarred = m?.isStarred == true,
                    matchingMediaItem = m
                )
            }
            _selectedPersonFilmography.value = pf.copy(
                items = updatedItems,
                watchedCount = updatedItems.count { it.isWatched }
            )
        }
    }

    private fun String.capitalizeWords(): String {
        return split(" ").joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { it.uppercase() }
        }
    }
}

/**
 * Custom Factory allowing constructor injection for MediaRepository without generating runtime build/Hilt crashes.
 */
class StreamViewModelFactory(
    private val application: Application,
    private val repository: MediaRepository,
    private val userPreferences: UserPreferencesManager
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(StreamViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return StreamViewModel(application, repository, userPreferences) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
