package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.CuratedList
import com.example.data.model.CuratedListCatalog
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.model.NextWatchRecommendation
import com.example.data.model.PodcastEpisodeCatalog
import com.example.data.model.StreamingProvider
import java.util.Locale

/**
 * Tab 1: "Tonight" Front Door.
 *
 * Designed around one clear movie-night job:
 * 1. One primary CTA above the fold: "Spin Tonight's Pick" (filtered to active subs by default).
 * 2. A 1-line "Next Month's Swap" savings pill linking straight to My Subs.
 * 3. Your small "Up Next" shortlist rail + 60-second Quick Shortlist trigger.
 * 4. Per-service "Ready on [Service]" rails and pinned playlists, with passive podcast badges.
 */
@Composable
fun HomeStorefrontContent(
    watchlistItems: List<MediaItem>,
    allItems: List<MediaItem>,
    allProviders: List<StreamingProvider>,
    pinnedHomeListIds: Set<String>,
    customPlaylists: List<CuratedList>,
    onWatchClick: (MediaItem) -> Unit,
    onMovieClick: (MediaItem) -> Unit,
    onOpenManageWatchlist: () -> Unit,
    onOpenCuratedLists: () -> Unit,
    onTogglePinToHome: (CuratedList) -> Unit,
    spunNextWatch: NextWatchRecommendation? = null,
    onSpinNextWatch: (Boolean) -> Unit = {},
    onOpenQuickShortlist: () -> Unit = {},
    onOpenMySubs: () -> Unit = {},
    newlyArrivedItems: List<MediaItem> = emptyList(),
    onAcknowledgeNewlyArrived: (Long) -> Unit = {},
    onAcknowledgeAllNewlyArrived: () -> Unit = {},
    tonightVariant: String = "A",
    isTonightVariantLocked: Boolean = false,
    onSelectTonightVariant: (String) -> Unit = {},
    onLockTonightVariant: () -> Unit = {},
    dealtThreeCards: List<Pair<String, NextWatchRecommendation>> = emptyList(),
    onDealThreeTonight: () -> Unit = {},
    onOpenCouchVote: () -> Unit = {},
    onSearchSubmit: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var tonightSearchQuery by remember { mutableStateOf("") }
    val activeProviders = remember(allProviders) {
        allProviders.filter { it.isActive }
    }
    val activeProviderIds = remember(activeProviders) {
        activeProviders.map { it.id.lowercase() }.toSet()
    }
    val providerNameMap = remember(allProviders) {
        allProviders.associate { it.id.lowercase() to it.name }
    }

    val availableWatchlist = remember(watchlistItems, activeProviderIds) {
        watchlistItems.filter { item ->
            item.providersList.any { it.lowercase() in activeProviderIds }
        }
    }

    val upNextReady = remember(availableWatchlist) {
        availableWatchlist.filter { it.isStarred }
    }

    val serviceRows = remember(activeProviders, availableWatchlist) {
        activeProviders.mapNotNull { provider ->
            val pid = provider.id.lowercase()
            val matches = availableWatchlist.filter { item ->
                item.providersList.any { it.equals(pid, ignoreCase = true) }
            }
            if (matches.isEmpty()) null else provider to matches
        }
    }

    // Unified rotation plan (exact same calculation used by My Subs)
    val rotationPlan = remember(allProviders, watchlistItems) {
        com.example.data.util.ServiceValueCalculator.calculateRotationPlan(
            allProviders = allProviders,
            watchlistItems = watchlistItems
        )
    }
    val bestPausedSwap = rotationPlan.bestPausedSwap
    val paidActive = rotationPlan.paidActive
    val potentialMonthlySavings = rotationPlan.potentialMonthlySavings

    val allLists = remember(customPlaylists) {
        customPlaylists + CuratedListCatalog.getAllLists()
    }
    val pinnedLists = remember(allLists, pinnedHomeListIds) {
        allLists.filter { pinnedHomeListIds.contains(it.id) }
    }

    val pinnedRows = remember(pinnedLists, allItems, allProviders) {
        pinnedLists.map { list ->
            val crossRef = CuratedListCatalog.crossReference(list, allItems, allProviders)
            val readyMovies = crossRef
                .filter { it.isAvailableOnMyServices && !it.isWatched }
                .mapNotNull { enriched ->
                    enriched.matchingMediaItem ?: MediaItem(
                        title = enriched.item.title,
                        releaseDate = enriched.item.year?.toString(),
                        overview = enriched.item.note ?: enriched.item.director?.let { "Directed by $it" },
                        importSource = list.title,
                        tmdbId = enriched.item.tmdbId,
                        status = MediaStatus.WATCHLIST.name,
                        providerIds = enriched.activeProviders.joinToString(",") { it.id }
                    )
                }
            list to readyMovies
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_storefront"),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 0. Top Search Bar: Look up any movie or show right from Tonight
        item(key = "tonight_search_bar") {
            val submitSearch = {
                val trimmed = tonightSearchQuery.trim()
                if (trimmed.isNotEmpty()) {
                    onSearchSubmit(trimmed)
                }
            }
            OutlinedTextField(
                value = tonightSearchQuery,
                onValueChange = { tonightSearchQuery = it },
                placeholder = { Text("Search any movie or show") },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Search",
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (tonightSearchQuery.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { tonightSearchQuery = "" }) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = "Clear search",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = submitSearch) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Run search",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("tonight_search_input")
            )
        }

        // 1. Primary Hero Card: 1 Clear CTA Above the Fold ("Spin Tonight's Pick")
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("tonight_hero_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "READY TO WATCH TONIGHT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 1.sp
                        )
                        Text(
                            if (availableWatchlist.isNotEmpty())
                                "${availableWatchlist.size} watchlist picks on your ${activeProviders.size} active services"
                            else
                                "Pick a movie streaming on services you already pay for",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Non-blocking Dual-Variant Tonight Switcher (A: Classic Spin <-> B: 3-Card Deal + Couch Vote)
                    if (!isTonightVariantLocked) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = tonightVariant != "B",
                                onClick = { onSelectTonightVariant("A") },
                                label = { Text("A: 🎲 Spin", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                            )
                            FilterChip(
                                selected = tonightVariant == "B",
                                onClick = { onSelectTonightVariant("B") },
                                label = { Text("B: 🃏 3-Card + 👥", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = onLockTonightVariant,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("✓ Lock", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Primary CTA: Spin Tonight's Pick (Variant A) OR Deal 3 + Couch Vote (Variant B)
                    if (tonightVariant == "B") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onDealThreeTonight,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("tonight_spin_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("🃏 Deal 3 Picks", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                            }
                            FilledTonalButton(
                                onClick = onOpenCouchVote,
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("👥 Couch Vote", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }
                        }

                        if (dealtThreeCards.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                dealtThreeCards.forEach { (slotLabel, rec) ->
                                    val firstProvName = rec.availableProviders.firstOrNull()?.let {
                                        providerNameMap[it.lowercase()] ?: it.uppercase()
                                    }
                                    val recMedia = rec.matchingMediaItem ?: MediaItem(
                                        title = rec.title,
                                        tmdbId = rec.tmdbId,
                                        imageUrl = rec.posterUrl,
                                        rating = rec.rating,
                                        overview = rec.overview,
                                        releaseDate = rec.year?.toString(),
                                        importSource = rec.sourceSeed,
                                        status = MediaStatus.WATCHLIST.name,
                                        providerIds = rec.availableProviders.joinToString(",")
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onMovieClick(recMedia) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(slotLabel, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                                Text(
                                                    text = if (rec.year != null) "${rec.title} (${rec.year})" else rec.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            FilledTonalButton(
                                                onClick = { onWatchClick(recMedia) },
                                                modifier = Modifier.height(30.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                            ) {
                                                Text(if (firstProvName != null) "▶ $firstProvName" else "▶ Watch", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = { onSpinNextWatch(true) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("tonight_spin_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Casino, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (spunNextWatch != null) "Spin Another Pick (On My Subs)" else "Pick Tonight's Movie",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Inline Spun Pick Result Card (Variant A)
                    if (tonightVariant != "B" && spunNextWatch != null) {
                        val spunPodcast = remember(spunNextWatch.title) {
                            PodcastEpisodeCatalog.getPodcastBadgesForMovie(spunNextWatch.title).firstOrNull()
                        }
                        val firstProviderName = spunNextWatch.availableProviders.firstOrNull()?.let {
                            providerNameMap[it.lowercase()] ?: it.uppercase()
                        }
                        val pickMediaItem = spunNextWatch.matchingMediaItem ?: MediaItem(
                            title = spunNextWatch.title,
                            tmdbId = spunNextWatch.tmdbId,
                            imageUrl = spunNextWatch.posterUrl,
                            rating = spunNextWatch.rating,
                            overview = spunNextWatch.overview,
                            releaseDate = spunNextWatch.year?.toString(),
                            importSource = spunNextWatch.sourceSeed,
                            status = MediaStatus.WATCHLIST.name,
                            providerIds = spunNextWatch.availableProviders.joinToString(",")
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onMovieClick(pickMediaItem) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!spunNextWatch.posterUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = spunNextWatch.posterUrl,
                                        contentDescription = spunNextWatch.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 50.dp, height = 74.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.size(width = 50.dp, height = 74.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("🎬", fontSize = 20.sp)
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = if (spunNextWatch.year != null) "${spunNextWatch.title} (${spunNextWatch.year})" else spunNextWatch.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = spunNextWatch.reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (spunPodcast != null) {
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = MaterialTheme.colorScheme.tertiaryContainer
                                            ) {
                                                Text(
                                                    "🎙️ ${spunPodcast.name}",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        FilledTonalButton(
                                            onClick = { onWatchClick(pickMediaItem) },
                                            modifier = Modifier.height(28.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                if (firstProviderName != null) "Watch on $firstProviderName" else "Watch",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Secondary compact utility row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onOpenQuickShortlist,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_quick_shortlist_btn"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Quick Shortlist", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onOpenCuratedLists,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_browse_lists_btn"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.PlaylistAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Playlists", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // 1.5. "Now Streaming on Your Services" Diff Alert Banner (with 1-tap Dismiss)
        if (newlyArrivedItems.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("now_streaming_alerts_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "🔔 Now Streaming on Your Services",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onAcknowledgeAllNewlyArrived,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("Dismiss", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        newlyArrivedItems.take(3).forEach { arrivedItem ->
                            val newServicesText = remember(arrivedItem, activeProviderIds, providerNameMap) {
                                val addedActive = arrivedItem.newlyAddedProviderIds
                                    .filter { it.lowercase() in activeProviderIds }
                                    .ifEmpty { arrivedItem.providersList.filter { it.lowercase() in activeProviderIds } }
                                addedActive.joinToString(", ") { id ->
                                    providerNameMap[id.lowercase()] ?: id.replaceFirstChar { it.uppercase() }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAcknowledgeNewlyArrived(arrivedItem.id)
                                        onMovieClick(arrivedItem)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = arrivedItem.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (newServicesText.isNotBlank()) {
                                            Text(
                                                text = "Just added to $newServicesText",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                onAcknowledgeNewlyArrived(arrivedItem.id)
                                                onWatchClick(arrivedItem)
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.PlayArrow,
                                                contentDescription = "Watch ${arrivedItem.title}",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onAcknowledgeNewlyArrived(arrivedItem.id) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Dismiss alert",
                                                tint = MaterialTheme.colorScheme.outline,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (newlyArrivedItems.size > 3) {
                            Text(
                                text = "+${newlyArrivedItems.size - 3} more newly available on your watchlist",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }

        // 2. 1-Line Savings Flywheel Nudge (links straight to My Subs)
        if (potentialMonthlySavings >= 1.0 || bestPausedSwap != null) {
            item {
                val nudgeText = when {
                    bestPausedSwap != null && potentialMonthlySavings >= 1.0 ->
                        "Save ~\$${String.format(Locale.US, "%.0f", potentialMonthlySavings)}/mo · ${bestPausedSwap.provider.name} has ${bestPausedSwap.totalQueueCount} ${if (bestPausedSwap.totalQueueCount == 1) "movie" else "movies"} waiting"
                    bestPausedSwap != null ->
                        "Next swap idea: ${bestPausedSwap.provider.name} has ${bestPausedSwap.totalQueueCount} ${if (bestPausedSwap.totalQueueCount == 1) "movie" else "movies"} from your list"
                    else ->
                        "Paying for ${paidActive.size} services · Save ~\$${String.format(Locale.US, "%.0f", potentialMonthlySavings)}/mo by rotating"
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { onOpenMySubs() }
                        .testTag("tonight_savings_nudge")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("💡", fontSize = 15.sp)
                            Text(
                                nudgeText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Open My Subs",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // 3. ⭐ Up Next (Your Shortlist)
        if (upNextReady.isNotEmpty()) {
            item {
                StorefrontCategoryRow(
                    title = "⭐ Up Next (Your Shortlist)",
                    subtitle = "${upNextReady.size} ready",
                    items = upNextReady,
                    providerNameMap = providerNameMap,
                    onMovieClick = onMovieClick,
                    onWatchClick = onWatchClick
                )
            }
        }

        // 4. Ready on Active Services
        items(serviceRows, key = { "svc_${it.first.id}" }) { (provider, items) ->
            StorefrontCategoryRow(
                title = "🎬 Ready on ${provider.name}",
                subtitle = "${items.size} ${if (items.size == 1) "title" else "titles"}",
                items = items,
                providerNameMap = providerNameMap,
                onMovieClick = onMovieClick,
                onWatchClick = onWatchClick
            )
        }

        // 5. Pinned Playlists
        items(pinnedRows, key = { "pinned_${it.first.id}" }) { (list, readyItems) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${list.emoji} ${list.title}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${readyItems.size} streaming on your services",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onTogglePinToHome(list) }) {
                        Text("Unpin", fontSize = 11.sp)
                    }
                }
                if (readyItems.isEmpty()) {
                    Text(
                        "No unwatched titles from this list are on your active services right now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(readyItems, key = { "${list.id}_${it.title}" }) { item ->
                            StorefrontPosterCard(
                                item = item,
                                providerNameMap = providerNameMap,
                                onMovieClick = { onMovieClick(item) },
                                onWatchClick = { onWatchClick(item) }
                            )
                        }
                    }
                }
            }
        }

        if (availableWatchlist.isEmpty() && pinnedRows.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("🍿", fontSize = 36.sp)
                        Text(
                            "Your Movie Night Lineup Starts Here",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Connect Letterboxd, pick a movie podcast playlist, or open Library to see what's ready on your services tonight.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = onOpenManageWatchlist,
                            modifier = Modifier.testTag("home_manage_watchlist_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Open Library (${watchlistItems.size})")
                        }
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(
                        onClick = onOpenManageWatchlist,
                        modifier = Modifier.testTag("home_manage_watchlist_btn")
                    ) {
                        Text("Browse Full Library (${watchlistItems.size} saved) →", fontSize = 12.sp)
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun StorefrontCategoryRow(
    title: String,
    subtitle: String,
    items: List<MediaItem>,
    providerNameMap: Map<String, String>,
    onMovieClick: (MediaItem) -> Unit,
    onWatchClick: (MediaItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "${title}_${it.id}_${it.title}" }) { item ->
                StorefrontPosterCard(
                    item = item,
                    providerNameMap = providerNameMap,
                    onMovieClick = { onMovieClick(item) },
                    onWatchClick = { onWatchClick(item) }
                )
            }
        }
    }
}

@Composable
private fun StorefrontPosterCard(
    item: MediaItem,
    providerNameMap: Map<String, String>,
    onMovieClick: () -> Unit,
    onWatchClick: () -> Unit
) {
    val firstProvider = item.providersList.firstOrNull()?.let { providerNameMap[it.lowercase()] ?: it.uppercase() }
    val podcastBadge = remember(item.title, item.importSource, item.userNotes) {
        PodcastEpisodeCatalog.getPodcastBadgesForMovie(item.title, item.importSource, item.userNotes).firstOrNull()
    }
    Card(
        modifier = Modifier
            .width(138.dp)
            .clickable { onMovieClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                MaterialTheme.colorScheme.surfaceVariant
                            )
                        )
                    )
            ) {
                if (!item.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.imageUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(10.dp)
                    )
                }
                if (firstProvider != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            firstProvider,
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (podcastBadge != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xCC1E1B4B),
                        border = BorderStroke(0.5.dp, Color(0x99A78BFA)),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            "🎙️ ${podcastBadge.name.removePrefix("The ")}",
                            color = Color(0xFFE9D5FF),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        item.releaseYear?.toString() ?: "Movie",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalIconButton(
                        onClick = onWatchClick,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Watch", modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}
