package com.yazho.music.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.ui.theme.AppShapes
import com.yazho.music.ui.theme.AppTextStyles
import com.yazho.music.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

@Composable
fun SwipeableTrackRow(
    track: TrackEntity,
    isActive: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    onMoreClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val triggerThresholdPx = with(density) { 84.dp.toPx() }
    val maxDragPx = with(density) { 128.dp.toPx() }
    val offsetX = remember(track.trackId) { Animatable(0f) }
    var thresholdCrossed by remember(track.trackId) { mutableStateOf(false) }
    var showLocalOptionsSheet by remember { mutableStateOf(false) }

    val thumbRequest = remember(track.artworkUri) {
        ImageRequest.Builder(context)
            .data(track.artworkUri)
            .size(300, 300)
            .crossfade(150)
            .build()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.pureCanvas)
    ) {
        val currentOffset = offsetX.value
        val isSwipingRight = currentOffset > 8f
        val isSwipingLeft = currentOffset < -8f
        val isArmed = abs(currentOffset) >= triggerThresholdPx

        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (isSwipingRight) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.QueuePlayNext,
                        contentDescription = "Play Next",
                        tint = if (isArmed) palette.inkPrimary else palette.inkSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Play Next",
                        style = AppTextStyles.TrackSubtitle.copy(
                            color = if (isArmed) palette.inkPrimary else palette.inkSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }

            if (isSwipingLeft) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Add to Queue",
                        style = AppTextStyles.TrackSubtitle.copy(
                            color = if (isArmed) palette.inkPrimary else palette.inkSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.AddToQueue,
                        contentDescription = "Add to Queue",
                        tint = if (isArmed) palette.inkPrimary else palette.inkSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .background(palette.pureCanvas)
                .clickable(onClick = onClick)
                .pointerInput(track.trackId) {
                    detectHorizontalDragGestures(
                        onDragStart = { thresholdCrossed = false },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val rawNext = offsetX.value + dragAmount
                            val damped = if (abs(rawNext) > triggerThresholdPx) {
                                val overflow = abs(rawNext) - triggerThresholdPx
                                sign(rawNext) * (triggerThresholdPx + overflow * 0.35f)
                            } else {
                                rawNext
                            }.coerceIn(-maxDragPx, maxDragPx)

                            val nowCrossed = abs(damped) >= triggerThresholdPx
                            if (nowCrossed && !thresholdCrossed) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                thresholdCrossed = true
                            } else if (!nowCrossed && thresholdCrossed) {
                                thresholdCrossed = false
                            }
                            scope.launch { offsetX.snapTo(damped) }
                        },
                        onDragEnd = {
                            val finalOffset = offsetX.value
                            when {
                                finalOffset >= triggerThresholdPx -> onPlayNext()
                                finalOffset <= -triggerThresholdPx -> onAddToQueue()
                            }
                            thresholdCrossed = false
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    )
                                )
                            }
                        },
                        onDragCancel = {
                            thresholdCrossed = false
                            scope.launch { offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
                        }
                    )
                }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(AppShapes.ArtworkThumb)
                    .background(palette.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                if (!track.artworkUri.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbRequest,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    GenerativeVectorArt(
                        title = track.title,
                        artist = track.artistName,
                        showInitials = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (isActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.50f)),
                        contentAlignment = Alignment.Center
                    ) {
                        ActiveArtworkEqualizer(isPlaying = isPlaying)
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = AppTextStyles.TrackTitle.copy(
                        fontSize = 15.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                        color = palette.inkPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${track.artistName} · ${track.albumName}",
                    style = AppTextStyles.TrackSubtitle.copy(fontSize = 12.5.sp, color = palette.inkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = { if (onMoreClick != null) onMoreClick() else showLocalOptionsSheet = true },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Track Options",
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    if (showLocalOptionsSheet) {
        val globalActions = LocalTrackActions.current
        TrackOptionsSheet(
            track = track,
            onDismiss = { showLocalOptionsSheet = false },
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onToggleLike = { globalActions.onToggleLike(track) },
            onAddToPlaylist = { globalActions.onAddToPlaylist(track) }
        )
    }
}

@Composable
private fun ActiveArtworkEqualizer(isPlaying: Boolean) {
    val transition = rememberInfiniteTransition(label = "EqBars")
    val bar1 by transition.animateFloat(0.28f, 0.95f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "B1")
    val bar2 by transition.animateFloat(0.90f, 0.25f, infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "B2")
    val bar3 by transition.animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(480), RepeatMode.Reverse), label = "B3")
    val heights = if (isPlaying) listOf(bar1, bar2, bar3) else listOf(0.32f, 0.32f, 0.32f)

    Row(
        modifier = Modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        heights.forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp * fraction)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(Color.White)
            )
        }
    }
}