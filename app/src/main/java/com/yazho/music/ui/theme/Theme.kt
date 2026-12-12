package com.yazho.music.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object AppColors {
    val CanvasBlack = Color(0xFF000000)
    val SurfaceDark = Color(0xFF121214)
    val SurfaceChip = Color(0xFF1E1E22)
    val SurfaceDock = Color(0xFF121214)
    val SurfaceDockActive = Color(0xFF2A2A2E)

    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF8E8E93)
    val TextMuted = Color(0xFF636366)

    val HiResOrange = Color(0xFFFF9500)
    val Hairline = Color(0xFF222226)
}

object AppShapes {
    val ArtworkThumb = RoundedCornerShape(6.dp)
    val ArtworkCard = RoundedCornerShape(10.dp)
    val ArtworkFull = RoundedCornerShape(16.dp)
    val SmallBadge = RoundedCornerShape(6.dp)
    val FloatingDock = RoundedCornerShape(0.dp)
}

object AppTextStyles {
    val DisplayTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp
    )
    val SectionHeader = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp
    )
    val TrackTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    )
    val TrackSubtitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 17.sp
    )
    val ChipLabel = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    )
    val AudioBadge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp
    )
    val Timestamp = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp
    )
}

@Immutable
data class AppPalette(
    val pureCanvas: Color,
    val surfaceElevated: Color,
    val surfaceContainer: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val divider: Color,
    val iconMuted: Color,
    val accent: Color,
    val onAccent: Color
)

object AppPalettes {
    val OledDark = AppPalette(
        pureCanvas = Color(0xFF000000),
        surfaceElevated = Color(0xFF121214),
        surfaceContainer = Color(0xFF1E1E22),
        inkPrimary = Color(0xFFFFFFFF),
        inkSecondary = Color(0xFF8E8E93),
        divider = Color(0x16FFFFFF),
        iconMuted = Color(0x55FFFFFF),
        accent = Color(0xFFFFFFFF),
        onAccent = Color(0xFF000000)
    )

    val Light = AppPalette(
        pureCanvas = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFF6F6F8),
        surfaceContainer = Color(0xFFEBEBEF),
        inkPrimary = Color(0xFF111113),
        inkSecondary = Color(0xFF6E6E73),
        divider = Color(0x18000000),
        iconMuted = Color(0x66000000),
        accent = Color(0xFF111113),
        onAccent = Color(0xFFFFFFFF)
    )
}

val LocalAppPalette = compositionLocalOf { AppPalettes.OledDark }

object AppTheme {
    val colors: AppPalette
        @Composable get() = LocalAppPalette.current
}

private val YazhoDarkColorScheme = darkColorScheme(
    primary = AppColors.TextPrimary,
    onPrimary = AppColors.CanvasBlack,
    secondary = AppColors.TextSecondary,
    onSecondary = AppColors.CanvasBlack,
    tertiary = AppColors.TextMuted,
    onTertiary = AppColors.TextPrimary,
    background = AppColors.CanvasBlack,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.SurfaceDark,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.SurfaceChip,
    onSurfaceVariant = AppColors.TextSecondary,
    outline = AppColors.Hairline,
    outlineVariant = AppColors.Hairline
)

object NoRippleIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode {
        return object : Modifier.Node() {}
    }

    override fun hashCode(): Int = -1
    override fun equals(other: Any?): Boolean = other === this
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YazhoTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) AppPalettes.OledDark else AppPalettes.Light
    val colorScheme = if (darkTheme) YazhoDarkColorScheme else lightColorScheme(
        primary = palette.inkPrimary,
        onPrimary = palette.pureCanvas,
        background = palette.pureCanvas,
        onBackground = palette.inkPrimary,
        surface = palette.surfaceElevated,
        onSurface = palette.inkPrimary
    )
    MaterialTheme(colorScheme = colorScheme) {
        CompositionLocalProvider(
            LocalAppPalette provides palette,
            LocalIndication provides NoRippleIndication,
            LocalRippleConfiguration provides null
        ) {
            content()
        }
    }
}