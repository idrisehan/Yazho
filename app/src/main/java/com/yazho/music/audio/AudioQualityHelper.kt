package com.yazho.music.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

data class ReplayGainMetadata(
    val gainDb: Float = 0f,
    val peakLinear: Float = 1f,
    val hasTag: Boolean = false
)

object AudioQualityHelper {
    val cache = ConcurrentHashMap<Long, String>()
    private val replayGainCache = ConcurrentHashMap<String, ReplayGainMetadata>()

    private val RG_GAIN_REGEX = Regex(
        "(?:REPLAYGAIN_TRACK_GAIN|REPLAYGAIN_ALBUM_GAIN|R128_TRACK_GAIN)\\s*[=:\\u0000]\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*(?:dB)?",
        RegexOption.IGNORE_CASE
    )
    private val RG_PEAK_REGEX = Regex(
        "(?:REPLAYGAIN_TRACK_PEAK|REPLAYGAIN_ALBUM_PEAK)\\s*[=:\\u0000]\\s*(\\d+(?:\\.\\d+)?)",
        RegexOption.IGNORE_CASE
    )

    fun extractReplayGain(context: Context, uriString: String): ReplayGainMetadata {
        replayGainCache[uriString]?.let { return it }
        val parsed = runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                // Inspect first 64 KB (covers Vorbis comments, ID3v2 headers, and M4A atoms)
                val buffer = ByteArray(65_536)
                val read = stream.read(buffer)
                if (read <= 0) return@use ReplayGainMetadata()
                val headerText = String(buffer, 0, read, StandardCharsets.ISO_8859_1)

                val gainMatch = RG_GAIN_REGEX.find(headerText)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                val peakMatch = RG_PEAK_REGEX.find(headerText)?.groupValues?.getOrNull(1)?.toFloatOrNull()

                if (gainMatch != null) {
                    val isR128 = headerText.contains("R128_TRACK_GAIN", ignoreCase = true) &&
                            !headerText.contains("REPLAYGAIN_TRACK_GAIN", ignoreCase = true)
                    // R128 gain is stored as Q7.8 fixed point (-23 LUFS ref -> +5 dB offset to -18 LUFS)
                    val normalizedGain = if (isR128 && kotlin.math.abs(gainMatch) > 40f) {
                        (gainMatch / 256f) + 5f
                    } else {
                        gainMatch
                    }.coerceIn(-18f, 18f)

                    val safePeak = (peakMatch ?: 1f).coerceIn(0.05f, 2f)
                    ReplayGainMetadata(gainDb = normalizedGain, peakLinear = safePeak, hasTag = true)
                } else {
                    ReplayGainMetadata()
                }
            } ?: ReplayGainMetadata()
        }.getOrDefault(ReplayGainMetadata())

        replayGainCache[uriString] = parsed
        return parsed
    }

    fun getAudioQuality(context: Context, songId: Long, uri: Uri, durationMs: Long): String {
        cache[songId]?.let { return it }

        var formatLabel = ""
        var bitrateKbps = 0
        var sampleRateHz = 0
        var bitDepth = 0

        try {
            val extractor = MediaExtractor()
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    formatLabel = AudioFormatBadgeFormatter.normalizeCodec(mime)
                    if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRateHz = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (trackFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        bitrateKbps = trackFormat.getInteger(MediaFormat.KEY_BIT_RATE) / 1000
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && trackFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        bitDepth = when (trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                            AudioFormat.ENCODING_PCM_16BIT -> 16
                            AudioFormat.ENCODING_PCM_FLOAT -> 32
                            21 -> 24
                            22 -> 32
                            else -> 0
                        }
                    }
                    break
                }
            }
            extractor.release()
        } catch (_: Exception) {}

        if (bitrateKbps == 0 || formatLabel.isBlank()) {
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                if (bitrateKbps == 0) {
                    bitrateKbps = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0) / 1000
                }
                if (formatLabel.isBlank()) {
                    val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
                    if (mime.contains("/")) formatLabel = AudioFormatBadgeFormatter.normalizeCodec(mime)
                }
                retriever.release()
            } catch (_: Exception) {}
        }

        if (bitrateKbps == 0 || formatLabel.isBlank()) {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0).orEmpty()
                        val sizeBytes = cursor.getLong(1)
                        if (formatLabel.isBlank() && name.contains(".")) {
                            formatLabel = AudioFormatBadgeFormatter.normalizeCodec(name.substringAfterLast("."))
                        }
                        if (bitrateKbps == 0 && sizeBytes > 0 && durationMs > 0) {
                            bitrateKbps = ((sizeBytes * 8L) / durationMs).toInt()
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        val headerSpec = readExactHeaderSpec(context, uri)
        if (headerSpec.first.isNotBlank() && (formatLabel.isBlank() || formatLabel == "AUDIO")) {
            formatLabel = headerSpec.first
        }
        if (headerSpec.second > 0) {
            bitDepth = headerSpec.second
        }
        if (sampleRateHz == 0 && headerSpec.third > 0) {
            sampleRateHz = headerSpec.third
        }
        if (bitDepth == 0 && formatLabel.isNotBlank() && formatLabel != "DSD") {
            bitDepth = 16
        }

        val parts = mutableListOf<String>()
        if (formatLabel.isNotBlank()) parts.add(formatLabel)
        if (formatLabel == "DSD") {
            parts.add("1-bit")
        } else if (bitDepth > 0) {
            parts.add("$bitDepth-bit")
        }
        if (bitrateKbps > 0) parts.add("$bitrateKbps kbps")
        if (sampleRateHz > 0) {
            parts.add(AudioFormatBadgeFormatter.formatSampleRateKhz(sampleRateHz))
        }

        val result = parts.joinToString(" • ")
        if (result.isNotBlank()) cache[songId] = result
        return result
    }

    /** Returns Triple(codec, bitDepth, sampleRateHz) parsed directly from container headers. */
    fun readExactHeaderSpec(context: Context, uri: Uri): Triple<String, Int, Int> {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(128)
                val read = stream.read(header)
                if (read < 22) return@use Triple("", 0, 0)

                // 1. Native FLAC STREAMINFO
                if (header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                    header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
                ) {
                    val sampleRate = ((header[18].toInt() and 0xFF) shl 12) or
                            ((header[19].toInt() and 0xFF) shl 4) or
                            ((header[20].toInt() and 0xF0) ushr 4)
                    val bpsMinus1 = ((header[20].toInt() and 0x01) shl 4) or ((header[21].toInt() and 0xF0) ushr 4)
                    return@use Triple("FLAC", bpsMinus1 + 1, sampleRate)
                }

                // 2. RIFF / WAVE PCM
                if (read >= 36 &&
                    header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                    header[8] == 'W'.code.toByte() && header[9] == 'A'.code.toByte() &&
                    header[10] == 'V'.code.toByte() && header[11] == 'E'.code.toByte()
                ) {
                    val sampleRate = (header[24].toInt() and 0xFF) or
                            ((header[25].toInt() and 0xFF) shl 8) or
                            ((header[26].toInt() and 0xFF) shl 16) or
                            ((header[27].toInt() and 0xFF) shl 24)
                    val bits = (header[34].toInt() and 0xFF) or ((header[35].toInt() and 0xFF) shl 8)
                    return@use Triple("WAV", bits, sampleRate)
                }

                // 3. FORM / AIFF
                if (read >= 30 &&
                    header[0] == 'F'.code.toByte() && header[1] == 'O'.code.toByte() &&
                    header[2] == 'R'.code.toByte() && header[3] == 'M'.code.toByte() &&
                    header[8] == 'A'.code.toByte() && header[9] == 'I'.code.toByte() &&
                    header[10] == 'F'.code.toByte()
                ) {
                    val bits = ((header[26].toInt() and 0xFF) shl 8) or (header[27].toInt() and 0xFF)
                    return@use Triple("AIFF", bits, 0)
                }

                // 4. Sony DSF (DSD Stream File)
                if (read >= 64 &&
                    header[0] == 'D'.code.toByte() && header[1] == 'S'.code.toByte() &&
                    header[2] == 'D'.code.toByte() && header[3] == ' '.code.toByte()
                ) {
                    val sampleRate = (header[56].toInt() and 0xFF) or
                            ((header[57].toInt() and 0xFF) shl 8) or
                            ((header[58].toInt() and 0xFF) shl 16) or
                            ((header[59].toInt() and 0xFF) shl 24)
                    return@use Triple("DSD", 1, sampleRate)
                }

                // 5. Monkey's Audio (MAC )
                if (header[0] == 'M'.code.toByte() && header[1] == 'A'.code.toByte() &&
                    header[2] == 'C'.code.toByte() && header[3] == ' '.code.toByte()
                ) {
                    return@use Triple("APE", 16, 44_100)
                }

                // 6. WavPack (wvpk)
                if (header[0] == 'w'.code.toByte() && header[1] == 'v'.code.toByte() &&
                    header[2] == 'p'.code.toByte() && header[3] == 'k'.code.toByte()
                ) {
                    return@use Triple("WV", 16, 44_100)
                }

                Triple("", 0, 0)
            } ?: Triple("", 0, 0)
        } catch (_: Exception) {
            Triple("", 0, 0)
        }
    }
}