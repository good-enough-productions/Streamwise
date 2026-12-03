package com.example.ui.tv

import android.content.Context
import android.util.Log
import org.json.JSONObject

data class TvCinemaMeta(
    val backdropUrl: String = "",
    val posterUrl: String = "",
    val runtimeMins: Int = 0,
    val tagline: String = "",
    val overview: String = "",
    val genres: String = "",
    val rating: Double = 0.0
) {
    val runtimeLabel: String?
        get() {
            if (runtimeMins <= 0) return null
            val h = runtimeMins / 60
            val m = runtimeMins % 60
            return when {
                h > 0 && m > 0 -> "${h}h ${m}m"
                h > 0 -> "${h}h"
                else -> "${m}m"
            }
        }
}

/**
 * Zero-migration cinema backdrop & runtime lookup for the 10-foot TV Companion.
 * Hydrates 16:9 widescreen TMDB stills (w1280), runtimes, and taglines from bundled metadata.
 */
object TvBackdropCatalog {
    private val byTitle = mutableMapOf<String, TvCinemaMeta>()
    private val byTmdbId = mutableMapOf<String, TvCinemaMeta>()
    private val tasteBadgeByTitle = mutableMapOf<String, String>()
    @Volatile private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        try {
            val raw = context.assets.open("watchlist_seed_metadata.json").bufferedReader().use { it.readText() }
            initializeFromJson(raw)
        } catch (e: Exception) {
            Log.w("TvBackdropCatalog", "Could not load watchlist_seed_metadata.json: ${e.message}")
        }
        try {
            val rawTaste = context.assets.open("taste_circle.json").bufferedReader().use { it.readText() }
            initializeTasteCircleFromJson(rawTaste)
        } catch (e: Exception) {
            Log.d("TvBackdropCatalog", "Optional taste_circle.json not loaded: ${e.message}")
        }
        initialized = true
    }

    fun initializeTasteCircleFromJson(rawJson: String) {
        try {
            val root = JSONObject(rawJson)
            val recs = root.optJSONArray("recommendations") ?: return
            for (i in 0 until recs.length()) {
                val obj = recs.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                if (title.isBlank()) continue
                val count = obj.optInt("supporterCount", 0)
                if (count <= 0) continue
                val avgRating = obj.optDouble("avgRating", 0.0)
                val starStr = if (avgRating > 0.0) " (${String.format(java.util.Locale.US, "%.1f", avgRating)}★)" else ""
                val badge = if (count >= 2) {
                    "🤝 Loved by $count Taste Matches$starStr"
                } else {
                    val sups = obj.optJSONArray("supporters")
                    val first = sups?.optJSONObject(0)
                    val name = first?.optString("displayName", "")?.ifBlank { first.optString("username", "") } ?: "Friend"
                    val pct = first?.optInt("tasteMatchPct", 0) ?: 0
                    val pctStr = if (pct > 0) " · $pct% match" else ""
                    "🤝 $name$pctStr$starStr"
                }
                tasteBadgeByTitle[title.lowercase()] = badge
            }
        } catch (_: Exception) {
        }
    }

    fun lookupTasteBadge(title: String): String? {
        return tasteBadgeByTitle[title.trim().lowercase()]
    }

    fun initializeFromJson(rawJson: String) {
        try {
            val root = JSONObject(rawJson)
            val keys = root.keys()
            while (keys.hasNext()) {
                val titleKey = keys.next()
                val obj = root.optJSONObject(titleKey) ?: continue
                val meta = TvCinemaMeta(
                    backdropUrl = obj.optString("backdropUrl", ""),
                    posterUrl = obj.optString("posterUrl", ""),
                    runtimeMins = obj.optInt("runtimeMins", 0),
                    tagline = obj.optString("tagline", ""),
                    overview = obj.optString("overview", ""),
                    genres = obj.optString("genres", ""),
                    rating = obj.optDouble("rating", 0.0)
                )
                byTitle[titleKey.trim().lowercase()] = meta
                val tmdbId = obj.optString("tmdbId", "").trim()
                if (tmdbId.isNotBlank()) {
                    byTmdbId[tmdbId] = meta
                }
            }
        } catch (_: Exception) {
        }
    }

    fun lookup(title: String, tmdbId: String? = null): TvCinemaMeta? {
        if (!tmdbId.isNullOrBlank()) {
            byTmdbId[tmdbId.trim()]?.let { return it }
        }
        return byTitle[title.trim().lowercase()]
    }
}
