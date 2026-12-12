package com.yazho.music.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.cos
import kotlin.math.sin

object AppMotion {
    val SpringSnappy = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMedium
    )
    val SpringSmooth = spring<Float>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessLow
    )
}

fun Modifier.bounceClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.88f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = AppMotion.SpringSnappy,
        label = "BounceScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

@Composable
fun ThemeModeGlyphIcon(isDarkTheme: Boolean, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val stroke = Stroke(width = w * 0.088f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        if (isDarkTheme) {
            // Minimalist geometric sun (tap to switch to Light Mode)
            drawCircle(color = tint, radius = w * 0.21f, center = Offset(cx, cy), style = stroke)
            for (i in 0 until 8) {
                val rad = Math.toRadians(i * 45.0)
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                drawLine(
                    color = tint,
                    start = Offset(cx + w * 0.32f * cosA, cy + h * 0.32f * sinA),
                    end = Offset(cx + w * 0.43f * cosA, cy + h * 0.43f * sinA),
                    strokeWidth = w * 0.085f,
                    cap = StrokeCap.Round
                )
            }
        } else {
            // Crescent moon with star glint (tap to switch to Dark Mode)
            val moon = Path().apply {
                moveTo(w * 0.62f, h * 0.16f)
                cubicTo(w * 0.36f, h * 0.18f, w * 0.18f, h * 0.40f, w * 0.22f, h * 0.64f)
                cubicTo(w * 0.26f, h * 0.84f, w * 0.48f, h * 0.92f, w * 0.72f, h * 0.82f)
                cubicTo(w * 0.52f, h * 0.80f, w * 0.40f, h * 0.62f, w * 0.44f, h * 0.42f)
                cubicTo(w * 0.46f, h * 0.29f, w * 0.54f, h * 0.20f, w * 0.62f, h * 0.16f)
                close()
            }
            drawPath(moon, color = tint, style = stroke)
            drawCircle(color = tint, radius = w * 0.045f, center = Offset(w * 0.74f, h * 0.30f))
        }
    }
}

@Composable
fun NavHomeIcon(tint: Color, filled: Boolean, modifier: Modifier = Modifier) {
    val solidTint = tint.copy(alpha = 1f)
    Canvas(modifier = modifier.graphicsLayer(alpha = tint.alpha, compositingStrategy = CompositingStrategy.Offscreen)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.078f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Soft-shouldered Iconly house silhouette
        val house = Path().apply {
            moveTo(w * 0.44f, h * 0.15f)
            quadraticTo(w * 0.50f, h * 0.10f, w * 0.56f, h * 0.15f)
            lineTo(w * 0.84f, h * 0.38f)
            quadraticTo(w * 0.88f, h * 0.42f, w * 0.88f, h * 0.48f)
            lineTo(w * 0.88f, h * 0.78f)
            quadraticTo(w * 0.88f, h * 0.88f, w * 0.78f, h * 0.88f)
            lineTo(w * 0.22f, h * 0.88f)
            quadraticTo(w * 0.12f, h * 0.88f, w * 0.12f, h * 0.78f)
            lineTo(w * 0.12f, h * 0.48f)
            quadraticTo(w * 0.12f, h * 0.42f, w * 0.16f, h * 0.38f)
            close()
        }

        if (filled) {
            drawPath(house, color = solidTint)
            // Soft arch doorway cutout
            drawRoundRect(
                color = Color.Black,
                topLeft = Offset(w * 0.41f, h * 0.58f),
                size = Size(w * 0.18f, h * 0.32f),
                cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
                blendMode = BlendMode.Clear
            )
        } else {
            drawPath(house, color = solidTint, style = stroke)
            drawLine(
                color = solidTint,
                start = Offset(w * 0.40f, h * 0.68f),
                end = Offset(w * 0.60f, h * 0.68f),
                strokeWidth = w * 0.078f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun NavSearchIcon(tint: Color, filled: Boolean, modifier: Modifier = Modifier) {
    val solidTint = tint.copy(alpha = 1f)
    Canvas(modifier = modifier.graphicsLayer(alpha = tint.alpha, compositingStrategy = CompositingStrategy.Offscreen)) {
        val w = size.width
        val h = size.height
        val strokeW = if (filled) w * 0.105f else w * 0.078f
        val r = w * 0.29f
        val cx = w * 0.44f
        val cy = h * 0.44f

        drawCircle(color = solidTint, radius = r, center = Offset(cx, cy), style = Stroke(width = strokeW))
        drawLine(
            color = solidTint,
            start = Offset(cx + r * 0.76f, cy + r * 0.76f),
            end = Offset(w * 0.86f, h * 0.86f),
            strokeWidth = strokeW * 1.05f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun NavLibraryIcon(tint: Color, filled: Modifier = Modifier) = Unit

@Composable
fun NavLibraryIcon(tint: Color, filled: Boolean, modifier: Modifier = Modifier) {
    val solidTint = tint.copy(alpha = 1f)
    Canvas(modifier = modifier.graphicsLayer(alpha = tint.alpha, compositingStrategy = CompositingStrategy.Offscreen)) {
        val w = size.width
        val h = size.height
        val strokeW = if (filled) w * 0.09f else w * 0.078f
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Two stacked horizontal archive bars above a rounded squircle container
        drawLine(
            color = solidTint,
            start = Offset(w * 0.34f, h * 0.14f),
            end = Offset(w * 0.66f, h * 0.14f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = solidTint,
            start = Offset(w * 0.24f, h * 0.25f),
            end = Offset(w * 0.76f, h * 0.25f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )

        val cardTop = h * 0.36f
        val cardSize = Size(w * 0.72f, h * 0.50f)
        val corner = CornerRadius(w * 0.18f, w * 0.18f)

        if (filled) {
            drawRoundRect(color = solidTint, topLeft = Offset(w * 0.14f, cardTop), size = cardSize, cornerRadius = corner)
        } else {
            drawRoundRect(color = solidTint, topLeft = Offset(w * 0.14f, cardTop), size = cardSize, cornerRadius = corner, style = stroke)
        }
    }
}

@Composable
fun NavSettingsIcon(tint: Color, filled: Boolean, modifier: Modifier = Modifier) {
    val solidTint = tint.copy(alpha = 1f)
    Canvas(modifier = modifier.graphicsLayer(alpha = tint.alpha, compositingStrategy = CompositingStrategy.Offscreen)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val stroke = Stroke(width = w * 0.078f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Smooth rounded 6-lobe Iconly gear
        val gearPath = Path().apply {
            val steps = 72
            for (i in 0..steps) {
                val theta = (i.toDouble() / steps) * 2.0 * Math.PI
                val lobe = cos(6.0 * theta).toFloat()
                val r = w * (0.35f + 0.055f * lobe)
                val x = cx + r * cos(theta).toFloat()
                val y = cy + r * sin(theta).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }

        if (filled) {
            drawPath(gearPath, color = solidTint)
            drawCircle(color = Color.Black, radius = w * 0.135f, center = Offset(cx, cy), blendMode = BlendMode.Clear)
        } else {
            drawPath(gearPath, color = solidTint, style = stroke)
            drawCircle(color = solidTint, radius = w * 0.13f, center = Offset(cx, cy), style = stroke)
        }
    }
}

@Composable
fun PlayGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.30f, h * 0.22f)
            lineTo(w * 0.80f, h * 0.50f)
            lineTo(w * 0.30f, h * 0.78f)
            close()
        }
        drawPath(path, color = tint)
        drawPath(path, color = tint, style = Stroke(width = w * 0.12f, join = StrokeJoin.Round, cap = StrokeCap.Round))
    }
}

@Composable
fun PauseGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val barW = w * 0.19f
        val barH = h * 0.56f
        val top = h * 0.22f
        val corner = CornerRadius(barW / 2f, barW / 2f)
        drawRoundRect(color = tint, topLeft = Offset(w * 0.25f, top), size = Size(barW, barH), cornerRadius = corner)
        drawRoundRect(color = tint, topLeft = Offset(w * 0.56f, top), size = Size(barW, barH), cornerRadius = corner)
    }
}

@Composable
fun FastForwardGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.085f, join = StrokeJoin.Round, cap = StrokeCap.Round)

        // Crisp skip-next triangle + vertical stop bar
        val tri = Path().apply {
            moveTo(w * 0.22f, h * 0.24f)
            lineTo(w * 0.64f, h * 0.50f)
            lineTo(w * 0.22f, h * 0.76f)
            close()
        }
        drawPath(tri, color = tint)
        drawPath(tri, color = tint, style = stroke)
        drawLine(
            color = tint,
            start = Offset(w * 0.78f, h * 0.24f),
            end = Offset(w * 0.78f, h * 0.76f),
            strokeWidth = w * 0.10f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun ShuffleGlyphIcon(tint: Color, modifier: Modifier = Modifier) {
    val solidTint = tint.copy(alpha = 1f)
    Canvas(modifier = modifier.graphicsLayer(alpha = tint.alpha, compositingStrategy = CompositingStrategy.Offscreen)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val pathUp = Path().apply {
            moveTo(w * 0.12f, h * 0.72f); lineTo(w * 0.32f, h * 0.72f)
            cubicTo(w * 0.48f, h * 0.72f, w * 0.52f, h * 0.28f, w * 0.68f, h * 0.28f); lineTo(w * 0.86f, h * 0.28f)
        }
        val pathDown = Path().apply {
            moveTo(w * 0.12f, h * 0.28f); lineTo(w * 0.32f, h * 0.28f)
            cubicTo(w * 0.48f, h * 0.28f, w * 0.52f, h * 0.72f, w * 0.68f, h * 0.72f); lineTo(w * 0.86f, h * 0.72f)
        }
        drawPath(pathUp, color = solidTint, style = stroke)
        drawPath(pathDown, color = solidTint, style = stroke)
        val arrowUp = Path().apply { moveTo(w * 0.74f, h * 0.16f); lineTo(w * 0.88f, h * 0.28f); lineTo(w * 0.74f, h * 0.40f) }
        val arrowDown = Path().apply { moveTo(w * 0.74f, h * 0.60f); lineTo(w * 0.88f, h * 0.72f); lineTo(w * 0.74f, h * 0.84f) }
        drawPath(arrowUp, color = solidTint, style = stroke)
        drawPath(arrowDown, color = solidTint, style = stroke)
    }
}

@Composable
fun MinimalLyricsIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        val frame = Path().apply {
            moveTo(w * 0.24f, h * 0.16f)
            lineTo(w * 0.76f, h * 0.16f)
            quadraticTo(w * 0.88f, h * 0.16f, w * 0.88f, h * 0.28f)
            lineTo(w * 0.88f, h * 0.62f)
            quadraticTo(w * 0.88f, h * 0.74f, w * 0.76f, h * 0.74f)
            lineTo(w * 0.44f, h * 0.74f)
            lineTo(w * 0.26f, h * 0.88f)
            lineTo(w * 0.28f, h * 0.74f)
            lineTo(w * 0.24f, h * 0.74f)
            quadraticTo(w * 0.12f, h * 0.74f, w * 0.12f, h * 0.62f)
            lineTo(w * 0.12f, h * 0.28f)
            quadraticTo(w * 0.12f, h * 0.16f, w * 0.24f, h * 0.16f)
            close()
        }
        drawPath(frame, color = tint, style = stroke)

        drawLine(
            color = tint,
            start = Offset(w * 0.30f, h * 0.38f),
            end = Offset(w * 0.70f, h * 0.38f),
            strokeWidth = w * 0.085f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.30f, h * 0.54f),
            end = Offset(w * 0.56f, h * 0.54f),
            strokeWidth = w * 0.085f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun MinimalEqualizerIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val railStroke = w * 0.08f
        val knobRadius = w * 0.105f

        val columns = listOf(
            0.22f to 0.34f,
            0.50f to 0.66f,
            0.78f to 0.42f
        )

        columns.forEach { (xFrac, knobYFrac) ->
            val x = w * xFrac
            val knobY = h * knobYFrac
            val topY = h * 0.16f
            val bottomY = h * 0.84f

            drawLine(
                color = tint.copy(alpha = 0.45f),
                start = Offset(x, topY),
                end = Offset(x, (knobY - knobRadius * 1.35f).coerceAtLeast(topY)),
                strokeWidth = railStroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = tint,
                start = Offset(x, (knobY + knobRadius * 1.35f).coerceAtMost(bottomY)),
                end = Offset(x, bottomY),
                strokeWidth = railStroke,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = tint,
                radius = knobRadius,
                center = Offset(x, knobY)
            )
        }
    }
}

@Composable
fun MinimalQueueIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = w * 0.088f

        val playTri = Path().apply {
            moveTo(w * 0.14f, h * 0.21f)
            lineTo(w * 0.30f, h * 0.31f)
            lineTo(w * 0.14f, h * 0.41f)
            close()
        }
        drawPath(playTri, color = tint)

        drawLine(
            color = tint,
            start = Offset(w * 0.40f, h * 0.31f),
            end = Offset(w * 0.86f, h * 0.31f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.14f, h * 0.54f),
            end = Offset(w * 0.86f, h * 0.54f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint.copy(alpha = 0.72f),
            start = Offset(w * 0.14f, h * 0.77f),
            end = Offset(w * 0.68f, h * 0.77f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun MinimalTranslateIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        drawLine(
            color = tint,
            start = Offset(w * 0.31f, h * 0.15f),
            end = Offset(w * 0.31f, h * 0.25f),
            strokeWidth = w * 0.085f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.13f, h * 0.26f),
            end = Offset(w * 0.49f, h * 0.26f),
            strokeWidth = w * 0.085f,
            cap = StrokeCap.Round
        )
        val scriptLeft = Path().apply {
            moveTo(w * 0.41f, h * 0.26f)
            quadraticTo(w * 0.36f, h * 0.46f, w * 0.16f, h * 0.56f)
        }
        val scriptRight = Path().apply {
            moveTo(w * 0.23f, h * 0.35f)
            quadraticTo(w * 0.33f, h * 0.46f, w * 0.46f, h * 0.54f)
        }
        drawPath(scriptLeft, color = tint, style = stroke)
        drawPath(scriptRight, color = tint, style = stroke)

        val letterA = Path().apply {
            moveTo(w * 0.55f, h * 0.85f)
            lineTo(w * 0.70f, h * 0.47f)
            lineTo(w * 0.85f, h * 0.85f)
        }
        drawPath(letterA, color = tint, style = stroke)
        drawLine(
            color = tint,
            start = Offset(w * 0.60f, h * 0.73f),
            end = Offset(w * 0.80f, h * 0.73f),
            strokeWidth = w * 0.08f,
            cap = StrokeCap.Round
        )

        val arcTopRight = Path().apply {
            moveTo(w * 0.62f, h * 0.21f)
            quadraticTo(w * 0.77f, h * 0.21f, w * 0.77f, h * 0.35f)
        }
        val arcBottomLeft = Path().apply {
            moveTo(w * 0.38f, h * 0.79f)
            quadraticTo(w * 0.23f, h * 0.79f, w * 0.23f, h * 0.65f)
        }
        drawPath(arcTopRight, color = tint.copy(alpha = 0.55f), style = stroke)
        drawPath(arcBottomLeft, color = tint.copy(alpha = 0.55f), style = stroke)
    }
}