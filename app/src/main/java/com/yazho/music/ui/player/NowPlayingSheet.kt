package com.yazho.music.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yazho.music.audio.AudioFormatBadgeFormatter
import com.yazho.music.audio.PlayerUiState
import com.yazho.music.audio.RepeatMode
import com.yazho.music.data.db.PlaylistEntity
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.ui.components.GenerativeVectorArt
import com.yazho.music.ui.theme.AppTextStyles
import com.yazho.music.ui.theme.AppTheme
import com.yazho.music.ui.theme.MinimalEqualizerIcon
import com.yazho.music.ui.theme.MinimalLyricsIcon
import com.yazho.music.ui.theme.MinimalQueueIcon
import com.yazho.music.ui.theme.bounceClick
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

private enum class PlayerSurfaceMode {
    ARTWORK,
    LYRICS,
    QUEUE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    viewModel: PlayerViewModel,
    playlists: List<PlaylistEntity> = emptyList(),
    onAddTrackToPlaylist: (PlaylistEntity, TrackEntity) -> Unit = { _, _ -> },
    onCreatePlaylistAndAdd: (String, TrackEntity) -> Unit = { _, _ -> },
    onCollapse: () -> Unit,
    onOpenEq: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = AppTheme.colors

    val playerState by remember(viewModel) {
        viewModel.playerState
            .map { it.copy(positionMs = 0L, scrubPreviewMs = 0L, isScrubbing = false) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = PlayerUiState())

    val diagnostics by viewModel.playbackDiagnostics.collectAsStateWithLifecycle()
    val isLiked by viewModel.isCurrentTrackLiked.collectAsStateWithLifecycle()
    val showLyrics by viewModel.showLyrics.collectAsStateWithLifecycle()
    val lyricsLines by viewModel.lyricsLines.collectAsStateWithLifecycle()
    val lyricsOffsetMs by viewModel.lyricsOffsetMs.collectAsStateWithLifecycle()
    val isInstrumental by viewModel.isInstrumental.collectAsStateWithLifecycle()
    val sleepTimerRemainingSeconds by viewModel.sleepTimerRemainingSeconds.collectAsStateWithLifecycle()
    val manualQueue by viewModel.manualQueue.collectAsStateWithLifecycle()
    val autoplayQueue by viewModel.autoplayQueue.collectAsStateWithLifecycle()
    val autoplayEnabled by viewModel.autoplayEnabled.collectAsStateWithLifecycle()
    val romanizedLyricsEnabled by viewModel.romanizedLyricsEnabled.collectAsStateWithLifecycle()

    val track = playerState.currentTrack ?: return

    var showQueue by remember { mutableStateOf(false) }
    val activeMode = when {
        showQueue -> PlayerSurfaceMode.QUEUE
        showLyrics -> PlayerSurfaceMode.LYRICS
        else -> PlayerSurfaceMode.ARTWORK
    }

    val audioQualityLabel = remember(
        track.trackId, track.codec, track.bitDepth, track.sampleRate,
        diagnostics.codec, diagnostics.bitDepth, diagnostics.sampleRateHz, diagnostics.bitrateKbps
    ) {
        val useLive = diagnostics.resolvedTitle == track.title && diagnostics.codec.isNotBlank()
        if (useLive) {
            AudioFormatBadgeFormatter.formatBadge(
                rawCodec = diagnostics.codec,
                bitDepth = diagnostics.bitDepth,
                sampleRateHz = diagnostics.sampleRateHz,
                bitrateKbps = diagnostics.bitrateKbps
            )
        } else {
            AudioFormatBadgeFormatter.formatFromTrack(track)
        }
    }

    val artworkRequest = remember(track.artworkUri) {
        ImageRequest.Builder(context)
            .data(track.artworkUri)
            .size(1000, 1000)
            .crossfade(150)
            .build()
    }

    var verticalDragAccum by remember { mutableFloatStateOf(0f) }
    var showMoreMenuModal by remember { mutableStateOf(false) }
    var showPlaylistModal by remember { mutableStateOf(false) }
    var showDiagnosticsModal by remember { mutableStateOf(false) }
    var showSleepTimerModal by remember { mutableStateOf(false) }

    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember(audioManager) { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volumeFraction by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume.toFloat())
    }
    var isAdjustingVolume by remember { mutableStateOf(false) }

    DisposableEffect(context, audioManager, maxVolume) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (!isAdjustingVolume) {
                    val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    volumeFraction = (currentVol.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
                }
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    BackHandler(enabled = true) {
        when {
            showMoreMenuModal -> showMoreMenuModal = false
            showSleepTimerModal -> showSleepTimerModal = false
            showDiagnosticsModal -> showDiagnosticsModal = false
            showPlaylistModal -> showPlaylistModal = false
            showQueue -> showQueue = false
            showLyrics -> viewModel.setShowLyrics(false)
            else -> onCollapse()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pureCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { verticalDragAccum = 0f },
                    onVerticalDrag = { _, dragAmount -> if (dragAmount > 0f) verticalDragAccum += dragAmount },
                    onDragEnd = {
                        if (verticalDragAccum > 140f) onCollapse()
                        verticalDragAccum = 0f
                    }
                )
            }
    ) {
        // 1. Minimalist Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onCollapse) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Minimize",
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = when (activeMode) {
                    PlayerSurfaceMode.ARTWORK -> if (sleepTimerRemainingSeconds > 0) "SLEEP ${formatCountdown(sleepTimerRemainingSeconds)}" else "NOW PLAYING"
                    PlayerSurfaceMode.LYRICS -> "LYRICS"
                    PlayerSurfaceMode.QUEUE -> "UP NEXT"
                },
                style = AppTextStyles.AudioBadge.copy(
                    color = colors.inkSecondary,
                    fontSize = 11.sp,
                    letterSpacing = 1.1.sp
                )
            )

            IconButton(onClick = { showMoreMenuModal = true }) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options",
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // 2. Upper Stage (Artwork + Details shifted upward, OR expanding Lyrics / Queue)
        when (activeMode) {
            PlayerSurfaceMode.ARTWORK -> {
                var horizontalDragAccum by remember { mutableFloatStateOf(0f) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceContainer)
                            .pointerInput(track.trackId) {
                                detectHorizontalDragGestures(
                                    onDragStart = { horizontalDragAccum = 0f },
                                    onHorizontalDrag = { _, dragAmount -> horizontalDragAccum += dragAmount },
                                    onDragEnd = {
                                        when {
                                            horizontalDragAccum < -100f -> viewModel.skipNext()
                                            horizontalDragAccum > 100f -> viewModel.skipPrevious()
                                        }
                                        horizontalDragAccum = 0f
                                    }
                                )
                            }
                    ) {
                        if (!track.artworkUri.isNullOrBlank()) {
                            AsyncImage(
                                model = artworkRequest,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            GenerativeVectorArt(
                                title = track.title,
                                artist = track.artistName,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Title, Artist & Favorite anchored right under Artwork
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = AppTextStyles.DisplayTitle.copy(
                                color = colors.inkPrimary,
                                fontSize = 20.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = track.artistName,
                            style = AppTextStyles.TrackSubtitle.copy(
                                color = colors.inkSecondary,
                                fontSize = 14.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.toggleLike()
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (isLiked) colors.inkPrimary else colors.inkSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Audio Format Tag (Tap for Signal Path)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.Start
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.surfaceElevated)
                            .clickable { showDiagnosticsModal = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = audioQualityLabel,
                            style = AppTextStyles.AudioBadge.copy(
                                color = colors.inkSecondary,
                                fontSize = 10.5.sp,
                                letterSpacing = 0.3.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            PlayerSurfaceMode.LYRICS -> {
                val livePlayerState by viewModel.playerState.collectAsStateWithLifecycle()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp)
                ) {
                    CompactTrackBanner(
                        track = track,
                        artworkRequest = artworkRequest,
                        isLiked = isLiked,
                        onToggleLike = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.toggleLike()
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SyncedLyricsView(
                        lines = lyricsLines,
                        isInstrumental = isInstrumental,
                        positionMs = livePlayerState.displayPositionMs,
                        offsetMs = lyricsOffsetMs,
                        romanizedEnabled = romanizedLyricsEnabled,
                        onToggleRomanized = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.toggleRomanizedLyrics()
                        },
                        onSeekTo = { viewModel.seekTo(it) },
                        onNudgeOffset = { viewModel.nudgeLyricsOffset(it) },
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            }

            PlayerSurfaceMode.QUEUE -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp)
                ) {
                    MinimalistQueueView(
                        currentTrack = track,
                        artworkRequest = artworkRequest,
                        isLiked = isLiked,
                        autoplayEnabled = autoplayEnabled,
                        manualQueue = manualQueue,
                        autoplayQueue = autoplayQueue,
                        onToggleLike = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.toggleLike()
                        },
                        onToggleAutoplay = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.toggleAutoplay()
                        },
                        onMoveManualItem = { from, to ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.moveManualQueueItem(from, to)
                        },
                        onRemoveManualItem = { viewModel.removeManualQueueItem(it) },
                        onClearManual = { viewModel.clearManualQueue() },
                        onTrackClick = { viewModel.playFromQueue(it) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Minimalist Progress Scrubber & Elapsed / Total Time
        MinimalistProgressSection(
            viewModel = viewModel,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Clean 5-Action Transport Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.toggleShuffle()
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (playerState.shuffleEnabled) colors.inkPrimary else colors.iconMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.skipPrevious()
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(32.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.togglePlayPause()
                    },
                contentAlignment = Alignment.Center
            ) {
                Crossfade(targetState = playerState.isPlaying, animationSpec = tween(140), label = "PlayPause") { playing ->
                    Icon(
                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = colors.onAccent,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.skipNext()
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(32.dp)
                )
            }

            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.cycleRepeatMode()
                }
            ) {
                Icon(
                    imageVector = if (playerState.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Repeat",
                    tint = if (playerState.repeatMode != RepeatMode.OFF) colors.inkPrimary else colors.iconMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 5. Minimalist Volume Bar above Bottom Icons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.VolumeDown,
                contentDescription = "Volume Down",
                tint = colors.inkSecondary,
                modifier = Modifier.size(18.dp)
            )

            MinimalistScrubber(
                fraction = volumeFraction,
                isActive = isAdjustingVolume,
                trackColor = colors.divider,
                activeColor = colors.inkPrimary,
                onValueChange = { fraction ->
                    isAdjustingVolume = true
                    volumeFraction = fraction
                    val targetStep = (fraction * maxVolume).toInt().coerceIn(0, maxVolume)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                },
                onValueChangeFinished = {
                    isAdjustingVolume = false
                },
                modifier = Modifier.weight(1f)
            )

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = "Volume Up",
                tint = colors.inkSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 6. Icon-Only Bottom Utility Bar (Lyrics, Equalizer, Queue)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 44.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            UtilityIconButton(
                contentDescription = "Lyrics",
                selected = activeMode == PlayerSurfaceMode.LYRICS,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (activeMode == PlayerSurfaceMode.LYRICS) {
                        viewModel.setShowLyrics(false)
                    } else {
                        showQueue = false
                        viewModel.setShowLyrics(true)
                    }
                }
            ) { tint ->
                MinimalLyricsIcon(tint = tint, modifier = Modifier.size(21.dp))
            }

            UtilityIconButton(
                contentDescription = "Equalizer",
                selected = false,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenEq()
                }
            ) { tint ->
                MinimalEqualizerIcon(tint = tint, modifier = Modifier.size(21.dp))
            }

            UtilityIconButton(
                contentDescription = "Queue",
                selected = activeMode == PlayerSurfaceMode.QUEUE,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val next = !showQueue
                    showQueue = next
                    if (next) viewModel.setShowLyrics(false)
                }
            ) { tint ->
                MinimalQueueIcon(tint = tint, modifier = Modifier.size(21.dp))
            }
        }
    }

    if (showMoreMenuModal) {
        val moreSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMoreMenuModal = false },
            sheetState = moreSheetState,
            containerColor = colors.surfaceElevated,
            contentColor = colors.inkPrimary,
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            dragHandle = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 12.dp, bottom = 12.dp)
            ) {
                MoreMenuRow(
                    label = if (isLiked) "Remove from Favorites" else "Add to Favorites",
                    icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.toggleLike()
                        showMoreMenuModal = false
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(horizontal = 20.dp))

                MoreMenuRow("Add to Playlist", Icons.AutoMirrored.Rounded.PlaylistAdd) {
                    showMoreMenuModal = false
                    showPlaylistModal = true
                }
                HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(horizontal = 20.dp))

                MoreMenuRow(
                    label = if (sleepTimerRemainingSeconds > 0) "Sleep Timer (${formatCountdown(sleepTimerRemainingSeconds)})" else "Sleep Timer",
                    icon = Icons.Rounded.Bedtime
                ) {
                    showMoreMenuModal = false
                    showSleepTimerModal = true
                }
                HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(horizontal = 20.dp))

                MoreMenuRow("Equalizer", Icons.Rounded.Tune) {
                    showMoreMenuModal = false
                    onOpenEq()
                }
                HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(horizontal = 20.dp))

                MoreMenuRow("Audio & Signal Info", Icons.Rounded.Info) {
                    showMoreMenuModal = false
                    showDiagnosticsModal = true
                }
            }
        }
    }

    if (showDiagnosticsModal) {
        AudioDiagnosticsSheet(diagnostics = diagnostics, onDismiss = { showDiagnosticsModal = false })
    }

    if (showSleepTimerModal) {
        val sleepSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSleepTimerModal = false },
            sheetState = sleepSheetState,
            containerColor = colors.surfaceElevated,
            contentColor = colors.inkPrimary
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Sleep Timer", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary))
                Text(
                    text = if (sleepTimerRemainingSeconds > 0) "Active: ${formatCountdown(sleepTimerRemainingSeconds)} remaining"
                    else "Fade out and pause playback automatically.",
                    style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 45, 60).forEach { minutes ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceContainer)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.startSleepTimer(minutes)
                                    showSleepTimerModal = false
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${minutes}m", style = AppTextStyles.ChipLabel.copy(color = colors.inkPrimary))
                        }
                    }
                }
                if (sleepTimerRemainingSeconds > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(colors.accent)
                            .clickable {
                                viewModel.cancelSleepTimer()
                                showSleepTimerModal = false
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Cancel Timer", style = AppTextStyles.ChipLabel.copy(color = colors.onAccent))
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    if (showPlaylistModal) {
        val playlistSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPlaylistModal = false },
            sheetState = playlistSheetState,
            containerColor = colors.surfaceElevated,
            contentColor = colors.inkPrimary,
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            dragHandle = null
        ) {
            AddToPlaylistSheetContent(
                track = track,
                playlists = playlists,
                onSelectPlaylist = { playlist ->
                    onAddTrackToPlaylist(playlist, track)
                    showPlaylistModal = false
                },
                onCreateAndAdd = { name ->
                    onCreatePlaylistAndAdd(name, track)
                    showPlaylistModal = false
                },
                onDismiss = { showPlaylistModal = false }
            )
        }
    }
}

@Composable
private fun UtilityIconButton(
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable (tint: Color) -> Unit
) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .width(56.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.surfaceElevated else Color.Transparent)
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .bounceClick(pressedScale = 0.88f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon(if (selected) colors.inkPrimary else colors.inkSecondary)
        if (selected) {
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(colors.inkPrimary)
            )
        }
    }
}

@Composable
private fun CompactTrackBanner(
    track: TrackEntity,
    artworkRequest: ImageRequest,
    isLiked: Boolean,
    onToggleLike: () -> Unit
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceElevated)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)).background(colors.surfaceContainer)) {
            if (!track.artworkUri.isNullOrBlank()) {
                AsyncImage(model = artworkRequest, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                GenerativeVectorArt(title = track.title, artist = track.artistName, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(track.title, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artistName, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onToggleLike, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Favorite",
                tint = if (isLiked) colors.inkPrimary else colors.inkSecondary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun MinimalistProgressSection(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val haptic = LocalHapticFeedback.current
    val liveState by viewModel.playerState.collectAsStateWithLifecycle()
    val currentMs = if (liveState.isScrubbing) liveState.scrubPreviewMs else liveState.displayPositionMs

    Column(modifier = modifier) {
        MinimalistScrubber(
            fraction = liveState.progressFraction,
            isActive = liveState.isScrubbing,
            trackColor = colors.divider,
            activeColor = colors.inkPrimary,
            onValueChange = { fraction -> viewModel.startScrubbing((fraction * liveState.durationMs).toLong()) },
            onValueChangeFinished = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.finishScrubbing()
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatTimestamp(currentMs),
                style = AppTextStyles.Timestamp.copy(color = if (liveState.isScrubbing) colors.inkPrimary else colors.inkSecondary)
            )
            Text(
                text = formatTimestamp(liveState.durationMs),
                style = AppTextStyles.Timestamp.copy(color = colors.inkSecondary)
            )
        }
    }
}

@Composable
private fun MinimalistScrubber(
    fraction: Float,
    isActive: Boolean,
    trackColor: Color,
    activeColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clamped = fraction.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(24.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onValueChange((offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f))
                    onValueChangeFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> onValueChange((offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onValueChange((change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f))
                    },
                    onDragEnd = { onValueChangeFinished() },
                    onDragCancel = { onValueChangeFinished() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            val h = 3.dp.toPx()
            val y = (size.height - h) / 2f
            val corner = CornerRadius(h / 2f, h / 2f)
            val activeWidth = (size.width * clamped).coerceIn(0f, size.width)
            drawRoundRect(trackColor, Offset(0f, y), ComposeSize(size.width, h), corner)
            if (activeWidth > 0f) {
                drawRoundRect(activeColor, Offset(0f, y), ComposeSize(activeWidth, h), corner)
            }
            val thumbRadius = if (isActive) 6.5.dp.toPx() else 5.dp.toPx()
            drawCircle(
                color = activeColor,
                radius = thumbRadius,
                center = Offset(activeWidth, size.height / 2f)
            )
        }
    }
}

@Composable
private fun MinimalistQueueView(
    currentTrack: TrackEntity,
    artworkRequest: ImageRequest,
    isLiked: Boolean,
    autoplayEnabled: Boolean,
    manualQueue: List<TrackEntity>,
    autoplayQueue: List<TrackEntity>,
    onToggleLike: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onMoveManualItem: (Int, Int) -> Unit,
    onRemoveManualItem: (Int) -> Unit,
    onClearManual: () -> Unit,
    onTrackClick: (TrackEntity) -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val visibleAutoplay = remember(autoplayEnabled, autoplayQueue) { if (autoplayEnabled) autoplayQueue else emptyList() }
    val upcomingTracks = remember(manualQueue, visibleAutoplay, currentTrack.trackId) {
        (manualQueue + visibleAutoplay).distinctBy { it.trackId }.filterNot { it.trackId == currentTrack.trackId }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactTrackBanner(currentTrack, artworkRequest, isLiked, onToggleLike)
        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Up Next (${upcomingTracks.size})",
                style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary, fontSize = 15.5.sp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (autoplayEnabled) colors.accent else colors.surfaceElevated)
                        .clickable(onClick = onToggleAutoplay)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Autoplay",
                        style = AppTextStyles.TrackSubtitle.copy(
                            color = if (autoplayEnabled) colors.onAccent else colors.inkSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }

                if (manualQueue.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceElevated)
                            .clickable(onClick = onClearManual)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Clear",
                            style = AppTextStyles.TrackSubtitle.copy(color = colors.inkPrimary, fontSize = 11.5.sp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (upcomingTracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = "No upcoming tracks in queue",
                    style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                itemsIndexed(upcomingTracks, key = { _, item -> "q_${item.trackId}" }) { index, item ->
                    val isManualItem = index < manualQueue.size
                    val thumbRequest = remember(item.artworkUri) {
                        ImageRequest.Builder(context).data(item.artworkUri).size(160, 160).crossfade(120).build()
                    }
                    val currentIndex by rememberUpdatedState(index)
                    val totalItems by rememberUpdatedState(upcomingTracks.size)
                    var dragOffsetY by remember(item.trackId) { mutableFloatStateOf(0f) }
                    var isDragging by remember(item.trackId) { mutableStateOf(false) }
                    val dragScale by animateFloatAsState(if (isDragging) 1.02f else 1f, tween(140), label = "QScale")

                    Row(
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer { translationY = dragOffsetY; scaleX = dragScale; scaleY = dragScale }
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDragging) colors.surfaceElevated else Color.Transparent)
                            .clickable { onTrackClick(item) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(colors.surfaceContainer)) {
                            if (!item.artworkUri.isNullOrBlank()) {
                                AsyncImage(model = thumbRequest, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                GenerativeVectorArt(title = item.title, artist = item.artistName, modifier = Modifier.fillMaxSize())
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.artistName, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (isManualItem) {
                            IconButton(onClick = { onRemoveManualItem(currentIndex) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Close, "Remove", tint = colors.inkSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .pointerInput(item.trackId) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            isDragging = true
                                            dragOffsetY = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount
                                            val thresholdPx = 48.dp.toPx()
                                            val idx = currentIndex
                                            if (dragOffsetY > thresholdPx && idx < totalItems - 1) {
                                                onMoveManualItem(idx, idx + 1)
                                                dragOffsetY -= thresholdPx
                                            } else if (dragOffsetY < -thresholdPx && idx > 0) {
                                                onMoveManualItem(idx, idx - 1)
                                                dragOffsetY += thresholdPx
                                            }
                                        },
                                        onDragEnd = {
                                            isDragging = false
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            isDragging = false
                                            dragOffsetY = 0f
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = "Reorder",
                                tint = if (isDragging) colors.inkPrimary else colors.inkSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddToPlaylistSheetContent(
    track: TrackEntity,
    playlists: List<PlaylistEntity>,
    onSelectPlaylist: (PlaylistEntity) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit = {}
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val haptic = LocalHapticFeedback.current
    var isCreatingNew by remember(playlists.isEmpty()) { mutableStateOf(playlists.isEmpty()) }
    var newPlaylistName by remember { mutableStateOf("") }

    val trackThumbRequest = remember(track.artworkUri) {
        ImageRequest.Builder(context).data(track.artworkUri).size(200, 200).crossfade(120).build()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .background(colors.surfaceElevated)
            .navigationBarsPadding()
            .padding(top = 16.dp, bottom = 14.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(
                text = "Cancel",
                style = AppTextStyles.TrackTitle.copy(color = colors.inkSecondary, fontSize = 14.5.sp),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            )
            Text(
                text = "Add to a Playlist",
                style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary, fontSize = 16.sp),
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceContainer)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(colors.pureCanvas)) {
                if (!track.artworkUri.isNullOrBlank()) {
                    AsyncImage(model = trackThumbRequest, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    GenerativeVectorArt(title = track.title, artist = track.artistName, showInitials = false, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artistName, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isCreatingNew = !isCreatingNew
                }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, "New Playlist", tint = colors.inkPrimary, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text("New Playlist...", style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary), modifier = Modifier.weight(1f))
        }

        AnimatedVisibility(
            visible = isCreatingNew,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(110))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 14.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceContainer)
                    .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (newPlaylistName.isEmpty()) {
                        Text("Playlist title", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 14.sp))
                    }
                    BasicTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        singleLine = true,
                        textStyle = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(colors.inkPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                val canCreate = newPlaylistName.isNotBlank()
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (canCreate) colors.accent else colors.divider)
                        .clickable(enabled = canCreate) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCreateAndAdd(newPlaylistName.trim())
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Create", style = AppTextStyles.ChipLabel.copy(color = if (canCreate) colors.onAccent else colors.inkSecondary, fontSize = 12.sp))
                }
            }
        }

        if (playlists.isNotEmpty()) {
            HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(start = 74.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp)
            ) {
                items(playlists, key = { it.playlistId }) { playlist ->
                    val coverRequest = remember(playlist.coverArtPath) {
                        ImageRequest.Builder(context).data(playlist.coverArtPath).size(200, 200).crossfade(120).build()
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectPlaylist(playlist)
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!playlist.coverArtPath.isNullOrBlank()) {
                                    AsyncImage(model = coverRequest, contentDescription = playlist.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = colors.inkSecondary, modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(playlist.name, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                playlist.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                    Text(desc, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = colors.iconMuted, modifier = Modifier.size(18.dp))
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(start = 74.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreMenuRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 15.sp))
        Icon(icon, label, tint = colors.inkSecondary, modifier = Modifier.size(20.dp))
    }
}

private fun formatTimestamp(ms: Long): String {
    val totalSeconds = (ms / 1_000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L)
}

private fun formatCountdown(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}