package com.yazho.music.data.lyrics

import android.content.Context
import android.net.Uri
import com.yazho.music.data.db.YazhoDao
import com.yazho.music.data.db.LyricsSource
import com.yazho.music.data.db.SyncedLyricsEntity
import com.yazho.music.data.db.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset

class LyricsRepository(
    private val context: Context,
    private val dao: YazhoDao
) {
    suspend fun resolveLyrics(
        track: TrackEntity,
        allowOnlineLookup: Boolean = true
    ): SyncedLyricsEntity? = withContext(Dispatchers.IO) {
        // Tier 1: Room cache
        val existing = dao.observeLyrics(track.trackId).firstOrNull()
        if (existing != null && (existing.lrcContent.isNotBlank() || existing.isInstrumental)) {
            return@withContext existing
        }

        // Tier 2: Embedded audio tags (ID3 USLT / Vorbis / MP4)
        val embedded = extractEmbeddedLyrics(Uri.parse(track.localFileUri))
        if (embedded.isNotBlank()) {
            val entity = SyncedLyricsEntity(
                trackId = track.trackId,
                lrcContent = embedded,
                source = LyricsSource.EMBEDDED,
                offsetMs = 0L,
                isInstrumental = false
            )
            saveLyricsSafely(track, entity)
            return@withContext entity
        }

        // Tier 3: Local sidecar .lrc file next to the audio file
        val sidecar = readLocalSidecarLrc(track)
        if (!sidecar.isNullOrBlank()) {
            val entity = SyncedLyricsEntity(
                trackId = track.trackId,
                lrcContent = sidecar,
                source = LyricsSource.LOCAL_FILE,
                offsetMs = 0L,
                isInstrumental = false
            )
            saveLyricsSafely(track, entity)
            return@withContext entity
        }

        // Tier 4: Optional online LRCLIB / Lyrics.ovh lookup
        if (!allowOnlineLookup) return@withContext null

        val result = LrclibClient.fetchLyrics(track) ?: return@withContext null
        if (result.content.isNotBlank() || result.isInstrumental) {
            val entity = SyncedLyricsEntity(
                trackId = track.trackId,
                lrcContent = result.content,
                source = LyricsSource.CLOUD_CACHED,
                offsetMs = 0L,
                isInstrumental = result.isInstrumental
            )
            saveLyricsSafely(track, entity)
            return@withContext entity
        }
        null
    }

    private suspend fun saveLyricsSafely(track: TrackEntity, entity: SyncedLyricsEntity) {
        if (dao.getTrackById(track.trackId) == null) {
            dao.upsertTrack(track)
        }
        dao.upsertLyrics(entity)
    }

    private fun readLocalSidecarLrc(track: TrackEntity): String? {
        val rawPath = track.filePath.takeIf { it.isNotBlank() } ?: return null
        val audioFile = File(rawPath.removePrefix("file://"))
        if (!audioFile.exists()) return null

        val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
        if (!lrcFile.exists() || !lrcFile.canRead()) return null
        return runCatching { lrcFile.readText(Charsets.UTF_8).takeIf { it.isNotBlank() } }.getOrNull()
    }

    private fun extractEmbeddedLyrics(uri: Uri): String {
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val maxRead = 512 * 1024
                val bytes = ByteArray(maxRead)
                val read = stream.read(bytes)
                if (read > 0) {
                    val data = if (read < maxRead) bytes.copyOf(read) else bytes
                    return (parseId3Uslt(data) ?: parseVorbisLyrics(data) ?: parseMp4Lyrics(data) ?: "").trim()
                }
            }
        } catch (_: Exception) {}
        return ""
    }

    private fun parseId3Uslt(data: ByteArray): String? {
        val marker = byteArrayOf('U'.code.toByte(), 'S'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte())
        val idx = indexOfBytes(data, marker)
        if (idx == -1 || idx + 14 >= data.size) return null
        val size = ((data[idx + 4].toInt() and 0xFF) shl 24) or
                ((data[idx + 5].toInt() and 0xFF) shl 16) or
                ((data[idx + 6].toInt() and 0xFF) shl 8) or
                (data[idx + 7].toInt() and 0xFF)
        if (size <= 4 || idx + 10 + size > data.size) return null
        val encoding = data[idx + 10].toInt() and 0xFF
        var textStart = idx + 14
        val frameEnd = (idx + 10 + size).coerceAtMost(data.size)
        if (encoding == 1 || encoding == 2) {
            while (textStart + 1 < frameEnd && !(data[textStart] == 0.toByte() && data[textStart + 1] == 0.toByte())) textStart += 2
            textStart += 2
        } else {
            while (textStart < frameEnd && data[textStart] != 0.toByte()) textStart++
            textStart++
        }
        if (textStart >= frameEnd) return null
        val charset = when (encoding) {
            1 -> Charset.forName("UTF-16")
            2 -> Charset.forName("UTF-16BE")
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(data, textStart, frameEnd - textStart, charset).trim('\u0000', ' ', '\n', '\r')
    }

    private fun parseVorbisLyrics(data: ByteArray): String? {
        val ascii = String(data, Charsets.ISO_8859_1)
        val match = Regex("(?i)(UNSYNCEDLYRICS|LYRICS)=").find(ascii) ?: return null
        val start = match.range.last + 1
        if (start >= data.size) return null
        var end = start
        while (end < data.size && (data[end].toInt() and 0xFF) >= 0x09) end++
        return String(data, start, end - start, Charsets.UTF_8).trim()
    }

    private fun parseMp4Lyrics(data: ByteArray): String? {
        val marker = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())
        val idx = indexOfBytes(data, marker)
        if (idx == -1 || idx + 20 >= data.size) return null
        val dataMarker = byteArrayOf('d'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte())
        val dataIdx = indexOfBytes(data, dataMarker, idx)
        if (dataIdx == -1 || dataIdx + 12 >= data.size) return null
        val atomSize = ((data[dataIdx - 4].toInt() and 0xFF) shl 24) or
                ((data[dataIdx - 3].toInt() and 0xFF) shl 16) or
                ((data[dataIdx - 2].toInt() and 0xFF) shl 8) or
                (data[dataIdx - 1].toInt() and 0xFF)
        val textStart = dataIdx + 12
        val textLen = (atomSize - 16).coerceAtMost(data.size - textStart)
        if (textLen <= 0) return null
        return String(data, textStart, textLen, Charsets.UTF_8).trim()
    }

    private fun indexOfBytes(data: ByteArray, pattern: ByteArray, startIndex: Int = 0): Int {
        outer@ for (i in startIndex..(data.size - pattern.size)) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }
}