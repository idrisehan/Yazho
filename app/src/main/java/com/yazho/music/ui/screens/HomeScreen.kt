package com.yazho.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.ui.components.GenerativeVectorArt
import com.yazho.music.ui.components.SwipeableTrackRow
import com.yazho.music.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    viewModel: LibraryViewModel,
    isDarkTheme: Boolean = true,
    onToggleTheme: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()

    // Stop cursor blinking as soon as the keyboard closes
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(isImeVisible) {
        if (wasImeVisible && !isImeVisible) {
            focusManager.clearFocus()
        }
        wasImeVisible = isImeVisible
    }

    val listBottomPadding = if (uiState.activeTrackId != null) 136.dp else 76.dp
    var openedGroup by remember { mutableStateOf<CollectionGroup?>(null) }
    var displayedGroup by remember { mutableStateOf<CollectionGroup?>(null) }
    if (openedGroup != null) displayedGroup = openedGroup

    val displayedTracks = remember(uiState.allTracks, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) uiState.allTracks
        else uiState.allTracks.filter {
            it.title.contains(q, ignoreCase = true) ||
                    it.artistName.contains(q, ignoreCase = true) ||
                    it.albumName.contains(q, ignoreCase = true) ||
                    it.folder.contains(q, ignoreCase = true)
        }
    }

    BackHandler(enabled = openedGroup != null || searchQuery.isNotEmpty()) {
        focusManager.clearFocus()
        when {
            openedGroup != null -> openedGroup = null
            searchQuery.isNotEmpty() -> viewModel.onSearchQueryChange("")
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.pureCanvas)
    ) {
        if (uiState.isScanning && uiState.allTracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.inkPrimary, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = listBottomPadding)
            ) {
                // 1. Clean Top Header (aligned to match Library & Settings)
                item(key = "home_header") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                    ) {
                        Text(
                            text = "Home",
                            style = AppTextStyles.DisplayTitle.copy(
                                color = colors.inkPrimary,
                                fontSize = 24.sp
                            ),
                            modifier = Modifier.align(Alignment.CenterStart)
                        )

                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(30.dp)
                                .clip(CircleShape)
                                .bounceClick(pressedScale = 0.88f, onClick = onToggleTheme),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "Toggle Theme",
                                tint = colors.inkPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // 2. Borderless Search Bar between Header & Song List
                item(key = "home_search_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceElevated)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NavSearchIcon(
                            tint = if (searchQuery.isNotEmpty()) colors.inkPrimary else colors.inkSecondary,
                            filled = searchQuery.isNotEmpty(),
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search songs, artists, albums...",
                                    style = AppTextStyles.TrackSubtitle.copy(
                                        color = colors.inkSecondary,
                                        fontSize = 13.5.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { viewModel.onSearchQueryChange(it) },
                                textStyle = AppTextStyles.TrackTitle.copy(
                                    color = colors.inkPrimary,
                                    fontSize = 14.sp
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = { focusManager.clearFocus() },
                                    onDone = { focusManager.clearFocus() }
                                ),
                                cursorBrush = SolidColor(colors.inkPrimary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceContainer)
                                    .clickable {
                                        viewModel.onSearchQueryChange("")
                                        focusManager.clearFocus()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear Search",
                                    tint = colors.inkPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // 3. Song Count & Shuffle Bar
                item(key = "all_songs_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (searchQuery.isBlank()) "${displayedTracks.size} songs" else "${displayedTracks.size} results",
                            style = AppTextStyles.TrackSubtitle.copy(
                                color = colors.inkSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        if (displayedTracks.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceElevated)
                                    .bounceClick(pressedScale = 0.94f) {
                                        focusManager.clearFocus()
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.shuffleAndPlay(displayedTracks)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ShuffleGlyphIcon(tint = colors.inkPrimary, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Shuffle",
                                    style = AppTextStyles.TrackSubtitle.copy(
                                        color = colors.inkPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                }

                // 4. Song List
                if (displayedTracks.isEmpty()) {
                    item(key = "empty_home") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp, horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (searchQuery.isBlank()) "No local audio files found on this device." else "No songs found for \"$searchQuery\"",
                                style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = displayedTracks,
                        key = { _, t -> t.trackId },
                        contentType = { _, _ -> "song_row" }
                    ) { index, track ->
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                            SwipeableTrackRow(
                                track = track,
                                isActive = track.trackId == uiState.activeTrackId,
                                isPlaying = uiState.isPlaying,
                                onClick = { viewModel.playTrack(track, displayedTracks) },
                                onPlayNext = { viewModel.playNext(track) },
                                onAddToQueue = { viewModel.addToQueue(track) }
                            )
                            if (index < displayedTracks.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = colors.divider,
                                    modifier = Modifier.padding(start = 60.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = openedGroup != null,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            displayedGroup?.let { group ->
                CollectionDetailPage(
                    detailKey = group.id,
                    title = group.title,
                    subtitle = group.subtitle,
                    artworkUri = group.artworkUri,
                    tracks = group.tracks,
                    activeTrackId = uiState.activeTrackId,
                    isPlaying = uiState.isPlaying,
                    bottomPadding = listBottomPadding,
                    onBack = { openedGroup = null },
                    onPlayAll = { group.tracks.firstOrNull()?.let { viewModel.playTrack(it, group.tracks) } },
                    onShuffleAll = { viewModel.shuffleAndPlay(group.tracks) },
                    onTrackClick = { viewModel.playTrack(it, group.tracks) },
                    onPlayNext = { viewModel.playNext(it) },
                    onAddToQueue = { viewModel.addToQueue(it) }
                )
            }
        }
    }
}

@Composable
fun SectionTitle(title: String) {
    val colors = AppTheme.colors
    Text(
        text = title,
        style = AppTextStyles.SectionHeader.copy(
            color = colors.inkPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        ),
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp)
    )
}

@Composable
fun SquareMediaCard(
    title: String,
    subtitle: String,
    artworkUri: String?,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val request = remember(artworkUri) {
        ImageRequest.Builder(context).data(artworkUri).size(500, 500).crossfade(150).build()
    }

    Column(modifier = Modifier.width(148.dp).clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .size(148.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceContainer)
        ) {
            if (!artworkUri.isNullOrBlank()) {
                AsyncImage(model = request, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                GenerativeVectorArt(title = title, artist = subtitle, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = title,
            style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 13.5.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BackCircleButton(onClick: () -> Unit) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(colors.surfaceElevated)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(15.dp)) {
            val w = size.width; val h = size.height
            val chevron = Path().apply {
                moveTo(w * 0.65f, h * 0.18f)
                lineTo(w * 0.30f, h * 0.50f)
                lineTo(w * 0.65f, h * 0.82f)
            }
            drawPath(chevron, colors.inkPrimary, style = Stroke(w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun CollectionDetailPage(
    detailKey: String,
    title: String,
    subtitle: String,
    artworkUri: String?,
    tracks: List<TrackEntity>,
    activeTrackId: String?,
    isPlaying: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onTrackClick: (TrackEntity) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val artRequest = remember(artworkUri) {
        ImageRequest.Builder(context).data(artworkUri).size(600, 600).crossfade(120).build()
    }
    var showTracks by remember(detailKey) { mutableStateOf(false) }
    LaunchedEffect(detailKey) {
        delay(80L)
        showTracks = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.pureCanvas),
        contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
        item(key = "detail_hero") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BackCircleButton(onClick = onBack)
                }

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(176.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceContainer)
                    ) {
                        if (!artworkUri.isNullOrBlank()) {
                            AsyncImage(model = artRequest, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            GenerativeVectorArt(title = title, artist = subtitle, showInitials = true, modifier = Modifier.fillMaxSize())
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = title,
                        style = AppTextStyles.DisplayTitle.copy(color = colors.inkPrimary, fontSize = 20.sp),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = subtitle,
                        style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 13.sp),
                        textAlign = TextAlign.Center
                    )

                    if (tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.accent)
                                    .clickable(onClick = onPlayAll),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PlayGlyphIcon(tint = colors.onAccent, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play", style = AppTextStyles.ChipLabel.copy(color = colors.onAccent))
                            }

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceElevated)
                                    .clickable(onClick = onShuffleAll),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ShuffleGlyphIcon(tint = colors.inkPrimary, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Shuffle", style = AppTextStyles.ChipLabel.copy(color = colors.inkPrimary))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.divider,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }

        if (showTracks) {
            itemsIndexed(tracks, key = { idx, t -> "${detailKey}_${t.trackId}_$idx" }) { index, track ->
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    SwipeableTrackRow(
                        track = track,
                        isActive = track.trackId == activeTrackId,
                        isPlaying = isPlaying,
                        onClick = { onTrackClick(track) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) }
                    )
                    if (index < tracks.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = colors.divider,
                            modifier = Modifier.padding(start = 60.dp)
                        )
                    }
                }
            }
        }
    }
}