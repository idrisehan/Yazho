package com.yazho.music.ui.player

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yazho.music.audio.AudiophileEqEngine
import com.yazho.music.audio.EqBand
import com.yazho.music.audio.EqFilterType
import com.yazho.music.ui.theme.AppTextStyles
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, androidx.media3.common.util.UnstableApi::class)
@Composable
fun AudiophileEqualizerSheet(
    eqEngine: AudiophileEqEngine,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val state by eqEngine.state.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var activeTab by remember { mutableIntStateOf(0) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val fileName = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
            } ?: "Custom EQ"
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Could not read file")
            eqEngine.importFromText(text, fileName)
        }.onSuccess { result ->
            result.onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                .onFailure { err -> Toast.makeText(context, err.message ?: "Invalid EQ file", Toast.LENGTH_LONG).show() }
        }.onFailure {
            Toast.makeText(context, "Unable to open EQ file", Toast.LENGTH_SHORT).show()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(eqEngine.exportToApoText()) }
            Toast.makeText(context, "Exported EQ profile (.txt)", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
        }
    }

    val effectivePreamp = remember(state.preampDb, state.autoPreamp, state.bands) {
        AudiophileEqEngine.effectivePreampDb(state)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF141416),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141416))
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Audiophile DSP EQ",
                        style = AppTextStyles.SectionHeader.copy(color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Rounded.Headphones, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(13.dp))
                        val statusSuffix = when {
                            !state.enabled -> "Bypassed"
                            eqEngine.audioProcessor.hasProcessedAudio -> "DSP Active"
                            else -> "Ready"
                        }
                        Text(
                            text = "${state.activeDeviceRoute} • ${state.presetName} • $statusSuffix",
                            style = AppTextStyles.TrackSubtitle.copy(color = Color.White.copy(alpha = 0.62f), fontSize = 12.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (state.enabled) Color.White else Color(0xFF2C2C2E))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            eqEngine.setEnabled(!state.enabled)
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (state.enabled) "ON" else "BYPASS",
                        style = AppTextStyles.ChipLabel.copy(
                            color = if (state.enabled) Color.Black else Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            FrequencyResponseGraph(
                bands = state.bands,
                preampDb = effectivePreamp,
                enabled = state.enabled,
                modifier = Modifier.fillMaxWidth().height(142.dp)
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EqActionButton("Upload .txt", Icons.Rounded.UploadFile, { importLauncher.launch(arrayOf("text/*", "*/*")) }, Modifier.weight(1.25f))
                EqActionButton("Export", Icons.Rounded.Download, {
                    val safeName = state.presetName.replace(Regex("[^A-Za-z0-9_-]"), "_")
                    exportLauncher.launch("Yazho_EQ_$safeName.txt")
                }, Modifier.weight(1f))
                EqActionButton("Flat", Icons.Rounded.Refresh, {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    eqEngine.resetToFlat()
                }, Modifier.weight(0.85f))
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudiophileEqEngine.BUILTIN_PRESETS.forEach { preset ->
                    val selected = state.presetName.equals(preset.name, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) Color.White else Color(0xFF222225))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                eqEngine.applyPreset(preset)
                            }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = preset.name,
                            style = AppTextStyles.ChipLabel.copy(
                                color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1C1F)).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("10-Band", "Parametric (${state.bands.size})", "Output").forEachIndexed { idx, label ->
                    val active = activeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) Color(0xFF2F2F34) else Color.Transparent)
                            .clickable {
                                if (idx == 0 && state.bands.size != 10) eqEngine.switchToTenBandLayout()
                                activeTab = idx
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = AppTextStyles.ChipLabel.copy(
                                color = if (active) Color.White else Color.White.copy(alpha = 0.55f),
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }
                }
            }

            when (activeTab) {
                0 -> TenBandSliderBank(state.bands.take(10), state.enabled) { id, gain -> eqEngine.updateBandGain(id, gain) }
                1 -> ParametricBandsEditor(state.bands, { eqEngine.updateBand(it) }, { eqEngine.addParametricBand() }, { eqEngine.removeBand(it) })
                else -> OutputAndPreampControls(
                    preampDb = state.preampDb,
                    effectivePreampDb = effectivePreamp,
                    autoPreamp = state.autoPreamp,
                    limiterEnabled = state.limiterEnabled,
                    forceMono = state.forceMono,
                    balance = state.balance,
                    perDeviceEnabled = state.perDeviceEnabled,
                    activeDeviceRoute = state.activeDeviceRoute,
                    onPreampChange = { eqEngine.setPreampDb(it) },
                    onAutoPreampChange = { eqEngine.setAutoPreamp(it) },
                    onLimiterChange = { eqEngine.setLimiterEnabled(it) },
                    onForceMonoChange = { eqEngine.setForceMono(it) },
                    onBalanceChange = { eqEngine.setBalance(it) },
                    onPerDeviceChange = { eqEngine.setPerDeviceEnabled(it) }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun FrequencyResponseGraph(bands: List<EqBand>, preampDb: Float, enabled: Boolean, modifier: Modifier = Modifier) {
    val curvePoints = remember(bands, preampDb) {
        val count = 96
        val minLog = log10(20.0); val maxLog = log10(20_000.0)
        FloatArray(count) { idx ->
            val f = 10.0.pow(minLog + (maxLog - minLog) * (idx.toDouble() / (count - 1)))
            AudiophileEqEngine.evaluateMagnitudeDb(bands, f)
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0C0C0E))
            .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height; val centerY = h / 2f; val dbRange = 16f
            listOf(-12f, -6f, 0f, 6f, 12f).forEach { db ->
                val y = centerY - (db / dbRange) * (h * 0.45f)
                drawLine(if (db == 0f) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f), Offset(0f, y), Offset(w, y), if (db == 0f) 1.2f else 0.8f)
            }
            val minLog = log10(20.0); val maxLog = log10(20_000.0)
            listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f).forEach { f ->
                val x = ((log10(f.toDouble()) - minLog) / (maxLog - minLog)).toFloat() * w
                drawLine(Color.White.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, h), 0.8f)
            }

            val linePath = Path(); val fillPath = Path()
            for (i in curvePoints.indices) {
                val x = (i.toFloat() / (curvePoints.size - 1)) * w
                val y = centerY - (curvePoints[i].coerceIn(-dbRange, dbRange) / dbRange) * (h * 0.45f)
                if (i == 0) { linePath.moveTo(x, y); fillPath.moveTo(x, centerY); fillPath.lineTo(x, y) }
                else { linePath.lineTo(x, y); fillPath.lineTo(x, y) }
            }
            fillPath.lineTo(w, centerY); fillPath.close()

            val strokeColor = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
            drawPath(fillPath, Brush.verticalGradient(listOf(strokeColor.copy(alpha = if (enabled) 0.22f else 0.08f), Color.Transparent)))
            drawPath(linePath, strokeColor, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            bands.forEach { band ->
                if (!band.enabled) return@forEach
                val x = ((log10(band.frequencyHz.toDouble().coerceIn(20.0, 20_000.0)) - minLog) / (maxLog - minLog)).toFloat() * w
                val y = centerY - (band.gainDb.coerceIn(-dbRange, dbRange) / dbRange) * (h * 0.45f)
                drawCircle(strokeColor, 3.2.dp.toPx(), Offset(x, y))
            }
        }

        Text(
            text = String.format(Locale.US, "Preamp %+.1f dB", preampDb),
            style = AppTextStyles.TrackSubtitle.copy(color = Color.White.copy(alpha = 0.55f), fontSize = 10.5.sp),
            modifier = Modifier.align(Alignment.TopEnd)
        )
        Text(
            text = "20 Hz – 20 kHz",
            style = AppTextStyles.TrackSubtitle.copy(color = Color.White.copy(alpha = 0.42f), fontSize = 10.sp),
            modifier = Modifier.align(Alignment.BottomStart)
        )
    }
}

@Composable
private fun TenBandSliderBank(bands: List<EqBand>, enabled: Boolean, onGainChange: (String, Float) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1F)).padding(horizontal = 6.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        bands.forEach { band ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "%+.0f", band.gainDb),
                    style = AppTextStyles.TrackSubtitle.copy(
                        color = if (enabled && abs(band.gainDb) >= 0.1f) Color.White else Color.White.copy(alpha = 0.45f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1
                )
                VerticalEqSlider(band.gainDb, enabled, { onGainChange(band.id, it) }, Modifier.width(28.dp).height(148.dp))
                Text(
                    text = formatFreqShort(band.frequencyHz),
                    style = AppTextStyles.TrackSubtitle.copy(color = Color.White.copy(alpha = 0.58f), fontSize = 9.5.sp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun VerticalEqSlider(gainDb: Float, enabled: Boolean, onGainChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val fraction = ((gainDb + 15f) / 30f).coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onGainChange(0f) },
                    onTap = { offset ->
                        val norm = (1f - (offset.y / size.height.toFloat().coerceAtLeast(1f))).coerceIn(0f, 1f)
                        onGainChange(((norm * 30f - 15f) * 2f).roundToInt() / 2f)
                    }
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val norm = (1f - (change.position.y / size.height.toFloat().coerceAtLeast(1f))).coerceIn(0f, 1f)
                    onGainChange(((norm * 30f - 15f) * 2f).roundToInt() / 2f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackW = 4.dp.toPx(); val centerX = size.width / 2f; val centerY = size.height / 2f
            val thumbY = size.height * (1f - fraction); val corner = CornerRadius(trackW / 2f, trackW / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.14f), Offset(centerX - trackW / 2f, 0f), Size(trackW, size.height), corner)
            drawLine(Color.White.copy(alpha = 0.25f), Offset(centerX - 6.dp.toPx(), centerY), Offset(centerX + 6.dp.toPx(), centerY), 1.dp.toPx())
            val activeColor = if (enabled) Color.White else Color.White.copy(alpha = 0.4f)
            val top = minOf(centerY, thumbY); val bottom = maxOf(centerY, thumbY)
            drawRoundRect(activeColor, Offset(centerX - trackW / 2f, top), Size(trackW, (bottom - top).coerceAtLeast(1f)), corner)
            drawCircle(activeColor, 6.5.dp.toPx(), Offset(centerX, thumbY.coerceIn(7.dp.toPx(), size.height - 7.dp.toPx())))
        }
    }
}

@Composable
private fun ParametricBandsEditor(bands: List<EqBand>, onUpdateBand: (EqBand) -> Unit, onAddBand: () -> Unit, onRemoveBand: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        bands.forEachIndexed { idx, band ->
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1C1F)).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Band ${idx + 1}", style = AppTextStyles.TrackTitle.copy(color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold))
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF2C2C30)).clickable {
                                val all = EqFilterType.entries
                                onUpdateBand(band.copy(type = all[(band.type.ordinal + 1) % all.size]))
                            }.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(band.type.label, style = AppTextStyles.ChipLabel.copy(color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.clip(CircleShape).background(if (band.enabled) Color.White else Color(0xFF2C2C30))
                                .clickable { onUpdateBand(band.copy(enabled = !band.enabled)) }.padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(if (band.enabled) "ON" else "OFF", style = AppTextStyles.ChipLabel.copy(color = if (band.enabled) Color.Black else Color.White.copy(alpha = 0.6f), fontSize = 10.5.sp))
                        }
                        if (bands.size > 1) {
                            Icon(Icons.Rounded.DeleteOutline, "Remove Band", tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(20.dp).clickable { onRemoveBand(band.id) })
                        }
                    }
                }

                val logMin = log10(20.0).toFloat(); val logMax = log10(20_000.0).toFloat()
                val freqPos = ((log10(band.frequencyHz.toDouble().coerceIn(20.0, 20_000.0)).toFloat() - logMin) / (logMax - logMin)).coerceIn(0f, 1f)
                CompactParamSlider("Freq", "${band.frequencyHz.roundToInt()} Hz", freqPos, 0f..1f) { pos ->
                    onUpdateBand(band.copy(frequencyHz = 10.0.pow((logMin + pos * (logMax - logMin)).toDouble()).toFloat().roundToInt().toFloat()))
                }
                CompactParamSlider("Gain", String.format(Locale.US, "%+.1f dB", band.gainDb), band.gainDb, -15f..15f) { g ->
                    onUpdateBand(band.copy(gainDb = (g * 10f).roundToInt() / 10f))
                }
                CompactParamSlider("Q", String.format(Locale.US, "%.2f", band.qFactor), band.qFactor, 0.2f..10f) { q ->
                    onUpdateBand(band.copy(qFactor = (q * 100f).roundToInt() / 100f))
                }
            }
        }

        if (bands.size < 20) {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF222226)).clickable(onClick = onAddBand).padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Parametric Filter Band", style = AppTextStyles.ChipLabel.copy(color = Color.White, fontSize = 13.sp))
            }
        }
    }
}

@Composable
private fun OutputAndPreampControls(
    preampDb: Float, effectivePreampDb: Float, autoPreamp: Boolean, limiterEnabled: Boolean,
    forceMono: Boolean, balance: Float, perDeviceEnabled: Boolean, activeDeviceRoute: String,
    onPreampChange: (Float) -> Unit, onAutoPreampChange: (Boolean) -> Unit, onLimiterChange: (Boolean) -> Unit,
    onForceMonoChange: (Boolean) -> Unit, onBalanceChange: (Float) -> Unit, onPerDeviceChange: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1F)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CompactParamSlider("Preamp", String.format(Locale.US, "%+.1f dB (Net %+.1f)", preampDb, effectivePreampDb), preampDb, -15f..15f) {
            onPreampChange((it * 10f).roundToInt() / 10f)
        }
        val balLabel = when { abs(balance) < 0.03f -> "Center"; balance < 0f -> "L ${(-balance * 100).roundToInt()}%"; else -> "R ${(balance * 100).roundToInt()}%" }
        CompactParamSlider("L / R Balance", balLabel, balance, -1f..1f) {
            onBalanceChange(if (abs(it) < 0.05f) 0f else (it * 20f).roundToInt() / 20f)
        }
        HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
        EqSwitchRow("Auto-Preamp Headroom", "Automatically attenuates peak boost to prevent clipping", autoPreamp, onAutoPreampChange)
        EqSwitchRow("Transparent Soft Limiter", "Smooth peak protection above -0.45 dBFS", limiterEnabled, onLimiterChange)
        EqSwitchRow("Force Mono Downmix", "Combine L+R channels for single-earbud listening", forceMono, onForceMonoChange)
        EqSwitchRow("Per-Device Auto-Profiles", "Save separate EQ for $activeDeviceRoute, Bluetooth & USB DAC", perDeviceEnabled, onPerDeviceChange)
    }
}

@Composable
private fun CompactParamSlider(label: String, valueText: String, value: Float, valueRange: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = AppTextStyles.TrackSubtitle.copy(color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp))
            Text(valueText, style = AppTextStyles.TrackSubtitle.copy(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.16f)),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
private fun EqSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = AppTextStyles.TrackTitle.copy(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium))
            Text(subtitle, style = AppTextStyles.TrackSubtitle.copy(color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Color.White, uncheckedThumbColor = Color.White.copy(alpha = 0.7f), uncheckedTrackColor = Color(0xFF2C2C30))
        )
    }
}

@Composable
private fun EqActionButton(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF222226)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(label, style = AppTextStyles.ChipLabel.copy(color = Color.White, fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatFreqShort(hz: Float): String = if (hz >= 1000f) {
    val k = hz / 1000f; if (k % 1f == 0f) "${k.toInt()}k" else String.format(Locale.US, "%.1fk", k)
} else "${hz.roundToInt()}"