package com.yazho.music.ui.screens

import android.app.ActivityManager
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.DocumentsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yazho.music.AppContainer
import com.yazho.music.audio.BluetoothCodecController
import com.yazho.music.data.AppPreferences
import com.yazho.music.ui.theme.AppTextStyles
import com.yazho.music.ui.theme.AppTheme
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun SettingsScreen(
    appPreferences: AppPreferences,
    totalTracksCount: Int,
    hiResTracksCount: Int,
    eqSummary: String,
    sleepTimerRemainingSeconds: Int,
    onOpenEqualizer: () -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onRescanLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val haptic = LocalHapticFeedback.current

    val autoPauseResume by appPreferences.autoPauseResume.collectAsStateWithLifecycle()
    val gaplessPlayback by appPreferences.gaplessPlayback.collectAsStateWithLifecycle()
    val romanizedLyrics by appPreferences.romanizedLyrics.collectAsStateWithLifecycle()
    val onlineLyrics by appPreferences.onlineLyricsEnabled.collectAsStateWithLifecycle()
    val localFolderUris by appPreferences.localFolderUris.collectAsStateWithLifecycle()
    val usbDirectMode by appPreferences.usbDirectMode.collectAsStateWithLifecycle()
    val floatOutput by appPreferences.floatOutput.collectAsStateWithLifecycle()
    val audioBufferMs by appPreferences.audioBufferMs.collectAsStateWithLifecycle()
    val fadeMs by appPreferences.fadeMs.collectAsStateWithLifecycle()
    val crossfadeSec by appPreferences.crossfadeSec.collectAsStateWithLifecycle()

    val eqEngine = remember(context) { AppContainer.get(context).eqEngine }
    val eqState by eqEngine.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val btController = remember(context) { BluetoothCodecController(context) }
    val btTelemetry by btController.telemetry.collectAsStateWithLifecycle()

    DisposableEffect(btController, lifecycleOwner) {
        btController.refresh()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                btController.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            btController.release()
        }
    }

    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showFoldersDialog by remember { mutableStateOf(false) }
    var showAudioEngineDialog by remember { mutableStateOf(false) }
    var showFadeDialog by remember { mutableStateOf(false) }
    var isRescanning by remember { mutableStateOf(false) }

    LaunchedEffect(isRescanning) {
        if (isRescanning) {
            delay(1400L)
            isRescanning = false
        }
    }
    var showBluetoothDialog by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            appPreferences.addLocalFolderUri(uri.toString())
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.pureCanvas)
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 88.dp)
    ) {
        item(key = "settings_header") {
            Text(
                text = "Settings",
                style = AppTextStyles.DisplayTitle.copy(color = colors.inkPrimary, fontSize = 24.sp)
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        item(key = "group_audio") {
            SettingsSectionLabel("AUDIO & DSP")
            SettingsGroupCard {
                SettingActionRow(
                    title = "Equalizer",
                    subtext = eqSummary,
                    trailingValue = null,
                    showDivider = true,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenEqualizer()
                    }
                )
                SettingActionRow(
                    title = "Bluetooth Audio & Codecs",
                    subtext = if (btTelemetry.isConnected) {
                        "${btTelemetry.deviceName} • ${btTelemetry.fullDetailLine()}"
                    } else {
                        "LDAC, LHDC, aptX HD/Adaptive, AAC, SBC, LC3"
                    },
                    trailingValue = btTelemetry.shortBadge(),
                    showDivider = true,
                    onClick = {
                        btController.refresh()
                        showBluetoothDialog = true
                    }
                )
                SettingToggleRow(
                    title = "USB-C DAC Bit-Perfect Mode",
                    subtext = "Direct USB mixer routing when connected",
                    checked = usbDirectMode,
                    showDivider = true,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        appPreferences.setUsbDirectMode(it)
                    }
                )
                SettingActionRow(
                    title = "Output Pipeline & Buffer",
                    subtext = "${if (floatOutput) "32-bit Float" else "16-bit PCM"} • ${audioBufferMs}ms",
                    trailingValue = null,
                    showDivider = true,
                    onClick = { showAudioEngineDialog = true }
                )
                SettingActionRow(
                    title = "Fade & Crossfade",
                    subtext = "Fade ${fadeMs}ms • Crossfade ${if (crossfadeSec == 0) "Off" else "${crossfadeSec}s"}",
                    trailingValue = null,
                    showDivider = false,
                    onClick = { showFadeDialog = true }
                )
            }
        }

        item(key = "group_playback") {
            SettingsSectionLabel("PLAYBACK & LYRICS")
            SettingsGroupCard {
                SettingActionRow(
                    title = "Sleep Timer",
                    subtext = "Fade out and pause playback automatically",
                    trailingValue = if (sleepTimerRemainingSeconds > 0) formatCountdown(sleepTimerRemainingSeconds) else "Off",
                    showDivider = true,
                    onClick = { showSleepTimerDialog = true }
                )
                SettingToggleRow(
                    title = "Auto Pause / Resume",
                    subtext = "Pause on disconnect, resume on reconnect",
                    checked = autoPauseResume,
                    showDivider = true,
                    onCheckedChange = { appPreferences.setAutoPauseResume(it) }
                )
                SettingToggleRow(
                    title = "Gapless Playback",
                    subtext = "Seamless transitions between album tracks",
                    checked = gaplessPlayback,
                    showDivider = true,
                    onCheckedChange = { appPreferences.setGaplessPlayback(it) }
                )
                SettingToggleRow(
                    title = "Romanized Lyrics",
                    subtext = "Phonetic Latin script for Indic lyrics",
                    checked = romanizedLyrics,
                    showDivider = true,
                    onCheckedChange = { appPreferences.setRomanizedLyrics(it) }
                )
                SettingToggleRow(
                    title = "Online Lyrics Lookup",
                    subtext = "Fetch synced lyrics if not embedded locally",
                    checked = onlineLyrics,
                    showDivider = false,
                    onCheckedChange = { appPreferences.setOnlineLyricsEnabled(it) }
                )
            }
        }

        item(key = "group_library") {
            SettingsSectionLabel("LIBRARY & SYSTEM")
            SettingsGroupCard {
                SettingActionRow(
                    title = "Local Music Folders",
                    subtext = "Choose device folders scanned in Library",
                    trailingValue = if (localFolderUris.isEmpty()) "All" else "${localFolderUris.size} selected",
                    showDivider = true,
                    onClick = { showFoldersDialog = true }
                )
                BatteryOptimizationSettingRow(showDivider = true)
                SettingActionRow(
                    title = "Rescan Local Library",
                    subtext = if (isRescanning) "Scanning local audio..." else "$totalTracksCount tracks • $hiResTracksCount lossless",
                    trailingValue = null,
                    showDivider = false,
                    trailingContent = {
                        AnimatedContent(
                            targetState = isRescanning,
                            label = "RescanSpinner"
                        ) { scanning ->
                            if (scanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.inkPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.iconMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    onClick = {
                        if (!isRescanning) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isRescanning = true
                            onRescanLibrary()
                        }
                    }
                )
            }
        }

        item(key = "about_footer") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Yazho Music",
                    style = AppTextStyles.TrackTitle.copy(color = colors.inkSecondary, fontSize = 13.sp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Offline • Media3 FFmpeg • 64-Bit Biquad DSP",
                    style = AppTextStyles.TrackSubtitle.copy(color = colors.iconMuted, fontSize = 11.5.sp)
                )
            }
        }
    }

    if (showAudioEngineDialog) {
        AlertDialog(
            onDismissRequest = { showAudioEngineDialog = false },
            containerColor = colors.surfaceElevated,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Output Pipeline & Buffer", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("32-Bit Float Output", style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.sp))
                            Text("Keep off when using the Equalizer", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 11.5.sp))
                        }
                        IosSwitch(checked = floatOutput, onCheckedChange = { appPreferences.setFloatOutput(it) })
                    }
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Audio Buffer Size", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
                            Text("${audioBufferMs} ms", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkPrimary))
                        }
                        Slider(
                            value = audioBufferMs.toFloat(),
                            onValueChange = { appPreferences.setAudioBufferMs((it.toInt() / 50) * 50) },
                            valueRange = 100f..500f,
                            colors = SliderDefaults.colors(thumbColor = colors.inkPrimary, activeTrackColor = colors.inkPrimary)
                        )
                    }
                }
            },
            confirmButton = { DialogDoneButton { showAudioEngineDialog = false } }
        )
    }

    if (showBluetoothDialog) {
        AlertDialog(
            onDismissRequest = { showBluetoothDialog = false },
            containerColor = colors.surfaceElevated,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Bluetooth Audio & Codecs",
                    style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Active device & negotiated codec readout
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceContainer)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = btTelemetry.deviceName,
                            style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.sp)
                        )
                        Text(
                            text = btTelemetry.fullDetailLine(),
                            style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.sp)
                        )
                        if (btTelemetry.supportedCodecs.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Supported: ${btTelemetry.supportedCodecs.joinToString(", ") { it.name }}",
                                style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 11.5.sp)
                            )
                        }
                    }

                    // Anti-clipping headroom toggle for Bluetooth encoders
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bluetooth Anti-Clip Headroom",
                                style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 14.sp)
                            )
                            Text(
                                text = "-1.5 dB peak protection for AAC/SBC/LDAC",
                                style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 11.5.sp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IosSwitch(
                            checked = eqState.btAntiClipHeadroomEnabled,
                            onCheckedChange = { eqEngine.setBluetoothAntiClipEnabled(it) }
                        )
                    }

                    // Action buttons: Request Max Codec Quality + System Bluetooth Settings
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (btTelemetry.isConnected && !btTelemetry.isLeAudio) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.accent)
                                    .clickable {
                                        val ok = btController.requestOptimalCodecQuality()
                                        Toast.makeText(
                                            context,
                                            if (ok) "Requested highest codec quality" else "Open Bluetooth Settings to switch codec",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    .padding(vertical = 10.dp, horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Max Codec Quality",
                                    style = AppTextStyles.ChipLabel.copy(color = colors.onAccent, fontSize = 12.sp),
                                    maxLines = 1
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceContainer)
                                .clickable { btController.openSystemBluetoothSettings() }
                                .padding(vertical = 10.dp, horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Bluetooth Settings",
                                style = AppTextStyles.ChipLabel.copy(color = colors.inkPrimary, fontSize = 12.sp),
                                maxLines = 1
                            )
                        }
                    }
                }
            },
            confirmButton = { DialogDoneButton { showBluetoothDialog = false } }
        )
    }

    if (showFadeDialog) {
        AlertDialog(
            onDismissRequest = { showFadeDialog = false },
            containerColor = colors.surfaceElevated,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Fade & Crossfade", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Pause / Skip Fade", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
                            Text(if (fadeMs == 0) "Off" else "$fadeMs ms", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkPrimary))
                        }
                        Slider(
                            value = fadeMs.toFloat(),
                            onValueChange = { appPreferences.setFadeMs((it.toInt() / 50) * 50) },
                            valueRange = 0f..600f,
                            colors = SliderDefaults.colors(thumbColor = colors.inkPrimary, activeTrackColor = colors.inkPrimary)
                        )
                    }
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Crossfade (0s = Gapless)", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary))
                            Text(if (crossfadeSec == 0) "Off" else "${crossfadeSec}s", style = AppTextStyles.TrackSubtitle.copy(color = colors.inkPrimary))
                        }
                        Slider(
                            value = crossfadeSec.toFloat(),
                            onValueChange = { appPreferences.setCrossfadeSec(it.toInt()) },
                            valueRange = 0f..10f,
                            steps = 9,
                            colors = SliderDefaults.colors(thumbColor = colors.inkPrimary, activeTrackColor = colors.inkPrimary)
                        )
                    }
                }
            },
            confirmButton = { DialogDoneButton { showFadeDialog = false } }
        )
    }

    if (showSleepTimerDialog) {
        AlertDialog(
            onDismissRequest = { showSleepTimerDialog = false },
            containerColor = colors.surfaceElevated,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Sleep Timer", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = if (sleepTimerRemainingSeconds > 0) "Active: ${formatCountdown(sleepTimerRemainingSeconds)} remaining"
                        else "Choose how long to play before fading out.",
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
                                        onStartSleepTimer(mins)
                                        showSleepTimerDialog = false
                                    }
                                    .padding(vertical = 11.dp),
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
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.accent)
                                .clickable {
                                    onCancelSleepTimer()
                                    showSleepTimerDialog = false
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Cancel Timer", style = AppTextStyles.ChipLabel.copy(color = colors.onAccent))
                        }
                    }
                }
            },
            confirmButton = { DialogDoneButton { showSleepTimerDialog = false } }
        )
    }

    if (showFoldersDialog) {
        AlertDialog(
            onDismissRequest = { showFoldersDialog = false },
            containerColor = colors.surfaceElevated,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Local Music Folders", style = AppTextStyles.SectionHeader.copy(color = colors.inkPrimary)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (localFolderUris.isEmpty()) "Scanning all audio folders on device."
                        else "Only scanning selected folders below.",
                        style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accent)
                                .clickable { folderPickerLauncher.launch(null) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("Select Folder", style = AppTextStyles.ChipLabel.copy(color = colors.onAccent, fontSize = 12.sp))
                        }
                        if (localFolderUris.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceContainer)
                                    .clickable { appPreferences.clearLocalFolders() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text("Scan All", style = AppTextStyles.ChipLabel.copy(color = colors.inkPrimary, fontSize = 12.sp))
                            }
                        }
                    }
                    localFolderUris.forEach { uriStr ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceContainer)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatTreeFolderLabel(uriStr),
                                style = AppTextStyles.TrackSubtitle.copy(color = colors.inkPrimary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove Folder",
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(16.dp).clickable { appPreferences.removeLocalFolderUri(uriStr) }
                            )
                        }
                    }
                }
            },
            confirmButton = { DialogDoneButton { showFoldersDialog = false } }
        )
    }
}

@Composable
private fun SettingsSectionLabel(title: String) {
    val colors = AppTheme.colors
    Text(
        text = title,
        style = AppTextStyles.AudioBadge.copy(color = colors.inkSecondary, fontSize = 11.sp),
        modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 7.dp)
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.surfaceElevated),
        content = content
    )
}

@Composable
private fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = AppTheme.colors
    val trackColor by animateColorAsState(if (checked) colors.accent else colors.surfaceContainer, tween(160), label = "SwT")
    val thumbColor by animateColorAsState(if (checked) colors.onAccent else colors.inkPrimary, tween(160), label = "SwTh")
    val thumbOffset by animateDpAsState(if (checked) 18.dp else 2.dp, tween(160), label = "SwOff")

    Box(
        modifier = Modifier
            .width(42.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(modifier = Modifier.offset(x = thumbOffset).size(20.dp).clip(CircleShape).background(thumbColor))
    }
}

@Composable
private fun DialogDoneButton(onClick: () -> Unit) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text("Done", style = AppTextStyles.ChipLabel.copy(color = colors.onAccent))
    }
}

@Composable
private fun SettingActionRow(
    title: String,
    subtext: String,
    trailingValue: String?,
    showDivider: Boolean,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val colors = AppTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 15.sp))
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtext, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (trailingContent != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingContent()
            } else {
                if (!trailingValue.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(trailingValue, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 13.sp))
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(Icons.Rounded.ChevronRight, null, tint = colors.iconMuted, modifier = Modifier.size(18.dp))
            }
        }
        if (showDivider) HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(start = 14.dp))
    }
}

@Composable
private fun SettingToggleRow(title: String, subtext: String, checked: Boolean, showDivider: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = AppTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = AppTextStyles.TrackTitle.copy(color = colors.inkPrimary, fontSize = 15.sp))
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtext, style = AppTextStyles.TrackSubtitle.copy(color = colors.inkSecondary, fontSize = 12.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(modifier = Modifier.width(12.dp))
            IosSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
        if (showDivider) HorizontalDivider(thickness = 0.5.dp, color = colors.divider, modifier = Modifier.padding(start = 14.dp))
    }
}

@Composable
private fun BatteryOptimizationSettingRow(showDivider: Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val windowInfo = LocalWindowInfo.current

    var batteryStatus by remember {
        mutableStateOf(resolveBatteryOptimizationStatus(context))
    }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        batteryStatus = resolveBatteryOptimizationStatus(context)
        refreshTrigger++
    }

    // 1. Real-time OS listener for background restriction / AppOps changes
    DisposableEffect(context) {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        val listener = AppOpsManager.OnOpChangedListener { _, packageName ->
            if (packageName == context.packageName) {
                batteryStatus = resolveBatteryOptimizationStatus(context)
                refreshTrigger++
            }
        }
        if (appOps != null) {
            runCatching {
                appOps.startWatchingMode("android:run_any_in_background", context.packageName, listener)
            }
        }
        onDispose {
            if (appOps != null) {
                runCatching { appOps.stopWatchingMode(listener) }
            }
        }
    }

    // 2. Lifecycle & window-focus triggers immediately upon returning from Phone Battery Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START) {
                batteryStatus = resolveBatteryOptimizationStatus(context)
                refreshTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            batteryStatus = resolveBatteryOptimizationStatus(context)
            refreshTrigger++
        }
    }

    // 3. Fast 100ms watcher for up to 6s to catch delayed PowerManager / MIUI DeviceIdle commits
    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) {
            val initial = batteryStatus
            repeat(60) {
                if (!isActive) return@LaunchedEffect
                delay(100L)
                val latest = resolveBatteryOptimizationStatus(context)
                if (latest != batteryStatus) {
                    batteryStatus = latest
                }
                if (latest != initial && it >= 5) {
                    return@LaunchedEffect
                }
            }
        }
    }

    SettingActionRow(
        title = "Battery Optimization",
        subtext = "Prevent background playback interruptions",
        trailingValue = batteryStatus,
        showDivider = showDivider,
        onClick = {
            openAppBatteryUsageSettings(context, settingsLauncher)
        }
    )
}

private fun resolveBatteryOptimizationStatus(context: Context): String {
    val pkg = context.packageName
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    if (pm?.isIgnoringBatteryOptimizations(pkg) == true) {
        return "Unrestricted"
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am?.isBackgroundRestricted == true) {
            return "Restricted"
        }
    }

    val isAppOpsRestricted = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return@runCatching false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow("android:run_any_in_background", Process.myUid(), pkg)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow("android:run_any_in_background", Process.myUid(), pkg)
        }
        mode == AppOpsManager.MODE_IGNORED || mode == AppOpsManager.MODE_ERRORED
    }.getOrDefault(false)

    return if (isAppOpsRestricted) "Restricted" else "Optimized"
}

private fun openAppBatteryUsageSettings(
    context: Context,
    launcher: ActivityResultLauncher<Intent>
) {
    val pkg = context.packageName
    val appLabel = runCatching {
        context.applicationInfo.loadLabel(context.packageManager).toString()
    }.getOrDefault("Yazho")

    val candidateIntents = listOf(
        // 1. Android 12+ direct App Battery Usage screen (allows switching Unrestricted / Optimized / Restricted both ways)
        Intent("android.settings.APP_BATTERY_SETTINGS").apply {
            data = Uri.fromParts("package", pkg, null)
        },
        // 2. Xiaomi / MIUI / HyperOS direct Battery Saver screen for this app
        Intent().apply {
            component = ComponentName(
                "com.miui.powerkeeper",
                "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
            )
            putExtra("package_name", pkg)
            putExtra("package_label", appLabel)
        },
        // 3. Standard App Info screen fallback
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", pkg, null)
        },
        // 4. System-wide Battery Optimization list fallback
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    )

    for (intent in candidateIntents) {
        val launched = runCatching {
            launcher.launch(intent)
            true
        }.getOrDefault(false)
        if (launched) return
    }
}

private fun formatTreeFolderLabel(treeUriString: String): String = try {
    val docId = DocumentsContract.getTreeDocumentId(Uri.parse(treeUriString))
    docId.substringAfter(':', docId).ifBlank { "Internal Storage" }
} catch (_: Exception) {
    treeUriString
}

private fun formatCountdown(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}