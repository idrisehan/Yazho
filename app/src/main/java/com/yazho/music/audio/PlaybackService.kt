package com.yazho.music.audio

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.yazho.music.AppContainer
import com.yazho.music.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos

class PlaybackService : MediaSessionService() {

    companion object {
        const val EXTRA_OPEN_NOW_PLAYING = "com.yazho.music.EXTRA_OPEN_NOW_PLAYING"
    }

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var bitPerfectController: BitPerfectAudioController? = null
    private var bluetoothCodecController: BluetoothCodecController? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var crossfadeMonitorJob: Job? = null

    private var currentTrackSampleRate = 48_000
    private var currentTrackBitDepth = 16

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val container = AppContainer.get(this)
        val prefs = container.appPreferences
        val bufferMs = prefs.audioBufferMs.value
        val bitPerfect = BitPerfectAudioController(this)
        bitPerfectController = bitPerfect
        val btController = BluetoothCodecController(this)
        bluetoothCodecController = btController
        container.eqEngine.setBluetoothRouteActive(btController.telemetry.value.isConnected)

        // Apply initial USB DAC Bit-Perfect mixer state before building AudioTrack
        bitPerfect.applyForActiveUsbDac(
            enabled = BitPerfectAudioController.isUsbBitPerfectEnabled(prefs),
            sampleRateHz = currentTrackSampleRate,
            bitDepth = currentTrackBitDepth
        )
        container.eqEngine.setBitPerfectBypass(bitPerfect.isBitPerfectLocked)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                bufferMs * 10,
                bufferMs * 20,
                bufferMs,
                bufferMs * 2
            )
            .build()

        // Enable full metadata & seeking across FLAC, ALAC, WAV, AIFF, DSD, APE, WV, OPUS, OGG, MP3, AAC
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val mediaSourceFactory = DefaultMediaSourceFactory(
            DefaultDataSource.Factory(this),
            extractorsFactory
        )

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                // Media3 DefaultAudioSink bypasses AudioProcessors when float sink is enabled on Hi-Res PCM.
                // Keep float sink disabled so 16-bit, 24-bit, and 32-bit streams always pass through the 64-bit EQ engine.
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(container.eqEngine.audioProcessor))
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(prefs.autoPauseResume.value)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                pauseAtEndOfMediaItems = false
            }

        AudioEngine.player = player

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    container.playbackStateStore.updatePosition(player.currentPosition)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) {
                    container.playbackStateStore.updatePosition(player.currentPosition)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                for (group in tracks.groups) {
                    if (!group.isSelected) continue
                    for (i in 0 until group.length) {
                        if (!group.isTrackSelected(i)) continue
                        val fmt = group.getTrackFormat(i)
                        if (fmt.sampleMimeType?.startsWith("audio/") == true) {
                            if (fmt.sampleRate > 0) currentTrackSampleRate = fmt.sampleRate
                            currentTrackBitDepth = when (fmt.pcmEncoding) {
                                C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
                                C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
                                else -> currentTrackBitDepth
                            }
                            syncUsbBitPerfectRoute(container)
                            return
                        }
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncUsbBitPerfectRoute(container)
            }
        })

        registerOutputDeviceWatcher(container)

        val openNowPlayingIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_NOW_PLAYING, true)
        }

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            openNowPlayingIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        exoPlayer = player
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityIntent)
            .build()

        startCrossfadeMonitor(player, container)
    }

    @OptIn(UnstableApi::class)
    private fun syncUsbBitPerfectRoute(container: AppContainer) {
        val bp = bitPerfectController ?: return
        bp.applyForActiveUsbDac(
            enabled = BitPerfectAudioController.isUsbBitPerfectEnabled(container.appPreferences),
            sampleRateHz = currentTrackSampleRate,
            bitDepth = currentTrackBitDepth
        )
        container.eqEngine.setBitPerfectBypass(bp.isBitPerfectLocked)

        val btStatus = bluetoothCodecController?.refresh()
        container.eqEngine.setBluetoothRouteActive(btStatus?.isConnected == true)

        val (_, routeName) = AudioEngine.getActiveProfileKey(this)
        container.eqEngine.onOutputDeviceChanged(routeName)
    }

    private fun registerOutputDeviceWatcher(container: AppContainer) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                syncUsbBitPerfectRoute(container)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                syncUsbBitPerfectRoute(container)
            }
        }
        audioDeviceCallback = callback
        am.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    private fun startCrossfadeMonitor(player: ExoPlayer, container: AppContainer) {
        crossfadeMonitorJob = serviceScope.launch {
            while (true) {
                val crossfadeSec = container.appPreferences.crossfadeSec.value
                if (crossfadeSec > 0 && player.isPlaying && player.duration > 0) {
                    val remainingMs = player.duration - player.currentPosition
                    val crossfadeMs = crossfadeSec * 1000L
                    if (remainingMs in 1..crossfadeMs && player.hasNextMediaItem()) {
                        // Equal-power cosine S-curve fade-out
                        val t = (remainingMs.toDouble() / crossfadeMs.toDouble()).coerceIn(0.0, 1.0)
                        player.volume = (0.5 * (1.0 - cos(PI * t))).toFloat().coerceIn(0.05f, 1f)
                    } else if (player.currentPosition in 0..crossfadeMs) {
                        val t = (player.currentPosition.toDouble() / crossfadeMs.toDouble()).coerceIn(0.0, 1.0)
                        player.volume = (0.5 * (1.0 - cos(PI * t))).toFloat().coerceIn(0.15f, 1f)
                    } else if (player.volume != 1f) {
                        player.volume = 1f
                    }
                } else if (player.volume != 1f) {
                    player.volume = 1f
                }
                delay(100L)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player ?: exoPlayer
        if (player != null) {
            runCatching {
                AppContainer.get(this).playbackStateStore.updatePosition(player.currentPosition)
                player.playWhenReady = false
                player.pause()
                player.stop()
            }
        }
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        crossfadeMonitorJob?.cancel()
        audioDeviceCallback?.let { cb ->
            runCatching { (getSystemService(Context.AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(cb) }
        }
        bitPerfectController?.clearPreferredMixer()
        bluetoothCodecController?.release()
        AudioEngine.player = null
        exoPlayer?.let { player ->
            runCatching { AppContainer.get(this).playbackStateStore.updatePosition(player.currentPosition) }
        }
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        exoPlayer = null
        super.onDestroy()
    }
}