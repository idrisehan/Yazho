package com.yazho.music.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object LyricsSource {
    const val EMBEDDED = "EMBEDDED"
    const val LOCAL_FILE = "LOCAL_FILE"
    const val CLOUD_CACHED = "CLOUD_CACHED"
}

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["artist_name"]),
        Index(value = ["album_name"]),
        Index(value = ["folder"]),
        Index(value = ["is_liked"]),
        Index(value = ["last_played_at"])
    ]
)
data class TrackEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: String,

    @ColumnInfo(name = "local_file_uri")
    val localFileUri: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "artist_name")
    val artistName: String,

    @ColumnInfo(name = "album_artist")
    val albumArtist: String = artistName,

    @ColumnInfo(name = "album_id")
    val albumId: String? = null,

    @ColumnInfo(name = "album_name")
    val albumName: String = "Unknown Album",

    @ColumnInfo(name = "artwork_uri")
    val artworkUri: String? = null,

    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0L,

    @ColumnInfo(name = "track_number")
    val trackNumber: Int = 0,

    @ColumnInfo(name = "disc_number")
    val discNumber: Int = 1,

    @ColumnInfo(name = "release_year")
    val releaseYear: Int = 0,

    @ColumnInfo(name = "folder")
    val folder: String = "Internal Storage",

    @ColumnInfo(name = "file_path")
    val filePath: String = "",

    @ColumnInfo(name = "composer")
    val composer: String? = null,

    @ColumnInfo(name = "lyricist")
    val lyricist: String? = null,

    @ColumnInfo(name = "codec")
    val codec: String? = null,

    @ColumnInfo(name = "sample_rate")
    val sampleRate: Int = 0,

    @ColumnInfo(name = "bit_depth")
    val bitDepth: Int = 0,

    @ColumnInfo(name = "date_added")
    val dateAdded: Long = 0L,

    @ColumnInfo(name = "is_liked")
    val isLiked: Boolean = false,

    @ColumnInfo(name = "play_count")
    val playCount: Int = 0,

    @ColumnInfo(name = "last_played_at")
    val lastPlayedAt: Long = 0L
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey
    @ColumnInfo(name = "playlist_id")
    val playlistId: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description")
    val description: String? = null,

    @ColumnInfo(name = "cover_art_path")
    val coverArtPath: String? = null,

    @ColumnInfo(name = "is_pinned_to_home")
    val isPinnedToHome: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlist_id", "track_id"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["playlist_id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["track_id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["track_id"])]
)
data class PlaylistTrackEntity(
    @ColumnInfo(name = "playlist_id")
    val playlistId: String,

    @ColumnInfo(name = "track_id")
    val trackId: String,

    @ColumnInfo(name = "position_index")
    val positionIndex: Int,

    @ColumnInfo(name = "added_at")
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "synced_lyrics",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["track_id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SyncedLyricsEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: String,

    @ColumnInfo(name = "lrc_content")
    val lrcContent: String,

    @ColumnInfo(name = "source")
    val source: String = LyricsSource.EMBEDDED,

    @ColumnInfo(name = "offset_ms")
    val offsetMs: Long = 0L,

    @ColumnInfo(name = "is_instrumental")
    val isInstrumental: Boolean = false
)