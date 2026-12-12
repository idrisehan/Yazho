package com.yazho.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.ui.theme.AppColors
import com.yazho.music.ui.theme.AppTextStyles

fun TrackEntity.isHiResTrack(): Boolean {
    val c = codec?.uppercase().orEmpty()
    val path = filePath.lowercase()
    return c.contains("FLAC") || c.contains("ALAC") || c.contains("WAV") || c.contains("AIFF") || c.contains("LOSSLESS") ||
            path.endsWith(".flac") || path.endsWith(".alac") || path.endsWith(".wav") || path.endsWith(".aiff")
}

@Composable
fun HiResBadge(
    isWav: Boolean = false,
    isAlac: Boolean = false,
    modifier: Modifier = Modifier
) {
    val badgeColor = when {
        isWav -> Color(0xFF2979FF)
        isAlac -> Color(0xFF00C853)
        else -> AppColors.HiResOrange
    }
    val label = when {
        isWav -> "WAV"
        isAlac -> "ALAC"
        else -> "LOSSLESS"
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(badgeColor.copy(alpha = 0.14f))
            .border(0.75.dp, badgeColor.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = AppTextStyles.AudioBadge.copy(
                color = badgeColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
        )
    }
}