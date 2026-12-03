package com.example.ui.tv

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.util.StreamingAppLauncher
import kotlinx.coroutines.delay
import java.util.Locale

private val CinemaObsidian = Color(0xFF07090E)
private val CinemaGlass = Color(0xB8111623)
private val CinemaSurface = Color(0xFF131926)
private val CinemaAmber = Color(0xFFF59E0B)
private val CinemaAmberGlow = Color(0xFFFBBF24)
private val CinemaTextPrimary = Color(0xFFF4F6FA)
private val CinemaTextSecondary = Color(0xFFB8C2D4)
private val CinemaTextMuted = Color(0xFF8390A7)
private val CinemaPodcastBg = Color(0xCC0A2D46)
private val CinemaPodcastFg = Color(0xFFBAE6FD)
private val CinemaPodcastBorder = Color(0x8838BDF8)

private val TMDB_SIZE_REGEX = Regex("""(https?://image\.tmdb\.org/t/p/)(?:w\d+|original)(/.*)""")

/**
 * Rewrites TMDB image URLs to an appropriate TV resolution (e.g. w185 for rail posters,
 * w780 for backdrops) to cut Fire TV / Android TV memory and decode overhead by >60%.
 */
private fun tmdbSizedUrl(url: String?, targetWidth: String): String? {
    if (url.isNullOrBlank()) return null
    return TMDB_SIZE_REGEX.replace(url) { match ->
        "${match.groupValues[1]}$targetWidth${match.groupValues[2]}"
    }
}

private fun providerBrandColor(providerId: String?): Color {
    return when (providerId?.lowercase()) {
        "netflix" -> Color(0xFFE50914)
        "max", "hbo" -> Color(0xFF2563EB)
        "hulu" -> Color(0xFF1CE783)
        "prime", "amazon" -> Color(0xFF00A8E1)
        "disney" -> Color(0xFF4F46E5)
        "apple" -> Color(0xFFE2E8F0)
        "peacock" -> Color(0xFFEAB308)
        "paramount" -> Color(0xFF0064FF)
        "criterion" -> Color(0xFFF59E0B)
        "tubi" -> Color(0xFFFA382F)
        "kanopy" -> Color(0xFFF97316)
        "pluto" -> Color(0xFFFFD100)
        else -> CinemaAmber
    }
}

private fun providerBrandTextColor(providerId: String?): Color {
    return when (providerId?.lowercase()) {
        "hulu", "apple", "peacock", "criterion", "pluto" -> Color(0xFF07090E)
        else -> Color.White
    }
}

/**
 * Streamwise TV v2.2.0 — Apple TV+ / Plex / MUBI Cinema-Grade Thin Couch Companion.
 *
 * Full-bleed edge-to-edge 16:9 widescreen cinema backdrop canvas, floating translucent
 * quick-filter pill bar, gallery-clean poster rails with D-pad spring focus pop,
 * and a full-bleed theatrical Movie Detail & Launch showcase.
 */
@Composable
fun TvCouchCompanionScreen(
    couchState: TvCouchState,
    selectedFilterId: String = TvCouchCuration.FILTER_ALL,
    isSyncing: Boolean,
    statusBanner: String? = null,
    onSelectFilter: (String) -> Unit = {},
    onWatchProvider: (TvCouchMovieCard, String?) -> Unit,
    onWatchTrailer: (TvCouchMovieCard) -> Unit = {},
    onSyncNow: () -> Unit,
    onExitTvMode: (() -> Unit)? = null,
    initialSelectedCard: TvCouchMovieCard? = null,
    modifier: Modifier = Modifier
) {
    var focusedCard by remember(couchState.rows) {
        mutableStateOf(
            couchState.rows.firstOrNull()?.movies?.firstOrNull()
                ?: couchState.allReadyCards.firstOrNull()
        )
    }
    var debouncedBackdropCard by remember { mutableStateOf(focusedCard) }
    LaunchedEffect(focusedCard?.item?.id, focusedCard?.item?.title) {
        if (debouncedBackdropCard == null) {
            debouncedBackdropCard = focusedCard
        } else {
            delay(220L)
            debouncedBackdropCard = focusedCard
        }
    }

    var selectedDetailCard by remember { mutableStateOf(initialSelectedCard) }
    var openedFromSpinner by remember { mutableStateOf(false) }
    val firstPosterFocusRequester = remember { FocusRequester() }
    var lastFocusedPosterRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var hasRequestedInitialFocus by remember { mutableStateOf(false) }

    LaunchedEffect(couchState.rows.isNotEmpty()) {
        if (!hasRequestedInitialFocus && selectedDetailCard == null && couchState.rows.isNotEmpty()) {
            hasRequestedInitialFocus = true
            try {
                firstPosterFocusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    // Restore focus back to the exact poster card when closing the detail overlay
    LaunchedEffect(selectedDetailCard) {
        if (selectedDetailCard == null && hasRequestedInitialFocus) {
            delay(40L)
            try {
                (lastFocusedPosterRequester ?: firstPosterFocusRequester).requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    BackHandler(enabled = selectedDetailCard != null) {
        selectedDetailCard = null
        openedFromSpinner = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CinemaObsidian)
            .testTag("tv_couch_root")
    ) {
        // 1. Full-Bleed Edge-to-Edge 16:9 Cinema Backdrop (Debounced so rapid D-pad taps never lag)
        (debouncedBackdropCard ?: focusedCard)?.let { hero ->
            FullBleedCinemaBackdrop(
                imageUrl = hero.backdropUrl ?: hero.item.imageUrl,
                accentColor = providerBrandColor(hero.primaryProviderId),
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.72f)
                    .align(Alignment.TopCenter)
            )
        }

        // 2. Main 10-Foot Living-Room Stage (Safe overscan padding, proportioned so Row 2 peeks below Row 1)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 40.dp, vertical = 16.dp)
        ) {
            // Translucent Floating Top Pill Rail (Apple TV+ style)
            TvFloatingHeader(
                filterOptions = couchState.filterOptions,
                selectedFilterId = selectedFilterId,
                isSyncing = isSyncing,
                canSpin = couchState.allReadyCards.isNotEmpty(),
                onSelectFilter = onSelectFilter,
                onSurpriseMe = {
                    val pool = if (selectedFilterId == TvCouchCuration.FILTER_ALL) {
                        couchState.allReadyCards
                    } else {
                        couchState.rows.flatMap { it.movies }.ifEmpty { couchState.allReadyCards }
                    }
                    val pick = TvCouchCuration.pickRandomCouchMovie(
                        cards = pool,
                        excludeTitle = selectedDetailCard?.item?.title
                    )
                    if (pick != null) {
                        focusedCard = pick
                        selectedDetailCard = pick
                        openedFromSpinner = true
                    }
                },
                onSyncNow = onSyncNow,
                onExitTvMode = onExitTvMode
            )

            if (!statusBanner.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = Color(0xE0064E3B),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.6f))
                ) {
                    Text(
                        text = statusBanner,
                        color = Color(0xFFA7F3D0),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (couchState.rows.isEmpty()) {
                TvEmptyCouchState(
                    onSyncNow = onSyncNow,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(modifier = Modifier.height(8.dp))

                // Theatrical Unboxed Hero Metadata Stage (Compact enough that Row 1 + Row 2 peek cleanly)
                focusedCard?.let { hero ->
                    TvTheatricalHeroStage(
                        card = hero,
                        modifier = Modifier
                            .fillMaxWidth(0.64f)
                            .height(136.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Gallery-Clean Horizontal Poster Rails
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("tv_couch_rows"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
                ) {
                    itemsIndexed(couchState.rows, key = { _, r -> r.id }) { rowIndex, row ->
                        TvGalleryPosterRail(
                            row = row,
                            firstPosterRequester = if (rowIndex == 0) firstPosterFocusRequester else null,
                            onCardFocused = { card, requester ->
                                focusedCard = card
                                lastFocusedPosterRequester = requester
                            },
                            onCardSelected = { card ->
                                focusedCard = card
                                selectedDetailCard = card
                                openedFromSpinner = false
                            }
                        )
                    }
                }
            }
        }

        // 3. Screen 2: Full-Bleed Theatrical Movie Showcase Overlay
        AnimatedVisibility(
            visible = selectedDetailCard != null,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180))
        ) {
            selectedDetailCard?.let { detailCard ->
                TvMovieDetailOverlay(
                    card = detailCard,
                    showSpinAnother = openedFromSpinner && couchState.allReadyCards.size > 1,
                    onWatchOnProvider = { providerId ->
                        onWatchProvider(detailCard, providerId)
                    },
                    onWatchTrailer = { onWatchTrailer(detailCard) },
                    onSpinAnother = {
                        val nextPick = TvCouchCuration.pickRandomCouchMovie(
                            cards = couchState.allReadyCards,
                            excludeTitle = detailCard.item.title
                        )
                        if (nextPick != null) {
                            focusedCard = nextPick
                            selectedDetailCard = nextPick
                        }
                    },
                    onDismiss = {
                        selectedDetailCard = null
                        openedFromSpinner = false
                    }
                )
            }
        }
    }
}

@Composable
private fun FullBleedCinemaBackdrop(
    imageUrl: String?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Crossfade(
            targetState = imageUrl,
            animationSpec = tween(durationMillis = 380),
            label = "tv_backdrop_crossfade"
        ) { targetUrl ->
            var loadFailed by remember(targetUrl) { mutableStateOf(false) }
            Box(modifier = Modifier.fillMaxSize()) {
                // Always render atmospheric cinema gradient underneath so offline / loading never flashes blank black
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.28f),
                                    Color(0xFF121A2C),
                                    CinemaObsidian
                                )
                            )
                        )
                )
                if (!targetUrl.isNullOrBlank() && !loadFailed) {
                    val context = LocalContext.current
                    val sizedBackdropUrl = remember(targetUrl) { tmdbSizedUrl(targetUrl, "w780") }
                    val request = remember(sizedBackdropUrl, context) {
                        ImageRequest.Builder(context)
                            .data(sizedBackdropUrl)
                            .size(960, 540)
                            .bitmapConfig(Bitmap.Config.RGB_565)
                            .allowHardware(true)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        onError = { loadFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Left-to-right dramatic cinema scrim so hero text has effortless contrast
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to CinemaObsidian.copy(alpha = 0.96f),
                            0.36f to CinemaObsidian.copy(alpha = 0.84f),
                            0.64f to CinemaObsidian.copy(alpha = 0.36f),
                            1.0f to CinemaObsidian.copy(alpha = 0.14f)
                        )
                    )
                )
        )

        // Top subtle scrim for translucent nav legibility + bottom melt into obsidian shelf
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to CinemaObsidian.copy(alpha = 0.72f),
                            0.20f to Color.Transparent,
                            0.62f to CinemaObsidian.copy(alpha = 0.45f),
                            0.88f to CinemaObsidian.copy(alpha = 0.94f),
                            1.0f to CinemaObsidian
                        )
                    )
                )
        )
    }
}

@Composable
private fun TvFloatingHeader(
    filterOptions: List<TvFilterChipOption>,
    selectedFilterId: String,
    isSyncing: Boolean,
    canSpin: Boolean,
    onSelectFilter: (String) -> Unit,
    onSurpriseMe: () -> Unit,
    onSyncNow: () -> Unit,
    onExitTvMode: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Minimal Cinema Wordmark
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(CinemaAmber)
            )
            Text(
                text = "STREAMWISE",
                color = CinemaTextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.6.sp
            )
            Text(
                text = "TV",
                color = CinemaAmber,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
        }

        // Apple TV+ Style Translucent Glass Quick-Filter Pill Rail
        if (filterOptions.size > 1) {
            Surface(
                color = CinemaGlass,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    filterOptions.take(6).forEach { opt ->
                        TvFilterPill(
                            label = opt.label,
                            isSelected = opt.id == selectedFilterId,
                            onClick = { onSelectFilter(opt.id) }
                        )
                    }
                }
            }
        }

        // Right Compact Couch Controls
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (canSpin) {
                TvCinemaButton(
                    label = "Surprise Me",
                    icon = Icons.Default.Casino,
                    style = TvButtonStyle.AMBER,
                    onClick = onSurpriseMe,
                    modifier = Modifier.testTag("tv_pick_for_us_btn")
                )
            }
            TvLiveSyncChip(
                isSyncing = isSyncing,
                onClick = onSyncNow,
                modifier = Modifier.testTag("tv_sync_btn")
            )
            if (onExitTvMode != null) {
                TvCinemaButton(
                    label = "Organizer",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    style = TvButtonStyle.GLASS,
                    onClick = onExitTvMode,
                    modifier = Modifier.testTag("tv_exit_btn")
                )
            }
        }
    }
}

@Composable
private fun TvFilterPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1.0f,
        animationSpec = tween(durationMillis = 100),
        label = "tv_filter_scale"
    )

    val bg = when {
        isFocused -> Color.White
        isSelected -> Color.White.copy(alpha = 0.18f)
        else -> Color.Transparent
    }
    val fg = when {
        isFocused -> CinemaObsidian
        isSelected -> Color.White
        else -> CinemaTextSecondary
    }

    Surface(
        modifier = Modifier
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable { onClick() },
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = if (isFocused) BorderStroke(3.dp, CinemaAmberGlow) else null
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun TvTheatricalHeroStage(
    card: TvCouchMovieCard,
    modifier: Modifier = Modifier
) {
    val item = card.item
    val brandBg = providerBrandColor(card.primaryProviderId)
    val brandFg = providerBrandTextColor(card.primaryProviderId)

    val metaLine = remember(item.releaseYear, card.runtimeLabel, item.rating, item.genres) {
        buildList {
            item.releaseYear?.let { add(it.toString()) }
            card.runtimeLabel?.let { add(it) }
            item.rating?.takeIf { it > 0.0 }?.let { add("★ ${String.format(Locale.US, "%.1f", it)}") }
            item.genres?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("   ·   ")
    }

    Column(
        modifier = modifier.testTag("tv_hero_spotlight"),
        verticalArrangement = Arrangement.Bottom
    ) {
        // Service brand badge + optional Sent-to-TV & Podcast companion
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (card.sentToTvBadge) {
                Surface(
                    color = CinemaAmber.copy(alpha = 0.24f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "📲 SENT TO TV",
                        color = CinemaAmberGlow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.6.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Surface(
                color = brandBg,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = card.primaryProviderName.replace(" (HBO)", "").uppercase(Locale.US),
                    color = brandFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }

            card.podcastBadges.firstOrNull()?.let { pod ->
                Surface(
                    color = CinemaPodcastBg,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CinemaPodcastBorder)
                ) {
                    Text(
                        text = "${pod.emoji} ${pod.name}",
                        color = CinemaPodcastFg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            card.tasteBadge?.takeIf { it.isNotBlank() }?.let { tb ->
                Surface(
                    color = CinemaAmber.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = tb,
                        color = CinemaAmberGlow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Bold 10-foot Theatrical Display Title
        Text(
            text = item.title,
            color = CinemaTextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            lineHeight = 34.sp,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (metaLine.isNotBlank()) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = metaLine,
                color = CinemaTextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = item.overview?.takeIf { it.isNotBlank() }
                ?: "Included in your ${card.primaryProviderName} plan and ready to play tonight.",
            color = CinemaTextSecondary.copy(alpha = 0.9f),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvGalleryPosterRail(
    row: TvCouchRow,
    firstPosterRequester: FocusRequester?,
    onCardFocused: (TvCouchMovieCard, FocusRequester) -> Unit,
    onCardSelected: (TvCouchMovieCard) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = row.title,
                color = CinemaTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp
            )
            Text(
                text = row.subtitle,
                color = CinemaTextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyRow(
            modifier = Modifier.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            itemsIndexed(row.movies, key = { _, c -> "${row.id}_${c.item.id}_${c.item.title}" }) { index, card ->
                val cardRequester = if (index == 0 && firstPosterRequester != null) {
                    firstPosterRequester
                } else {
                    remember { FocusRequester() }
                }
                TvGalleryPosterCard(
                    card = card,
                    onFocused = { onCardFocused(card, cardRequester) },
                    onSelected = { onCardSelected(card) },
                    modifier = Modifier.focusRequester(cardRequester)
                )
            }
        }
    }
}

@Composable
private fun TvGalleryPosterCard(
    card: TvCouchMovieCard,
    onFocused: () -> Unit,
    onSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.10f else 1.0f,
        animationSpec = tween(durationMillis = 120),
        label = "tv_gallery_card_scale"
    )
    val serviceDotColor = providerBrandColor(card.primaryProviderId)
    val context = LocalContext.current
    val posterUrl = remember(card.item.imageUrl) { tmdbSizedUrl(card.item.imageUrl, "w185") }

    Column(
        modifier = modifier
            .zIndex(if (isFocused) 1f else 0f)
            .width(114.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) onFocused()
            }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onSelected()
                    true
                } else false
            }
            .clickable { onSelected() }
            .testTag("tv_poster_${card.item.title}"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Unobstructed Gallery Poster Frame with High-Contrast Amber+White Dual Focus Ring
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
                .shadow(
                    elevation = if (isFocused) 18.dp else 2.dp,
                    shape = RoundedCornerShape(13.dp),
                    ambientColor = if (isFocused) CinemaAmberGlow else Color.Black,
                    spotColor = if (isFocused) CinemaAmber else Color.Black
                )
                .clip(RoundedCornerShape(13.dp))
                .background(CinemaSurface)
                .then(
                    if (isFocused) {
                        Modifier
                            .border(4.dp, CinemaAmberGlow, RoundedCornerShape(13.dp))
                            .padding(3.dp)
                            .border(1.5.dp, Color.White, RoundedCornerShape(10.dp))
                    } else {
                        Modifier.border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(13.dp))
                    }
                )
        ) {
            var posterFailed by remember(posterUrl) { mutableStateOf(false) }
            if (posterUrl.isNullOrBlank() || posterFailed) {
                TvTypographicPosterFallback(
                    title = card.item.title,
                    year = card.item.releaseYear,
                    serviceName = card.primaryProviderName.replace(" (HBO)", ""),
                    accentColor = serviceDotColor,
                    isLarge = false
                )
            } else {
                val request = remember(posterUrl, context) {
                    ImageRequest.Builder(context)
                        .data(posterUrl)
                        .size(220, 330)
                        .bitmapConfig(Bitmap.Config.RGB_565)
                        .allowHardware(true)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = card.item.title,
                    contentScale = ContentScale.Crop,
                    onError = { posterFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Minimal corner indicator ONLY when starred or podcast-matched
            if (card.podcastBadges.isNotEmpty() || card.item.isStarred) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (card.item.isStarred) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Up Next",
                                tint = CinemaAmberGlow,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(12.dp)
                            )
                        }
                    }
                    if (card.podcastBadges.isNotEmpty()) {
                        Surface(
                            color = CinemaPodcastBg,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, CinemaPodcastBorder)
                        ) {
                            Text(
                                text = "🎙️",
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        // Clean 2-Line Caption Below Artwork: Title + Whisper Service Dot
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = card.item.title,
                color = if (isFocused) Color.White else CinemaTextPrimary.copy(alpha = 0.86f),
                fontSize = 13.sp,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(serviceDotColor)
                )
                Text(
                    text = card.primaryProviderName.replace(" (HBO)", ""),
                    color = if (isFocused) CinemaAmberGlow else CinemaTextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Screen 2: Full-Bleed Theatrical Movie Showcase & 1-Click Direct Launch.
 * Replaces boxed modals with an edge-to-edge cinema backdrop, elevated poster,
 * podcast companion callout, auto-focused primary Watch CTA, and Trailer action.
 */
@Composable
fun TvMovieDetailOverlay(
    card: TvCouchMovieCard,
    showSpinAnother: Boolean,
    onWatchOnProvider: (String?) -> Unit,
    onWatchTrailer: () -> Unit = {},
    onSpinAnother: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val primaryFocusRequester = remember { FocusRequester() }
    val item = card.item
    val brandBg = providerBrandColor(card.primaryProviderId)
    val brandFg = providerBrandTextColor(card.primaryProviderId)

    val primaryButtonLabel = remember(card.primaryProviderId, card.primaryProviderName) {
        StreamingAppLauncher.getWatchButtonLabel(
            context = context,
            providerId = card.primaryProviderId,
            providerName = card.primaryProviderName.replace(" (HBO)", "")
        )
    }

    val metaLine = remember(item.releaseYear, card.runtimeLabel, item.rating, item.genres) {
        buildList {
            item.releaseYear?.let { add(it.toString()) }
            card.runtimeLabel?.let { add(it) }
            item.rating?.takeIf { it > 0.0 }?.let { add("★ ${String.format(Locale.US, "%.1f", it)}") }
            item.genres?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("   ·   ")
    }

    LaunchedEffect(card.item.title) {
        try {
            primaryFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaObsidian)
            .testTag("tv_movie_detail_overlay")
    ) {
        // Full-Screen Atmospheric Film Backdrop
        FullBleedCinemaBackdrop(
            imageUrl = card.backdropUrl ?: item.imageUrl,
            accentColor = brandBg,
            modifier = Modifier.fillMaxSize()
        )
        // Extra soft dark veil so detail typography feels theatrical and effortless
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CinemaObsidian.copy(alpha = 0.56f))
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 44.dp),
            horizontalArrangement = Arrangement.spacedBy(42.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Elevated Tall Cinema Poster
            Box(
                modifier = Modifier
                    .width(232.dp)
                    .height(348.dp)
                    .shadow(28.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(CinemaSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                var detailPosterFailed by remember(item.imageUrl) { mutableStateOf(false) }
                val detailPosterUrl = remember(item.imageUrl) { tmdbSizedUrl(item.imageUrl, "w342") }
                if (detailPosterUrl.isNullOrBlank() || detailPosterFailed) {
                    TvTypographicPosterFallback(
                        title = item.title,
                        year = item.releaseYear,
                        serviceName = card.primaryProviderName.replace(" (HBO)", ""),
                        genres = item.genres,
                        accentColor = brandBg,
                        isLarge = true
                    )
                } else {
                    val detailRequest = remember(detailPosterUrl, context) {
                        ImageRequest.Builder(context)
                            .data(detailPosterUrl)
                            .size(400, 600)
                            .bitmapConfig(Bitmap.Config.RGB_565)
                            .allowHardware(true)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = detailRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        onError = { detailPosterFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Expansive Right Cinema Column
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showSpinAnother) {
                        Surface(
                            color = CinemaAmber.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "🎲 TONIGHT'S PICK",
                                color = CinemaAmberGlow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Surface(
                        color = brandBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = card.primaryProviderName.replace(" (HBO)", "").uppercase(Locale.US),
                            color = brandFg,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (card.sentToTvBadge) {
                        Surface(
                            color = CinemaAmber.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "📲 SENT TO TV",
                                color = CinemaAmberGlow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = item.title,
                    color = CinemaTextPrimary,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = 46.sp,
                    letterSpacing = (-0.8).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!card.tagline.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "\"${card.tagline}\"",
                        color = CinemaAmberGlow.copy(alpha = 0.92f),
                        fontSize = 15.sp,
                        fontStyle = FontStyle.Italic,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (metaLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = metaLine,
                        color = CinemaTextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (card.podcastBadges.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        color = CinemaPodcastBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CinemaPodcastBorder)
                    ) {
                        val podNames = card.podcastBadges.joinToString(" · ") { "${it.emoji} ${it.name}" }
                        Text(
                            text = "Companion Podcast Ready: $podNames",
                            color = CinemaPodcastFg,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = item.overview?.takeIf { it.isNotBlank() }
                        ?: "Queued in your Streamwise watchlist and ready to watch tonight.",
                    color = CinemaTextPrimary.copy(alpha = 0.86f),
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(26.dp))

                // Primary Luminous Action Bar
                Row(
                    modifier = Modifier.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvCinemaButton(
                        label = primaryButtonLabel,
                        icon = Icons.Default.PlayArrow,
                        style = TvButtonStyle.PRIMARY_LIGHT,
                        isLarge = true,
                        onClick = { onWatchOnProvider(card.primaryProviderId) },
                        modifier = Modifier
                            .focusRequester(primaryFocusRequester)
                            .testTag("tv_detail_primary_watch_btn")
                    )

                    TvCinemaButton(
                        label = "Trailer",
                        icon = Icons.Default.Theaters,
                        style = TvButtonStyle.GLASS,
                        isLarge = true,
                        onClick = onWatchTrailer,
                        modifier = Modifier.testTag("tv_detail_trailer_btn")
                    )

                    if (showSpinAnother) {
                        TvCinemaButton(
                            label = "Spin Another",
                            icon = Icons.Default.Casino,
                            style = TvButtonStyle.GLASS,
                            isLarge = true,
                            onClick = onSpinAnother,
                            modifier = Modifier.testTag("tv_detail_spin_again_btn")
                        )
                    }

                    TvCinemaButton(
                        label = "Back",
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        style = TvButtonStyle.GLASS,
                        isLarge = true,
                        onClick = onDismiss,
                        modifier = Modifier.testTag("tv_detail_back_btn")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                val cleanProvider = card.primaryProviderName.replace(" (HBO)", "")
                Text(
                    text = if (primaryButtonLabel.startsWith("Open in")) {
                        "Launches $cleanProvider directly on this TV."
                    } else {
                        "Opens $cleanProvider search straight to \"${item.title}\" so you can hit Play in one click."
                    },
                    color = CinemaTextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Alternate active services if streamable on >1 active subscription
                val altProviders = card.activeProviderNames.drop(1)
                if (altProviders.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Also streaming on:",
                            color = CinemaTextMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        altProviders.take(3).forEach { (pid, name) ->
                            TvCinemaButton(
                                label = name.replace(" (HBO)", ""),
                                icon = Icons.Default.PlayArrow,
                                style = TvButtonStyle.GLASS,
                                onClick = { onWatchOnProvider(pid) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvEmptyCouchState(
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = CinemaGlass,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier.widthIn(max = 560.dp)
        ) {
            Column(
                modifier = Modifier.padding(34.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = null,
                    tint = CinemaAmber,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "No Movies Ready on Active Services Yet",
                    color = CinemaTextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Sync your Streamwise watchlist from Letterboxd or toggle a subscription on your phone to fill your couch rails.",
                    color = CinemaTextSecondary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                TvCinemaButton(
                    label = "Sync Watchlist Now",
                    icon = Icons.Default.Refresh,
                    style = TvButtonStyle.PRIMARY_LIGHT,
                    isLarge = true,
                    onClick = onSyncNow
                )
            }
        }
    }
}

private enum class TvButtonStyle { PRIMARY_LIGHT, AMBER, GLASS }

@Composable
private fun TvLiveSyncChip(
    isSyncing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1.0f,
        animationSpec = tween(durationMillis = 100),
        label = "tv_live_chip_scale"
    )
    val dotColor = if (isSyncing) CinemaAmber else Color(0xFF22C55E)
    val bg = if (isFocused) Color.White else CinemaGlass.copy(alpha = 0.72f)
    val fg = if (isFocused) CinemaObsidian else CinemaTextSecondary

    Surface(
        modifier = modifier
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable { onClick() },
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(if (isFocused) 3.dp else 1.dp, if (isFocused) CinemaAmberGlow else Color.White.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = if (isSyncing) "Syncing…" else "Auto-Synced",
                color = fg,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun TvTypographicPosterFallback(
    title: String,
    year: Int?,
    serviceName: String,
    accentColor: Color,
    genres: String? = null,
    isLarge: Boolean = false
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.34f),
                        Color(0xFF151D2E),
                        CinemaObsidian
                    )
                )
            )
    ) {
        // Subtle Criterion-inspired top color bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isLarge) 5.dp else 3.dp)
                .background(accentColor.copy(alpha = 0.9f))
                .align(Alignment.TopCenter)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isLarge) 20.dp else 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isLarge) 8.dp else 6.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Text(
                    text = serviceName.uppercase(Locale.US),
                    color = CinemaTextSecondary.copy(alpha = 0.85f),
                    fontSize = if (isLarge) 11.sp else 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(if (isLarge) 6.dp else 3.dp)) {
                year?.let { yr ->
                    Text(
                        text = yr.toString(),
                        color = CinemaAmberGlow,
                        fontSize = if (isLarge) 14.sp else 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.6.sp
                    )
                }
                Text(
                    text = title,
                    color = CinemaTextPrimary,
                    fontSize = if (isLarge) 24.sp else 14.sp,
                    lineHeight = if (isLarge) 28.sp else 17.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = if (isLarge) 4 else 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (isLarge && !genres.isNullOrBlank()) {
                    Text(
                        text = genres,
                        color = CinemaTextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TvCinemaButton(
    label: String,
    icon: ImageVector,
    style: TvButtonStyle,
    isLarge: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1.0f,
        animationSpec = tween(durationMillis = 100),
        label = "tv_cinema_btn_scale"
    )

    val bg = when (style) {
        TvButtonStyle.PRIMARY_LIGHT -> if (isFocused) Color.White else CinemaAmber
        TvButtonStyle.AMBER -> if (isFocused) Color.White else CinemaAmber.copy(alpha = 0.92f)
        TvButtonStyle.GLASS -> if (isFocused) Color.White else CinemaGlass
    }
    val fg = when (style) {
        TvButtonStyle.PRIMARY_LIGHT, TvButtonStyle.AMBER -> CinemaObsidian
        TvButtonStyle.GLASS -> if (isFocused) CinemaObsidian else CinemaTextPrimary
    }
    val border = when {
        isFocused -> BorderStroke(3.dp, CinemaAmberGlow)
        style == TvButtonStyle.GLASS -> BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
        else -> null
    }

    Surface(
        modifier = modifier
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(if (isFocused) 18.dp else 0.dp, RoundedCornerShape(999.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clickable { onClick() },
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = border
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (isLarge) 26.dp else 15.dp,
                vertical = if (isLarge) 14.dp else 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(if (isLarge) 22.dp else 16.dp)
            )
            Text(
                text = label,
                color = fg,
                fontSize = if (isLarge) 16.sp else 13.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
