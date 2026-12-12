package com.yazho.music

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yazho.music.audio.PlaybackService
import com.yazho.music.ui.player.PlayerViewModel
import com.yazho.music.ui.screens.LibraryViewModel
import com.yazho.music.ui.screens.YazhoAppShell
import com.yazho.music.ui.theme.YazhoTheme

class MainActivity : ComponentActivity() {

    private var openNowPlayingSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false

        handleIncomingIntent(intent)

        val container = AppContainer.get(this)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(PlayerViewModel::class.java) -> PlayerViewModel(container) as T
                    modelClass.isAssignableFrom(LibraryViewModel::class.java) -> LibraryViewModel(applicationContext, container) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
                }
            }
        }

        val playerViewModel = ViewModelProvider(this, factory)[PlayerViewModel::class.java]
        val libraryViewModel = ViewModelProvider(this, factory)[LibraryViewModel::class.java]

        setContent {
            val isDarkTheme by container.appPreferences.isDarkTheme.collectAsStateWithLifecycle()
            YazhoTheme(darkTheme = isDarkTheme) {
                YazhoAppShell(
                    container = container,
                    libraryViewModel = libraryViewModel,
                    playerViewModel = playerViewModel,
                    openNowPlayingSignal = openNowPlayingSignal
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(PlaybackService.EXTRA_OPEN_NOW_PLAYING, false) == true) {
            openNowPlayingSignal += 1
        }
    }
}