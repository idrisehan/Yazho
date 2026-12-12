package com.yazho.music.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface YazhoDao {

    // --- Tracks ---

    @Upsert
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Upsert
    suspend fun upsertTrack(track: TrackEntity)

    @Query("SELECT * FROM tracks WHERE track_id = :trackId LIMIT 1")
    suspend fun getTrackById(trackId: String): TrackEntity?

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracksOnce(): List<TrackEntity>

    @Query("DELETE FROM tracks WHERE track_id IN (:trackIds)")
    suspend fun deleteTracksByIds(trackIds: List<String>)

    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE is_liked = 1 ORDER BY last_played_at DESC, title COLLATE NOCASE ASC")
    fun observeLikedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE last_played_at > 0 ORDER BY last_played_at DESC LIMIT 20")
    fun observeRecentTracks(): Flow<List<TrackEntity>>

    @Query("UPDATE tracks SET is_liked = :isLiked WHERE track_id = :trackId")
    suspend fun updateLikeStatus(trackId: String, isLiked: Boolean)

    @Query("UPDATE tracks SET play_count = play_count + 1, last_played_at = :playedAt WHERE track_id = :trackId")
    suspend fun recordPlay(trackId: String, playedAt: Long = System.currentTimeMillis())

    // --- Playlists ---

    @Upsert
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Query("SELECT * FROM playlists ORDER BY is_pinned_to_home DESC, created_at DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("DELETE FROM playlists WHERE playlist_id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrackToPlaylist(crossRef: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :playlistId AND track_id = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String)

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.track_id = pt.track_id
        WHERE pt.playlist_id = :playlistId
        ORDER BY pt.position_index ASC
        """
    )
    fun observePlaylistTracks(playlistId: String): Flow<List<TrackEntity>>

    // --- Synced Lyrics ---

    @Upsert
    suspend fun upsertLyrics(lyrics: SyncedLyricsEntity)

    @Query("SELECT * FROM synced_lyrics WHERE track_id = :trackId LIMIT 1")
    fun observeLyrics(trackId: String): Flow<SyncedLyricsEntity?>

    @Query("UPDATE synced_lyrics SET offset_ms = :offsetMs WHERE track_id = :trackId")
    suspend fun updateLyricsOffset(trackId: String, offsetMs: Long)
}