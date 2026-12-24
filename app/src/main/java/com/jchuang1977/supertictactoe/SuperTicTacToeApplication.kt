package com.jchuang1977.supertictactoe

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.jchuang1977.supertictactoe.data.DataStoreMatchRepository
import com.jchuang1977.supertictactoe.data.DataStorePreferencesRepository
import com.jchuang1977.supertictactoe.data.MatchRepository
import com.jchuang1977.supertictactoe.data.PreferencesRepository
import com.jchuang1977.supertictactoe.domain.ai.AlphaBetaAi
import com.jchuang1977.supertictactoe.domain.ai.UltimateTttAi
import com.jchuang1977.supertictactoe.online.OnlineMultiplayerManager
import com.jchuang1977.supertictactoe.online.transport.OkHttpMqttTransport

private val Context.superTttDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "super_tic_tac_toe_prefs",
)

interface AppContainer {
    val preferencesRepository: PreferencesRepository
    val matchRepository: MatchRepository
    val ai: UltimateTttAi
    val onlineManager: OnlineMultiplayerManager
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val dataStore = context.applicationContext.superTttDataStore

    override val preferencesRepository: PreferencesRepository =
        DataStorePreferencesRepository(dataStore)

    override val matchRepository: MatchRepository =
        DataStoreMatchRepository(dataStore)

    override val ai: UltimateTttAi = AlphaBetaAi()

    override val onlineManager: OnlineMultiplayerManager = OnlineMultiplayerManager(
        transport = OkHttpMqttTransport(),
        preferencesRepository = preferencesRepository,
        matchRepository = matchRepository,
    )
}

class SuperTicTacToeApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }
}
