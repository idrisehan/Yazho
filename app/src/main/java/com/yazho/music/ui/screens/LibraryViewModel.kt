package com.yazho.music.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yazho.music.AppContainer
import com.yazho.music.data.db.PlaylistEntity
import com.yazho.music.data.db.PlaylistTrackEntity
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.ui.components.isHiResTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

data class CollectionGroup(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUri: String?,
    val tracks: List<TrackEntity>
)

data class LibraryUiState(
    val allTracks: List<TrackEntity> = emptyList(),
    val likedTracks: List<TrackEntity> = emptyList(),
    val likedTrackIds: Set<String> = emptySet(),
    val recentTracks: List<TrackEntity> = emptyList(),
    val hiResTracks: List<TrackEntity> = emptyList(),
    val playlists: List<PlaylistEntity> = emptyList(),
    val albums: List<CollectionGroup> = emptyList(),
    val artists: List<CollectionGroup> = emptyList(),
    val folders: List<CollectionGroup> = emptyList(),
    val selectedPlaylist: PlaylistEntity? = null,
    val selectedPlaylistTracks: List<TrackEntity> = emptyList(),
    val isScanning: Boolean = false,
    val activeTrackId: String? = null,
    val isPlaying: Boolean = false
)

class LibraryViewModel(
    private val context: Context,
    private val container: AppContainer
) : ViewModel() {

    private val dao = container.dao
    private val scanner = container.localAudioScanner
    private val playerController = container.playerController
    private val appPreferences = container.appPreferences

    private val _isScanning = MutableStateFlow(false)
    private val _selectedPlaylist = MutableStateFlow<PlaylistEntity?>(null)
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val allTracksFlow = dao.observeTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val likedTracksFlow = dao.observeLikedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val recentTracksFlow = dao.observeRecentTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val playlistsFlow = dao.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val selectedPlaylistTracksFlow = _selectedPlaylist
        .flatMapLatest { pl -> if (pl == null) flowOf(emptyList()) else dao.observePlaylistTracks(pl.playlistId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(allTracksFlow, likedTracksFlow, recentTracksFlow, playlistsFlow) { a, l, r, p ->
            Quad(a, l, r, p)
        },
        combine(_selectedPlaylist, selectedPlaylistTracksFlow, _isScanning) { sp, spt, scan ->
            Triple(sp, spt, scan)
        },
        playerController.uiState.map { it.currentTrack?.trackId to it.isPlaying }.distinctUntilChanged()
    ) { (all, liked, recent, playlists), (selectedPl, selectedPlTracks, scanning), (activeId, playing) ->
        val albums = all.groupBy { it.albumName }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (album, list) ->
                val sorted = list.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                CollectionGroup(
                    id = "alb_$album",
                    title = album,
                    subtitle = "${sorted.firstOrNull()?.albumArtist ?: "Unknown"} • ${sorted.size} songs",
                    artworkUri = sorted.firstNotNullOfOrNull { it.artworkUri },
                    tracks = sorted
                )
            }

        val artists = all.groupBy { it.albumArtist }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (artist, list) ->
                val sorted = list.sortedWith(compareBy({ it.albumName.lowercase() }, { it.discNumber }, { it.trackNumber }))
                CollectionGroup(
                    id = "art_$artist",
                    title = artist,
                    subtitle = "${sorted.size} songs",
                    artworkUri = sorted.firstNotNullOfOrNull { it.artworkUri },
                    tracks = sorted
                )
            }

        val folders = all.groupBy { it.folder }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (folder, list) ->
                val sorted = list.sortedBy { it.title.lowercase() }
                CollectionGroup(
                    id = "fld_$folder",
                    title = folder,
                    subtitle = "${sorted.size} songs",
                    artworkUri = sorted.firstNotNullOfOrNull { it.artworkUri },
                    tracks = sorted
                )
            }

        LibraryUiState(
            allTracks = all,
            likedTracks = liked,
            likedTrackIds = liked.map { it.trackId }.toSet(),
            recentTracks = recent,
            hiResTracks = all.filter { it.isHiResTrack() },
            playlists = playlists,
            albums = albums,
            artists = artists,
            folders = folders,
            selectedPlaylist = selectedPl,
            selectedPlaylistTracks = selectedPlTracks,
            isScanning = scanning,
            activeTrackId = activeId,
            isPlaying = playing
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    init {
        viewModelScope.launch {
            appPreferences.localFolderUris.collect { folders ->
                scanLibrary(folders)
            }
        }
    }

    fun scanLibrary(folders: Set<String> = appPreferences.localFolderUris.value) {
        viewModelScope.launch(Dispatchers.IO) {
            _isScanning.value = true
            try {
                val scanned = scanner.scanLocalAudio(folders)
                val existingMap = dao.getAllTracksOnce().associateBy { it.trackId }

                val merged = scanned.map { fresh ->
                    val old = existingMap[fresh.trackId]
                    if (old != null) {
                        fresh.copy(
                            isLiked = old.isLiked,
                            playCount = old.playCount,
                            lastPlayedAt = old.lastPlayedAt,
                            sampleRate = if (old.sampleRate > 0) old.sampleRate else fresh.sampleRate,
                            bitDepth = if (old.bitDepth > 0) old.bitDepth else fresh.bitDepth
                        )
                    } else fresh
                }

                val scannedIds = merged.map { it.trackId }.toSet()
                val removedIds = existingMap.keys.filter { it !in scannedIds }
                if (removedIds.isNotEmpty()) dao.deleteTracksByIds(removedIds)
                if (merged.isNotEmpty()) dao.upsertTracks(merged)
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun onSearchQueryChange(q: String) {
        _searchQuery.value = q
    }

    fun playTrack(track: TrackEntity, queue: List<TrackEntity> = listOf(track)) {
        val list = queue.ifEmpty { listOf(track) }
        val index = list.indexOfFirst { it.trackId == track.trackId }.coerceAtLeast(0)
        playerController.playTracks(list, index)
    }

    fun shuffleAndPlay(tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
        playerController.playTracks(shuffled, 0)
    }

    fun playNext(track: TrackEntity) = playerController.playNext(track)
    fun addToQueue(track: TrackEntity) = playerController.addToQueue(track)

    fun toggleLike(track: TrackEntity) {
        viewModelScope.launch {
            val existing = dao.getTrackById(track.trackId)
            val nextLiked = !(existing?.isLiked ?: track.isLiked)
            dao.upsertTrack((existing ?: track).copy(isLiked = nextLiked))
            dao.updateLikeStatus(track.trackId, nextLiked)
            Toast.makeText(
                context,
                if (nextLiked) "Added to Favorites" else "Removed from Favorites",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun openPlaylist(playlist: PlaylistEntity?) {
        _selectedPlaylist.value = playlist
    }

    fun createPlaylist(name: String, pinToHome: Boolean = true) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            dao.upsertPlaylist(
                PlaylistEntity(
                    playlistId = UUID.randomUUID().toString(),
                    name = trimmed,
                    isPinnedToHome = pinToHome
                )
            )
        }
    }

    fun deletePlaylist(playlist: PlaylistEntity) {
        viewModelScope.launch {
            if (_selectedPlaylist.value?.playlistId == playlist.playlistId) {
                _selectedPlaylist.value = null
            }
            dao.deletePlaylist(playlist.playlistId)
            Toast.makeText(context, "Removed \"${playlist.name}\"", Toast.LENGTH_SHORT).show()
        }
    }

    fun togglePinPlaylist(playlist: PlaylistEntity) {
        viewModelScope.launch {
            dao.upsertPlaylist(playlist.copy(isPinnedToHome = !playlist.isPinnedToHome))
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: TrackEntity) {
        viewModelScope.launch {
            if (dao.getTrackById(track.trackId) == null) dao.upsertTrack(track)
            val existing = dao.observePlaylistTracks(playlistId).first()
            if (existing.any { it.trackId == track.trackId }) return@launch
            dao.addTrackToPlaylist(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    trackId = track.trackId,
                    positionIndex = existing.size
                )
            )
        }
    }

    fun createPlaylistAndAddTrack(name: String, track: TrackEntity, pinToHome: Boolean = true) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            if (dao.getTrackById(track.trackId) == null) dao.upsertTrack(track)
            val id = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            dao.upsertPlaylist(
                PlaylistEntity(
                    playlistId = id,
                    name = trimmed,
                    coverArtPath = track.artworkUri,
                    isPinnedToHome = pinToHome,
                    createdAt = now
                )
            )
            dao.addTrackToPlaylist(PlaylistTrackEntity(id, track.trackId, 0, now))
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)