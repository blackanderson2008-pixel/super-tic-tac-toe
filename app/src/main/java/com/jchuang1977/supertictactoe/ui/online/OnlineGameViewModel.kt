package com.jchuang1977.supertictactoe.ui.online

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jchuang1977.supertictactoe.AppContainer
import com.jchuang1977.supertictactoe.data.MatchRepository
import com.jchuang1977.supertictactoe.data.PreferencesRepository
import com.jchuang1977.supertictactoe.data.model.AppPreferences
import com.jchuang1977.supertictactoe.online.OnlineMatchState
import com.jchuang1977.supertictactoe.online.OnlineMultiplayerManager
import com.jchuang1977.supertictactoe.online.OnlineUiEvent
import com.jchuang1977.supertictactoe.online.transport.ConnectionStatus
import com.jchuang1977.supertictactoe.ui.game.GameHapticEvent
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class OnlineGameUiState(
    val match: OnlineMatchState? = null,
    val connectionStatus: ConnectionStatus = ConnectionStatus.Idle,
    val preferences: AppPreferences = AppPreferences(),
    val showResultDialog: Boolean = false,
)

sealed interface OnlineGameEvent {
    data class Haptic(val type: GameHapticEvent) : OnlineGameEvent
    data class OpponentResignedExit(val opponentName: String) : OnlineGameEvent
}

class OnlineGameViewModel(
    private val manager: OnlineMultiplayerManager,
    private val preferencesRepository: PreferencesRepository,
    private val matchRepository: MatchRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnlineGameUiState())
    val uiState: StateFlow<OnlineGameUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<OnlineGameEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<OnlineGameEvent> = _events.asSharedFlow()

    private var lastShownResultMatchId: String? = null

    init {
        viewModelScope.launch {
            combine(
                manager.activeMatch,
                manager.connectionStatus,
                preferencesRepository.preferences,
            ) { match, conn, prefs ->
                Triple(match, conn, prefs)
            }.collect { (match, conn, prefs) ->
                val shouldOpenDialog = match != null &&
                    match.isMatchFinished &&
                    lastShownResultMatchId != match.matchId
                if (shouldOpenDialog) {
                    lastShownResultMatchId = match.matchId
                }
                _uiState.update { current ->
                    current.copy(
                        match = match,
                        connectionStatus = conn,
                        preferences = prefs,
                        showResultDialog = when {
                            match == null || !match.isMatchFinished -> false
                            shouldOpenDialog -> true
                            else -> current.showResultDialog
                        },
                    )
                }
            }
        }

        viewModelScope.launch {
            manager.events.collect { event ->
                when (event) {
                    is OnlineUiEvent.OpponentResignedBackToLobby -> {
                        _events.tryEmit(OnlineGameEvent.OpponentResignedExit(event.opponentName))
                    }
                    is OnlineUiEvent.MoveHaptic -> {
                        if (_uiState.value.preferences.hapticsEnabled) {
                            val type = when {
                                event.isMatchEnd -> GameHapticEvent.GAME_FINISHED
                                event.isLocalWin -> GameHapticEvent.LOCAL_BOARD_WON
                                else -> GameHapticEvent.MOVE_PLACED
                            }
                            _events.tryEmit(OnlineGameEvent.Haptic(type))
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun onCellClick(boardIndex: Int, cellIndex: Int) {
        manager.submitLocalMove(boardIndex, cellIndex)
    }

    fun onResign() {
        manager.resignActiveMatch()
    }

    fun onRematchClick() {
        manager.requestOrAcceptRematch()
    }

    fun onDismissResultDialog() {
        _uiState.update { it.copy(showResultDialog = false) }
    }

    fun onShowResultDialog() {
        _uiState.update { it.copy(showResultDialog = true) }
    }

    fun onLeaveToLobby() {
        manager.leaveGameScreenToLobby()
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            try {
                preferencesRepository.setThemeMode(mode)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal
            }
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                preferencesRepository.setHapticsEnabled(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal
            }
        }
    }

    fun clearStats() {
        viewModelScope.launch {
            try {
                matchRepository.clearStats()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return OnlineGameViewModel(
                        manager = container.onlineManager,
                        preferencesRepository = container.preferencesRepository,
                        matchRepository = container.matchRepository,
                    ) as T
                }
            }
    }
}
