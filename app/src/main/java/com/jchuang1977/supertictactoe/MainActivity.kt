package com.jchuang1977.supertictactoe

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.jchuang1977.supertictactoe.data.model.AppPreferences
import com.jchuang1977.supertictactoe.online.protocol.CommitRevealHelper
import com.jchuang1977.supertictactoe.ui.navigation.AppNavHost
import com.jchuang1977.supertictactoe.ui.theme.SuperTicTacToeTheme
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val pendingDeepLinkRoom = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as SuperTicTacToeApplication).container

        // Background away / foreground resume presence reporting (§1.5)
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> container.onlineManager.onAppForegroundChanged(true)
                    Lifecycle.Event.ON_STOP -> container.onlineManager.onAppForegroundChanged(false)
                    else -> Unit
                }
            },
        )

        extractRoomCodeFromIntent(intent)?.let { code ->
            pendingDeepLinkRoom.value = code
        }

        setContent {
            val preferences by container.preferencesRepository.preferences
                .collectAsStateWithLifecycle(initialValue = AppPreferences())
            val deepLinkRoom by pendingDeepLinkRoom.collectAsStateWithLifecycle()

            val darkTheme = when (preferences.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            SuperTicTacToeTheme(themeMode = preferences.themeMode) {
                val navController = rememberNavController()
                AppNavHost(
                    navController = navController,
                    container = container,
                    pendingDeepLinkRoom = deepLinkRoom,
                    onConsumeDeepLinkRoom = { pendingDeepLinkRoom.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractRoomCodeFromIntent(intent)?.let { code ->
            pendingDeepLinkRoom.value = code
        }
    }

    private fun extractRoomCodeFromIntent(intent: Intent?): String? {
        val data = intent?.data ?: return null
        if (data.scheme != "supertictactoe" || data.host != "join") return null
        val raw = data.getQueryParameter("room") ?: return null
        val sanitized = CommitRevealHelper.sanitizeRoomCode(raw)
        return sanitized.takeIf { CommitRevealHelper.isValidRoomCode(it) }
    }
}
