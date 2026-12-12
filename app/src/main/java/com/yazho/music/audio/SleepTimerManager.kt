package com.yazho.music.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SleepTimerManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _remainingSeconds = MutableStateFlow(0)
    val remainingSeconds: StateFlow<Int> = _remainingSeconds.asStateFlow()

    private var timerJob: Job? = null

    fun startTimer(
        minutes: Int,
        fadeOutSeconds: Int = 20,
        onVolumeChange: (Float) -> Unit,
        onTimerFinished: () -> Unit
    ) {
        cancelTimer(onVolumeChange)
        val totalSeconds = (minutes * 60).coerceAtLeast(10)
        _remainingSeconds.value = totalSeconds

        timerJob = scope.launch {
            var remaining = totalSeconds
            while (isActive && remaining > 0) {
                delay(1_000L)
                remaining -= 1
                _remainingSeconds.value = remaining

                if (remaining in 1..fadeOutSeconds) {
                    val linearGain = (remaining.toFloat() / fadeOutSeconds.toFloat()).coerceIn(0.05f, 1f)
                    onVolumeChange(linearGain)
                }
            }

            if (isActive) {
                onTimerFinished()
                delay(250L)
                onVolumeChange(1.0f)
                _remainingSeconds.value = 0
            }
        }
    }

    fun cancelTimer(onVolumeRestore: (Float) -> Unit = {}) {
        timerJob?.cancel()
        timerJob = null
        _remainingSeconds.value = 0
        onVolumeRestore(1.0f)
    }
}