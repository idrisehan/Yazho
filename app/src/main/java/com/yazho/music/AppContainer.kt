package com.yazho.music

import android.content.Context
import com.yazho.music.audio.AudioOutputMonitor
import com.yazho.music.audio.AudiophileEqEngine
import com.yazho.music.audio.BitPerfectAudioController
import com.yazho.music.audio.PlayerController
import com.yazho.music.audio.SleepTimerManager
import com.yazho.music.data.AppPreferences
import com.yazho.music.data.LocalAudioScanner
import com.yazho.music.data.PlaybackStateStore
import com.yazho.music.data.db.YazhoDatabase
import com.yazho.music.data.lyrics.LyricsRepository

class AppContainer private constructor(context: Context) {
    private val appContext = context.applicationContext

    val database: YazhoDatabase = YazhoDatabase.getInstance(appContext)
    val dao = database.dao()
    val appPreferences = AppPreferences(appContext)
    val playbackStateStore = PlaybackStateStore(appContext)
    val localAudioScanner = LocalAudioScanner(appContext)
    val lyricsRepository = LyricsRepository(appContext, dao)

    val eqEngine = AudiophileEqEngine(appContext)
    val audioOutputMonitor = AudioOutputMonitor(appContext)
    val bitPerfectAudioController = BitPerfectAudioController(appContext)
    val sleepTimerManager = SleepTimerManager()
    val playerController = PlayerController(appContext, dao, playbackStateStore)

    companion object {
        @Volatile
        private var INSTANCE: AppContainer? = null

        fun get(context: Context): AppContainer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppContainer(context).also { INSTANCE = it }
            }
        }
    }
}