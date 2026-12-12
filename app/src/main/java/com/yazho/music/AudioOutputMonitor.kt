package com.yazho.music.audio

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AudioOutputRoute(val label: String) {
    BLUETOOTH("A2DP Bluetooth"),
    WIRED_HEADSET("Wired / USB-C DAC"),
    PHONE_SPEAKER("Built-in Speaker")
}

data class AudioOutputInfo(
    val route: AudioOutputRoute = AudioOutputRoute.PHONE_SPEAKER,
    val deviceName: String = "Phone Speaker"
)

class AudioOutputMonitor(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _outputInfo = MutableStateFlow(detectActiveOutput())
    val outputInfo: StateFlow<AudioOutputInfo> = _outputInfo.asStateFlow()

    @Volatile
    private var isRegistered = false

    private var onBecomingNoisyCallback: (() -> Unit)? = null
    private var onExternalConnectedCallback: (() -> Unit)? = null
    private var lastRoute: AudioOutputRoute = _outputInfo.value.route

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            val previous = lastRoute
            val updated = refreshOutput().route
            if (previous == AudioOutputRoute.PHONE_SPEAKER && updated != AudioOutputRoute.PHONE_SPEAKER) {
                onExternalConnectedCallback?.invoke()
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            val previous = lastRoute
            val updated = refreshOutput().route
            if (previous != AudioOutputRoute.PHONE_SPEAKER && updated == AudioOutputRoute.PHONE_SPEAKER) {
                onBecomingNoisyCallback?.invoke()
            }
        }
    }

    private val routeBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    refreshOutput()
                    onBecomingNoisyCallback?.invoke()
                }
                Intent.ACTION_HEADSET_PLUG -> {
                    val state = intent.getIntExtra("state", -1)
                    refreshOutput()
                    if (state == 0) onBecomingNoisyCallback?.invoke()
                    else if (state == 1) onExternalConnectedCallback?.invoke()
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    refreshOutput()
                    onBecomingNoisyCallback?.invoke()
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    refreshOutput()
                    onExternalConnectedCallback?.invoke()
                }
            }
        }
    }

    fun startMonitoring(
        onBecomingNoisy: () -> Unit,
        onExternalDeviceConnected: () -> Unit
    ) {
        onBecomingNoisyCallback = onBecomingNoisy
        onExternalConnectedCallback = onExternalDeviceConnected
        refreshOutput()

        if (isRegistered) return
        isRegistered = true

        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)

        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        ContextCompat.registerReceiver(
            context,
            routeBroadcastReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    fun stopMonitoring() {
        if (!isRegistered) return
        isRegistered = false
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        runCatching { context.unregisterReceiver(routeBroadcastReceiver) }
    }

    fun refreshOutput(): AudioOutputInfo {
        val detected = detectActiveOutput()
        lastRoute = detected.route
        _outputInfo.value = detected
        return detected
    }

    private fun detectActiveOutput(): AudioOutputInfo {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val usbDac = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        if (usbDac != null) {
            return AudioOutputInfo(
                route = AudioOutputRoute.WIRED_HEADSET,
                deviceName = usbDac.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB-C DAC"
            )
        }

        val bluetooth = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        if (bluetooth != null) {
            return AudioOutputInfo(
                route = AudioOutputRoute.BLUETOOTH,
                deviceName = bluetooth.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
            )
        }

        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }
        if (wired != null) {
            return AudioOutputInfo(
                route = AudioOutputRoute.WIRED_HEADSET,
                deviceName = wired.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Wired Headphones"
            )
        }

        return AudioOutputInfo(
            route = AudioOutputRoute.PHONE_SPEAKER,
            deviceName = "Phone Speaker"
        )
    }
}