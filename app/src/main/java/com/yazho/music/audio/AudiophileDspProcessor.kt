package com.yazho.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.tanh

@OptIn(UnstableApi::class)
class AudiophileDspProcessor : BaseAudioProcessor() {
    @Volatile var balance: Float = 0f
    @Volatile var limiterEnabled: Boolean = true
    @Volatile var forceMono: Boolean = false
    @Volatile var headroomDb: Float = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.channelCount == 2 &&
                (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT || inputAudioFormat.encoding == C.ENCODING_PCM_16BIT)
        return if (supported) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val bal = balance
        val useLimiter = limiterEnabled
        val mono = forceMono
        val gainMult = if (headroomDb != 0f) 10.0.pow(headroomDb / 20.0).toFloat() else 1f
        val out = replaceOutputBuffer(remaining)

        if (bal == 0f && !useLimiter && !mono && gainMult == 1f) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val leftGain = (if (bal > 0f) (1f - bal).coerceIn(0f, 1f) else 1f) * gainMult
        val rightGain = (if (bal < 0f) (1f + bal).coerceIn(0f, 1f) else 1f) * gainMult

        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            while (inputBuffer.remaining() >= 8) {
                var l = inputBuffer.float
                var r = inputBuffer.float
                if (mono) {
                    val m = (l + r) * 0.5f
                    l = m
                    r = m
                }
                l *= leftGain
                r *= rightGain
                if (useLimiter) {
                    l = softLimit(l)
                    r = softLimit(r)
                }
                out.putFloat(l)
                out.putFloat(r)
            }
        } else if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            while (inputBuffer.remaining() >= 4) {
                var l = inputBuffer.short / 32768f
                var r = inputBuffer.short / 32768f
                if (mono) {
                    val m = (l + r) * 0.5f
                    l = m
                    r = m
                }
                l *= leftGain
                r *= rightGain
                if (useLimiter) {
                    l = softLimit(l)
                    r = softLimit(r)
                }
                out.putShort((l * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                out.putShort((r * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            }
        }
        out.flip()
    }

    private fun softLimit(sample: Float): Float {
        return if (sample > 0.85f || sample < -0.85f) tanh(sample.toDouble()).toFloat() else sample
    }
}