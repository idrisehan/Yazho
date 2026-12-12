package com.yazho.music.audio

import com.yazho.music.data.db.TrackEntity
import java.util.Locale

object AudioFormatBadgeFormatter {

    private val LOSSLESS_CODECS = setOf("FLAC", "ALAC", "WAV", "AIFF", "PCM", "DSD", "APE", "WV", "TRUEHD")
    private val KBPS_REGEX = Regex("(\\d{2,5})\\s*kbps", RegexOption.IGNORE_CASE)
    private val BIT_DEPTH_REGEX = Regex("(1|16|24|32)\\s*-?\\s*BIT", RegexOption.IGNORE_CASE)
    private val KHZ_REGEX = Regex("(\\d{2,4}(?:\\.\\d)?)\\s*kHz", RegexOption.IGNORE_CASE)

    fun formatBadge(
        rawCodec: String?,
        bitDepth: Int = 0,
        sampleRateHz: Int = 0,
        bitrateKbps: Int = 0
    ): String {
        val codec = normalizeCodec(rawCodec)
        val parsedKbps = bitrateKbps.takeIf { it > 0 }
            ?: extractKbpsFromText(rawCodec)
            ?: defaultKbpsForLossy(codec)

        if (codec == "DSD") {
            val rateLabel = when {
                sampleRateHz >= 11_289_600 -> "DSD256 • 11.2 MHz"
                sampleRateHz >= 5_644_800 -> "DSD128 • 5.6 MHz"
                sampleRateHz >= 2_822_400 -> "DSD64 • 2.8 MHz"
                sampleRateHz > 0 -> formatSampleRateKhz(sampleRateHz)
                else -> "1-BIT / 2.8 MHz"
            }
            return if (parsedKbps > 0) "DSD • $rateLabel • $parsedKbps kbps" else "DSD • $rateLabel"
        }

        if (codec in LOSSLESS_CODECS) {
            val resolvedBitDepth = bitDepth.takeIf { it > 0 }
                ?: extractBitDepthFromText(rawCodec)
                ?: 16
            val resolvedSampleRateHz = sampleRateHz.takeIf { it > 0 }
                ?: extractSampleRateHzFromText(rawCodec)
                ?: 44_100

            val sampleRateLabel = formatSampleRateKhz(resolvedSampleRateHz)
            val bitSamplePart = "$resolvedBitDepth-BIT / $sampleRateLabel"
            return if (parsedKbps > 0) "$codec • $bitSamplePart • $parsedKbps kbps" else "$codec • $bitSamplePart"
        }

        return if (parsedKbps > 0) "$codec • $parsedKbps kbps" else codec
    }

    fun formatFromTrack(
        track: TrackEntity?,
        liveCodec: String? = null,
        liveBitrateBps: Int = 0,
        liveSampleRateHz: Int = 0,
        liveBitDepth: Int = 0
    ): String {
        if (track == null && liveCodec.isNullOrBlank()) return "AUDIO"

        val mergedCodec = liveCodec?.takeIf { it.isNotBlank() } ?: track?.codec
        val liveKbps = if (liveBitrateBps > 0) (liveBitrateBps / 1000).coerceAtLeast(1) else 0
        val resolvedSampleRate = liveSampleRateHz.takeIf { it > 0 } ?: (track?.sampleRate ?: 0)
        val resolvedBitDepth = liveBitDepth.takeIf { it > 0 } ?: (track?.bitDepth ?: 0)

        return formatBadge(
            rawCodec = mergedCodec,
            bitDepth = resolvedBitDepth,
            sampleRateHz = resolvedSampleRate,
            bitrateKbps = liveKbps
        )
    }

    fun normalizeCodec(rawCodec: String?): String {
        val upper = rawCodec.orEmpty().uppercase(Locale.US)
        return when {
            upper.contains("FLAC") -> "FLAC"
            upper.contains("ALAC") -> "ALAC"
            upper.contains("DSD") || upper.contains("DSF") || upper.contains("DFF") -> "DSD"
            upper.contains("APE") || upper.contains("MONKEY") -> "APE"
            upper.contains("WAVPACK") || upper == "WV" || upper.contains(".WV") -> "WV"
            upper.contains("TRUEHD") -> "TRUEHD"
            upper.contains("AIFF") || upper.contains("AIF") -> "AIFF"
            upper.contains("WAV") || upper.contains("PCM") || upper.contains("RAW") -> "WAV"
            upper.contains("OPUS") || upper.contains("WEBM") -> "OPUS"
            upper.contains("EAC3") || upper.contains("E-AC3") || upper.contains("EC-3") -> "EAC3"
            upper.contains("AC3") || upper.contains("AC-3") -> "AC3"
            upper.contains("DTS") || upper.contains("DCA") -> "DTS"
            upper.contains("AAC") || upper.contains("MP4A") || upper.contains("M4A") -> "AAC"
            upper.contains("MP3") || upper.contains("MPEG") -> "MP3"
            upper.contains("VORBIS") || upper.contains("OGG") -> "OGG"
            upper.contains("WMA") -> "WMA"
            else -> upper.ifBlank { "AUDIO" }
        }
    }

    fun formatSampleRateKhz(sampleRateHz: Int): String {
        if (sampleRateHz >= 1_000_000) {
            val mhz = sampleRateHz / 1_000_000.0
            return String.format(Locale.US, "%.1f MHz", mhz)
        }
        val khz = sampleRateHz / 1000.0
        return if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz)
    }

    fun isLossless(rawCodec: String?): Boolean {
        val normalized = normalizeCodec(rawCodec)
        val upper = rawCodec.orEmpty().uppercase(Locale.US)
        return normalized in LOSSLESS_CODECS ||
                upper.contains("LOSSLESS") ||
                upper.contains("HI-RES")
    }

    private fun extractKbpsFromText(text: String?): Int? =
        text?.let { KBPS_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { v -> v > 0 } }

    private fun extractBitDepthFromText(text: String?): Int? =
        text?.let { BIT_DEPTH_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }

    private fun extractSampleRateHzFromText(text: String?): Int? {
        val khz = text?.let { KHZ_REGEX.find(it)?.groupValues?.getOrNull(1)?.toDoubleOrNull() } ?: return null
        return (khz * 1000.0).toInt()
    }

    private fun defaultKbpsForLossy(codec: String): Int = when (codec) {
        "OPUS" -> 160
        "AAC" -> 256
        "MP3" -> 320
        "OGG" -> 192
        "EAC3" -> 640
        "AC3" -> 448
        "DTS" -> 1509
        else -> 0
    }
}