package com.yazho.music.audio

import com.yazho.music.data.db.TrackEntity

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class PlayerUiState(
    val currentTrack: TrackEntity? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isScrubbing: Boolean = false,
    val scrubPreviewMs: Long = 0L,
    val manualQueue: List<TrackEntity> = emptyList(),
    val autoplayQueue: List<TrackEntity> = emptyList(),
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF
) {
    val displayPositionMs: Long
        get() = if (isScrubbing) scrubPreviewMs else positionMs

    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (displayPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}