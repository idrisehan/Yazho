package com.yazho.music.data.lyrics

import com.yazho.music.data.db.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

data class LrclibLyricsResult(
    val content: String,
    val isSynced: Boolean,
    val isInstrumental: Boolean
)

object LrclibClient {
    private const val BASE_URL = "https://lrclib.net/api"
    private const val USER_AGENT = "YazhoMusic/1.0 (Offline Music Player)"
    private const val DURATION_TOLERANCE_SEC = 12

    private val BRACKET_TAG_REGEX = Regex(
        "\\s*[\\(\\[](?:from\\s+[^\\)\\]]+|official[^\\)\\]]*|lyric[^\\)\\]]*|video[^\\)\\]]*|audio[^\\)\\]]*|feat\\.?[^\\)\\]]*|ft\\.?[^\\)\\]]*|full\\s+song[^\\)\\]]*|tamil|telugu|hindi|malayalam|4k|hd)[\\)\\]]",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_SUFFIX_REGEX = Regex(
        "\\s*[-|–—]\\s*(?:official|lyric|video|audio|full\\s+song|hd|4k).*$",
        RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{Nd}\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

    private val GENERIC_ALBUM_NAMES = setOf(
        "unknown album", "local audio", "music", "downloads", "download", "single"
    )

    suspend fun fetchLyrics(track: TrackEntity): LrclibLyricsResult? = withContext(Dispatchers.IO) {
        val cleanTitle = sanitizeTitle(track.title)
        val cleanArtist = sanitizeArtist(track.artistName)
        val cleanAlbum = sanitizeAlbum(track.albumName)
        if (cleanTitle.isBlank()) return@withContext null

        val durationSec = (track.durationMs / 1_000L).toInt()
        var bestFallback: LrclibLyricsResult? = null

        fun consider(candidate: LrclibLyricsResult?): LrclibLyricsResult? {
            if (candidate == null) return null
            if (candidate.isSynced) return candidate
            if (bestFallback == null || (bestFallback!!.isInstrumental && !candidate.isInstrumental)) {
                bestFallback = candidate
            }
            return null
        }

        if (cleanAlbum.isNotBlank()) {
            consider(fetchDirect(cleanTitle, cleanArtist, cleanAlbum, durationSec))?.let { return@withContext it }
        }
        consider(fetchDirect(cleanTitle, cleanArtist, "", durationSec))?.let { return@withContext it }
        if (cleanArtist.isNotBlank()) {
            consider(fetchSearch(cleanTitle, cleanArtist, durationSec))?.let { return@withContext it }
        }
        consider(fetchSearch(cleanTitle, "", durationSec))?.let { return@withContext it }

        val broadQuery = if (cleanArtist.isNotBlank()) "$cleanTitle $cleanArtist" else cleanTitle
        consider(fetchBroadSearch(broadQuery, cleanTitle, cleanArtist, durationSec))?.let { return@withContext it }

        if (bestFallback != null) return@withContext bestFallback

        // Final plain-text safety net via lyrics.ovh
        if (cleanArtist.isNotBlank()) {
            fetchLyricsOvh(cleanTitle, cleanArtist)?.let { plain ->
                return@withContext LrclibLyricsResult(content = plain, isSynced = false, isInstrumental = false)
            }
        }
        null
    }

    private fun fetchDirect(title: String, artist: String, album: String, durationSec: Int): LrclibLyricsResult? {
        if (artist.isBlank()) return null
        val url = buildString {
            append("$BASE_URL/get?track_name=${encode(title)}&artist_name=${encode(artist)}")
            if (album.isNotBlank()) append("&album_name=${encode(album)}")
            if (durationSec > 10) append("&duration=$durationSec")
        }
        val body = httpGet(url) ?: return null
        return runCatching {
            val obj = JSONObject(body)
            if (!isStrictMatch(obj, title, durationSec)) return null
            parseRecord(obj)
        }.getOrNull()
    }

    private fun fetchSearch(title: String, artist: String, durationSec: Int): LrclibLyricsResult? {
        val url = buildString {
            append("$BASE_URL/search?track_name=${encode(title)}")
            if (artist.isNotBlank()) append("&artist_name=${encode(artist)}")
        }
        return executeSearchRequest(url, title, artist, durationSec)
    }

    private fun fetchBroadSearch(query: String, expectedTitle: String, expectedArtist: String, durationSec: Int): LrclibLyricsResult? {
        return executeSearchRequest("$BASE_URL/search?q=${encode(query)}", expectedTitle, expectedArtist, durationSec)
    }

    private fun executeSearchRequest(
        url: String,
        expectedTitle: String,
        expectedArtist: String,
        durationSec: Int
    ): LrclibLyricsResult? {
        val body = httpGet(url) ?: return null
        return runCatching {
            val array = JSONArray(body)
            if (array.length() == 0) return null

            var bestResult: LrclibLyricsResult? = null
            var bestScore = Int.MIN_VALUE

            for (i in 0 until array.length().coerceAtMost(20)) {
                val obj = array.optJSONObject(i) ?: continue
                if (!isStrictMatch(obj, expectedTitle, durationSec)) continue
                val parsed = parseRecord(obj) ?: continue

                var score = 0
                if (parsed.isSynced) score += 500
                if (!parsed.isInstrumental) score += 20

                val itemDuration = obj.optDouble("duration", -1.0).toInt()
                if (durationSec > 10 && itemDuration > 0) {
                    val diff = abs(durationSec - itemDuration)
                    score += (DURATION_TOLERANCE_SEC - diff) * 10
                }

                val itemTrack = normalizeKey(sanitizeTitle(obj.optString("trackName", "")))
                if (itemTrack == normalizeKey(expectedTitle)) score += 40

                if (expectedArtist.isNotBlank()) {
                    val itemArtist = normalizeKey(obj.optString("artistName", ""))
                    val targetArtist = normalizeKey(expectedArtist)
                    if (itemArtist.contains(targetArtist) || targetArtist.contains(itemArtist)) {
                        score += 35
                    }
                }

                if (score > bestScore) {
                    bestScore = score
                    bestResult = parsed
                }
            }
            bestResult
        }.getOrNull()
    }

    private fun fetchLyricsOvh(cleanTitle: String, cleanArtist: String): String? {
        val encArtist = encode(cleanArtist).replace("+", "%20")
        val encTitle = encode(cleanTitle).replace("+", "%20")
        val body = httpGet("https://api.lyrics.ovh/v1/$encArtist/$encTitle") ?: return null
        val lyrics = runCatching { JSONObject(body).optString("lyrics", "").trim() }.getOrNull()
        return lyrics?.takeIf { it.length > 20 }
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun isStrictMatch(obj: JSONObject, expectedTitle: String, expectedDurationSec: Int): Boolean {
        val candidateTitle = normalizeKey(sanitizeTitle(obj.optString("trackName", "")))
        val targetTitle = normalizeKey(expectedTitle)
        if (candidateTitle.isBlank() || targetTitle.isBlank()) return false

        val titleMatches = candidateTitle == targetTitle ||
                candidateTitle.contains(targetTitle) ||
                targetTitle.contains(candidateTitle)
        if (!titleMatches) return false

        val itemDuration = obj.optDouble("duration", -1.0).toInt()
        if (expectedDurationSec > 10 && itemDuration > 0) {
            if (abs(expectedDurationSec - itemDuration) > DURATION_TOLERANCE_SEC) return false
        }
        return true
    }

    private fun parseRecord(obj: JSONObject): LrclibLyricsResult? {
        val instrumental = obj.optBoolean("instrumental", false)
        val synced = obj.optString("syncedLyrics", "").trim()
        val plain = obj.optString("plainLyrics", "").trim()

        return when {
            synced.isNotEmpty() && synced != "null" -> LrclibLyricsResult(synced, isSynced = true, isInstrumental = false)
            plain.isNotEmpty() && plain != "null" -> LrclibLyricsResult(plain, isSynced = false, isInstrumental = false)
            instrumental -> LrclibLyricsResult("", isSynced = false, isInstrumental = true)
            else -> null
        }
    }

    private fun sanitizeTitle(raw: String): String = raw
        .replace(BRACKET_TAG_REGEX, "")
        .replace(TRAILING_SUFFIX_REGEX, "")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

    private fun sanitizeArtist(raw: String): String {
        val clean = raw.split("~", ",", "&", "feat.", "ft.", " x ")
            .firstOrNull().orEmpty().removeSuffix(" - Topic").trim()
        return if (clean.equals("Unknown Artist", ignoreCase = true)) "" else clean
    }

    private fun sanitizeAlbum(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed.lowercase() in GENERIC_ALBUM_NAMES) "" else trimmed
    }

    private fun normalizeKey(raw: String): String = raw
        .lowercase()
        .replace(NON_ALNUM_REGEX, " ")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}