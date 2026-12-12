package com.yazho.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yazho.music.data.db.PlaylistEntity
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.ui.components.GenerativeVectorArt
import com.yazho.music.ui.components.SwipeableTrackRow
import com.yazho.music.ui.theme.*

private enum class LibrarySection(val title: String) {
    PLAYLISTS("Playlists"),
    FAVORITES("Favorites"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders")
}

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val haptic = LocalHapticFeedback.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listBottomPadding = if (uiState.activeTrackId != null) 136.dp else 76.dp

    var activeSection by remember { mutableStateOf<LibrarySection?>(null) }
    var displayedSection by remember { mutableStateOf<LibrarySection?>(null) }
    if (activeSection != null) displayedSection = activeSection

    var openedGroup by remember { mutableStateOf<CollectionGroup?>(null) }
    var displayedGroup by remember { mutableStateOf<CollectionGroup?>(null) }
    if (openedGroup != null) displayedGroup = openedGroup

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var playlistPendingDelete by remember { mutableStateOf<PlaylistEntity?>(null) }

    val isDetailOpen = uiState.selectedPlaylist != null || openedGroup != null
    BackHandler(enabled = isDetailOpen || activeSection != null) {
        when {
            uiState.selectedPlaylist != null -> viewModel.openPlaylist(null)
            openedGroup != null -> openedGroup = null
            activeSection != null -> activeSection = null
        }
    }

    Box(modifier = modifier.fillMaxSize().background(colors.pureCanvas)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 12.dp, bottom = listBottomPadding)
        ) {
            item(key = "lib_header") {
                Text(
                    text = "Library",
                    style = AppTextStyles.DisplayTitle.copy(color = colors.inkPrimary, fontSize = 24.sp),
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            item(key = "lib_menu") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    LibraryMenuRow(Icons.AutoMirrored.Outlined.QueueMusic, "Playlists", "${uiState.playlists.size}", true) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSection = LibrarySection.PLAYLISTS
                    }
                    LibraryMenuRow(Icons.Outlined.FavoriteBorder, "Favorites", "${uiState.likedTracks.size}", true) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSection = LibrarySection.FAVORITES
                    }
                    LibraryMenuRow(Icons.Outlined.Album, "Albums", "${uiState.albums.size}", true) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSection = LibrarySection.ALBUMS
                    }
                    LibraryMenuRow(Icons.Outlined.Person, "Artists", "${uiState.artists.size}", true) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSection = LibrarySection.ARTISTS
                    }
                    LibraryMenuRow(Icons.Outlined.FolderOpen, "Folders", "${uiState.folders.size}", false) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSection = LibrarySection.FOLDERS
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = activeSection != null,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            displayedSection?.let { section ->
                Column(modifier = Modifier.fillMaxSize().background(colors.pureCanvas)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BackCircleButton(onClick = { activeSection = null })
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = section.title,
                            style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                        when (section) {
                            LibrarySection.PLAYLISTS -> PlaylistsSubSection(
                                playlists = uiState.playlists,
                                bottomPadding = listBottomPadding,
                                onCreate = { showCreatePlaylistDialog = true },
                                onOpen = { viewModel.openPlaylist(it) },
                                onTogglePin = { viewModel.togglePinPlaylist(it) },
                                onDelete = { playlistPendingDelete = it }
                            )
                            LibrarySection.FAVORITES -> TrackSubSection(
                                tracks = uiState.likedTracks,
                                emptyMsg = "No favorite songs yet. Tap the star icon in Now Playing to save favorites.",
                                activeTrackId = uiState.activeTrackId,
                                isPlaying = uiState.isPlaying,
                                bottomPadding = listBottomPadding,
                                onShuffle = { viewModel.shuffleAndPlay(uiState.likedTracks) },
                                onTrackClick = { viewModel.playTrack(it, uiState.likedTracks) },
                                onPlayNext = { viewModel.playNext(it) },
                                onAddToQueue = { viewModel.addToQueue(it) }
                            )
                            LibrarySection.ALBUMS -> GroupSubSection(uiState.albums, listBottomPadding) { openedGroup = it }
                            LibrarySection.ARTISTS -> GroupSubSection(uiState.artists, listBottomPadding) { openedGroup = it }
                            LibrarySection.FOLDERS -> GroupSubSection(uiState.folders, listBottomPadding) { openedGroup = it }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isDetailOpen,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            val activePl = uiState.selectedPlaylist
            if (activePl != null) {
                val tracks = uiState.selectedPlaylistTracks
                CollectionDetailPage(
                    detailKey = activePl.playlistId,
                    title = activePl.name,
                    subtitle = "${tracks.size} songs",
                    artworkUri = activePl.coverArtPath ?: tracks.firstOrNull()?.artworkUri,
                    tracks = tracks,
                    activeTrackId = uiState.activeTrackId,
                    isPlaying = uiState.isPlaying,
                    bottomPadding = listBottomPadding,
                    onBack = { viewModel.openPlaylist(null) },
                    onPlayAll = { tracks.firstOrNull()?.let { viewModel.playTrack(it, tracks) } },
                    onShuffleAll = { viewModel.shuffleAndPlay(tracks) },
                    onTrackClick = { viewModel.playTrack(it, tracks) },
                    onPlayNext = { viewModel.playNext(it) },
                    onAddToQueue = { viewModel.addToQueue(it) }
                )
            } else {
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

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onCreate = { name, pin ->
                viewModel.createPlaylist(name, pin)
                showCreatePlaylistDialog = false
            }
        )
    }

    playlistPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { playlistPendingDelete = null },
            containerColor = colors.surfaceElevated,
            title = { Text("Remove Playlist?", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary)) },
            text = { Text("Delete \"${target.name}\" from your Playlists?", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary)) },
            dismissButton = {
                TextButton(onClick = { playlistPendingDelete = null }) { Text("Cancel", color = colors.inkSecondary) }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.deletePlaylist(target); playlistPendingDelete = null }) {
                    Text("Remove", color = colors.inkPrimary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun LibraryMenuRow(icon: ImageVector, title: String, count: String, showDivider: Boolean, onClick: () -> Unit) {
    val colors = AppTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, title, tint = colors.inkPrimary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Text(title, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 15.5.sp), modifier = Modifier.weight(1f))
            Text(count, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 13.sp))
            Spacer(modifier = Modifier.width(4.dp))
            Icon(Icons.Rounded.ChevronRight, null, tint = colors.iconMuted, modifier = Modifier.size(18.dp))
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(start = 34.dp))
        }
    }
}



@Composable
private fun GroupSubSection(groups: List<CollectionGroup>, bottomPadding: Dp, onOpen: (CollectionGroup) -> Unit) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    if (groups.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp), contentAlignment = Alignment.Center) {
            Text("Nothing here yet", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        itemsIndexed(groups, key = { _, g -> g.id }) { index, group ->
            val req = remember(group.artworkUri) { ImageRequest.Builder(context).data(group.artworkUri).size(240, 240).crossfade(150).build() }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(group) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainer)) {
                        if (!group.artworkUri.isNullOrBlank()) {
                            AsyncImage(model = req, contentDescription = group.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            GenerativeVectorArt(group.title, group.subtitle, showInitials = true, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(group.title, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(group.subtitle, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = colors.iconMuted, modifier = Modifier.size(18.dp))
                }
                if (index < groups.lastIndex) {
                    HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(start = 60.dp))
                }
            }
        }
    }
}

@Composable
private fun TrackSubSection(
    tracks: List<TrackEntity>, emptyMsg: String, activeTrackId: String?, isPlaying: Boolean,
    bottomPadding: Dp, onShuffle: () -> Unit,
    onTrackClick: (TrackEntity) -> Unit, onPlayNext: (TrackEntity) -> Unit, onAddToQueue: (TrackEntity) -> Unit
) {
    val colors = AppTheme.colors
    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp), contentAlignment = Alignment.Center) {
            Text(emptyMsg, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary), textAlign = TextAlign.Center)
        }
        return
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("${tracks.size} songs", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .clickable(onClick = onShuffle)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShuffleGlyphIcon(tint = colors.inkPrimary, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Shuffle", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
            }
        }
        LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            itemsIndexed(tracks, key = { _, t -> t.trackId }) { index, track ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    SwipeableTrackRow(
                        track = track, isActive = track.trackId == activeTrackId, isPlaying = isPlaying,
                        onClick = { onTrackClick(track) }, onPlayNext = { onPlayNext(track) }, onAddToQueue = { onAddToQueue(track) }
                    )
                    if (index < tracks.lastIndex) {
                        HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(start = 60.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistsSubSection(
    playlists: List<PlaylistEntity>, bottomPadding: Dp,
    onCreate: () -> Unit, onOpen: (PlaylistEntity) -> Unit, onTogglePin: (PlaylistEntity) -> Unit, onDelete: (PlaylistEntity) -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding)) {
        item(key = "pl_create_btn") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceElevated)
                    .clickable(onClick = onCreate),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Add, null, tint = colors.inkPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("New Playlist", style = AppTextStyles.ChipLabel.copy(color = colors.inkPrimary))
            }
        }
        if (playlists.isEmpty()) {
            item(key = "pl_empty") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    Text("No playlists yet. Create one above.", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
                }
            }
        } else {
            itemsIndexed(playlists, key = { _, p -> p.playlistId }) { index, playlist ->
                val req = remember(playlist.coverArtPath) { ImageRequest.Builder(context).data(playlist.coverArtPath).size(240, 240).crossfade(150).build() }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(playlist) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainer)) {
                            if (!playlist.coverArtPath.isNullOrBlank()) {
                                AsyncImage(model = req, contentDescription = playlist.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                GenerativeVectorArt(playlist.name, "Playlist", showInitials = true, modifier = Modifier.fillMaxSize())
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(playlist.name, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(if (playlist.isPinnedToHome) "Pinned" else "Playlist", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.5.sp))
                        }
                        IconButton(onClick = { onTogglePin(playlist) }) {
                            Icon(Icons.Rounded.PushPin, "Pin", tint = if (playlist.isPinnedToHome) colors.inkPrimary else colors.iconMuted, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onDelete(playlist) }) {
                            Icon(Icons.Rounded.DeleteOutline, "Remove", tint = colors.inkSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (index < playlists.lastIndex) {
                        HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(start = 60.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatePlaylistDialog(onDismiss: () -> Unit, onCreate: (String, Boolean) -> Unit) {
    val colors = AppTheme.colors
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = { Text("New Playlist", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainer).padding(12.dp)) {
                    if (name.isEmpty()) Text("Playlist name...", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it },
                        textStyle = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary),
                        singleLine = true,
                        cursorBrush = SolidColor(colors.inkPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { pin = !pin }.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pin playlist", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
                    Icon(Icons.Rounded.PushPin, null, tint = if (pin) colors.inkPrimary else colors.iconMuted, modifier = Modifier.size(18.dp))
                }
            }
        },
        confirmButton = {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent)
                    .clickable { if (name.isNotBlank()) onCreate(name.trim(), pin) }
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text("Create", style = AppTextStyles.ChipLabel.copy(color = colors.onAccent))
            }
        }
    )
}