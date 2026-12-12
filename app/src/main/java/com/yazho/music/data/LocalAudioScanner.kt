package com.yazho.music.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.yazho.music.data.db.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalAudioScanner(private val context: Context) {
    companion object {
        private val SUPPORTED_EXTENSIONS = setOf(
            "m4a", "alac", "flac", "wav", "aac", "ogg", "oga", "opus", "mp3", "m4b", "aiff", "aif"
        )
        private val ALBUM_ART_BASE_URI = Uri.parse("content://media/external/audio/albumart")
    }

    suspend fun scanLocalAudio(
        selectedFolderTreeUris: Set<String> = emptySet()
    ): List<TrackEntity> = withContext(Dispatchers.IO) {
        val allowedPrefixes = selectedFolderTreeUris
            .mapNotNull { extractRelativeFolderPrefix(it) }
            .filter { it.isNotBlank() }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.ALBUM_ARTIST)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 10000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        val results = ArrayList<TrackEntity>()

        try {
            context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val displayNameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val albumArtistCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)

                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(displayNameCol).orEmpty()
                    val ext = displayName.substringAfterLast('.', "").lowercase()
                    val mime = cursor.getString(mimeCol).orEmpty().lowercase()

                    if (ext.isNotEmpty() && ext !in SUPPORTED_EXTENSIONS && !mime.startsWith("audio/")) {
                        continue
                    }

                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                    val dataPath = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    val pathForFilter = relPath.ifBlank { dataPath }

                    if (allowedPrefixes.isNotEmpty()) {
                        val normalizedPath = pathForFilter.replace('\\', '/').trimStart('/').lowercase()
                        val matchesFolder = allowedPrefixes.any { prefix ->
                            normalizedPath.contains(prefix.lowercase())
                        }
                        if (!matchesFolder) continue
                    }

                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val albumId = cursor.getLong(albumIdCol)
                    val artworkUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(ALBUM_ART_BASE_URI, albumId).toString()
                    } else null

                    val rawTitle = cursor.getString(titleCol).orEmpty().trim()
                    val title = rawTitle.ifBlank {
                        displayName.substringBeforeLast('.').ifBlank { "Unknown Track" }
                    }
                    val rawArtist = cursor.getString(artistCol).orEmpty().trim()
                    val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbumArtist = if (albumArtistCol >= 0) cursor.getString(albumArtistCol).orEmpty().trim() else ""
                    val albumArtist = if (rawAlbumArtist.isBlank() || rawAlbumArtist == "<unknown>") artist else rawAlbumArtist
                    val rawAlbum = cursor.getString(albumCol).orEmpty().trim()
                    val albumName = if (rawAlbum.isBlank() || rawAlbum == "<unknown>") "Unknown Album" else rawAlbum

                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val rawTrack = cursor.getInt(trackCol).coerceAtLeast(0)
                    val discNumber = if (rawTrack >= 1000) rawTrack / 1000 else 1
                    val trackNumber = if (rawTrack >= 1000) rawTrack % 1000 else rawTrack
                    val year = cursor.getInt(yearCol).coerceAtLeast(0)
                    val dateAdded = cursor.getLong(dateCol).coerceAtLeast(0L)

                    val folder = if (relPath.isNotBlank()) {
                        relPath.trimEnd('/').substringAfterLast('/').ifBlank { "Internal Storage" }
                    } else {
                        dataPath.substringBeforeLast('/', "").substringAfterLast('/').ifBlank { "Internal Storage" }
                    }

                    results.add(
                        TrackEntity(
                            trackId = "local:$id",
                            localFileUri = contentUri.toString(),
                            title = title,
                            artistName = artist,
                            albumArtist = albumArtist,
                            albumId = if (albumId > 0L) "local_album:$albumId" else null,
                            albumName = albumName,
                            artworkUri = artworkUri,
                            durationMs = durationMs,
                            trackNumber = trackNumber,
                            discNumber = discNumber,
                            releaseYear = year,
                            folder = folder,
                            filePath = dataPath,
                            codec = detectCodecLabel(mime, ext),
                            dateAdded = dateAdded
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: Exception) {
            return@withContext emptyList()
        }

        results.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    }

    private fun detectCodecLabel(mime: String, ext: String): String = when {
        ext == "flac" || mime.contains("flac") -> "FLAC"
        ext == "alac" || mime.contains("alac") -> "ALAC"
        ext == "m4a" -> if (mime.contains("alac")) "ALAC" else "AAC"
        ext == "wav" || mime.contains("wav") -> "WAV"
        ext == "aiff" || ext == "aif" -> "AIFF"
        ext == "opus" || mime.contains("opus") -> "OPUS"
        ext == "ogg" || ext == "oga" || mime.contains("ogg") -> "OGG"
        ext == "aac" || mime.contains("aac") -> "AAC"
        ext == "mp3" || mime.contains("mpeg") -> "MP3"
        else -> ext.uppercase().ifBlank { "AUDIO" }
    }

    private fun extractRelativeFolderPrefix(treeUriString: String): String? {
        return try {
            val uri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val relative = docId.substringAfter(':', "").trim('/')
            if (relative.isBlank()) null else "$relative/"
        } catch (_: Exception) {
            null
        }
    }
}