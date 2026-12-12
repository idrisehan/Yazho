package com.yazho.music.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazho.music.data.lyrics.LrcLine
import com.yazho.music.ui.theme.AppTextStyles
import com.yazho.music.ui.theme.AppTheme
import com.yazho.music.ui.theme.MinimalTranslateIcon
import com.yazho.music.ui.theme.bounceClick
import java.util.Locale

@Composable
fun SyncedLyricsView(
    lines: List<LrcLine>,
    isInstrumental: Boolean,
    positionMs: Long,
    offsetMs: Long,
    romanizedEnabled: Boolean = false,
    onToggleRomanized: () -> Unit = {},
    onSeekTo: (Long) -> Unit,
    onNudgeOffset: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val listState = rememberLazyListState()

    val hasTimestamps = remember(lines) { lines.any { it.timestampMs > 0L } }

    val activeIndex by remember(lines, positionMs, offsetMs, hasTimestamps) {
        derivedStateOf {
            if (!hasTimestamps || lines.isEmpty()) return@derivedStateOf -1
            val effectivePos = positionMs + offsetMs
            lines.indexOfLast { it.timestampMs <= effectivePos }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val anchorOffsetPx = (this.constraints.maxHeight * 0.24f).toInt()

        LaunchedEffect(activeIndex, anchorOffsetPx) {
            if (activeIndex >= 0 && !listState.isScrollInProgress) {
                runCatching {
                    listState.animateScrollToItem(index = activeIndex, scrollOffset = -anchorOffsetPx)
                }
            }
        }

        when {
            isInstrumental -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Instrumental",
                        style = AppTextStyles.DisplayTitle.copy(color = colors.inkSecondary, fontSize = 20.sp)
                    )
                }
            }

            lines.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No lyrics available for this track.",
                        style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 14.sp),
                        textAlign = TextAlign.Center
                    )
                }
            }

            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        itemsIndexed(
                            items = lines,
                            key = { idx, line -> "${idx}_${line.timestampMs}" },
                            contentType = { _, _ -> "lyric_line" }
                        ) { index, line ->
                            val isActive = index == activeIndex
                            val targetColor = when {
                                !hasTimestamps -> colors.inkPrimary.copy(alpha = 0.88f)
                                isActive -> colors.inkPrimary
                                else -> colors.inkSecondary.copy(alpha = 0.50f)
                            }
                            val textColor by animateColorAsState(targetValue = targetColor, animationSpec = tween(200), label = "LyricColor")

                            val parts = remember(line.text) { line.text.split("\n", limit = 2) }
                            val primaryText = parts.firstOrNull().orEmpty()
                            val secondaryText = parts.getOrNull(1)?.takeIf { it.isNotBlank() }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        enabled = hasTimestamps && line.timestampMs >= 0L,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { onSeekTo(line.timestampMs) }
                                    )
                                    .padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = primaryText,
                                    style = AppTextStyles.DisplayTitle.copy(
                                        color = textColor,
                                        fontSize = 21.sp,
                                        fontWeight = if (isActive || !hasTimestamps) FontWeight.Bold else FontWeight.SemiBold,
                                        lineHeight = 28.sp
                                    ),
                                    textAlign = TextAlign.Start
                                )
                                if (secondaryText != null) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = secondaryText,
                                        style = AppTextStyles.TrackSubtitle.copy(
                                            color = textColor.copy(alpha = 0.78f),
                                            fontSize = 15.sp,
                                            lineHeight = 21.sp
                                        ),
                                        textAlign = TextAlign.Start
                                    )
                                }
                            }
                        }
                    }

                    // Dedicated non-overlapping bottom lyrics bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (romanizedEnabled) colors.accent else colors.surfaceElevated)
                                .bounceClick(pressedScale = 0.88f, onClick = onToggleRomanized),
                            contentAlignment = Alignment.Center
                        ) {
                            MinimalTranslateIcon(
                                tint = if (romanizedEnabled) colors.onAccent else colors.inkPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (hasTimestamps) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SyncNudgeChip(label = "-0.5s", onClick = { onNudgeOffset(-500L) })
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = String.format(Locale.US, "%+.1fs", offsetMs / 1000f),
                                    style = AppTextStyles.AudioBadge.copy(color = colors.inkSecondary, fontSize = 10.5.sp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                SyncNudgeChip(label = "+0.5s", onClick = { onNudgeOffset(500L) })
                            }
                        } else {
                            Text(
                                text = "Plain Lyrics",
                                style = AppTextStyles.AudioBadge.copy(
                                    color = colors.inkSecondary,
                                    fontSize = 10.5.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncNudgeChip(label: String, onClick: () -> Unit) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.surfaceElevated)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = AppTextStyles.AudioBadge.copy(color = colors.inkPrimary, fontSize = 10.5.sp)
        )
    }
}