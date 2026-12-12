package com.yazho.music.data

import android.content.Context
import com.yazho.music.data.db.TrackEntity
import org.json.JSONArray
import org.json.JSONObject

data class SavedPlaybackState(
    val lastTrack: TrackEntity,
    val queue: List<TrackEntity>,
    val positionMs: Long
)

class PlaybackStateStore(context: Context) {
    companion object {
        private const val PREFS_NAME = "Yazho_playback_state_prefs"
        private const val KEY_LAST_TRACK = "last_track_json"
        private const val KEY_QUEUE = "last_queue_json"
        private const val KEY_POSITION_MS = "last_position_ms"
        private const val MAX_SAVED_QUEUE = 25
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveState(
        track: TrackEntity,
        queue: List<TrackEntity> = emptyList(),
        positionMs: Long = 0L
    ) {
        val queueArray = JSONArray()
        queue.take(MAX_SAVED_QUEUE).forEach { item ->
            queueArray.put(trackToJson(item))
        }

        prefs.edit()
            .putString(KEY_LAST_TRACK, trackToJson(track).toString())
            .putString(KEY_QUEUE, queueArray.toString())
            .putLong(KEY_POSITION_MS, positionMs.coerceAtLeast(0L))
            .apply()
    }

    fun updatePosition(positionMs: Long) {
        if (!prefs.contains(KEY_LAST_TRACK)) return
        prefs.edit()
            .putLong(KEY_POSITION_MS, positionMs.coerceAtLeast(0L))
            .apply()
    }

    fun loadState(): SavedPlaybackState? {
        val rawTrack = prefs.getString(KEY_LAST_TRACK, null) ?: return null
        return try {
            val lastTrack = jsonToTrack(JSONObject(rawTrack)) ?: return null
            val rawQueue = prefs.getString(KEY_QUEUE, null)
            val queue = if (!rawQueue.isNullOrBlank()) {
                val arr = JSONArray(rawQueue)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { obj ->
                            jsonToTrack(obj)?.let { add(it) }
                        }
                    }
                }
            } else {
                emptyList()
            }
            val positionMs = prefs.getLong(KEY_POSITION_MS, 0L).coerceAtLeast(0L)
            SavedPlaybackState(lastTrack = lastTrack, queue = queue, positionMs = positionMs)
        } catch (_: Exception) {
            null
        }
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun trackToJson(track: TrackEntity): JSONObject = JSONObject().apply {
        put("trackId", track.trackId)
        put("localFileUri", track.localFileUri)
        put("title", track.title)
        put("artistName", track.artistName)
        put("albumArtist", track.albumArtist)
        put("albumId", track.albumId ?: JSONObject.NULL)
        put("albumName", track.albumName)
        put("artworkUri", track.artworkUri ?: JSONObject.NULL)
        put("durationMs", track.durationMs)
        put("trackNumber", track.trackNumber)
        put("discNumber", track.discNumber)
        put("releaseYear", track.releaseYear)
        put("folder", track.folder)
        put("filePath", track.filePath)
        put("composer", track.composer ?: JSONObject.NULL)
        put("lyricist", track.lyricist ?: JSONObject.NULL)
        put("codec", track.codec ?: JSONObject.NULL)
        put("sampleRate", track.sampleRate)
        put("bitDepth", track.bitDepth)
        put("dateAdded", track.dateAdded)
        put("isLiked", track.isLiked)
    }

    private fun jsonToTrack(obj: JSONObject): TrackEntity? {
        val trackId = obj.optString("trackId", "")
        val uri = obj.optString("localFileUri", "")
        val title = obj.optString("title", "")
        if (trackId.isBlank() || uri.isBlank() || title.isBlank()) return null

        fun optNullable(key: String): String? {
            if (obj.isNull(key)) return null
            return obj.optString(key, "").takeIf { it.isNotBlank() && it != "null" }
        }

        val artist = obj.optString("artistName", "Unknown Artist")
        return TrackEntity(
            trackId = trackId,
            localFileUri = uri,
            title = title,
            artistName = artist,
            albumArtist = obj.optString("albumArtist", artist),
            albumId = optNullable("albumId"),
            albumName = obj.optString("albumName", "Unknown Album"),
            artworkUri = optNullable("artworkUri"),
            durationMs = obj.optLong("durationMs", 0L),
            trackNumber = obj.optInt("trackNumber", 0),
            discNumber = obj.optInt("discNumber", 1),
            releaseYear = obj.optInt("releaseYear", 0),
            folder = obj.optString("folder", "Internal Storage"),
            filePath = obj.optString("filePath", ""),
            composer = optNullable("composer"),
            lyricist = optNullable("lyricist"),
            codec = optNullable("codec"),
            sampleRate = obj.optInt("sampleRate", 0),
            bitDepth = obj.optInt("bitDepth", 0),
            dateAdded = obj.optLong("dateAdded", 0L),
            isLiked = obj.optBoolean("isLiked", false)
        )
    }
}