package com.yazho.music.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.ui.theme.AppTextStyles
import com.yazho.music.ui.theme.AppTheme
import java.util.Locale

data class GlobalTrackActions(
    val isConfigured: Boolean = false,
    val likedTrackIds: Set<String> = emptySet(),
    val sleepTimerRemainingSeconds: Int = 0,
    val onToggleLike: (TrackEntity) -> Unit = {},
    val onAddToPlaylist: (TrackEntity) -> Unit = {},
    val onPlayNext: (TrackEntity) -> Unit = {},
    val onAddToQueue: (TrackEntity) -> Unit = {},
    val onOpenSleepTimer: () -> Unit = {},
    val onOpenEqualizer: () -> Unit = {},
    val onShowTrackInfo: (TrackEntity) -> Unit = {}
)

val LocalTrackActions = compositionLocalOf { GlobalTrackActions() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackOptionsSheet(
    track: TrackEntity,
    onDismiss: () -> Unit,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onToggleLike: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val colors = AppTheme.colors
    val globalActions = LocalTrackActions.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val isLiked = if (globalActions.isConfigured) track.trackId in globalActions.likedTrackIds else track.isLiked

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceElevated,
        contentColor = colors.inkPrimary,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(top = 12.dp, bottom = 12.dp)
        ) {
            TrackMenuRow(
                label = if (isLiked) "Remove from Favorites" else "Add to Favorites",
                icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                showDivider = true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (onToggleLike != null) onToggleLike() else globalActions.onToggleLike(track)
                    onDismiss()
                }
            )
            TrackMenuRow(
                label = "Play Next",
                icon = Icons.Rounded.QueuePlayNext,
                showDivider = true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (onPlayNext != null) onPlayNext() else globalActions.onPlayNext(track)
                    onDismiss()
                }
            )
            TrackMenuRow(
                label = "Add to Queue",
                icon = Icons.Rounded.AddToQueue,
                showDivider = true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (onAddToQueue != null) onAddToQueue() else globalActions.onAddToQueue(track)
                    onDismiss()
                }
            )
            TrackMenuRow(
                label = "Add to Playlist",
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                showDivider = true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDismiss()
                    if (onAddToPlaylist != null) onAddToPlaylist() else globalActions.onAddToPlaylist(track)
                }
            )
            val sleepSeconds = globalActions.sleepTimerRemainingSeconds
            TrackMenuRow(
                label = if (sleepSeconds > 0) {
                    "Sleep Timer (${String.format(Locale.US, "%02d:%02d", sleepSeconds / 60, sleepSeconds % 60)})"
                } else {
                    "Sleep Timer"
                },
                icon = Icons.Rounded.Bedtime,
                showDivider = true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDismiss()
                    globalActions.onOpenSleepTimer()
                }
            )
            TrackMenuRow(
                label = "Equalizer",
                icon = Icons.Rounded.Tune,
                showDivider = true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDismiss()
                    globalActions.onOpenEqualizer()
                }
            )
            TrackMenuRow(
                label = "Audio & Signal Info",
                icon = Icons.Rounded.Info,
                showDivider = false,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDismiss()
                    globalActions.onShowTrackInfo(track)
                }
            )
        }
    }
}

@Composable
private fun TrackMenuRow(
    label: String,
    icon: ImageVector,
    showDivider: Boolean,
    onClick: () -> Unit
) {
    val colors = AppTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 15.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = colors.inkSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = colors.divider,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
    }
}