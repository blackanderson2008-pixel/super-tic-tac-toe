package com.jchuang1977.supertictactoe.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.jchuang1977.supertictactoe.data.model.LoadState
import com.jchuang1977.supertictactoe.data.model.MatchStats
import com.jchuang1977.supertictactoe.data.model.OnlineOutcome
import com.jchuang1977.supertictactoe.data.model.SavedMatch
import com.jchuang1977.supertictactoe.data.model.SavedOnlineSession
import com.jchuang1977.supertictactoe.domain.engine.UltimateTttEngine
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class MatchSnapshot(
    val savedMatch: SavedMatch?,
    val savedOnlineSession: SavedOnlineSession?,
    val stats: MatchStats,
)

interface MatchRepository {
    val snapshot: Flow<LoadState<MatchSnapshot>>
    suspend fun loadSavedMatch(): SavedMatch?
    suspend fun saveOngoingMatch(state: GameState)
    suspend fun clearOngoingMatch()
    suspend fun recordMatchResult(state: GameState, timeoutWinner: Player? = null)
    suspend fun loadActiveOnlineSession(nowMs: Long = System.currentTimeMillis()): SavedOnlineSession?
    suspend fun saveOnlineSession(session: SavedOnlineSession)
    suspend fun clearOnlineSession()
    suspend fun recordOnlineResult(outcome: OnlineOutcome)
    suspend fun clearStats()
    suspend fun resetAllData()
}

class DataStoreMatchRepository(
    private val dataStore: DataStore<Preferences>,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : MatchRepository {

    private object Keys {
        val SAVED_MATCH_JSON = stringPreferencesKey("saved_match_json")
        val SAVED_ONLINE_SESSION_JSON = stringPreferencesKey("saved_online_session_json")
        val MATCH_STATS_JSON = stringPreferencesKey("match_stats_json")
    }

    override val snapshot: Flow<LoadState<MatchSnapshot>> = dataStore.data
        .map<Preferences, LoadState<MatchSnapshot>> { prefs ->
            val savedMatch = prefs[Keys.SAVED_MATCH_JSON]?.let { raw ->
                val decoded = json.decodeFromString<SavedMatch>(raw)
                val replayed = UltimateTttEngine.replay(decoded.config, decoded.moves)
                if (replayed.status is GameStatus.InProgress) decoded else null
            }
            val savedOnline = prefs[Keys.SAVED_ONLINE_SESSION_JSON]?.let { raw ->
                runCatching { json.decodeFromString<SavedOnlineSession>(raw) }
                    .getOrNull()
                    ?.takeUnless { it.isExpired() }
            }
            val stats = prefs[Keys.MATCH_STATS_JSON]?.let { raw ->
                json.decodeFromString<MatchStats>(raw)
            } ?: MatchStats()
            LoadState.Success(
                MatchSnapshot(
                    savedMatch = savedMatch,
                    savedOnlineSession = savedOnline,
                    stats = stats,
                ),
            )
        }
        .catch { exception ->
            if (exception is CancellationException) throw exception
            emit(LoadState.Error(exception))
        }

    override suspend fun loadSavedMatch(): SavedMatch? {
        val prefs = dataStore.data.first()
        val raw = prefs[Keys.SAVED_MATCH_JSON] ?: return null
        val decoded = json.decodeFromString<SavedMatch>(raw)
        val replayed = UltimateTttEngine.replay(decoded.config, decoded.moves)
        return if (replayed.status is GameStatus.InProgress) decoded else null
    }

    override suspend fun saveOngoingMatch(state: GameState) {
        if (state.status !is GameStatus.InProgress || state.moveHistory.isEmpty()) {
            clearOngoingMatch()
            return
        }
        val payload = json.encodeToString(SavedMatch(state.config, state.moveHistory))
        dataStore.edit { prefs ->
            prefs[Keys.SAVED_MATCH_JSON] = payload
        }
    }

    override suspend fun clearOngoingMatch() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.SAVED_MATCH_JSON)
        }
    }

    override suspend fun recordMatchResult(state: GameState, timeoutWinner: Player?) {
        val effectiveWinner: Player? = when (val status = state.status) {
            is GameStatus.Won -> status.winner
            GameStatus.Draw -> null
            GameStatus.InProgress -> timeoutWinner ?: return
        }
        val isDraw = state.status is GameStatus.Draw && timeoutWinner == null
        dataStore.edit { prefs ->
            val current = prefs[Keys.MATCH_STATS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<MatchStats>(raw) }.getOrDefault(MatchStats())
            } ?: MatchStats()

            val updated = when (state.config.mode) {
                GameMode.PVE -> when {
                    isDraw -> current.copy(pveDraws = current.pveDraws + 1)
                    effectiveWinner == state.config.humanPlayer -> current.copy(pveWins = current.pveWins + 1)
                    effectiveWinner != null -> current.copy(pveLosses = current.pveLosses + 1)
                    else -> current
                }
                GameMode.PVP -> when {
                    isDraw -> current.copy(pvpDraws = current.pvpDraws + 1)
                    effectiveWinner == Player.X -> current.copy(pvpXWins = current.pvpXWins + 1)
                    effectiveWinner == Player.O -> current.copy(pvpOWins = current.pvpOWins + 1)
                    else -> current
                }
            }

            prefs[Keys.MATCH_STATS_JSON] = json.encodeToString(updated)
            prefs.remove(Keys.SAVED_MATCH_JSON)
        }
    }

    override suspend fun loadActiveOnlineSession(nowMs: Long): SavedOnlineSession? {
        val prefs = dataStore.data.first()
        val raw = prefs[Keys.SAVED_ONLINE_SESSION_JSON] ?: return null
        val decoded = runCatching { json.decodeFromString<SavedOnlineSession>(raw) }.getOrNull()
            ?: return null
        return if (decoded.isExpired(nowMs)) {
            clearOnlineSession()
            null
        } else {
            decoded
        }
    }

    override suspend fun saveOnlineSession(session: SavedOnlineSession) {
        val payload = json.encodeToString(session)
        dataStore.edit { prefs ->
            prefs[Keys.SAVED_ONLINE_SESSION_JSON] = payload
        }
    }

    override suspend fun clearOnlineSession() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.SAVED_ONLINE_SESSION_JSON)
        }
    }

    override suspend fun recordOnlineResult(outcome: OnlineOutcome) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.MATCH_STATS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<MatchStats>(raw) }.getOrDefault(MatchStats())
            } ?: MatchStats()
            val updated = when (outcome) {
                OnlineOutcome.WIN -> current.copy(onlineWins = current.onlineWins + 1)
                OnlineOutcome.DRAW -> current.copy(onlineDraws = current.onlineDraws + 1)
                OnlineOutcome.LOSS -> current.copy(onlineLosses = current.onlineLosses + 1)
            }
            prefs[Keys.MATCH_STATS_JSON] = json.encodeToString(updated)
            prefs.remove(Keys.SAVED_ONLINE_SESSION_JSON)
        }
    }

    override suspend fun clearStats() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.MATCH_STATS_JSON)
        }
    }

    override suspend fun resetAllData() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.SAVED_MATCH_JSON)
            prefs.remove(Keys.SAVED_ONLINE_SESSION_JSON)
            prefs.remove(Keys.MATCH_STATS_JSON)
        }
    }
}
