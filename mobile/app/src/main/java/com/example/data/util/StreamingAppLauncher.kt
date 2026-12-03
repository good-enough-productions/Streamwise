package com.example.data.util

import android.app.SearchManager
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.util.Log

/**
 * Utility to eliminate couch friction by launching streaming provider apps directly on Android
 * and Android TV / Fire TV (Leanback).
 * Handles mobile + living-room package names, deep links, browser fallbacks, and media search.
 */
object StreamingAppLauncher {

    private const val TAG = "StreamingAppLauncher"

    data class LaunchResult(
        val success: Boolean,
        val providerName: String,
        val message: String
    )

    data class ProviderLaunchConfig(
        val providerId: String,
        val displayName: String,
        val packageNames: List<String>,
        val tvPackageNames: List<String> = emptyList(),
        val searchUrl: (title: String) -> String,
        val deepLinkScheme: String? = null
    )

    private val PROVIDERS = listOf(
        ProviderLaunchConfig(
            providerId = "prime",
            displayName = "Prime Video",
            packageNames = listOf("com.amazon.avod.thirdpartyclient", "com.amazon.amazonvideo.livingroom", "com.amazon.avod"),
            tvPackageNames = listOf("com.amazon.avod", "com.amazon.firebat", "com.amazon.amazonvideo.livingroom", "com.amazon.avod.thirdpartyclient"),
            searchUrl = { "https://app.primevideo.com/watch?phrase=" + Uri.encode(it) },
            deepLinkScheme = "primevideo://"
        ),
        ProviderLaunchConfig(
            providerId = "netflix",
            displayName = "Netflix",
            packageNames = listOf("com.netflix.mediaclient", "com.netflix.ninja"),
            tvPackageNames = listOf("com.netflix.ninja", "com.netflix.mediaclient"),
            searchUrl = { "https://www.netflix.com/search?q=" + Uri.encode(it) },
            deepLinkScheme = "nflx://"
        ),
        ProviderLaunchConfig(
            providerId = "max",
            displayName = "Max",
            packageNames = listOf("com.wbd.stream", "com.hbo.hbonow", "com.hbo.hbomax"),
            tvPackageNames = listOf("com.wbd.stream", "com.hbo.hbonow", "com.hbo.hbomax"),
            searchUrl = { "https://play.max.com/search?q=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "disney",
            displayName = "Disney+",
            packageNames = listOf("com.disney.disneyplus"),
            tvPackageNames = listOf("com.disney.disneyplus"),
            searchUrl = { "https://www.disneyplus.com/search?q=" + Uri.encode(it) },
            deepLinkScheme = "disneyplus://"
        ),
        ProviderLaunchConfig(
            providerId = "apple",
            displayName = "Apple TV+",
            packageNames = listOf("com.apple.atve.androidtv.appletv", "com.apple.atve.amazon.appletv"),
            tvPackageNames = listOf("com.apple.atve.androidtv.appletv", "com.apple.atve.amazon.appletv"),
            searchUrl = { "https://tv.apple.com/search?term=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "hulu",
            displayName = "Hulu",
            packageNames = listOf("com.hulu.plus", "com.hulu.livingroomplus"),
            tvPackageNames = listOf("com.hulu.livingroomplus", "com.hulu.plus"),
            searchUrl = { "https://www.hulu.com/search?q=" + Uri.encode(it) },
            deepLinkScheme = "hulu://"
        ),
        ProviderLaunchConfig(
            providerId = "tubi",
            displayName = "Tubi",
            packageNames = listOf("com.tubitv", "com.tubitv.ott"),
            tvPackageNames = listOf("com.tubitv.ott", "com.tubitv"),
            searchUrl = { "https://tubitv.com/search/" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "pluto",
            displayName = "Pluto TV",
            packageNames = listOf("tv.pluto.android"),
            tvPackageNames = listOf("tv.pluto.android"),
            searchUrl = { "https://pluto.tv/search" },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "peacock",
            displayName = "Peacock",
            packageNames = listOf("com.peacocktv.peacockandroid", "com.peacock.peacockfiretv"),
            tvPackageNames = listOf("com.peacock.peacockfiretv", "com.peacocktv.peacockandroid"),
            searchUrl = { "https://www.peacocktv.com" },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "paramount",
            displayName = "Paramount+",
            packageNames = listOf("com.cbs.app", "com.cbs.ott"),
            tvPackageNames = listOf("com.cbs.ott", "com.cbs.app"),
            searchUrl = { "https://www.paramountplus.com/search/?q=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "criterion",
            displayName = "Criterion Channel",
            packageNames = listOf("com.vhx.criterionchannel"),
            tvPackageNames = listOf("com.vhx.criterionchannel"),
            searchUrl = { "https://www.criterionchannel.com/search?q=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "mubi",
            displayName = "MUBI",
            packageNames = listOf("com.mubi"),
            tvPackageNames = listOf("com.mubi"),
            searchUrl = { "https://mubi.com/en/search/films?query=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "freevee",
            displayName = "Freevee",
            packageNames = listOf("com.amazon.imdb.tv.android.app", "com.amazon.avod.thirdpartyclient"),
            tvPackageNames = listOf("com.amazon.imdb.tv.android.app", "com.amazon.amazonvideo.livingroom"),
            searchUrl = { "https://app.primevideo.com/watch?phrase=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "kanopy",
            displayName = "Kanopy",
            packageNames = listOf("com.kanopy", "com.kanopy.tvapp"),
            tvPackageNames = listOf("com.kanopy.tvapp", "com.kanopy"),
            searchUrl = { "https://www.kanopy.com/en/search?query=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "hoopla",
            displayName = "Hoopla",
            packageNames = listOf("com.hoopladigital.android"),
            tvPackageNames = listOf("com.hoopladigital.android"),
            searchUrl = { "https://www.hoopladigital.com/search?q=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "plex",
            displayName = "Plex",
            packageNames = listOf("com.plexapp.android"),
            tvPackageNames = listOf("com.plexapp.android"),
            searchUrl = { "https://watch.plex.tv/search?q=" + Uri.encode(it) },
            deepLinkScheme = null
        ),
        ProviderLaunchConfig(
            providerId = "youtube",
            displayName = "YouTube",
            packageNames = listOf("com.google.android.youtube", "com.google.android.youtube.tv"),
            tvPackageNames = listOf("com.amazon.firetv.youtube", "com.amazon.firetv.youtube.tv", "com.google.android.youtube.tv", "com.google.android.youtube"),
            searchUrl = { "https://www.youtube.com/results?search_query=" + Uri.encode("$it full movie") },
            deepLinkScheme = null
        )
    )

    fun isTelevisionDevice(context: Context): Boolean {
        return try {
            val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
            val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
            isTvMode || hasLeanback
        } catch (_: Exception) {
            false
        }
    }

    fun getOrderedPackagesForDevice(config: ProviderLaunchConfig, isTv: Boolean): List<String> {
        return if (isTv && config.tvPackageNames.isNotEmpty()) {
            (config.tvPackageNames + config.packageNames).distinct()
        } else {
            (config.packageNames + config.tvPackageNames).distinct()
        }
    }

    private fun resolveLaunchIntent(pm: PackageManager, pkg: String, isTv: Boolean): Intent? {
        return if (isTv) {
            pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        } else {
            pm.getLaunchIntentForPackage(pkg) ?: pm.getLeanbackLaunchIntentForPackage(pkg)
        }
    }

    fun findConfig(providerId: String): ProviderLaunchConfig? {
        val cleanId = providerId.trim().lowercase()
        return PROVIDERS.firstOrNull { 
            cleanId == it.providerId || cleanId.contains(it.providerId) || it.providerId.contains(cleanId)
        }
    }

    /**
     * Direct subscription management / billing page for honest "Manage on [Service]" links.
     */
    fun getManageBillingUrl(providerId: String, providerName: String): String {
        val cleanId = providerId.trim().lowercase()
        return when {
            cleanId.contains("netflix") -> "https://www.netflix.com/account"
            cleanId.contains("max") || cleanId.contains("hbo") -> "https://play.max.com/settings/subscription"
            cleanId.contains("hulu") -> "https://secure.hulu.com/account"
            cleanId.contains("disney") -> "https://www.disneyplus.com/account"
            cleanId.contains("prime") || cleanId.contains("amazon") -> "https://www.amazon.com/gp/video/settings/channels"
            cleanId.contains("apple") -> "https://tv.apple.com/settings"
            cleanId.contains("paramount") -> "https://www.paramountplus.com/account/"
            cleanId.contains("peacock") -> "https://www.peacocktv.com/account"
            cleanId.contains("criterion") -> "https://www.criterionchannel.com/account"
            cleanId.contains("mubi") -> "https://mubi.com/settings/subscription"
            cleanId.contains("starz") -> "https://www.starz.com/us/en/settings"
            cleanId.contains("shudder") -> "https://www.shudder.com/account"
            cleanId.contains("amc") -> "https://www.amcplus.com/account"
            else -> "https://www.google.com/search?q=" + Uri.encode("manage $providerName subscription billing")
        }
    }

    /**
     * Honest button label matching whether the native app is installed or web search will open.
     */
    fun getWatchButtonLabel(context: Context, providerId: String?, providerName: String?): String {
        if (providerId.isNullOrBlank()) return "Find Where to Watch"
        val config = findConfig(providerId)
        val display = providerName ?: config?.displayName ?: providerId.replaceFirstChar { it.uppercase() }
        if (config != null) {
            val pm = context.packageManager
            val isTv = isTelevisionDevice(context)
            val hasNative = getOrderedPackagesForDevice(config, isTv).any { pkg ->
                try { resolveLaunchIntent(pm, pkg, isTv) != null } catch (_: Exception) { false }
            }
            if (hasNative) return "Open in $display"
        }
        return "Search on $display"
    }

    /**
     * Attempts to launch the native app directly (prioritizing Leanback TV intents on Android TV / Fire TV),
     * falling back to Web or Universal Media Search.
     */
    fun launchStreamingApp(
        context: Context,
        providerId: String?,
        movieTitle: String,
        forceTvIntent: Boolean = isTelevisionDevice(context)
    ): LaunchResult {
        val pm = context.packageManager

        // 1. If a specific provider ID is known, attempt to find its config
        val config = providerId?.let { findConfig(it) }
        val providerName = config?.displayName ?: (providerId?.replaceFirstChar { it.uppercase() } ?: "Streaming Service")

        if (config != null) {
            // Check installed packages (prioritizing living-room Leanback packages on TV)
            for (pkg in getOrderedPackagesForDevice(config, forceTvIntent)) {
                try {
                    val launchIntent = resolveLaunchIntent(pm, pkg, forceTvIntent)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        launchIntent.putExtra(SearchManager.QUERY, movieTitle)
                        launchIntent.putExtra("query", movieTitle)
                        context.startActivity(launchIntent)
                        Log.d(TAG, "Successfully launched native app $pkg (tv=$forceTvIntent) for $movieTitle")
                        return LaunchResult(true, providerName, "Opening ${config.displayName} for \"$movieTitle\"...")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed launching package $pkg: ${e.message}")
                }
            }

            // If not installed, try opening web search URL for that provider
            try {
                val webUrl = config.searchUrl(movieTitle)
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
                return LaunchResult(true, providerName, "Launching ${config.displayName} in browser for \"$movieTitle\"...")
            } catch (e: Exception) {
                Log.w(TAG, "Failed opening browser URL: ${e.message}")
            }
        }

        // 2. Generic fallback: Android Media Search Intent
        try {
            val mediaSearchIntent = Intent("android.media.action.MEDIA_SEARCH").apply {
                putExtra(SearchManager.QUERY, movieTitle)
                putExtra("query", movieTitle)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (mediaSearchIntent.resolveActivity(pm) != null) {
                context.startActivity(mediaSearchIntent)
                return LaunchResult(true, providerName, "Broadcasting media search for \"$movieTitle\"...")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Media search intent failed: ${e.message}")
        }

        // 3. Fallback: Google search for streaming availability
        try {
            val searchUrl = "https://www.google.com/search?q=" + Uri.encode("watch $movieTitle online streaming")
            val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallbackIntent)
            return LaunchResult(true, providerName, "Finding streaming options for \"$movieTitle\"...")
        } catch (e: Exception) {
            Log.e(TAG, "All launch options failed: ${e.message}")
            return LaunchResult(false, providerName, "Could not open streaming app for \"$movieTitle\".")
        }
    }

    /**
     * Launches the official movie trailer in YouTube / Fire TV YouTube or browser fallback.
     */
    fun launchTrailer(context: Context, movieTitle: String, releaseYear: Int? = null): LaunchResult {
        val query = buildString {
            append(movieTitle)
            if (releaseYear != null) append(" $releaseYear")
            append(" official trailer")
        }
        val ytUrl = "https://www.youtube.com/results?search_query=" + Uri.encode(query)
        val pm = context.packageManager
        val isTv = isTelevisionDevice(context)
        val ytPackages = if (isTv) {
            listOf("com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.google.android.youtube")
        } else {
            listOf("com.google.android.youtube", "com.google.android.youtube.tv", "com.amazon.firetv.youtube")
        }

        for (pkg in ytPackages) {
            try {
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(ytUrl)).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (viewIntent.resolveActivity(pm) != null) {
                    context.startActivity(viewIntent)
                    return LaunchResult(true, "YouTube", "Playing trailer for \"$movieTitle\"...")
                }
            } catch (_: Exception) {
            }
        }

        return try {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(ytUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
            LaunchResult(true, "YouTube", "Opening trailer search for \"$movieTitle\"...")
        } catch (e: Exception) {
            LaunchResult(false, "YouTube", "Could not open trailer for \"$movieTitle\".")
        }
    }
}
