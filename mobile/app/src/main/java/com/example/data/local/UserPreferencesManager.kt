package com.example.data.local

import android.content.Context

/**
 * Manages user-configurable preferences stored in SharedPreferences.
 * Provides runtime-settable API keys that supplement (and take priority over) build-time values.
 */
class UserPreferencesManager(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var tmdbApiKey: String
        get() = prefs.getString(KEY_TMDB_API_KEY, "") ?: ""
        set(value) { prefs.edit().putString(KEY_TMDB_API_KEY, value.trim()).apply() }

    var ollamaHost: String
        get() = prefs.getString(KEY_OLLAMA_HOST, "") ?: ""
        set(value) { prefs.edit().putString(KEY_OLLAMA_HOST, value.trim()).apply() }

    var meshPrimaryHost: String
        get() = prefs.getString(KEY_MESH_PRIMARY_HOST, "") ?: ""
        set(value) { prefs.edit().putString(KEY_MESH_PRIMARY_HOST, value.trim()).apply() }

    var meshSecondaryHost: String
        get() = prefs.getString(KEY_MESH_SECONDARY_HOST, "") ?: ""
        set(value) { prefs.edit().putString(KEY_MESH_SECONDARY_HOST, value.trim()).apply() }

    var preferMeshCoordinator: Boolean
        get() = prefs.getBoolean(KEY_PREFER_MESH_COORDINATOR, true)
        set(value) { prefs.edit().putBoolean(KEY_PREFER_MESH_COORDINATOR, value).apply() }

    var githubToken: String
        get() = prefs.getString(KEY_GITHUB_TOKEN, "") ?: ""
        set(value) { prefs.edit().putString(KEY_GITHUB_TOKEN, value.trim()).apply() }

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API_KEY, "") ?: ""
        set(value) { prefs.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply() }

    var watchmodeApiKey: String
        get() = prefs.getString(KEY_WATCHMODE_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_WATCHMODE_API_KEY, value).apply()

    var isDarkMode: Boolean
        get() = prefs.getBoolean(KEY_DARK_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_DARK_MODE, value).apply()

    var enableBetaFeedback: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_BETA_FEEDBACK, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_BETA_FEEDBACK, value).apply()

    var googleSheetWebhookUrl: String
        get() = prefs.getString(KEY_GOOGLE_SHEET_WEBHOOK_URL, DEFAULT_WEBHOOK_URL)?.ifBlank { DEFAULT_WEBHOOK_URL } ?: DEFAULT_WEBHOOK_URL
        set(value) = prefs.edit().putString(KEY_GOOGLE_SHEET_WEBHOOK_URL, value.trim()).apply()

    var isSpotlightCollapsed: Boolean
        get() = prefs.getBoolean(KEY_SPOTLIGHT_COLLAPSED, false)
        set(value) = prefs.edit().putBoolean(KEY_SPOTLIGHT_COLLAPSED, value).apply()

    var letterboxdUsername: String
        get() = prefs.getString(KEY_LETTERBOXD_USERNAME, DEFAULT_LETTERBOXD_USERNAME)?.ifBlank { DEFAULT_LETTERBOXD_USERNAME } ?: DEFAULT_LETTERBOXD_USERNAME
        set(value) = prefs.edit().putString(KEY_LETTERBOXD_USERNAME, value.trim()).apply()

    var customPlaylistsJson: String
        get() = prefs.getString(KEY_CUSTOM_PLAYLISTS_JSON, "[]") ?: "[]"
        set(value) = prefs.edit().putString(KEY_CUSTOM_PLAYLISTS_JSON, value).apply()

    var userName: String
        get() = prefs.getString(KEY_USER_NAME, "Cinephile") ?: "Cinephile"
        set(value) = prefs.edit().putString(KEY_USER_NAME, value.trim()).apply()

    var lastLetterboxdSyncTime: Long
        get() = prefs.getLong(KEY_LAST_LETTERBOXD_SYNC_TIME, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_LETTERBOXD_SYNC_TIME, value).apply()

    var lastImmediateSyncTime: Long
        get() = prefs.getLong(KEY_LAST_IMMEDIATE_SYNC_TIME, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_IMMEDIATE_SYNC_TIME, value).apply()

    var isGridView: Boolean
        get() = prefs.getBoolean(KEY_IS_GRID_VIEW, true)
        set(value) = prefs.edit().putBoolean(KEY_IS_GRID_VIEW, value).apply()

    var hasCompletedOnboarding: Boolean
        get() = prefs.getBoolean(KEY_HAS_COMPLETED_ONBOARDING, false)
        set(value) = prefs.edit().putBoolean(KEY_HAS_COMPLETED_ONBOARDING, value).apply()

    var lastSeenVersionCode: Int
        get() = prefs.getInt(KEY_LAST_SEEN_VERSION_CODE, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_SEEN_VERSION_CODE, value).apply()

    var hasPurgedAutoPodcastWatchlist: Boolean
        get() = prefs.getBoolean(KEY_PURGED_AUTO_PODCAST_WATCHLIST, false)
        set(value) = prefs.edit().putBoolean(KEY_PURGED_AUTO_PODCAST_WATCHLIST, value).apply()

    var pinnedHomeListIdsJson: String
        get() = prefs.getString(KEY_PINNED_HOME_LIST_IDS_JSON, "[]") ?: "[]"
        set(value) = prefs.edit().putString(KEY_PINNED_HOME_LIST_IDS_JSON, value).apply()

    var isDeveloperMode: Boolean
        get() = prefs.getBoolean(KEY_DEVELOPER_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_DEVELOPER_MODE, value).apply()

    var tonightVariant: String
        get() = prefs.getString(KEY_TONIGHT_VARIANT, "A") ?: "A"
        set(value) = prefs.edit().putString(KEY_TONIGHT_VARIANT, if (value == "B") "B" else "A").apply()

    var isTonightVariantLocked: Boolean
        get() = prefs.getBoolean(KEY_TONIGHT_VARIANT_LOCKED, false)
        set(value) = prefs.edit().putBoolean(KEY_TONIGHT_VARIANT_LOCKED, value).apply()

    var monetizationModel: String
        get() = prefs.getString(KEY_MONETIZATION_MODEL, "patron") ?: "patron"
        set(value) = prefs.edit().putString(KEY_MONETIZATION_MODEL, if (value == "plus") "plus" else "patron").apply()

    var isMonetizationLocked: Boolean
        get() = prefs.getBoolean(KEY_MONETIZATION_LOCKED, false)
        set(value) = prefs.edit().putBoolean(KEY_MONETIZATION_LOCKED, value).apply()

    var isPreviewPlusUnlocked: Boolean
        get() = prefs.getBoolean(KEY_PREVIEW_PLUS_UNLOCKED, false)
        set(value) = prefs.edit().putBoolean(KEY_PREVIEW_PLUS_UNLOCKED, value).apply()

    var personTotalCreditsJson: String
        get() = prefs.getString(KEY_PERSON_TOTAL_CREDITS_JSON, "{}") ?: "{}"
        set(value) = prefs.edit().putString(KEY_PERSON_TOTAL_CREDITS_JSON, value).apply()

    companion object {
        private const val PREFS_NAME = "user_preferences"
        private const val KEY_TMDB_API_KEY = "tmdb_api_key"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_WATCHMODE_API_KEY = "watchmode_api_key"
        private const val KEY_OLLAMA_HOST = "ollama_host"
        private const val KEY_MESH_PRIMARY_HOST = "mesh_primary_host"
        private const val KEY_MESH_SECONDARY_HOST = "mesh_secondary_host"
        private const val KEY_PREFER_MESH_COORDINATOR = "prefer_mesh_coordinator"
        private const val KEY_GITHUB_TOKEN = "github_token"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_ENABLE_BETA_FEEDBACK = "enable_beta_feedback"
        private const val KEY_GOOGLE_SHEET_WEBHOOK_URL = "google_sheet_webhook_url"
        private const val KEY_SPOTLIGHT_COLLAPSED = "spotlight_collapsed"
        private const val KEY_LETTERBOXD_USERNAME = "letterboxd_username"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_LAST_LETTERBOXD_SYNC_TIME = "last_letterboxd_sync_time"
        private const val KEY_LAST_IMMEDIATE_SYNC_TIME = "last_immediate_sync_time"
        private const val KEY_IS_GRID_VIEW = "is_grid_view"
        private const val KEY_HAS_COMPLETED_ONBOARDING = "has_completed_onboarding"
        private const val KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code"
        private const val KEY_CUSTOM_PLAYLISTS_JSON = "custom_playlists_json"
        private const val KEY_PURGED_AUTO_PODCAST_WATCHLIST = "purged_auto_podcast_watchlist"
        private const val KEY_PINNED_HOME_LIST_IDS_JSON = "pinned_home_list_ids_json"
        private const val KEY_DEVELOPER_MODE = "developer_mode"
        private const val KEY_TONIGHT_VARIANT = "tonight_variant"
        private const val KEY_TONIGHT_VARIANT_LOCKED = "tonight_variant_locked"
        private const val KEY_MONETIZATION_MODEL = "monetization_model"
        private const val KEY_MONETIZATION_LOCKED = "monetization_locked"
        private const val KEY_PREVIEW_PLUS_UNLOCKED = "preview_plus_unlocked"
        private const val KEY_PERSON_TOTAL_CREDITS_JSON = "person_total_credits_json"
        private const val DEFAULT_LETTERBOXD_USERNAME = "scriptedmind"
        private const val DEFAULT_WEBHOOK_URL = "https://script.google.com/macros/s/AKfycbzsbZfiDbXXGJunAmJX2xb9OtpnigwVl69M6qbBQ5bNBuyAdj6TtkW-LflbSxSFJJoI0w/exec"
    }
}
