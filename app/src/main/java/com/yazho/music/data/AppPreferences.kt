package com.yazho.music.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppPreferences(context: Context) {
    companion object {
        private const val PREFS_NAME = "Yazho_prefs"
        private const val KEY_AUTO_PAUSE_RESUME = "auto_pause_resume"
        private const val KEY_GAPLESS_PLAYBACK = "gapless_playback"
        private const val KEY_ROMANIZED_LYRICS = "romanized_lyrics"
        private const val KEY_ONLINE_LYRICS = "online_lyrics_enabled"
        private const val KEY_LOCAL_FOLDERS = "local_music_folders"
        private const val KEY_USB_DIRECT_MODE = "usb_direct_mode"
        private const val KEY_FLOAT_OUTPUT = "float_output"
        private const val KEY_AUDIO_BUFFER_MS = "audio_buffer_ms"
        private const val KEY_FADE_MS = "fade_ms"
        private const val KEY_CROSSFADE_SEC = "crossfade_sec"
        private const val KEY_DARK_THEME = "dark_theme"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _isDarkTheme = MutableStateFlow(prefs.getBoolean(KEY_DARK_THEME, true))
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    fun setDarkTheme(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, enabled).apply()
        _isDarkTheme.value = enabled
    }

    private val _autoPauseResume = MutableStateFlow(prefs.getBoolean(KEY_AUTO_PAUSE_RESUME, true))
    val autoPauseResume: StateFlow<Boolean> = _autoPauseResume.asStateFlow()

    private val _gaplessPlayback = MutableStateFlow(prefs.getBoolean(KEY_GAPLESS_PLAYBACK, true))
    val gaplessPlayback: StateFlow<Boolean> = _gaplessPlayback.asStateFlow()

    private val _romanizedLyrics = MutableStateFlow(prefs.getBoolean(KEY_ROMANIZED_LYRICS, false))
    val romanizedLyrics: StateFlow<Boolean> = _romanizedLyrics.asStateFlow()

    private val _onlineLyricsEnabled = MutableStateFlow(prefs.getBoolean(KEY_ONLINE_LYRICS, true))
    val onlineLyricsEnabled: StateFlow<Boolean> = _onlineLyricsEnabled.asStateFlow()

    private val _localFolderUris = MutableStateFlow(
        prefs.getStringSet(KEY_LOCAL_FOLDERS, emptySet())?.toSet() ?: emptySet()
    )
    val localFolderUris: StateFlow<Set<String>> = _localFolderUris.asStateFlow()

    private val _usbDirectMode = MutableStateFlow(prefs.getBoolean(KEY_USB_DIRECT_MODE, true))
    val usbDirectMode: StateFlow<Boolean> = _usbDirectMode.asStateFlow()

    private val _floatOutput = MutableStateFlow(prefs.getBoolean(KEY_FLOAT_OUTPUT, false))
    val floatOutput: StateFlow<Boolean> = _floatOutput.asStateFlow()

    private val _audioBufferMs = MutableStateFlow(prefs.getInt(KEY_AUDIO_BUFFER_MS, 250))
    val audioBufferMs: StateFlow<Int> = _audioBufferMs.asStateFlow()

    private val _fadeMs = MutableStateFlow(prefs.getInt(KEY_FADE_MS, 250))
    val fadeMs: StateFlow<Int> = _fadeMs.asStateFlow()

    private val _crossfadeSec = MutableStateFlow(prefs.getInt(KEY_CROSSFADE_SEC, 0))
    val crossfadeSec: StateFlow<Int> = _crossfadeSec.asStateFlow()

    fun setAutoPauseResume(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_PAUSE_RESUME, enabled).apply()
        _autoPauseResume.value = enabled
    }

    fun setGaplessPlayback(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GAPLESS_PLAYBACK, enabled).apply()
        _gaplessPlayback.value = enabled
    }

    fun setRomanizedLyrics(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ROMANIZED_LYRICS, enabled).apply()
        _romanizedLyrics.value = enabled
    }

    fun setOnlineLyricsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ONLINE_LYRICS, enabled).apply()
        _onlineLyricsEnabled.value = enabled
    }

    fun setUsbDirectMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_USB_DIRECT_MODE, enabled).apply()
        _usbDirectMode.value = enabled
    }

    fun setFloatOutput(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FLOAT_OUTPUT, enabled).apply()
        _floatOutput.value = enabled
    }

    fun setAudioBufferMs(ms: Int) {
        val clamped = ms.coerceIn(100, 500)
        prefs.edit().putInt(KEY_AUDIO_BUFFER_MS, clamped).apply()
        _audioBufferMs.value = clamped
    }

    fun setFadeMs(ms: Int) {
        val clamped = ms.coerceIn(0, 600)
        prefs.edit().putInt(KEY_FADE_MS, clamped).apply()
        _fadeMs.value = clamped
    }

    fun setCrossfadeSec(sec: Int) {
        val clamped = sec.coerceIn(0, 10)
        prefs.edit().putInt(KEY_CROSSFADE_SEC, clamped).apply()
        _crossfadeSec.value = clamped
    }

    fun addLocalFolderUri(treeUri: String) {
        if (treeUri.isBlank()) return
        val updated = _localFolderUris.value + treeUri
        prefs.edit().putStringSet(KEY_LOCAL_FOLDERS, updated).apply()
        _localFolderUris.value = updated
    }

    fun removeLocalFolderUri(treeUri: String) {
        val updated = _localFolderUris.value - treeUri
        prefs.edit().putStringSet(KEY_LOCAL_FOLDERS, updated).apply()
        _localFolderUris.value = updated
    }

    fun clearLocalFolders() {
        prefs.edit().remove(KEY_LOCAL_FOLDERS).apply()
        _localFolderUris.value = emptySet()
    }
}