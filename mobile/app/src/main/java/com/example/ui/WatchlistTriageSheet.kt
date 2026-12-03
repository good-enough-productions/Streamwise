package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MediaItem
import com.example.data.model.PodcastEpisodeCatalog
import com.example.data.model.StreamingProvider

/**
 * 60-Second Quick Shortlist Sheet
 *
 * Turns large watchlists into a fast, visual 5-card couch picker.
 * Three clean decisions per card:
 * - ⭐ Up Next (add to your small Tonight Shortlist)
 * - Later (keep saved for another night)
 * - Cut (remove from watchlist)
 * Plus a quiet "Already seen it" option underneath.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchlistTriageSheet(
    unstarredItems: List<MediaItem>,
    allProviders: List<StreamingProvider>,
    onToggleStar: (MediaItem) -> Unit,
    onMarkWatched: (MediaItem) -> Unit,
    onRemoveFromQueue: (MediaItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val batchSize = 5
    var batchStart by remember { mutableStateOf(0) }
    var cardOffset by remember { mutableStateOf(0) }
    var starredCount by remember { mutableStateOf(0) }
    var watchedCount by remember { mutableStateOf(0) }
    var removedCount by remember { mutableStateOf(0) }

    val activeProviderMap = remember(allProviders) {
        allProviders.associateBy { it.id }
    }

    // Prioritize items streaming on active subs first so the 5-card deck feels immediately relevant
    val orderedPool = remember(unstarredItems, allProviders) {
        val activeIds = allProviders.filter { it.isActive }.map { it.id.lowercase() }.toSet()
        unstarredItems.sortedByDescending { item ->
            val onSub = item.providersList.any { it.lowercase() in activeIds }
            (if (onSub) 100.0 else 0.0) + (item.rating ?: 0.0)
        }
    }

    val currentBatch = remember(orderedPool, batchStart) {
        orderedPool.drop(batchStart).take(batchSize)
    }
    val currentItem = currentBatch.getOrNull(cardOffset)
    val remainingAfterBatch = (orderedPool.size - (batchStart + currentBatch.size)).coerceAtLeast(0)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = modifier.testTag("watchlist_triage_sheet"),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("🍿", fontSize = 20.sp)
                    Column {
                        Text(
                            "Quick Shortlist",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Pick a few movies for Up Next",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        if (currentBatch.isNotEmpty() && currentItem != null)
                            "Card ${cardOffset + 1} of ${currentBatch.size}"
                        else "Done",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (currentItem != null) {
                val podcastBadges = remember(currentItem.title, currentItem.importSource, currentItem.userNotes) {
                    PodcastEpisodeCatalog.getPodcastBadgesForMovie(
                        currentItem.title,
                        currentItem.importSource,
                        currentItem.userNotes
                    )
                }

                // Visual Poster Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val posterUrl = currentItem.imageUrl
                        if (!posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = if (posterUrl.startsWith("http")) posterUrl else "https://image.tmdb.org/t/p/w500$posterUrl",
                                contentDescription = currentItem.title,
                                modifier = Modifier
                                    .width(132.dp)
                                    .height(194.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                                modifier = Modifier
                                    .width(132.dp)
                                    .height(194.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("🎬", fontSize = 40.sp)
                                }
                            }
                        }

                        Text(
                            currentItem.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            currentItem.releaseYear?.let {
                                Text(
                                    "$it",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if ((currentItem.rating ?: 0.0) > 0.0) {
                                Text(
                                    "★ ${String.format(java.util.Locale.US, "%.1f", currentItem.rating)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFFB300)
                                )
                            }
                            if (!currentItem.genres.isNullOrBlank()) {
                                Text(
                                    currentItem.genres.split(",").firstOrNull()?.trim() ?: "",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Passive Podcast & Streaming Context Pills
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            currentItem.providersList.take(2).forEach { pId ->
                                val p = activeProviderMap[pId]
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (p?.isActive == true) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        p?.name ?: pId.uppercase(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (p?.isActive == true) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            podcastBadges.firstOrNull()?.let { pod ->
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        "🎙️ ${pod.name}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3 Clean Primary Couch Actions: Cut | Later | ⭐ Up Next
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onRemoveFromQueue(currentItem)
                            removedCount++
                            cardOffset++
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Cut", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }

                    FilledTonalButton(
                        onClick = { cardOffset++ },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text("Later", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = {
                            onToggleStar(currentItem)
                            starredCount++
                            cardOffset++
                        },
                        modifier = Modifier.weight(1.3f).height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Up Next", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }
                }

                // Quiet secondary option for already-watched films
                TextButton(
                    onClick = {
                        onMarkWatched(currentItem)
                        watchedCount++
                        cardOffset++
                    }
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Already seen it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                // Done state
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("🎬", fontSize = 44.sp)
                    Text("Shortlist Updated!", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Added $starredCount to Up Next, logged $watchedCount as watched, and cut $removedCount.",
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (remainingAfterBatch > 0) {
                            OutlinedButton(
                                onClick = {
                                    batchStart += batchSize
                                    cardOffset = 0
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Deal 5 More")
                            }
                        }
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Done")
                        }
                    }
                }
            }
        }
    }
}
