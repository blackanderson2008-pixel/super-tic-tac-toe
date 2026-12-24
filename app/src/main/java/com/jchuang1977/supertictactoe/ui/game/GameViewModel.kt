package com.jchuang1977.supertictactoe.ui.game

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jchuang1977.supertictactoe.AppContainer
import com.jchuang1977.supertictactoe.data.MatchRepository
import com.jchuang1977.supertictactoe.data.PreferencesRepository
import com.jchuang1977.supertictactoe.data.model.AppPreferences
import com.jchuang1977.supertictactoe.domain.ai.UltimateTttAi
import com.jchuang1977.supertictactoe.domain.engine.UltimateTttEngine
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.LocalBoardStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
sealed interface GameUiState {
    data object Loading : GameUiState
    data object Error : GameUiState
    data class Content(
        val gameState: GameState,
        val isAiThinking: Boolean = false,
        val showResultDialog: Boolean = false,
        val canUndo: Boolean = false,
        val turnRemainingSeconds: Int = GameViewModel.TURN_TIME_LIMIT_SECONDS,
        val timeoutWinner: Player? = null,
        val preferences: AppPreferences = AppPreferences(),
    ) : GameUiState {
        val isMatchEnded: Boolean
            get() = gameState.isFinished || timeoutWinner != null
    }
}

enum class GameHapticEvent {
    MOVE_PLACED,
    LOCAL_BOARD_WON,
    GAME_FINISHED,
}

class GameViewModel(
    private val initialConfig: GameConfig,
    private val resumeSaved: Boolean,
    private val matchRepository: MatchRepository,
    private val preferencesRepository: PreferencesRepository,
    private val ai: UltimateTttAi,
    private val aiMinDelayMs: Long = 260L,
    private val turnTimerEnabled: Boolean = true,
    private val turnTimeLimitSeconds: Int = TURN_TIME_LIMIT_SECONDS,
) : ViewModel() {

    private val _uiState = MutableStateFlow<GameUiState>(GameUiState.Loading)
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private val _hapticEvents = MutableSharedFlow<GameHapticEvent>(extraBufferCapacity = 4)
    val hapticEvents: SharedFlow<GameHapticEvent> = _hapticEvents.asSharedFlow()

    private var latestPreferences = AppPreferences()
    private var aiJob: Job? = null
    private var turnTimerJob: Job? = null
    private var resultRecordedForMatch = false

    init {
        observePreferences()
        loadInitialGame()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                latestPreferences = prefs
                _uiState.update { current ->
                    if (current is GameUiState.Content) {
                        current.copy(preferences = prefs)
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun loadInitialGame() {
        aiJob?.cancel()
        turnTimerJob?.cancel()
        resultRecordedForMatch = false
        _uiState.value = GameUiState.Loading
        viewModelScope.launch {
            try {
                val restored = if (resumeSaved) {
                    val saved = matchRepository.loadSavedMatch()
                    if (saved != null) {
                        UltimateTttEngine.replay(saved.config, saved.moves)
                    } else {
                        UltimateTttEngine.newGame(initialConfig)
                    }
                } else {
                    matchRepository.clearOngoingMatch()
                    UltimateTttEngine.newGame(initialConfig)
                }
                publishGameState(restored, isAiThinking = false, showResultDialog = false)
                if (restored.isAiTurn) {
                    triggerAiTurn(restored)
                } else if (!restored.isFinished) {
                    startTurnTimer()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.value = GameUiState.Error
            }
        }
    }

    fun onCellClick(boardIndex: Int, cellIndex: Int) {
        val current = _uiState.value as? GameUiState.Content ?: return
        if (current.isAiThinking || current.gameState.isAiTurn || current.isMatchEnded) return

        val previousState = current.gameState
        val nextState = UltimateTttEngine.tryApplyMove(previousState, boardIndex, cellIndex) ?: return

        turnTimerJob?.cancel()
        emitMoveHaptic(previousState, nextState, boardIndex)
        publishGameState(
            state = nextState,
            isAiThinking = nextState.isAiTurn,
            showResultDialog = nextState.isFinished,
        )
        persistOrRecord(nextState)

        if (nextState.isAiTurn) {
            triggerAiTurn(nextState)
        } else if (!nextState.isFinished) {
            startTurnTimer()
        }
    }

    fun onUndo() {
        val current = _uiState.value as? GameUiState.Content ?: return
        val state = current.gameState
        val stepsToUndo = computeUndoSteps(state)
        if (stepsToUndo <= 0) return

        aiJob?.cancel()
        turnTimerJob?.cancel()
        val previous = UltimateTttEngine.undo(state, stepsToUndo)
        if (previous.status is GameStatus.InProgress) {
            resultRecordedForMatch = false
        }
        publishGameState(
            state = previous,
            isAiThinking = false,
            showResultDialog = false,
        )
        if (!previous.isFinished && !previous.isAiTurn) {
            startTurnTimer()
        }
        viewModelScope.launch {
            try {
                matchRepository.saveOngoingMatch(previous)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal persistence failure
            }
        }
    }

    fun onRestart() {
        val current = _uiState.value as? GameUiState.Content
        val config = current?.gameState?.config ?: initialConfig
        aiJob?.cancel()
        turnTimerJob?.cancel()
        resultRecordedForMatch = false

        val fresh = UltimateTttEngine.newGame(config)
        publishGameState(
            state = fresh,
            isAiThinking = fresh.isAiTurn,
            showResultDialog = false,
        )
        viewModelScope.launch {
            try {
                matchRepository.clearOngoingMatch()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal persistence failure
            }
        }
        if (fresh.isAiTurn) {
            triggerAiTurn(fresh)
        } else {
            startTurnTimer()
        }
    }

    fun onDismissResultDialog() {
        _uiState.update { current ->
            if (current is GameUiState.Content) current.copy(showResultDialog = false) else current
        }
    }

    fun onShowResultDialog() {
        _uiState.update { current ->
            if (current is GameUiState.Content && current.isMatchEnded) {
                current.copy(showResultDialog = true)
            } else {
                current
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            try {
                preferencesRepository.setThemeMode(mode)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal preference write failure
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
                // Non-fatal preference write failure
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
                // Non-fatal clear failure
            }
        }
    }

    private fun triggerAiTurn(stateForAi: GameState) {
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _uiState.update { current ->
                if (current is GameUiState.Content) current.copy(isAiThinking = true) else current
            }
            try {
                val startTime = System.currentTimeMillis()
                val aiMove = ai.chooseMove(stateForAi, stateForAi.config.aiDifficulty)
                val elapsed = System.currentTimeMillis() - startTime
                val remainingDelay = aiMinDelayMs - elapsed
                if (remainingDelay > 0L) {
                    delay(remainingDelay)
                }

                if (aiMove == null) {
                    _uiState.update { current ->
                        if (current is GameUiState.Content) current.copy(isAiThinking = false) else current
                    }
                    return@launch
                }

                val nextState = UltimateTttEngine.tryApplyMove(
                    state = stateForAi,
                    boardIndex = aiMove.boardIndex,
                    cellIndex = aiMove.cellIndex,
                ) ?: return@launch

                emitMoveHaptic(stateForAi, nextState, aiMove.boardIndex)
                publishGameState(
                    state = nextState,
                    isAiThinking = false,
                    showResultDialog = nextState.isFinished,
                )
                persistOrRecord(nextState)
                if (!nextState.isFinished) {
                    startTurnTimer()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { current ->
                    if (current is GameUiState.Content) current.copy(isAiThinking = false) else current
                }
            }
        }
    }

    private fun startTurnTimer() {
        turnTimerJob?.cancel()
        if (!turnTimerEnabled) return
        turnTimerJob = viewModelScope.launch {
            var remaining = turnTimeLimitSeconds
            _uiState.update { current ->
                if (current is GameUiState.Content) {
                    current.copy(turnRemainingSeconds = remaining)
                } else {
                    current
                }
            }
            while (remaining > 0) {
                delay(1_000L)
                remaining--
                val current = _uiState.value as? GameUiState.Content ?: return@launch
                if (current.isMatchEnded || current.isAiThinking) return@launch
                if (remaining == 0) {
                    val winner = current.gameState.currentPlayer.opponent()
                    _uiState.value = current.copy(
                        turnRemainingSeconds = 0,
                        timeoutWinner = winner,
                        showResultDialog = true,
                    )
                    if (latestPreferences.hapticsEnabled) {
                        _hapticEvents.tryEmit(GameHapticEvent.GAME_FINISHED)
                    }
                    persistTimeoutResult(current.gameState, winner)
                    return@launch
                } else {
                    _uiState.value = current.copy(turnRemainingSeconds = remaining)
                }
            }
        }
    }

    private fun persistTimeoutResult(state: GameState, winner: Player) {
        viewModelScope.launch {
            try {
                if (!resultRecordedForMatch) {
                    resultRecordedForMatch = true
                    matchRepository.recordMatchResult(state, timeoutWinner = winner)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal
            }
        }
    }

    private fun publishGameState(
        state: GameState,
        isAiThinking: Boolean,
        showResultDialog: Boolean,
    ) {
        _uiState.value = GameUiState.Content(
            gameState = state,
            isAiThinking = isAiThinking,
            showResultDialog = showResultDialog,
            canUndo = computeUndoSteps(state) > 0,
            turnRemainingSeconds = turnTimeLimitSeconds,
            timeoutWinner = null,
            preferences = latestPreferences,
        )
    }

    private fun computeUndoSteps(state: GameState): Int {
        if (state.moveHistory.isEmpty()) return 0
        if (state.config.mode == GameMode.PVP) return 1

        val human = state.config.humanPlayer
        val lastPlayer = state.moveHistory.last().player
        return if (lastPlayer == human) {
            1
        } else {
            // Last move was by AI: need at least one human move before it to undo both
            val hasHumanMoveBefore = state.moveHistory.dropLast(1).any { it.player == human }
            if (hasHumanMoveBefore) 2 else 0
        }
    }

    private fun emitMoveHaptic(previous: GameState, next: GameState, boardIndex: Int) {
        if (!latestPreferences.hapticsEnabled) return
        val event = when {
            next.isFinished -> GameHapticEvent.GAME_FINISHED
            previous.boards[boardIndex].status is LocalBoardStatus.Open &&
                next.boards[boardIndex].status is LocalBoardStatus.Won -> GameHapticEvent.LOCAL_BOARD_WON
            else -> GameHapticEvent.MOVE_PLACED
        }
        _hapticEvents.tryEmit(event)
    }

    private fun persistOrRecord(state: GameState) {
        viewModelScope.launch {
            try {
                if (state.isFinished) {
                    if (!resultRecordedForMatch) {
                        resultRecordedForMatch = true
                        matchRepository.recordMatchResult(state)
                    }
                } else {
                    matchRepository.saveOngoingMatch(state)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal persistence error; gameplay continues unaffected
            }
        }
    }

    override fun onCleared() {
        aiJob?.cancel()
        turnTimerJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val TURN_TIME_LIMIT_SECONDS: Int = 30

        fun factory(
            container: AppContainer,
            initialConfig: GameConfig,
            resumeSaved: Boolean,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return GameViewModel(
                    initialConfig = initialConfig,
                    resumeSaved = resumeSaved,
                    matchRepository = container.matchRepository,
                    preferencesRepository = container.preferencesRepository,
                    ai = container.ai,
                ) as T
            }
        }
    }
}
