package com.yazho.music.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yazho.music.AppContainer
import com.yazho.music.audio.AudioOutputRoute
import com.yazho.music.audio.AudiophileEqEngine
import com.yazho.music.audio.PlaybackDiagnostics
import com.yazho.music.audio.PlayerUiState
import com.yazho.music.data.db.SyncedLyricsEntity
import com.yazho.music.data.db.TrackEntity
import com.yazho.music.data.lyrics.LrcLine
import com.yazho.music.data.lyrics.LrcParser
import com.yazho.music.data.lyrics.PhoneticTransliterator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class PlayerViewModel(private val container: AppContainer) : ViewModel() {

    private val playerController = container.playerController
    private val dao = container.dao
    private val sleepTimerManager = container.sleepTimerManager
    private val lyricsRepository = container.lyricsRepository
    private val audioOutputMonitor = container.audioOutputMonitor
    private val bitPerfectAudioController = container.bitPerfectAudioController
    private val appPreferences = container.appPreferences
    val eqEngine: AudiophileEqEngine = container.eqEngine

    val playerState: StateFlow<PlayerUiState> = playerController.uiState
    val playbackDiagnostics: StateFlow<PlaybackDiagnostics> = playerController.diagnostics
    val sleepTimerRemainingSeconds: StateFlow<Int> = sleepTimerManager.remainingSeconds
    val romanizedLyricsEnabled: StateFlow<Boolean> = appPreferences.romanizedLyrics

    val manualQueue: StateFlow<List<TrackEntity>> = playerState
        .map { it.manualQueue }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val autoplayQueue: StateFlow<List<TrackEntity>> = playerState
        .map { it.autoplayQueue }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isLikedOverride = MutableStateFlow(emptyMap<String, Boolean>())
    val isCurrentTrackLiked: StateFlow<Boolean> = combine(
        playerState.map { it.currentTrack }.distinctUntilChangedBy { it?.trackId },
        dao.observeLikedTracks(),
        _isLikedOverride
    ) { track, likedTracks, overrides ->
        if (track == null) return@combine false
        val inDb = likedTracks.any { it.trackId == track.trackId }
        overrides[track.trackId] ?: (inDb || track.isLiked)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val currentLyricsEntity: StateFlow<SyncedLyricsEntity?> = playerState
        .map { it.currentTrack?.trackId }
        .distinctUntilChanged()
        .flatMapLatest { trackId ->
            if (trackId == null) flowOf(null) else dao.observeLyrics(trackId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val lyricsLines: StateFlow<List<LrcLine>> = combine(
        playerState.map { it.currentTrack?.trackId }.distinctUntilChanged(),
        currentLyricsEntity,
        appPreferences.romanizedLyrics
    ) { trackId, entity, useRomanized ->
        if (entity == null || entity.isInstrumental || entity.lrcContent.isBlank()) {
            return@combine emptyList()
        }
        val parsed = LrcParser.parse(entity.lrcContent)
        val resolved = parsed.ifEmpty {
            entity.lrcContent.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { LrcLine(timestampMs = 0L, text = it) }
        }
        if (useRomanized && trackId != null) {
            PhoneticTransliterator.transliterateTrackLines(trackId, resolved)
        } else {
            resolved
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val lyricsOffsetMs: StateFlow<Long> = currentLyricsEntity
        .map { it?.offsetMs ?: 0L }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val isInstrumental: StateFlow<Boolean> = currentLyricsEntity
        .map { it?.isInstrumental == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _autoplayEnabled = MutableStateFlow(true)
    val autoplayEnabled: StateFlow<Boolean> = _autoplayEnabled.asStateFlow()

    private val _showLyrics = MutableStateFlow(false)
    val showLyrics: StateFlow<Boolean> = _showLyrics.asStateFlow()

    @Volatile
    private var pausedByRouteDisconnect = false

    init {
        playerController.onQueueEnded = { lastTrack ->
            if (_autoplayEnabled.value) {
                enqueueLocalAutoplay(lastTrack)
            }
        }

        audioOutputMonitor.startMonitoring(
            onBecomingNoisy = {
                if (appPreferences.autoPauseResume.value && playerController.uiState.value.isPlaying) {
                    pausedByRouteDisconnect = true
                    playerController.pause()
                }
            },
            onExternalDeviceConnected = {
                if (appPreferences.autoPauseResume.value &&
                    pausedByRouteDisconnect &&
                    !playerController.uiState.value.isPlaying &&
                    playerController.uiState.value.currentTrack != null
                ) {
                    pausedByRouteDisconnect = false
                    playerController.togglePlayPause()
                }
            }
        )

        // Switch per-device EQ profiles ONLY when the physical output route changes
        viewModelScope.launch {
            audioOutputMonitor.outputInfo.collect { info ->
                val deviceKey = info.deviceName.ifBlank { info.route.label }
                eqEngine.onOutputDeviceChanged(deviceKey)
            }
        }

        // Update telemetry readout without resetting active EQ presets
        viewModelScope.launch {
            combine(
                audioOutputMonitor.outputInfo,
                appPreferences.usbDirectMode,
                eqEngine.state,
                playbackDiagnostics.map { it.sampleRateHz to it.bitDepth }.distinctUntilChanged()
            ) { info, directMode, _, specs ->
                Triple(info, directMode, specs)
            }.collect { (info, directMode, specs) ->
                val routeLabel = if (info.route == AudioOutputRoute.WIRED_HEADSET) {
                    bitPerfectAudioController.applyForActiveUsbDac(
                        enabled = directMode,
                        sampleRateHz = specs.first,
                        bitDepth = specs.second
                    )
                } else {
                    info.route.label
                }
                playerController.updateOutputRouteTelemetry(
                    deviceName = info.deviceName,
                    outputType = routeLabel,
                    dspSummary = eqEngine.getSummary()
                )
            }
        }

        viewModelScope.launch {
            playerState
                .map { it.currentTrack }
                .filterNotNull()
                .distinctUntilChangedBy { it.trackId }
                .collect { track ->
                    runCatching {
                        lyricsRepository.resolveLyrics(
                            track = track,
                            allowOnlineLookup = appPreferences.onlineLyricsEnabled.value
                        )
                    }
                }
        }
    }

    private fun enqueueLocalAutoplay(lastTrack: TrackEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val allTracks = dao.getAllTracksOnce().filterNot { it.trackId == lastTrack.trackId }
            if (allTracks.isEmpty()) return@launch
            val sameArtist = allTracks.filter { it.artistName.equals(lastTrack.artistName, ignoreCase = true) }
            val picks = (sameArtist.shuffled().take(3) + allTracks.shuffled()).distinctBy { it.trackId }.take(10)
            launch(kotlinx.coroutines.Dispatchers.Main) {
                picks.forEachIndexed { idx, candidate ->
                    playerController.appendAutoplayTrack(candidate, playImmediatelyIfEnded = idx == 0)
                }
            }
        }
    }

    override fun onCleared() {
        audioOutputMonitor.stopMonitoring()
        super.onCleared()
    }

    fun toggleLyricsView() { _showLyrics.value = !_showLyrics.value }
    fun setShowLyrics(show: Boolean) { _showLyrics.value = show }

    fun togglePlayPause() {
        pausedByRouteDisconnect = false
        playerController.togglePlayPause()
    }

    fun skipNext() = playerController.skipNext()
    fun skipPrevious() = playerController.skipPrevious()
    fun startScrubbing(previewMs: Long) = playerController.startScrubbing(previewMs)
    fun finishScrubbing() = playerController.finishScrubbing()
    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)
    fun toggleShuffle() = playerController.toggleShuffle()
    fun cycleRepeatMode() = playerController.cycleRepeatMode()
    fun toggleAutoplay() { _autoplayEnabled.value = !_autoplayEnabled.value }
    fun toggleRomanizedLyrics() = appPreferences.setRomanizedLyrics(!appPreferences.romanizedLyrics.value)

    fun playFromQueue(track: TrackEntity) = playerController.playFromQueue(track)
    fun moveManualQueueItem(fromIndex: Int, toIndex: Int) = playerController.moveManualQueueItem(fromIndex, toIndex)
    fun removeManualQueueItem(index: Int) = playerController.removeManualQueueItem(index)
    fun clearManualQueue() = playerController.clearManualQueue()

    fun startSleepTimer(minutes: Int) {
        sleepTimerManager.startTimer(
            minutes = minutes,
            onVolumeChange = { vol -> playerController.setVolume(vol) },
            onTimerFinished = { playerController.pause() }
        )
    }

    fun cancelSleepTimer() {
        sleepTimerManager.cancelTimer { vol -> playerController.setVolume(vol) }
    }

    fun toggleLike() {
        val track = playerState.value.currentTrack ?: return
        val newLiked = !isCurrentTrackLiked.value
        _isLikedOverride.value = _isLikedOverride.value + (track.trackId to newLiked)

        viewModelScope.launch {
            val existing = dao.getTrackById(track.trackId)
            dao.upsertTrack((existing ?: track).copy(isLiked = newLiked))
            dao.updateLikeStatus(track.trackId, newLiked)
            _isLikedOverride.value = _isLikedOverride.value - track.trackId
        }
    }

    fun nudgeLyricsOffset(deltaMs: Long) {
        val trackId = playerState.value.currentTrack?.trackId ?: return
        viewModelScope.launch {
            dao.updateLyricsOffset(trackId, lyricsOffsetMs.value + deltaMs)
        }
    }
}