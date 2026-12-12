package com.yazho.music.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build

class BitPerfectAudioController(context: Context) {
    companion object {
        fun isUsbBitPerfectEnabled(appPreferences: Any): Boolean {
            return runCatching {
                val getter = appPreferences::class.java.methods.firstOrNull {
                    it.name.startsWith("get") &&
                            (it.name.contains("bitPerfect", ignoreCase = true) ||
                                    it.name.contains("usb", ignoreCase = true))
                }
                val stateFlow = getter?.invoke(appPreferences)
                val valueGetter = stateFlow?.javaClass?.methods?.firstOrNull { it.name == "getValue" }
                (valueGetter?.invoke(stateFlow) as? Boolean) ?: true
            }.getOrDefault(true)
        }
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile
    var isBitPerfectLocked: Boolean = false
        private set

    @Volatile
    var currentStatusLabel: String = "16-bit PCM (EQ Active)"
        private set

    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun applyForActiveUsbDac(
        enabled: Boolean,
        sampleRateHz: Int,
        bitDepth: Int
    ): String {
        val usbDac = findActiveUsbDac()
        if (usbDac == null) {
            isBitPerfectLocked = false
            val label = "16-bit PCM (EQ Active)"
            currentStatusLabel = label
            return label
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            isBitPerfectLocked = false
            val label = if (enabled) "USB-C DAC • 32-bit Float PCM" else "USB-C DAC • Standard"
            currentStatusLabel = label
            return label
        }

        if (!enabled) {
            isBitPerfectLocked = false
            runCatching { audioManager.clearPreferredMixerAttributes(mediaAttributes, usbDac) }
            currentStatusLabel = "USB-C DAC • 32-bit Float PCM"
            return currentStatusLabel
        }

        val supported = runCatching {
            audioManager.getSupportedMixerAttributes(usbDac)
        }.getOrDefault(emptyList())

        val targetRate = sampleRateHz.takeIf { it > 0 } ?: 48_000
        val bitPerfectMatch = supported
            .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            .minByOrNull { attrs ->
                val rateDiff = kotlin.math.abs(attrs.format.sampleRate - targetRate)
                val encPenalty = when {
                    bitDepth >= 24 && attrs.format.encoding == AudioFormat.ENCODING_PCM_16BIT -> 100_000
                    bitDepth == 16 && attrs.format.encoding == AudioFormat.ENCODING_PCM_16BIT -> -50
                    else -> 0
                }
                rateDiff + encPenalty
            }

        if (bitPerfectMatch != null) {
            val applied = runCatching {
                audioManager.setPreferredMixerAttributes(mediaAttributes, usbDac, bitPerfectMatch)
            }.getOrDefault(false)

            if (applied) {
                isBitPerfectLocked = true
                val khz = AudioFormatBadgeFormatter.formatSampleRateKhz(bitPerfectMatch.format.sampleRate)
                val bits = when (bitPerfectMatch.format.encoding) {
                    AudioFormat.ENCODING_PCM_16BIT -> "16-bit"
                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24-bit"
                    AudioFormat.ENCODING_PCM_32BIT -> "32-bit"
                    AudioFormat.ENCODING_PCM_FLOAT -> "32-bit Float"
                    else -> "${bitDepth.coerceAtLeast(16)}-bit"
                }
                currentStatusLabel = "USB-C DAC • Bit-Perfect ($bits / $khz)"
                return currentStatusLabel
            }
        }

        isBitPerfectLocked = false
        currentStatusLabel = "USB-C DAC • 32-bit Float PCM"
        return currentStatusLabel
    }

    fun clearPreferredMixer() {
        isBitPerfectLocked = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            findActiveUsbDac()?.let { usbDac ->
                runCatching { audioManager.clearPreferredMixerAttributes(mediaAttributes, usbDac) }
            }
        }
    }

    fun hasUsbDacConnected(): Boolean = findActiveUsbDac() != null

    private fun findActiveUsbDac(): AudioDeviceInfo? {
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
    }
}