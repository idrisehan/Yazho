package com.yazho.music.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yazho.music.AppContainer
import com.yazho.music.audio.PlayerUiState
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.ui.components.GenerativeVectorArt
import com.yazho.music.ui.components.GlobalTrackActions
import com.yazho.music.ui.components.LocalTrackActions
import com.yazho.music.ui.player.AddToPlaylistSheetContent
import com.yazho.music.ui.player.AudiophileEqualizerSheet
import com.yazho.music.ui.player.NowPlayingSheet
import com.yazho.music.ui.player.PlayerViewModel
import com.yazho.music.ui.theme.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

enum class AppTab(val label: String) {
    HOME("Home"),
    LIBRARY("Library"),
    SETTINGS("Settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YazhoAppShell(
    container: AppContainer,
    libraryViewModel: LibraryViewModel,
    playerViewModel: PlayerViewModel,
    openNowPlayingSignal: Int = 0
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val saveableStateHolder = rememberSaveableStateHolder()
    val coroutineScope = rememberCoroutineScope()

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasAudioPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[audioPermission] == true ||
                ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = granted
        if (granted) libraryViewModel.scanLibrary()
    }

    if (!hasAudioPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.pureCanvas)
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(56.dp), tint = colors.inkPrimary)
            Spacer(Modifier.height(16.dp))
            Text("Audio Permission Needed", style = AppTextStyles.DisplayTitle.copy(color = colors.inkPrimary, fontSize = 21.sp))
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Allow access to local audio files to scan your music library.",
                style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent)
                    .clickable { permissionLauncher.launch(requiredPermissions) }
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text("Grant Permission", style = AppTextStyles.ChipLabel.copy(color = colors.onAccent))
            }
        }
        return
    }

    val tabs = remember { AppTab.entries }
    val pagerState = rememberPagerState(initialPage = 0) { tabs.size }
    val selectedTab = tabs[pagerState.currentPage]
    val tabBackStack = remember { mutableStateListOf<AppTab>() }

    var isNowPlayingExpanded by remember { mutableStateOf(false) }
    val isDarkTheme by container.appPreferences.isDarkTheme.collectAsStateWithLifecycle()
    var trackPendingAddToPlaylist by remember { mutableStateOf<TrackEntity?>(null) }
    var showGlobalSleepTimer by remember { mutableStateOf(false) }
    var trackForInfoModal by remember { mutableStateOf<TrackEntity?>(null) }
    var showEqualizerSheet by remember { mutableStateOf(false) }

    val playerState by remember(playerViewModel) {
        playerViewModel.playerState
            .map { it.copy(positionMs = 0L, scrubPreviewMs = 0L, isScrubbing = false) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = PlayerUiState())

    val sleepTimerRemainingSeconds by playerViewModel.sleepTimerRemainingSeconds.collectAsStateWithLifecycle()
    val libraryUiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val eqState by playerViewModel.eqEngine.state.collectAsStateWithLifecycle()

    LaunchedEffect(openNowPlayingSignal) {
        if (openNowPlayingSignal > 0 && playerState.currentTrack != null) {
            isNowPlayingExpanded = true
        }
    }

    fun selectTab(target: AppTab) {
        if (target != selectedTab) {
            tabBackStack.remove(target)
            tabBackStack.add(selectedTab)
            if (tabBackStack.size > 8) tabBackStack.removeAt(0)
            coroutineScope.launch { pagerState.scrollToPage(target.ordinal) }
        }
    }

    BackHandler(enabled = isNowPlayingExpanded || tabBackStack.isNotEmpty() || selectedTab != AppTab.HOME) {
        when {
            isNowPlayingExpanded -> isNowPlayingExpanded = false
            tabBackStack.isNotEmpty() -> {
                val prev = tabBackStack.removeAt(tabBackStack.lastIndex)
                coroutineScope.launch { pagerState.scrollToPage(prev.ordinal) }
            }
            selectedTab != AppTab.HOME -> coroutineScope.launch { pagerState.scrollToPage(0) }
        }
    }

    val globalTrackActions = remember(libraryUiState.likedTrackIds, sleepTimerRemainingSeconds) {
        GlobalTrackActions(
            isConfigured = true,
            likedTrackIds = libraryUiState.likedTrackIds,
            sleepTimerRemainingSeconds = sleepTimerRemainingSeconds,
            onToggleLike = { libraryViewModel.toggleLike(it) },
            onAddToPlaylist = { trackPendingAddToPlaylist = it },
            onPlayNext = { libraryViewModel.playNext(it) },
            onAddToQueue = { libraryViewModel.addToQueue(it) },
            onOpenSleepTimer = { showGlobalSleepTimer = true },
            onOpenEqualizer = { showEqualizerSheet = true },
            onShowTrackInfo = { trackForInfoModal = it }
        )
    }

    CompositionLocalProvider(LocalTrackActions provides globalTrackActions) {
        Box(modifier = Modifier.fillMaxSize().background(colors.pureCanvas)) {
            Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 2,
                    userScrollEnabled = false,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val tab = tabs[page]
                    saveableStateHolder.SaveableStateProvider(key = tab) {
                        when (tab) {
                            AppTab.HOME -> HomeScreen(
                                viewModel = libraryViewModel,
                                isDarkTheme = isDarkTheme,
                                onToggleTheme = { container.appPreferences.setDarkTheme(!isDarkTheme) },
                                modifier = Modifier.fillMaxSize()
                            )
                            AppTab.LIBRARY -> LibraryScreen(viewModel = libraryViewModel, modifier = Modifier.fillMaxSize())
                            AppTab.SETTINGS -> SettingsScreen(
                                appPreferences = container.appPreferences,
                                totalTracksCount = libraryUiState.allTracks.size,
                                hiResTracksCount = libraryUiState.hiResTracks.size,
                                eqSummary = "${eqState.activeDeviceRoute} • ${playerViewModel.eqEngine.getSummary()}",
                                sleepTimerRemainingSeconds = sleepTimerRemainingSeconds,
                                onOpenEqualizer = { showEqualizerSheet = true },
                                onStartSleepTimer = { playerViewModel.startSleepTimer(it) },
                                onCancelSleepTimer = { playerViewModel.cancelSleepTimer() },
                                onRescanLibrary = { libraryViewModel.scanLibrary() },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                // Borderless Bottom Navigation + Now-Playing-Matched Mini-Player
                val showMiniPlayer = playerState.currentTrack != null && selectedTab != AppTab.SETTINGS
                val miniAlpha by animateFloatAsState(if (isNowPlayingExpanded) 0f else 1f, tween(120), label = "MiniAlpha")
                UnifiedBottomDock(
                    playerState = playerState,
                    playerViewModel = playerViewModel,
                    showMiniPlayer = showMiniPlayer,
                    miniPlayerAlpha = miniAlpha,
                    selectedTab = selectedTab,
                    onSelectTab = { selectTab(it) },
                    onExpandPlayer = { isNowPlayingExpanded = true },
                    onTogglePlayPause = { playerViewModel.togglePlayPause() },
                    onSkipNext = { playerViewModel.skipNext() },
                    onSkipPrevious = { playerViewModel.skipPrevious() },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                )
            }

            // Full-Screen Now Playing Overlay
            AnimatedVisibility(
                visible = isNowPlayingExpanded && playerState.currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it / 6 }, animationSpec = tween(220)) + fadeIn(tween(180)),
                exit = slideOutVertically(targetOffsetY = { it / 6 }, animationSpec = tween(180)) + fadeOut(tween(140)),
                modifier = Modifier.fillMaxSize()
            ) {
                NowPlayingSheet(
                    viewModel = playerViewModel,
                    playlists = libraryUiState.playlists,
                    onAddTrackToPlaylist = { pl, track ->
                        libraryViewModel.addTrackToPlaylist(pl.playlistId, track)
                        Toast.makeText(context, "Added to ${pl.name}", Toast.LENGTH_SHORT).show()
                    },
                    onCreatePlaylistAndAdd = { name, track ->
                        libraryViewModel.createPlaylistAndAddTrack(name, track, pinToHome = true)
                        Toast.makeText(context, "Added to \"$name\"", Toast.LENGTH_SHORT).show()
                    },
                    onCollapse = { isNowPlayingExpanded = false },
                    onOpenEq = { showEqualizerSheet = true }
                )
            }

            trackPendingAddToPlaylist?.let { target ->
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { trackPendingAddToPlaylist = null },
                    sheetState = sheetState,
                    containerColor = colors.surfaceElevated,
                    contentColor = colors.inkPrimary,
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                    dragHandle = null
                ) {
                    AddToPlaylistSheetContent(
                        track = target,
                        playlists = libraryUiState.playlists,
                        onSelectPlaylist = { pl ->
                            libraryViewModel.addTrackToPlaylist(pl.playlistId, target)
                            Toast.makeText(context, "Added to ${pl.name}", Toast.LENGTH_SHORT).show()
                            trackPendingAddToPlaylist = null
                        },
                        onCreateAndAdd = { name ->
                            libraryViewModel.createPlaylistAndAddTrack(name, target, pinToHome = true)
                            Toast.makeText(context, "Added to \"$name\"", Toast.LENGTH_SHORT).show()
                            trackPendingAddToPlaylist = null
                        },
                        onDismiss = { trackPendingAddToPlaylist = null }
                    )
                }
            }

            if (showGlobalSleepTimer) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showGlobalSleepTimer = false },
                    sheetState = sheetState,
                    containerColor = colors.surfaceElevated,
                    contentColor = colors.inkPrimary
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("Sleep Timer", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary))
                        Text(
                            text = if (sleepTimerRemainingSeconds > 0) {
                                "Active: ${String.format(Locale.US, "%02d:%02d", sleepTimerRemainingSeconds / 60, sleepTimerRemainingSeconds % 60)} remaining"
                            } else "Fade out and pause playback automatically.",
                            style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary)
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 30, 45, 60).forEach { mins ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.surfaceContainer)
                                        .clickable {
                                            playerViewModel.startSleepTimer(mins)
                                            showGlobalSleepTimer = false
                                        }
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("${mins}m", style = AppTextStyles.ChipLabel.copy(color = colors.inkPrimary))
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
                                        playerViewModel.cancelSleepTimer()
                                        showGlobalSleepTimer = false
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

            trackForInfoModal?.let { infoTrack ->
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { trackForInfoModal = null },
                    sheetState = sheetState,
                    containerColor = colors.surfaceElevated,
                    contentColor = colors.inkPrimary
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Track Info", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary))
                        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
                        val infoRows = listOfNotNull(
                            "Title" to infoTrack.title,
                            "Artist" to infoTrack.artistName,
                            "Album" to infoTrack.albumName,
                            infoTrack.releaseYear.takeIf { it > 0 }?.let { "Year" to it.toString() },
                            "Folder" to infoTrack.folder,
                            "Format" to (infoTrack.codec?.uppercase() ?: "LOCAL AUDIO")
                        )
                        infoRows.forEach { (label, value) ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(value, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }

            if (showEqualizerSheet) {
                AudiophileEqualizerSheet(
                    eqEngine = playerViewModel.eqEngine,
                    onDismiss = { showEqualizerSheet = false }
                )
            }
        }
    }
}

@Composable
private fun UnifiedBottomDock(
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    showMiniPlayer: Boolean,
    miniPlayerAlpha: Float,
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onExpandPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val colors = AppTheme.colors

    Column(modifier = modifier) {
        AnimatedVisibility(
            visible = showMiniPlayer,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(110))
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer { alpha = miniPlayerAlpha }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                DockedMiniPlayerRow(
                    playerState = playerState,
                    playerViewModel = playerViewModel,
                    onExpand = onExpandPlayer,
                    onTogglePlayPause = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    },
                    onSkipNext = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSkipNext()
                    },
                    onSkipPrevious = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSkipPrevious()
                    }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceElevated)
                .navigationBarsPadding()
                .height(54.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AppTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val tint = if (isSelected) colors.inkPrimary else colors.inkSecondary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectTab(tab)
                        }
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val iconMod = Modifier.size(20.dp)
                    when (tab) {
                        AppTab.HOME -> NavHomeIcon(tint = tint, filled = isSelected, modifier = iconMod)
                        AppTab.LIBRARY -> NavLibraryIcon(tint = tint, filled = isSelected, modifier = iconMod)
                        AppTab.SETTINGS -> NavSettingsIcon(tint = tint, filled = isSelected, modifier = iconMod)
                    }
                    Text(
                        text = tab.label,
                        style = AppTextStyles.TrackSubtitle.copy(
                            color = tint,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun DockedMiniPlayerRow(
    playerState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val track = playerState.currentTrack ?: return
    val thumbRequest = remember(track.artworkUri) {
        ImageRequest.Builder(context).data(track.artworkUri).size(240, 240).crossfade(150).build()
    }

    var horizontalDrag by remember { mutableFloatStateOf(0f) }
    var verticalDrag by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceElevated)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onExpand)
                .pointerInput(track.trackId) {
                    detectHorizontalDragGestures(
                        onDragStart = { horizontalDrag = 0f },
                        onHorizontalDrag = { _, dragAmount -> horizontalDrag += dragAmount },
                        onDragEnd = {
                            when {
                                horizontalDrag < -80f -> onSkipNext()
                                horizontalDrag > 80f -> onSkipPrevious()
                            }
                            horizontalDrag = 0f
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { verticalDrag = 0f },
                        onVerticalDrag = { _, dragAmount -> if (dragAmount < 0f) verticalDrag += dragAmount },
                        onDragEnd = {
                            if (verticalDrag < -70f) onExpand()
                            verticalDrag = 0f
                        }
                    )
                }
                .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.surfaceContainer)
            ) {
                if (!track.artworkUri.isNullOrBlank()) {
                    AsyncImage(model = thumbRequest, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    GenerativeVectorArt(title = track.title, artist = track.artistName, showInitials = false, modifier = Modifier.fillMaxSize())
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = track.artistName,
                    style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 11.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // 1. Skip Previous (matched to Now Playing transport)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .bounceClick(pressedScale = 0.85f, onClick = onSkipPrevious),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(23.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            // 2. Solid Circular Play / Pause (matched to Now Playing transport)
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .bounceClick(pressedScale = 0.86f, onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Crossfade(targetState = playerState.isPlaying, animationSpec = tween(140), label = "MiniPlay") { playing ->
                    Icon(
                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = colors.onAccent,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // 3. Skip Next (matched to Now Playing transport)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .bounceClick(pressedScale = 0.85f, onClick = onSkipNext),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(23.dp)
                )
            }
        }

        // Inset Rounded Progress Bar
        val liveProgress by remember(playerViewModel) {
            playerViewModel.playerState.map { it.progressFraction }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = 0f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(2.5.dp)
                .clip(CircleShape)
                .background(colors.divider)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(liveProgress)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(colors.inkPrimary)
            )
        }

        Spacer(modifier = Modifier.height(5.dp))
    }
}