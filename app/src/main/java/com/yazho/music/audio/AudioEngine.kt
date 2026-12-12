package com.yazho.music.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.yazho.music.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object AudioEngine {
    var player: ExoPlayer? = null

    @OptIn(UnstableApi::class)
    val dspProcessor = AudiophileDspProcessor()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var fadeJob: Job? = null

    fun getActiveProfileKey(context: Context): Pair<String, String> {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val bt = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            if (bt != null) return "bt" to (bt.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio")

            val usb = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                        it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
            }
            if (usb != null) return "wired" to (usb.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB DAC / Headset")

            val wired = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            }
            if (wired != null) return "wired" to "Wired Headset"

            "speaker" to "Phone Speaker"
        } catch (_: Exception) {
            "speaker" to "Phone Speaker"
        }
    }

    fun initEffects(context: Context, sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return
        applySettings(context)
    }

    @OptIn(UnstableApi::class)
    fun applySettings(context: Context) {
        val container = AppContainer.get(context)
        val prefs = container.appPreferences
        player?.setHandleAudioBecomingNoisy(prefs.autoPauseResume.value)

        val (_, routeName) = getActiveProfileKey(context)
        container.eqEngine.onOutputDeviceChanged(routeName)

        val eqState = container.eqEngine.state.value
        dspProcessor.balance = eqState.balance
        dspProcessor.limiterEnabled = eqState.limiterEnabled
        dspProcessor.forceMono = eqState.forceMono
        dspProcessor.headroomDb = AudiophileEqEngine.effectivePreampDb(eqState)
    }

    fun getActiveDspSummary(context: Context): String {
        return AppContainer.get(context).eqEngine.getSummary()
    }

    fun fadeAndExecute(context: Context, action: (ExoPlayer) -> Unit) {
        val p = player ?: return
        val fadeMs = AppContainer.get(context).appPreferences.fadeMs.value.toLong()

        if (fadeMs <= 0L) {
            p.volume = 1f
            action(p)
            return
        }

        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = 10
            val stepDelay = (fadeMs / steps).coerceAtLeast(10L)
            if (p.isPlaying) {
                for (i in steps downTo 1) {
                    p.volume = i / steps.toFloat()
                    delay(stepDelay)
                }
                p.volume = 0f
            }
            action(p)
            if (p.playWhenReady) {
                for (i in 1..steps) {
                    p.volume = i / steps.toFloat()
                    delay(stepDelay)
                }
            }
            p.volume = 1f
        }
    }

    fun releaseEffects() {
        fadeJob?.cancel()
    }
}