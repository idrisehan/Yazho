package com.yazho.music.audio

import androidx.compose.runtime.Immutable

@Immutable
data class PlaybackDiagnostics(
    val sourcePipeline: String = "Local Device Storage",
    val codec: String = "AUDIO",
    val container: String = "Local File",
    val bitDepth: Int = 16,
    val sampleRateHz: Int = 44_100,
    val bitrateKbps: Int = 0,
    val outputDeviceName: String = "Phone Speaker",
    val outputType: String = "Built-in Speaker",
    val outputPipeline: String = "32-bit Float PCM",
    val bluetoothCodecLabel: String = "",
    val bluetoothCodecDetail: String = "",
    val replayGainLabel: String = "Off",
    val dspSummary: String = "Direct Bypass",
    val resolvedTitle: String = "",
    val resolvedArtist: String = "",
    val resolvedAlbum: String = "",
    val durationMs: Long = 0L,
    val bufferStatus: String = "Local File (Instant)"
) {
    fun formattedQualityLine(): String = AudioFormatBadgeFormatter.formatBadge(
        rawCodec = codec,
        bitDepth = bitDepth,
        sampleRateHz = sampleRateHz,
        bitrateKbps = bitrateKbps
    )
}