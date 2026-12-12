package com.yazho.music.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class BluetoothCodecOption(
    val codecType: Int,
    val name: String,
    val maxSampleRateHz: Int,
    val maxBitDepth: Int,
    val isHiRes: Boolean
)

data class BluetoothCodecTelemetry(
    val isConnected: Boolean = false,
    val isLeAudio: Boolean = false,
    val deviceName: String = "Not Connected",
    val codecName: String = "None",
    val bitrateLabel: String = "",
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channelMode: String = "Stereo",
    val isHiResWireless: Boolean = false,
    val supportedCodecs: List<BluetoothCodecOption> = emptyList(),
    val permissionMissing: Boolean = false
) {
    fun shortBadge(): String {
        if (!isConnected) return "Not Connected"
        if (codecName.isBlank() || codecName == "None") {
            return if (isLeAudio) "LC3 (LE Audio)" else "Connected"
        }
        val khz = if (sampleRateHz > 0) " • ${AudioFormatBadgeFormatter.formatSampleRateKhz(sampleRateHz)}" else ""
        return "$codecName$khz"
    }

    fun fullDetailLine(): String {
        if (!isConnected) return "No Bluetooth audio device connected"
        val parts = mutableListOf<String>()
        if (codecName.isNotBlank() && codecName != "None") parts.add(codecName)
        if (bitrateLabel.isNotBlank()) parts.add(bitrateLabel)
        if (bitDepth > 0) parts.add("$bitDepth-bit")
        if (sampleRateHz > 0) parts.add(AudioFormatBadgeFormatter.formatSampleRateKhz(sampleRateHz))
        if (channelMode.isNotBlank()) parts.add(channelMode)
        return parts.joinToString(" • ").ifBlank { deviceName }
    }
}

class BluetoothCodecController(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val bluetoothAdapter: BluetoothAdapter? = runCatching {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }.getOrNull()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val delayedRefreshFast = Runnable { refresh() }
    private val delayedRefreshSlow = Runnable { refresh() }

    private var a2dpProxy: BluetoothA2dp? = null

    private val _telemetry = MutableStateFlow(BluetoothCodecTelemetry())
    val telemetry: StateFlow<BluetoothCodecTelemetry> = _telemetry.asStateFlow()

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile == BluetoothProfile.A2DP && proxy is BluetoothA2dp) {
                a2dpProxy = proxy
                scheduleCodecRefresh(withRetry = true)
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProxy = null
                scheduleCodecRefresh(withRetry = false)
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (addedDevices?.any { isBluetoothAudioDevice(it) } == true) {
                scheduleCodecRefresh(withRetry = true)
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            if (removedDevices?.any { isBluetoothAudioDevice(it) } == true) {
                scheduleCodecRefresh(withRetry = false)
            }
        }
    }

    private val btStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(
                        BluetoothProfile.EXTRA_STATE,
                        BluetoothProfile.STATE_DISCONNECTED
                    )
                    scheduleCodecRefresh(withRetry = state == BluetoothProfile.STATE_CONNECTED)
                }
                "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED",
                BluetoothA2dp.ACTION_PLAYING_STATE_CHANGED -> {
                    scheduleCodecRefresh(withRetry = true)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (btState == BluetoothAdapter.STATE_OFF || btState == BluetoothAdapter.STATE_TURNING_OFF) {
                        scheduleCodecRefresh(withRetry = false)
                    }
                }
            }
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
        val filter = IntentFilter().apply {
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_PLAYING_STATE_CHANGED)
            addAction("android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED")
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                btStateReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }
        bindA2dpProxyIfPermitted()
        scheduleCodecRefresh(withRetry = true)
    }

    private fun isBluetoothAudioDevice(device: AudioDeviceInfo): Boolean {
        val type = device.type
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
    }

    private fun scheduleCodecRefresh(withRetry: Boolean) {
        refresh()
        mainHandler.removeCallbacks(delayedRefreshFast)
        mainHandler.removeCallbacks(delayedRefreshSlow)
        if (withRetry) {
            mainHandler.postDelayed(delayedRefreshFast, 450L)
            mainHandler.postDelayed(delayedRefreshSlow, 1100L)
        }
    }

    fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun bindA2dpProxyIfPermitted() {
        val adapter = bluetoothAdapter ?: return
        if (a2dpProxy != null || !hasBluetoothConnectPermission()) return
        runCatching {
            adapter.getProfileProxy(context, profileListener, BluetoothProfile.A2DP)
        }
    }

    @SuppressLint("MissingPermission")
    fun refresh(): BluetoothCodecTelemetry {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val leDevice = outputs.firstOrNull {
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }
        val a2dpDeviceInfo = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        }

        if (leDevice == null && a2dpDeviceInfo == null) {
            val disconnected = BluetoothCodecTelemetry(isConnected = false)
            _telemetry.value = disconnected
            return disconnected
        }

        // LE Audio (Bluetooth 5.2+ / LC3)
        if (leDevice != null && a2dpDeviceInfo == null) {
            val name = leDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "LE Audio Earbuds"
            val sampleRate = leDevice.sampleRates.maxOrNull() ?: 48_000
            val result = BluetoothCodecTelemetry(
                isConnected = true,
                isLeAudio = true,
                deviceName = name,
                codecName = "LC3 (LE Audio)",
                bitrateLabel = "Low-Complexity 320 kbps",
                sampleRateHz = sampleRate,
                bitDepth = 24,
                channelMode = "Stereo",
                isHiResWireless = sampleRate >= 48_000,
                supportedCodecs = listOf(
                    BluetoothCodecOption(5, "LC3 (LE Audio)", sampleRate, 24, true)
                ),
                permissionMissing = !hasBluetoothConnectPermission()
            )
            _telemetry.value = result
            return result
        }

        val audioDevName = a2dpDeviceInfo?.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
        if (!hasBluetoothConnectPermission()) {
            val limited = BluetoothCodecTelemetry(
                isConnected = true,
                isLeAudio = false,
                deviceName = audioDevName,
                codecName = "A2DP Wireless",
                sampleRateHz = a2dpDeviceInfo?.sampleRates?.maxOrNull() ?: 48_000,
                permissionMissing = true
            )
            _telemetry.value = limited
            return limited
        }

        bindA2dpProxyIfPermitted()
        val proxy = a2dpProxy
        if (proxy == null) {
            val pending = BluetoothCodecTelemetry(
                isConnected = true,
                deviceName = audioDevName,
                codecName = "A2DP Wireless",
                sampleRateHz = a2dpDeviceInfo?.sampleRates?.maxOrNull() ?: 48_000
            )
            _telemetry.value = pending
            return pending
        }

        val activeBtDevice: BluetoothDevice? = runCatching {
            val getActive = proxy.javaClass.getMethod("getActiveDevice")
            getActive.invoke(proxy) as? BluetoothDevice
        }.getOrNull() ?: runCatching {
            proxy.connectedDevices.firstOrNull()
        }.getOrNull()

        val resolvedName = runCatching {
            activeBtDevice?.name?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: audioDevName

        val codecStatus: Any? = runCatching {
            val method = proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
            method.invoke(proxy, activeBtDevice)
        }.getOrNull() ?: runCatching {
            val method = proxy.javaClass.getMethod("getCodecStatus")
            method.invoke(proxy)
        }.getOrNull()

        val activeConfig: Any? = runCatching {
            codecStatus?.javaClass?.getMethod("getCodecConfig")?.invoke(codecStatus)
        }.getOrNull()

        val selectableList: List<Any> = runCatching {
            val raw = codecStatus?.javaClass?.getMethod("getCodecsSelectableCapabilities")?.invoke(codecStatus)
            @Suppress("UNCHECKED_CAST")
            (raw as? Collection<Any>)?.toList() ?: emptyList()
        }.getOrDefault(emptyList())

        val parsedActive = parseCodecConfig(activeConfig)
        val parsedSelectable = selectableList.mapNotNull { cfg ->
            val p = parseCodecConfig(cfg)
            if (p.codecName.isBlank() || p.codecName == "Unknown") null
            else BluetoothCodecOption(
                codecType = p.codecType,
                name = p.codecName,
                maxSampleRateHz = p.sampleRateHz.takeIf { it > 0 } ?: 48_000,
                maxBitDepth = p.bitDepth.takeIf { it > 0 } ?: 16,
                isHiRes = isHiResCodecName(p.codecName)
            )
        }.distinctBy { it.name }

        val updated = BluetoothCodecTelemetry(
            isConnected = true,
            isLeAudio = false,
            deviceName = resolvedName,
            codecName = parsedActive.codecName.ifBlank { "SBC" },
            bitrateLabel = parsedActive.bitrateLabel,
            sampleRateHz = parsedActive.sampleRateHz.takeIf { it > 0 }
                ?: (a2dpDeviceInfo?.sampleRates?.maxOrNull() ?: 44_100),
            bitDepth = parsedActive.bitDepth.takeIf { it > 0 } ?: 16,
            channelMode = parsedActive.channelMode,
            isHiResWireless = isHiResCodecName(parsedActive.codecName),
            supportedCodecs = parsedSelectable,
            permissionMissing = false
        )
        _telemetry.value = updated
        return updated
    }

    /**
     * Requests the highest-fidelity codec configuration supported by the connected earbuds
     * (e.g., LDAC 990 kbps / 24-bit / 96 kHz, LHDC, aptX Lossless, aptX HD, or AAC).
     */
    @SuppressLint("MissingPermission")
    fun requestOptimalCodecQuality(): Boolean {
        if (!hasBluetoothConnectPermission()) return false
        val proxy = a2dpProxy ?: return false

        val activeDevice: BluetoothDevice = runCatching {
            proxy.javaClass.getMethod("getActiveDevice").invoke(proxy) as? BluetoothDevice
        }.getOrNull() ?: proxy.connectedDevices.firstOrNull() ?: return false

        val codecStatus = runCatching {
            proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java).invoke(proxy, activeDevice)
        }.getOrNull() ?: return false

        val selectable: List<Any> = runCatching {
            @Suppress("UNCHECKED_CAST")
            (codecStatus.javaClass.getMethod("getCodecsSelectableCapabilities").invoke(codecStatus) as? Collection<Any>)?.toList()
        }.getOrNull().orEmpty()

        if (selectable.isEmpty()) return false

        // Rank selectable earbud codecs from highest audiophile fidelity to standard
        val bestCapability = selectable.maxByOrNull { cap ->
            val parsed = parseCodecConfig(cap)
            codecQualityRank(parsed.codecName)
        } ?: return false

        val bestParsed = parseCodecConfig(bestCapability)
        val rawSampleRateMask = runCatching {
            bestCapability.javaClass.getMethod("getSampleRate").invoke(bestCapability) as? Int
        }.getOrDefault(0) ?: 0
        val rawBitsMask = runCatching {
            bestCapability.javaClass.getMethod("getBitsPerSample").invoke(bestCapability) as? Int
        }.getOrDefault(0) ?: 0
        val rawChannelMask = runCatching {
            bestCapability.javaClass.getMethod("getChannelMode").invoke(bestCapability) as? Int
        }.getOrDefault(0) ?: 0

        val highestRateFlag = pickHighestBitFlag(rawSampleRateMask)
        val highestBitsFlag = pickHighestBitFlag(rawBitsMask)
        val stereoFlag = if ((rawChannelMask and 0x2) != 0) 0x2 else pickHighestBitFlag(rawChannelMask)

        // For LDAC, codecSpecific1 = 1000L selects Audio Quality Priority (990/909 kbps)
        val specific1 = if (bestParsed.codecName.contains("LDAC", ignoreCase = true)) 1000L else 0L

        val applied = runCatching {
            val builderCls = Class.forName("android.bluetooth.BluetoothCodecConfig\$Builder")
            val builder = builderCls.getDeclaredConstructor().newInstance()
            builderCls.getMethod("setCodecType", Int::class.javaPrimitiveType).invoke(builder, bestParsed.codecType)
            builderCls.getMethod("setCodecPriority", Int::class.javaPrimitiveType).invoke(builder, 1_000_000)
            if (highestRateFlag != 0) {
                builderCls.getMethod("setSampleRate", Int::class.javaPrimitiveType).invoke(builder, highestRateFlag)
            }
            if (highestBitsFlag != 0) {
                builderCls.getMethod("setBitsPerSample", Int::class.javaPrimitiveType).invoke(builder, highestBitsFlag)
            }
            if (stereoFlag != 0) {
                builderCls.getMethod("setChannelMode", Int::class.javaPrimitiveType).invoke(builder, stereoFlag)
            }
            if (specific1 != 0L) {
                builderCls.getMethod("setCodecSpecific1", Long::class.javaPrimitiveType).invoke(builder, specific1)
            }
            val newConfig = builderCls.getMethod("build").invoke(builder)
            val setPref = proxy.javaClass.getMethod(
                "setCodecConfigPreference",
                BluetoothDevice::class.java,
                Class.forName("android.bluetooth.BluetoothCodecConfig")
            )
            setPref.invoke(proxy, activeDevice, newConfig)
            true
        }.getOrDefault(false)

        if (applied) refresh()
        return applied
    }

    fun openSystemBluetoothSettings() {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun release() {
        mainHandler.removeCallbacks(delayedRefreshFast)
        mainHandler.removeCallbacks(delayedRefreshSlow)
        runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
        runCatching { context.unregisterReceiver(btStateReceiver) }
        val proxy = a2dpProxy ?: return
        runCatching { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.A2DP, proxy) }
        a2dpProxy = null
    }

    private data class ParsedCodec(
        val codecType: Int,
        val codecName: String,
        val sampleRateHz: Int,
        val bitDepth: Int,
        val channelMode: String,
        val bitrateLabel: String
    )

    private fun parseCodecConfig(config: Any?): ParsedCodec {
        if (config == null) return ParsedCodec(-1, "", 0, 0, "Stereo", "")

        val codecType = runCatching {
            config.javaClass.getMethod("getCodecType").invoke(config) as? Int
        }.getOrDefault(-1) ?: -1

        val extendedName = runCatching {
            val ext = config.javaClass.getMethod("getExtendedCodecType").invoke(config)
            ext?.javaClass?.getMethod("getCodecName")?.invoke(ext) as? String
        }.getOrNull().orEmpty()

        val rawStr = config.toString()
        val strCodecName = Regex("codecName\\s*[:=]\\s*([^,}\\]]+)", RegexOption.IGNORE_CASE)
            .find(rawStr)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        val resolvedName = normalizeBluetoothCodecName(
            rawName = extendedName.ifBlank { strCodecName },
            codecType = codecType,
            fullToString = rawStr
        )

        val sampleRateMask = runCatching {
            config.javaClass.getMethod("getSampleRate").invoke(config) as? Int
        }.getOrDefault(0) ?: 0
        val sampleRateHz = decodeSampleRateMask(sampleRateMask)

        val bitsMask = runCatching {
            config.javaClass.getMethod("getBitsPerSample").invoke(config) as? Int
        }.getOrDefault(0) ?: 0
        val bitDepth = decodeBitsMask(bitsMask)

        val chMask = runCatching {
            config.javaClass.getMethod("getChannelMode").invoke(config) as? Int
        }.getOrDefault(0) ?: 0
        val channelMode = if ((chMask and 0x1) != 0 && (chMask and 0x2) == 0) "Mono" else "Stereo"

        val specific1 = runCatching {
            config.javaClass.getMethod("getCodecSpecific1").invoke(config) as? Long
        }.getOrDefault(0L) ?: 0L

        val bitrateLabel = resolveBitrateLabel(resolvedName, specific1, sampleRateHz)
        return ParsedCodec(codecType, resolvedName, sampleRateHz, bitDepth, channelMode, bitrateLabel)
    }

    private fun normalizeBluetoothCodecName(rawName: String, codecType: Int, fullToString: String): String {
        val combined = "$rawName $fullToString".uppercase(Locale.US)
        return when {
            combined.contains("LDAC") -> "LDAC"
            combined.contains("LHDC") -> "LHDC"
            combined.contains("LLAC") -> "LLAC"
            combined.contains("APTX LOSSLESS") || combined.contains("APTX_LOSSLESS") -> "aptX Lossless"
            combined.contains("APTX ADAPTIVE") || combined.contains("APTX_ADAPTIVE") -> "aptX Adaptive"
            combined.contains("APTX HD") || combined.contains("APTX_HD") -> "aptX HD"
            combined.contains("APTX TWS") || combined.contains("APTX_TWS") -> "aptX TWS+"
            combined.contains("APTX") -> "aptX"
            combined.contains("SSC") || combined.contains("SCALABLE") -> "Samsung SSC"
            combined.contains("LC3") -> "LC3"
            combined.contains("OPUS") -> "Opus"
            combined.contains("AAC") -> "AAC"
            combined.contains("SBC") -> "SBC"
            else -> when (codecType) {
                0 -> "SBC"
                1 -> "AAC"
                2 -> "aptX"
                3 -> "aptX HD"
                4 -> "LDAC"
                5 -> "LC3"
                6 -> "Opus"
                else -> rawName.ifBlank { "SBC" }
            }
        }
    }

    private fun decodeSampleRateMask(mask: Int): Int = when {
        (mask and 0x20) != 0 -> 192_000
        (mask and 0x10) != 0 -> 176_400
        (mask and 0x08) != 0 -> 96_000
        (mask and 0x04) != 0 -> 88_200
        (mask and 0x02) != 0 -> 48_000
        (mask and 0x01) != 0 -> 44_100
        else -> 0
    }

    private fun decodeBitsMask(mask: Int): Int = when {
        (mask and 0x04) != 0 -> 32
        (mask and 0x02) != 0 -> 24
        (mask and 0x01) != 0 -> 16
        else -> 0
    }

    private fun pickHighestBitFlag(mask: Int): Int {
        if (mask <= 0) return 0
        var bit = 1 shl 10
        while (bit > 0) {
            if ((mask and bit) != 0) return bit
            bit = bit ushr 1
        }
        return 0
    }

    private fun resolveBitrateLabel(codecName: String, specific1: Long, sampleRateHz: Int): String {
        return when (codecName) {
            "LDAC" -> when ((specific1 % 10L).toInt()) {
                0 -> if (sampleRateHz == 44_100 || sampleRateHz == 88_200) "909 kbps (Quality)" else "990 kbps (Quality)"
                1 -> if (sampleRateHz == 44_100 || sampleRateHz == 88_200) "606 kbps (Balanced)" else "660 kbps (Balanced)"
                2 -> if (sampleRateHz == 44_100 || sampleRateHz == 88_200) "303 kbps (Stable)" else "330 kbps (Stable)"
                else -> "Adaptive (ABR)"
            }
            "LHDC", "LLAC" -> "Up to 900 kbps"
            "aptX Lossless" -> "Up to 1.2 Mbps"
            "aptX Adaptive" -> "279–420 kbps"
            "aptX HD" -> "576 kbps"
            "aptX", "aptX TWS+" -> "352 kbps"
            "Samsung SSC" -> "Up to 512 kbps"
            "LC3" -> "320 kbps"
            "AAC" -> "256 kbps"
            "SBC" -> "328 kbps"
            else -> ""
        }
    }

    private fun isHiResCodecName(name: String): Boolean {
        val u = name.uppercase(Locale.US)
        return u.contains("LDAC") || u.contains("LHDC") || u.contains("LLAC") ||
                u.contains("APTX HD") || u.contains("APTX ADAPTIVE") || u.contains("APTX LOSSLESS") ||
                u.contains("SSC") || u.contains("LC3")
    }

    private fun codecQualityRank(name: String): Int {
        val u = name.uppercase(Locale.US)
        return when {
            u.contains("APTX LOSSLESS") -> 100
            u.contains("LDAC") -> 95
            u.contains("LHDC") -> 90
            u.contains("APTX ADAPTIVE") -> 85
            u.contains("APTX HD") -> 80
            u.contains("SSC") -> 75
            u.contains("LC3") -> 70
            u.contains("APTX") -> 65
            u.contains("AAC") -> 50
            else -> 20
        }
    }
}