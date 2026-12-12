package com.yazho.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazho.music.ui.theme.AppColors
import com.yazho.music.ui.theme.AppTextStyles
import kotlin.math.abs
import kotlin.random.Random

@Composable
fun GenerativeVectorArt(
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
    showInitials: Boolean = true
) {
    val seed = remember(title, artist) {
        (title.lowercase().trim() + "|" + artist.lowercase().trim()).hashCode()
    }
    val styleIndex = remember(seed) { abs(seed) % 3 }
    val initials = remember(title, artist) {
        val words = title.trim().split(" ").filter { it.isNotBlank() }
        when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}".uppercase()
            words.size == 1 -> words[0].take(2).uppercase()
            else -> artist.take(2).uppercase().ifEmpty { "LY" }
        }
    }

    Box(
        modifier = modifier.background(AppColors.CanvasBlack),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val minDim = minOf(w, h)
            val center = Offset(w / 2f, h / 2f)
            val rng = Random(seed)

            when (styleIndex) {
                0 -> {
                    val maxRadius = minDim * 0.44f
                    val ringCount = 9
                    for (i in 1..ringCount) {
                        val radius = maxRadius * (i.toFloat() / ringCount.toFloat())
                        val isHighlight = i == ringCount || i == ringCount / 2
                        drawCircle(
                            color = if (isHighlight) AppColors.TextPrimary.copy(alpha = 0.65f) else AppColors.SurfaceDockActive,
                            radius = radius,
                            center = center,
                            style = Stroke(width = if (isHighlight) minDim * 0.012f else minDim * 0.006f)
                        )
                    }
                    drawCircle(color = AppColors.TextPrimary, radius = minDim * 0.045f, center = center)
                    drawCircle(color = AppColors.CanvasBlack, radius = minDim * 0.018f, center = center)
                }
                1 -> {
                    val barCount = 11
                    val paddingX = w * 0.14f
                    val step = (w - paddingX * 2f) / barCount
                    val barWidth = step * 0.48f
                    for (i in 0 until barCount) {
                        val dist = abs(i - (barCount / 2)) / (barCount / 2f)
                        val baseH = 1f - dist * 0.55f
                        val jitter = 0.35f + rng.nextFloat() * 0.65f
                        val barH = (h * 0.62f * baseH * jitter).coerceAtLeast(h * 0.08f)
                        val x = paddingX + i * step + (step - barWidth) / 2f
                        val y = center.y - barH / 2f
                        drawRoundRect(
                            color = if (i == barCount / 2) AppColors.TextPrimary else AppColors.TextSecondary.copy(alpha = 0.55f),
                            topLeft = Offset(x, y),
                            size = Size(barWidth, barH),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                        )
                    }
                }
                else -> {
                    val strokeThin = minDim * 0.008f
                    val strokeBold = minDim * 0.018f
                    val inset = minDim * 0.12f
                    drawRect(color = AppColors.Hairline, topLeft = Offset(inset, inset), size = Size(w - inset * 2, h - inset * 2), style = Stroke(width = strokeThin))
                    drawLine(color = AppColors.SurfaceDockActive, start = Offset(inset, h - inset), end = Offset(w - inset, inset), strokeWidth = strokeThin)
                    val offsetFactor = if (rng.nextBoolean()) 0.38f else 0.62f
                    drawCircle(color = AppColors.TextPrimary.copy(alpha = 0.85f), radius = minDim * 0.22f, center = Offset(w * offsetFactor, h * 0.45f), style = Stroke(width = strokeBold))
                    drawCircle(color = AppColors.TextPrimary, radius = minDim * 0.035f, center = Offset(w * (1f - offsetFactor), h * 0.65f))
                }
            }
        }

        if (showInitials) {
            Text(
                text = initials,
                style = AppTextStyles.AudioBadge.copy(
                    color = AppColors.TextPrimary.copy(alpha = 0.85f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            )
        }
    }
}