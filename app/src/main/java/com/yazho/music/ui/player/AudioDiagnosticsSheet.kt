package com.yazho.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazho.music.audio.PlaybackDiagnostics
import com.yazho.music.ui.theme.AppTextStyles
import com.yazho.music.ui.theme.LocalAppPalette
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioDiagnosticsSheet(
    diagnostics: PlaybackDiagnostics,
    onDismiss: () -> Unit
) {
    val palette = LocalAppPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dividerColor = palette.inkSecondary.copy(alpha = 0.16f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceElevated,
        contentColor = palette.inkPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Song Info & Signal Path",
                        style = AppTextStyles.DisplayTitle.copy(color = palette.inkPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Live audio pipeline & hardware route telemetry",
                        style = AppTextStyles.TrackSubtitle.copy(color = palette.inkSecondary, fontSize = 12.sp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.inkPrimary)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = diagnostics.codec.uppercase(),
                        style = AppTextStyles.TrackSubtitle.copy(color = palette.pureCanvas, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    )
                }
            }

            DiagnosticCard(icon = Icons.Rounded.Headphones, sectionTitle = "Output Route") {
                DiagnosticRow("Active Device", diagnostics.outputDeviceName)
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                DiagnosticRow("Output Mode", diagnostics.outputType)
            }

            DiagnosticCard(icon = Icons.Rounded.GraphicEq, sectionTitle = "DSP & Signal Path") {
                DiagnosticRow("Decoder", "Media3 + FFmpeg • 32-bit Float")
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                DiagnosticRow("64-bit DSP", diagnostics.dspSummary)
            }

            DiagnosticCard(icon = Icons.Rounded.Memory, sectionTitle = "Audio Codec & Stream") {
                DiagnosticRow("Codec / Container", "${diagnostics.codec} • ${diagnostics.container}")
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                DiagnosticRow("Signal Specs", diagnostics.formattedQualityLine())
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                DiagnosticRow("Source", diagnostics.bufferStatus)
            }

            DiagnosticCard(icon = Icons.Rounded.Info, sectionTitle = "Track Metadata") {
                DiagnosticRow("Title", diagnostics.resolvedTitle.ifBlank { "Unknown" })
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                DiagnosticRow("Artist", diagnostics.resolvedArtist.ifBlank { "Unknown" })
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                DiagnosticRow("Album", diagnostics.resolvedAlbum.ifBlank { "Unknown Album" })
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                DiagnosticRow("Duration", formatDiagDuration(diagnostics.durationMs))
            }
        }
    }
}

@Composable
private fun DiagnosticCard(
    icon: ImageVector,
    sectionTitle: String,
    content: @Composable () -> Unit
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.pureCanvas)
            .border(0.6.dp, palette.inkSecondary.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = sectionTitle.uppercase(),
                style = AppTextStyles.TrackSubtitle.copy(
                    color = palette.inkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
            )
        }
        content()
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = AppTextStyles.TrackSubtitle.copy(color = palette.inkSecondary, fontSize = 12.5.sp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = AppTextStyles.TrackTitle.copy(color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatDiagDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "--:--"
    val totalSec = durationMs / 1_000L
    return String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}