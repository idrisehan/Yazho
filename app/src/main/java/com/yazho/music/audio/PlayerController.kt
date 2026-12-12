package com.yazho.music.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.yazho.music.AppContainer
import com.yazho.music.data.PlaybackStateStore
import com.yazho.music.data.db.YazhoDao
import com.yazho.music.data.db.TrackEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class PlayerController(
    private val context: Context,
    private val dao: YazhoDao,
    private val playbackStateStore: PlaybackStateStore
) {
    companion object {
        private const val POSITION_POLL_MS = 150L
        private const val POSITION_PERSIST_INTERVAL_MS = 2_500L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _diagnostics = MutableStateFlow(PlaybackDiagnostics())
    val diagnostics: StateFlow<PlaybackDiagnostics> = _diagnostics.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var positionTickerJob: Job? = null
    private val isConnecting = AtomicBoolean(false)

    private var pendingPlayRequest: Pair<List<TrackEntity>, Int>? = null
    @Volatile
    private var pendingRestorePositionMs: Long? = null
    private val trackLookup = mutableMapOf<String, TrackEntity>()
    private var lastPositionPersistAtMs = 0L

    var onQueueEnded: ((TrackEntity) -> Unit)? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) {
                mediaController?.currentPosition?.coerceAtLeast(0L)?.let { pos ->
                    playbackStateStore.updatePosition(pos)
                }
            }
            _uiState.update { it.copy(isPlaying = isPlaying) }
            _diagnostics.update { it.copy(bufferStatus = if (isPlaying) "Playing (Local)" else "Paused") }
            if (isPlaying) startPositionTicker() else stopPositionTicker()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val controller = mediaController
            val duration = controller?.duration?.takeIf { it > 0 } ?: _uiState.value.durationMs
            _uiState.update { it.copy(durationMs = duration) }

            if (playbackState == Player.STATE_READY) {
                _diagnostics.update { it.copy(durationMs = duration, bufferStatus = "Local File (Ready)") }
            }

            if (playbackState == Player.STATE_ENDED && controller != null) {
                if (controller.hasNextMediaItem()) {
                    controller.seekToNextMediaItem()
                    controller.prepare()
                    controller.play()
                } else {
                    _uiState.value.currentTrack?.let { onQueueEnded?.invoke(it) }
                }
            }
        }

        @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
        override fun onTracksChanged(tracks: Tracks) {
            for (group in tracks.groups) {
                if (!group.isSelected) continue
                for (i in 0 until group.length) {
                    if (!group.isTrackSelected(i)) continue
                    val format = group.getTrackFormat(i)
                    val mime = format.sampleMimeType.orEmpty().lowercase()
                    if (!mime.startsWith("audio/")) continue

                    val detectedCodec = AudioFormatBadgeFormatter.normalizeCodec(
                        mime.takeIf { it != "audio/raw" } ?: _diagnostics.value.codec
                    )
                    val detectedContainer = when (detectedCodec) {
                        "FLAC" -> "FLAC Lossless"
                        "ALAC" -> "M4A / ALAC"
                        "DSD" -> "DSD Direct Stream"
                        "APE" -> "Monkey's Audio (APE)"
                        "WV" -> "WavPack Lossless"
                        "AIFF" -> "AIFF Uncompressed"
                        "OPUS" -> "OGG / Opus"
                        "AAC" -> "MP4 / M4A"
                        "MP3" -> "MPEG Audio"
                        "OGG" -> "OGG Vorbis"
                        "WAV" -> "WAV PCM"
                        "EAC3" -> "Dolby Digital Plus"
                        "AC3" -> "Dolby Digital"
                        "DTS" -> "DTS Coherent Acoustics"
                        else -> "Local Audio"
                    }

                    val sampleRate = format.sampleRate.takeIf { it > 0 } ?: _diagnostics.value.sampleRateHz
                    val liveBitrateBps = format.bitrate.takeIf { it > 0 }
                        ?: format.averageBitrate.takeIf { it > 0 }
                        ?: format.peakBitrate.takeIf { it > 0 }
                        ?: 0

                    val bitrateKbps = when {
                        liveBitrateBps > 0 -> (liveBitrateBps / 1000).coerceAtLeast(1)
                        else -> estimateLocalFileKbps(_uiState.value.currentTrack, _uiState.value.durationMs)
                            ?: _diagnostics.value.bitrateKbps
                    }

                    // Never downgrade a 24-bit/32-bit lossless source file to 16-bit when Android's
                    // decoder reports ENCODING_PCM_16BIT on devices below Android 14
                    val storedTrackDepth = _uiState.value.currentTrack?.bitDepth ?: 0
                    val decoderDepth = when (format.pcmEncoding) {
                        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
                        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
                        else -> 0
                    }
                    val resolvedBitDepth = when {
                        detectedCodec == "DSD" -> 1
                        storedTrackDepth >= 24 -> storedTrackDepth
                        decoderDepth > 0 -> decoderDepth
                        storedTrackDepth > 0 -> storedTrackDepth
                        else -> _diagnostics.value.bitDepth
                    }

                    val container = AppContainer.get(context)
                    val bpController = BitPerfectAudioController(context)
                    val outputMode = bpController.applyForActiveUsbDac(
                        enabled = BitPerfectAudioController.isUsbBitPerfectEnabled(container.appPreferences),
                        sampleRateHz = sampleRate,
                        bitDepth = resolvedBitDepth
                    )
                    container.eqEngine.setBitPerfectBypass(bpController.isBitPerfectLocked)

                    _diagnostics.update {
                        it.copy(
                            codec = detectedCodec,
                            container = detectedContainer,
                            bitDepth = resolvedBitDepth,
                            sampleRateHz = sampleRate,
                            bitrateKbps = bitrateKbps,
                            outputPipeline = outputMode,
                            dspSummary = container.eqEngine.getSummary()
                        )
                    }

                    val standardizedBadge = AudioFormatBadgeFormatter.formatBadge(
                        rawCodec = detectedCodec,
                        bitDepth = resolvedBitDepth,
                        sampleRateHz = sampleRate,
                        bitrateKbps = bitrateKbps
                    )
                    _uiState.update { state ->
                        val active = state.currentTrack ?: return@update state
                        val updated = active.copy(
                            codec = standardizedBadge,
                            sampleRate = sampleRate,
                            bitDepth = resolvedBitDepth
                        )
                        trackLookup[updated.trackId] = updated
                        state.copy(currentTrack = updated)
                    }
                    return
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val controller = mediaController
            if (controller != null && controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
                controller.prepare()
                controller.play()
                return
            }
            _uiState.update { it.copy(isPlaying = false) }
            Toast.makeText(context, "Unable to play track (${error.errorCodeName})", Toast.LENGTH_SHORT).show()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val trackId = mediaItem?.mediaId ?: return
            val track = trackLookup[trackId]
            val duration = mediaController?.duration?.takeIf { it > 0 } ?: track?.durationMs ?: 0L
            val initialPos = pendingRestorePositionMs?.takeIf { it > 0L } ?: 0L

            _uiState.update { state ->
                val updatedManual = if (state.manualQueue.firstOrNull()?.trackId == trackId) {
                    state.manualQueue.drop(1)
                } else {
                    state.manualQueue
                }
                val updatedAutoplay = if (state.manualQueue.firstOrNull()?.trackId != trackId) {
                    val idx = state.autoplayQueue.indexOfFirst { it.trackId == trackId }
                    if (idx >= 0) state.autoplayQueue.drop(idx + 1) else state.autoplayQueue
                } else {
                    state.autoplayQueue
                }

                state.copy(
                    currentTrack = track ?: state.currentTrack,
                    durationMs = duration,
                    positionMs = initialPos,
                    manualQueue = updatedManual,
                    autoplayQueue = updatedAutoplay
                )
            }

            if (track != null) {
                publishTrackDiagnostics(track, duration)
                loadReplayGainForTrack(track)
                persistCurrentState(track, positionMs = initialPos)
                scope.launch(Dispatchers.IO) {
                    if (dao.getTrackById(track.trackId) == null) {
                        dao.upsertTrack(track)
                    }
                    dao.recordPlay(track.trackId)
                }
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _uiState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = when (repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            }
            _uiState.update { it.copy(repeatMode = mapped) }
        }
    }

    init {
        restoreLastPlaybackState()
        connectToService()
    }

    private fun loadReplayGainForTrack(track: TrackEntity) {
        scope.launch {
            val rg = withContext(Dispatchers.IO) {
                AudioQualityHelper.extractReplayGain(context, track.localFileUri)
            }
            val container = AppContainer.get(context)
            container.eqEngine.setTrackReplayGain(rg)
            val label = if (rg.hasTag && container.eqEngine.state.value.replayGainEnabled) {
                String.format(Locale.US, "%+.1f dB", rg.gainDb)
            } else {
                "Off"
            }
            _diagnostics.update { it.copy(replayGainLabel = label) }
        }
    }

    private fun restoreLastPlaybackState() {
        val saved = playbackStateStore.loadState() ?: return
        trackLookup[saved.lastTrack.trackId] = saved.lastTrack
        saved.queue.forEach { trackLookup[it.trackId] = it }
        _uiState.update {
            it.copy(
                currentTrack = saved.lastTrack,
                durationMs = saved.lastTrack.durationMs,
                positionMs = saved.positionMs.coerceIn(0L, saved.lastTrack.durationMs.coerceAtLeast(saved.positionMs)),
                isPlaying = false,
                autoplayQueue = saved.queue
            )
        }
        publishTrackDiagnostics(saved.lastTrack, saved.lastTrack.durationMs)
    }

    private fun persistCurrentState(track: TrackEntity, positionMs: Long) {
        val state = _uiState.value
        val upcoming = (state.manualQueue + state.autoplayQueue)
            .filter { it.trackId != track.trackId }
            .distinctBy { it.trackId }
        playbackStateStore.saveState(track = track, queue = upcoming, positionMs = positionMs)
    }

    fun updateOutputRouteTelemetry(deviceName: String, outputType: String, dspSummary: String) {
        val container = AppContainer.get(context)
        val bpController = BitPerfectAudioController(context)
        val outputMode = bpController.applyForActiveUsbDac(
            enabled = BitPerfectAudioController.isUsbBitPerfectEnabled(container.appPreferences),
            sampleRateHz = _diagnostics.value.sampleRateHz,
            bitDepth = _diagnostics.value.bitDepth
        )
        container.eqEngine.setBitPerfectBypass(bpController.isBitPerfectLocked)

        val btController = BluetoothCodecController(context)
        val btInfo = btController.refresh()
        btController.release()
        container.eqEngine.setBluetoothRouteActive(btInfo.isConnected)

        val resolvedPipeline = if (btInfo.isConnected) {
            "Bluetooth ${btInfo.shortBadge()}"
        } else {
            outputMode
        }

        _diagnostics.update {
            it.copy(
                outputDeviceName = if (btInfo.isConnected) btInfo.deviceName else deviceName.ifBlank { "Phone Speaker" },
                outputType = if (btInfo.isConnected) (if (btInfo.isLeAudio) "Bluetooth LE Audio" else "Bluetooth A2DP") else outputType.ifBlank { "Built-in Speaker" },
                outputPipeline = resolvedPipeline,
                bluetoothCodecLabel = btInfo.shortBadge(),
                bluetoothCodecDetail = btInfo.fullDetailLine(),
                dspSummary = dspSummary.ifBlank { container.eqEngine.getSummary() }
            )
        }
    }

    private fun estimateLocalFileKbps(track: TrackEntity?, durationMs: Long): Int? {
        if (track == null || durationMs <= 0L) return null
        val fileSizeBytes = runCatching {
            val uri = Uri.parse(track.localFileUri)
            if (uri.scheme == "file" || track.localFileUri.startsWith("/")) {
                File(track.localFileUri.removePrefix("file://")).length()
            } else {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            }
        }.getOrDefault(0L)
        return if (fileSizeBytes > 0L) ((fileSizeBytes * 8L) / durationMs).toInt().coerceAtLeast(1) else null
    }

    private fun publishTrackDiagnostics(track: TrackEntity, resolvedDurationMs: Long) {
        val codecLabel = AudioFormatBadgeFormatter.normalizeCodec(track.codec)
        val containerName = when (codecLabel) {
            "FLAC" -> "FLAC Lossless"
            "ALAC" -> "M4A / ALAC"
            "DSD" -> "DSD Direct Stream"
            "APE" -> "Monkey's Audio (APE)"
            "WV" -> "WavPack Lossless"
            "AIFF" -> "AIFF Uncompressed"
            "AAC" -> "MP4 / M4A"
            "MP3" -> "MPEG Audio"
            "WAV" -> "WAV PCM"
            "OPUS" -> "OGG / Opus"
            "OGG" -> "OGG Vorbis"
            else -> "Local Audio"
        }

        _diagnostics.update { current ->
            current.copy(
                sourcePipeline = "Local Storage ($codecLabel)",
                codec = codecLabel,
                container = containerName,
                bitDepth = if (codecLabel == "DSD") 1 else track.bitDepth.takeIf { it > 0 } ?: 16,
                sampleRateHz = track.sampleRate.takeIf { it > 0 } ?: 44_100,
                bitrateKbps = estimateLocalFileKbps(track, resolvedDurationMs.takeIf { it > 0 } ?: track.durationMs) ?: 0,
                resolvedTitle = track.title,
                resolvedArtist = track.artistName,
                resolvedAlbum = track.albumName.ifBlank { "Unknown Album" },
                durationMs = resolvedDurationMs.takeIf { it > 0 } ?: track.durationMs,
                bufferStatus = "Local File (Instant)"
            )
        }
    }

    private fun connectToService() {
        if (mediaController != null || !isConnecting.compareAndSet(false, true)) return

        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future

        future.addListener(
            {
                isConnecting.set(false)
                if (!future.isDone || future.isCancelled) return@addListener
                runCatching {
                    val controller = future.get()
                    mediaController?.removeListener(playerListener)
                    mediaController = controller
                    controller.addListener(playerListener)
                    syncStateFromController(controller)

                    pendingPlayRequest?.let { (tracks, startIndex) ->
                        pendingPlayRequest = null
                        playTracks(tracks, startIndex)
                    }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private fun syncStateFromController(controller: MediaController) {
        val activeId = controller.currentMediaItem?.mediaId
        val activeTrack = activeId?.let { trackLookup[it] }
        if (activeTrack != null) {
            _uiState.update {
                it.copy(
                    currentTrack = activeTrack,
                    isPlaying = controller.isPlaying,
                    positionMs = controller.currentPosition.coerceAtLeast(0L),
                    durationMs = controller.duration.coerceAtLeast(0L),
                    shuffleEnabled = controller.shuffleModeEnabled
                )
            }
            publishTrackDiagnostics(activeTrack, controller.duration.coerceAtLeast(0L))
            loadReplayGainForTrack(activeTrack)
        }
        if (controller.isPlaying) startPositionTicker() else stopPositionTicker()
    }

    fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val controller = mediaController
        if (controller == null) {
            pendingPlayRequest = tracks to startIndex
            connectToService()
            return
        }

        pendingRestorePositionMs = null
        tracks.forEach { trackLookup[it.trackId] = it }
        val mediaItems = tracks.map { it.toMediaItem() }
        val safeIndex = startIndex.coerceIn(0, mediaItems.lastIndex)
        val selectedTrack = tracks[safeIndex]

        _uiState.update {
            it.copy(
                currentTrack = selectedTrack,
                durationMs = selectedTrack.durationMs,
                positionMs = 0L,
                manualQueue = emptyList(),
                autoplayQueue = tracks.drop(safeIndex + 1)
            )
        }
        publishTrackDiagnostics(selectedTrack, selectedTrack.durationMs)
        loadReplayGainForTrack(selectedTrack)
        persistCurrentState(selectedTrack, positionMs = 0L)
        scope.launch(Dispatchers.IO) {
            if (dao.getTrackById(selectedTrack.trackId) == null) dao.upsertTrack(selectedTrack)
            dao.recordPlay(selectedTrack.trackId)
        }

        controller.setMediaItems(mediaItems, safeIndex, 0L)
        controller.prepare()
        controller.play()
    }

    fun playNext(track: TrackEntity) {
        val controller = mediaController ?: return
        trackLookup[track.trackId] = track
        val insertIndex = (controller.currentMediaItemIndex + 1).coerceIn(0, controller.mediaItemCount)
        controller.addMediaItem(insertIndex, track.toMediaItem())
        _uiState.update { state -> state.copy(manualQueue = listOf(track) + state.manualQueue) }
        Toast.makeText(context, "Playing next: ${track.title}", Toast.LENGTH_SHORT).show()
    }

    fun addToQueue(track: TrackEntity) {
        val controller = mediaController ?: return
        trackLookup[track.trackId] = track
        val insertIndex = (controller.currentMediaItemIndex + 1 + _uiState.value.manualQueue.size)
            .coerceIn(0, controller.mediaItemCount)
        controller.addMediaItem(insertIndex, track.toMediaItem())
        _uiState.update { state -> state.copy(manualQueue = state.manualQueue + track) }
        Toast.makeText(context, "Added to queue: ${track.title}", Toast.LENGTH_SHORT).show()
    }

    fun appendAutoplayTrack(track: TrackEntity, playImmediatelyIfEnded: Boolean = false) {
        val controller = mediaController ?: return
        trackLookup[track.trackId] = track
        controller.addMediaItem(track.toMediaItem())
        _uiState.update { state -> state.copy(autoplayQueue = state.autoplayQueue + track) }

        if (playImmediatelyIfEnded && controller.playbackState == Player.STATE_ENDED) {
            controller.seekToDefaultPosition(controller.mediaItemCount - 1)
            controller.prepare()
            controller.play()
        }
    }

    fun moveManualQueueItem(fromIndex: Int, toIndex: Int) {
        val controller = mediaController ?: return
        val state = _uiState.value
        val currentId = state.currentTrack?.trackId
        val combined = (state.manualQueue + state.autoplayQueue)
            .distinctBy { it.trackId }
            .filterNot { it.trackId == currentId }
            .toMutableList()

        if (fromIndex !in combined.indices || toIndex !in combined.indices || fromIndex == toIndex) return

        val baseIndex = controller.currentMediaItemIndex + 1
        val mediaFrom = baseIndex + fromIndex
        val mediaTo = baseIndex + toIndex
        if (mediaFrom in 0 until controller.mediaItemCount && mediaTo in 0 until controller.mediaItemCount) {
            controller.moveMediaItem(mediaFrom, mediaTo)
        }

        val moved = combined.removeAt(fromIndex)
        combined.add(toIndex, moved)

        val oldManualSize = state.manualQueue.size
        val newManualSize = when {
            fromIndex < oldManualSize && toIndex >= oldManualSize -> (oldManualSize - 1).coerceAtLeast(0)
            fromIndex >= oldManualSize && toIndex < oldManualSize -> (oldManualSize + 1).coerceAtMost(combined.size)
            else -> oldManualSize.coerceAtMost(combined.size)
        }

        _uiState.update {
            it.copy(
                manualQueue = combined.take(newManualSize),
                autoplayQueue = combined.drop(newManualSize)
            )
        }
    }

    fun removeManualQueueItem(index: Int) {
        val controller = mediaController ?: return
        if (index !in _uiState.value.manualQueue.indices) return

        val mediaIndex = controller.currentMediaItemIndex + 1 + index
        if (mediaIndex in 0 until controller.mediaItemCount) {
            controller.removeMediaItem(mediaIndex)
        }

        _uiState.update { state ->
            val mutable = state.manualQueue.toMutableList()
            mutable.removeAt(index)
            state.copy(manualQueue = mutable)
        }
    }

    fun clearManualQueue() {
        val controller = mediaController ?: return
        val count = _uiState.value.manualQueue.size
        if (count == 0) return

        val startIndex = controller.currentMediaItemIndex + 1
        val endIndex = (startIndex + count).coerceAtMost(controller.mediaItemCount)
        if (startIndex < endIndex) controller.removeMediaItems(startIndex, endIndex)
        _uiState.update { it.copy(manualQueue = emptyList()) }
    }

    fun playFromQueue(track: TrackEntity) {
        val controller = mediaController ?: return
        val baseIndex = controller.currentMediaItemIndex + 1

        val manualIndex = _uiState.value.manualQueue.indexOfFirst { it.trackId == track.trackId }
        if (manualIndex >= 0) {
            val targetMediaIndex = baseIndex + manualIndex
            if (targetMediaIndex in 0 until controller.mediaItemCount) {
                controller.seekToDefaultPosition(targetMediaIndex)
                controller.play()
                return
            }
        }

        val autoIndex = _uiState.value.autoplayQueue.indexOfFirst { it.trackId == track.trackId }
        if (autoIndex >= 0) {
            val targetMediaIndex = baseIndex + _uiState.value.manualQueue.size + autoIndex
            if (targetMediaIndex in 0 until controller.mediaItemCount) {
                controller.seekToDefaultPosition(targetMediaIndex)
                controller.play()
                return
            }
        }

        playTracks(listOf(track), 0)
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            val restored = _uiState.value.currentTrack ?: return
            val savedPos = _uiState.value.positionMs
            val queue = listOf(restored) + _uiState.value.autoplayQueue
            queue.forEach { trackLookup[it.trackId] = it }
            pendingRestorePositionMs = savedPos.takeIf { it > 0L }
            controller.setMediaItems(queue.map { it.toMediaItem() }, 0, savedPos)
            controller.prepare()
            controller.play()
            return
        }

        if (controller.isPlaying || controller.playWhenReady) {
            controller.pause()
            playbackStateStore.updatePosition(controller.currentPosition.coerceAtLeast(0L))
            _uiState.update { it.copy(isPlaying = false) }
        } else {
            controller.play()
        }
    }

    fun pause() {
        mediaController?.let { controller ->
            controller.pause()
            playbackStateStore.updatePosition(controller.currentPosition.coerceAtLeast(0L))
        }
        _uiState.update { it.copy(isPlaying = false) }
    }

    fun setVolume(volume: Float) {
        mediaController?.volume = volume.coerceIn(0f, 1f)
    }

    fun skipNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
            controller.prepare()
            controller.play()
        } else {
            _uiState.value.currentTrack?.let { onQueueEnded?.invoke(it) }
        }
    }

    fun skipPrevious() {
        val controller = mediaController ?: return
        when {
            controller.currentPosition > 3_000L -> {
                controller.seekTo(0L)
                _uiState.update { it.copy(positionMs = 0L) }
            }
            controller.hasPreviousMediaItem() -> controller.seekToPreviousMediaItem()
            else -> {
                controller.seekTo(0L)
                _uiState.update { it.copy(positionMs = 0L) }
            }
        }
    }

    fun startScrubbing(previewMs: Long) {
        pendingRestorePositionMs = null
        _uiState.update { it.copy(isScrubbing = true, scrubPreviewMs = previewMs) }
    }

    fun finishScrubbing() {
        val target = _uiState.value.scrubPreviewMs
        mediaController?.seekTo(target)
        playbackStateStore.updatePosition(target)
        _uiState.update { it.copy(isScrubbing = false, positionMs = target) }
    }

    fun seekTo(positionMs: Long) {
        pendingRestorePositionMs = null
        mediaController?.seekTo(positionMs)
        playbackStateStore.updatePosition(positionMs)
        _uiState.update { it.copy(positionMs = positionMs) }
    }

    fun toggleShuffle() {
        val controller = mediaController ?: return
        controller.shuffleModeEnabled = !controller.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val controller = mediaController ?: return
        controller.repeatMode = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null && !_uiState.value.isScrubbing) {
                    val rawPos = controller.currentPosition.coerceAtLeast(0L)
                    val restoreTarget = pendingRestorePositionMs
                    val pos = if (restoreTarget != null && restoreTarget > 0L && rawPos < 500L) {
                        restoreTarget
                    } else {
                        if (restoreTarget != null) pendingRestorePositionMs = null
                        rawPos
                    }
                    val dur = controller.duration.takeIf { d -> d > 0 } ?: _uiState.value.durationMs
                    _uiState.update { it.copy(positionMs = pos, durationMs = dur) }
                    val now = System.currentTimeMillis()
                    if (now - lastPositionPersistAtMs >= POSITION_PERSIST_INTERVAL_MS) {
                        lastPositionPersistAtMs = now
                        playbackStateStore.updatePosition(pos)
                    }
                }
                delay(POSITION_POLL_MS)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun TrackEntity.toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artistName)
            .setAlbumTitle(albumName)
            .setArtworkUri(artworkUri?.let { Uri.parse(it) })
            .build()

        return MediaItem.Builder()
            .setMediaId(trackId)
            .setUri(Uri.parse(localFileUri))
            .setMediaMetadata(metadata)
            .build()
    }

    fun release() {
        stopPositionTicker()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        isConnecting.set(false)
    }
}