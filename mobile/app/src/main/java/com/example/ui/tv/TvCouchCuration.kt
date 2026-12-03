package com.example.ui.tv

import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.model.PodcastEpisodeCatalog
import com.example.data.model.PodcastInfo
import com.example.data.model.StreamingProvider
import com.example.data.remote.ThrownTvItem
import com.example.data.remote.TmdbMatchingHelper

data class TvFilterChipOption(
    val id: String,
    val label: String,
    val count: Int
)

data class TvCouchMovieCard(
    val item: MediaItem,
    val primaryProviderId: String?,
    val primaryProviderName: String,
    val activeProviderNames: List<Pair<String, String>>, // (providerId, displayName)
    val podcastBadges: List<PodcastInfo>,
    val sentToTvBadge: Boolean = false,
    val backdropUrl: String? = null,
    val runtimeMins: Int = 0,
    val runtimeLabel: String? = null,
    val tagline: String? = null,
    val tasteBadge: String? = null
)

data class TvCouchRow(
    val id: String,
    val title: String,
    val subtitle: String,
    val movies: List<TvCouchMovieCard>
)

data class TvCouchState(
    val activePaidCount: Int,
    val readyTonightCount: Int,
    val rows: List<TvCouchRow>,
    val allReadyCards: List<TvCouchMovieCard>,
    val filterOptions: List<TvFilterChipOption> = emptyList()
)

/**
 * Pure curation engine for the Streamwise Thin Couch Companion.
 * Strictly filters the user's watchlist to movies playable TONIGHT on active paid + free services,
 * enriches with 16:9 cinema backdrops & runtimes, and supports 1-click D-pad filter chips.
 */
object TvCouchCuration {

    const val FILTER_ALL = "all"
    const val FILTER_WHATS_NEW = "whats_new"
    const val FILTER_UNDER_100 = "under_100"
    const val FILTER_PODCASTS = "podcasts"
    const val FILTER_TASTE = "taste"
    const val FILTER_FREE = "free"

    private data class GenreCategory(
        val id: String,
        val pillLabel: String,
        val rowTitle: String,
        val keywords: List<String>
    )

    private val GENRE_CATEGORIES = listOf(
        GenreCategory("genre_thriller", "Thriller", "🔪 Thrillers & Crime", listOf("thriller", "crime", "mystery", "noir")),
        GenreCategory("genre_comedy", "Comedy", "😂 Comedy & Good Vibes", listOf("comedy")),
        GenreCategory("genre_scifi", "Sci-Fi", "🚀 Sci-Fi & Mind-Benders", listOf("sci-fi", "science fiction", "fantasy")),
        GenreCategory("genre_drama", "Drama", "🎭 Acclaimed Drama", listOf("drama", "history", "war")),
        GenreCategory("genre_action", "Action", "⚡ Action & Adventure", listOf("action", "adventure")),
        GenreCategory("genre_horror", "Horror", "🌙 Late-Night Horror", listOf("horror"))
    )

    fun buildCouchState(
        allMediaItems: List<MediaItem>,
        allProviders: List<StreamingProvider>,
        thrownItems: List<ThrownTvItem> = emptyList(),
        selectedFilterId: String = FILTER_ALL
    ): TvCouchState {
        val activePaidProviders = allProviders.filter { it.isActive && it.costPerMonth > 0.0 }
        val activeOrFreeProviders = allProviders.filter { it.isActive || it.costPerMonth == 0.0 }
        val activePaidIds = activePaidProviders.map { it.id.lowercase() }.toSet()
        val freeIds = allProviders.filter { it.costPerMonth == 0.0 }.map { it.id.lowercase() }.toSet()
        val allowedIds = activeOrFreeProviders.map { it.id.lowercase() }.toSet()
        val providerNameMap = allProviders.associate { it.id.lowercase() to it.name }

        val watchlist = allMediaItems.filter { it.status != MediaStatus.WATCHED.name }

        fun toCard(item: MediaItem, sentToTv: Boolean = false): TvCouchMovieCard {
            val matchingActive = item.providersList
                .map { it.lowercase() }
                .filter { it in allowedIds }
                .distinct()
                .sortedBy { if (it in activePaidIds) 0 else 1 }

            val fallbackList = if (matchingActive.isNotEmpty()) {
                matchingActive
            } else {
                item.providersList.map { it.lowercase() }.distinct()
            }

            val namedPairs = fallbackList.map { pid ->
                pid to (providerNameMap[pid] ?: pid.replaceFirstChar { it.uppercase() })
            }
            val primary = namedPairs.firstOrNull()
            val badges = PodcastEpisodeCatalog.getPodcastBadgesForMovie(
                movieTitle = item.title,
                importSource = item.importSource,
                notes = item.userNotes
            )

            val cinemaMeta = TvBackdropCatalog.lookup(item.title, item.tmdbId)
            val enrichedItem = if (cinemaMeta != null) {
                item.copy(
                    imageUrl = item.imageUrl?.takeIf { it.isNotBlank() } ?: cinemaMeta.posterUrl.ifBlank { null },
                    overview = item.overview?.takeIf {
                        it.isNotBlank() && !it.startsWith("Imported watchlist item") && !it.startsWith("Queued from your Letterboxd")
                    } ?: cinemaMeta.overview.ifBlank { item.overview },
                    genres = item.genres?.takeIf { it.isNotBlank() } ?: cinemaMeta.genres.ifBlank { null },
                    rating = item.rating?.takeIf { it > 0.0 } ?: cinemaMeta.rating.takeIf { it > 0.0 }
                )
            } else {
                item
            }

            return TvCouchMovieCard(
                item = enrichedItem,
                primaryProviderId = primary?.first,
                primaryProviderName = primary?.second ?: "Streaming",
                activeProviderNames = namedPairs,
                podcastBadges = badges,
                sentToTvBadge = sentToTv,
                backdropUrl = cinemaMeta?.backdropUrl?.ifBlank { null } ?: enrichedItem.imageUrl,
                runtimeMins = cinemaMeta?.runtimeMins ?: 0,
                runtimeLabel = cinemaMeta?.runtimeLabel,
                tagline = cinemaMeta?.tagline?.ifBlank { null },
                tasteBadge = TvBackdropCatalog.lookupTasteBadge(enrichedItem.title)
            )
        }

        val readyItems = watchlist.filter { item ->
            item.providersList.any { it.lowercase() in allowedIds }
        }

        val readyCards = readyItems
            .sortedWith(
                compareByDescending<MediaItem> { it.isStarred }
                    .thenByDescending { it.rating ?: 0.0 }
                    .thenByDescending { it.addedAt }
            )
            .map { toCard(it) }

        val byNormTitle = allMediaItems.associateBy { TmdbMatchingHelper.normalizeTitle(it.title) }
        val sentCards = thrownItems.map { thrown ->
            val matched = byNormTitle[TmdbMatchingHelper.normalizeTitle(thrown.title)]
            if (matched != null) {
                val base = toCard(matched, sentToTv = true)
                if (thrown.providerId.isNotBlank() && base.primaryProviderId == null) {
                    base.copy(
                        primaryProviderId = thrown.providerId,
                        primaryProviderName = thrown.provider.ifBlank { thrown.providerId.replaceFirstChar { it.uppercase() } }
                    )
                } else {
                    base
                }
            } else {
                val synthetic = MediaItem(
                    id = -thrown.title.hashCode().toLong(),
                    title = thrown.title,
                    status = MediaStatus.WATCHLIST.name,
                    providerIds = thrown.providerId.ifBlank { null },
                    sharedUrl = thrown.url.ifBlank { null },
                    overview = "Sent to your TV from Streamwise Companion."
                )
                toCard(synthetic, sentToTv = true)
            }
        }

        val recentCutoffMs = System.currentTimeMillis() - 14L * 24L * 60L * 60L * 1000L
        val sentNorms = sentCards.map { TmdbMatchingHelper.normalizeTitle(it.item.title) }.toSet()
        val whatsNewCards = (sentCards + readyCards.filter { card ->
            TmdbMatchingHelper.normalizeTitle(card.item.title) !in sentNorms &&
                (card.item.addedAt >= recentCutoffMs || (card.item.releaseYear ?: 0) >= 2024)
        }).ifEmpty { readyCards.take(8) }
        val under100Cards = readyCards
            .filter { it.runtimeMins in 1..105 }
            .sortedBy { it.runtimeMins }
        val podCards = readyCards.filter { it.podcastBadges.isNotEmpty() }
        val tasteCards = readyCards.filter { !it.tasteBadge.isNullOrBlank() }

        val activeGenres = GENRE_CATEGORIES.map { gc ->
            val matches = readyCards.filter { card ->
                val g = card.item.genres.orEmpty().lowercase()
                gc.keywords.any { kw -> g.contains(kw) }
            }
            gc to matches
        }.filter { it.second.isNotEmpty() }.sortedByDescending { it.second.size }

        // Build High-Intent Living-Room Filter Pills (Replaces provider pills!)
        val filterOptions = mutableListOf<TvFilterChipOption>()
        filterOptions.add(TvFilterChipOption(FILTER_ALL, "All Tonight", readyCards.size))
        if (whatsNewCards.isNotEmpty()) {
            filterOptions.add(TvFilterChipOption(FILTER_WHATS_NEW, "✨ What's New", whatsNewCards.size))
        }
        if (under100Cards.isNotEmpty()) {
            filterOptions.add(TvFilterChipOption(FILTER_UNDER_100, "⏱️ Under 100m", under100Cards.size))
        }
        if (podCards.isNotEmpty()) {
            filterOptions.add(TvFilterChipOption(FILTER_PODCASTS, "🎙️ Podcasts", podCards.size))
        }
        if (tasteCards.isNotEmpty()) {
            filterOptions.add(TvFilterChipOption(FILTER_TASTE, "🤝 Taste Matches", tasteCards.size))
        }
        for ((gc, matches) in activeGenres.take(3)) {
            filterOptions.add(TvFilterChipOption(gc.id, gc.pillLabel, matches.size))
        }

        val rows = mutableListOf<TvCouchRow>()

        // Row 0: Sent to TV (always shown on All view)
        if (selectedFilterId == FILTER_ALL && sentCards.isNotEmpty()) {
            rows.add(
                TvCouchRow(
                    id = "sent_to_tv",
                    title = "📲 Sent to TV",
                    subtitle = "Queued from your phone or Chrome",
                    movies = sentCards
                )
            )
        }

        // Single-filter focused views
        val matchingGenre = activeGenres.firstOrNull { it.first.id == selectedFilterId }
        when {
            selectedFilterId == FILTER_WHATS_NEW -> {
                if (whatsNewCards.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "whats_new",
                            title = "✨ What's New Tonight",
                            subtitle = "Recently added, newly queued, or fresh releases on your plans",
                            movies = whatsNewCards
                        )
                    )
                }
            }
            selectedFilterId == FILTER_UNDER_100 -> {
                if (under100Cards.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "under_100",
                            title = "⏱️ Quick Weeknight Watches (Under 100m)",
                            subtitle = "Tight runtimes when you don't want a 3-hour epic",
                            movies = under100Cards
                        )
                    )
                }
            }
            selectedFilterId == FILTER_PODCASTS -> {
                if (podCards.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "podcast_picks",
                            title = "🎙️ Podcast Picks Ready Now",
                            subtitle = "Watch tonight, listen on tomorrow's drive",
                            movies = podCards
                        )
                    )
                }
            }
            selectedFilterId == FILTER_TASTE -> {
                if (tasteCards.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "taste_matches",
                            title = "🤝 Loved by Your Taste Circle",
                            subtitle = "Top picks from people you follow on Letterboxd",
                            movies = tasteCards
                        )
                    )
                }
            }
            matchingGenre != null -> {
                rows.add(
                    TvCouchRow(
                        id = matchingGenre.first.id,
                        title = matchingGenre.first.rowTitle,
                        subtitle = "${matchingGenre.second.size} film${if (matchingGenre.second.size == 1) "" else "s"} ready on your active plans",
                        movies = matchingGenre.second
                    )
                )
            }
            selectedFilterId == FILTER_FREE -> {
                val freeMatches = readyCards.filter { card ->
                    card.item.providersList.any { it.lowercase() in freeIds }
                }
                if (freeMatches.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "free_services",
                            title = "🍿 Free to Stream Tonight",
                            subtitle = "Tubi, Kanopy, Hoopla & Pluto TV",
                            movies = freeMatches
                        )
                    )
                }
            }
            selectedFilterId != FILTER_ALL -> {
                val provider = activePaidProviders.firstOrNull { it.id.equals(selectedFilterId, ignoreCase = true) }
                val matches = readyCards.filter { card ->
                    card.item.providersList.any { it.equals(selectedFilterId, ignoreCase = true) }
                }
                if (matches.isNotEmpty()) {
                    val displayName = provider?.name?.replace(" (HBO)", "") ?: selectedFilterId.replaceFirstChar { it.uppercase() }
                    rows.add(
                        TvCouchRow(
                            id = "service_$selectedFilterId",
                            title = "Ready on $displayName",
                            subtitle = "${matches.size} film${if (matches.size == 1) "" else "s"} included in your plan",
                            movies = matches
                        )
                    )
                }
            }
            else -> {
                // Full "All Tonight" living-room shelf stack (moods, time, podcasts, social — not provider silos!)
                val upNext = readyCards.filter { it.item.isStarred }
                if (upNext.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "up_next",
                            title = "⭐ Up Next Tonight",
                            subtitle = "${upNext.size} priority pick${if (upNext.size == 1) "" else "s"}",
                            movies = upNext.take(20)
                        )
                    )
                }

                if (tasteCards.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "taste_matches",
                            title = "🤝 Loved by Your Taste Circle",
                            subtitle = "Picks from people you follow on Letterboxd",
                            movies = tasteCards.take(20)
                        )
                    )
                }

                if (podCards.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "podcast_picks",
                            title = "🎙️ Podcast Picks Ready Now",
                            subtitle = "Watch tonight, listen on tomorrow's drive",
                            movies = podCards.take(20)
                        )
                    )
                }

                if (under100Cards.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "under_100",
                            title = "⏱️ Quick Weeknight Watches",
                            subtitle = "Under 100 minutes — easy to finish tonight",
                            movies = under100Cards.take(20)
                        )
                    )
                }

                for ((gc, matches) in activeGenres.take(4)) {
                    rows.add(
                        TvCouchRow(
                            id = gc.id,
                            title = gc.rowTitle,
                            subtitle = "${matches.size} film${if (matches.size == 1) "" else "s"} ready on your active subs",
                            movies = matches.take(24)
                        )
                    )
                }

                val freeMatches = readyCards.filter { card ->
                    card.item.providersList.any { it.lowercase() in freeIds } &&
                        card.item.providersList.none { it.lowercase() in activePaidIds }
                }
                if (freeMatches.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "free_services",
                            title = "🍿 Free to Stream Tonight",
                            subtitle = "Tubi, Kanopy, Hoopla & Pluto TV",
                            movies = freeMatches.take(20)
                        )
                    )
                }
                if (rows.isEmpty() && readyCards.isNotEmpty()) {
                    rows.add(
                        TvCouchRow(
                            id = "ready_tonight",
                            title = "🎬 Ready to Watch Tonight",
                            subtitle = "${readyCards.size} films on your active plans",
                            movies = readyCards.take(24)
                        )
                    )
                }
            }
        }

        return TvCouchState(
            activePaidCount = activePaidProviders.size,
            readyTonightCount = readyCards.size,
            rows = rows,
            allReadyCards = readyCards,
            filterOptions = filterOptions
        )
    }

    fun pickRandomCouchMovie(
        cards: List<TvCouchMovieCard>,
        excludeTitle: String? = null
    ): TvCouchMovieCard? {
        if (cards.isEmpty()) return null
        val candidates = cards.filter { !it.item.title.equals(excludeTitle, ignoreCase = true) }
            .ifEmpty { cards }
        val starred = candidates.filter { it.item.isStarred }
        val pool = if (starred.size >= 3 && Math.random() < 0.55) starred else candidates
        return pool.randomOrNull()
    }
}
