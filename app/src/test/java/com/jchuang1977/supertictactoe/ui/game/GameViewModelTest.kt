package com.jchuang1977.supertictactoe.ui.game

import com.jchuang1977.supertictactoe.data.MatchRepository
import com.jchuang1977.supertictactoe.data.MatchSnapshot
import com.jchuang1977.supertictactoe.data.PreferencesRepository
import com.jchuang1977.supertictactoe.data.model.AppPreferences
import com.jchuang1977.supertictactoe.data.model.LoadState
import com.jchuang1977.supertictactoe.data.model.MatchStats
import com.jchuang1977.supertictactoe.data.model.OnlineOutcome
import com.jchuang1977.supertictactoe.data.model.SavedMatch
import com.jchuang1977.supertictactoe.data.model.SavedOnlineSession
import com.jchuang1977.supertictactoe.domain.ai.UltimateTttAi
import com.jchuang1977.supertictactoe.domain.engine.UltimateTttEngine
import com.jchuang1977.supertictactoe.domain.model.AiDifficulty
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.Move
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun pvpFlow_appliesMovePersistsAndUndoesCleanly() = runTest {
        val matchRepo = FakeMatchRepository()
        val prefsRepo = FakePreferencesRepository()
        val vm = GameViewModel(
            initialConfig = GameConfig(mode = GameMode.PVP),
            resumeSaved = false,
            matchRepository = matchRepo,
            preferencesRepository = prefsRepo,
            ai = DeterministicAi(),
            aiMinDelayMs = 0L,
            turnTimerEnabled = false,
        )
        advanceUntilIdle()

        vm.onCellClick(4, 2)
        advanceUntilIdle()

        val afterMove = vm.uiState.value as GameUiState.Content
        assertEquals(1, afterMove.gameState.moveCount)
        assertEquals(2, afterMove.gameState.activeBoardIndex)
        assertEquals(Player.O, afterMove.gameState.currentPlayer)
        assertTrue(afterMove.canUndo)
        assertEquals(1, matchRepo.saved?.moves?.size)

        vm.onUndo()
        advanceUntilIdle()

        val afterUndo = vm.uiState.value as GameUiState.Content
        assertEquals(0, afterUndo.gameState.moveCount)
        assertFalse(afterUndo.canUndo)
    }

    @Test
    fun pveFlow_triggersAiReplyAndUndoRevertsBothMoves() = runTest {
        val matchRepo = FakeMatchRepository()
        val prefsRepo = FakePreferencesRepository()
        val vm = GameViewModel(
            initialConfig = GameConfig(
                mode = GameMode.PVE,
                aiDifficulty = AiDifficulty.EASY,
                humanPlayer = Player.X,
            ),
            resumeSaved = false,
            matchRepository = matchRepo,
            preferencesRepository = prefsRepo,
            ai = DeterministicAi(),
            aiMinDelayMs = 0L,
            turnTimerEnabled = false,
        )
        advanceUntilIdle()

        // Human plays (4, 0) -> AI replies in board 0
        vm.onCellClick(4, 0)
        advanceUntilIdle()

        val afterAi = vm.uiState.value as GameUiState.Content
        assertEquals(2, afterAi.gameState.moveCount)
        assertEquals(Player.X, afterAi.gameState.currentPlayer)
        assertFalse(afterAi.isAiThinking)
        assertTrue(afterAi.canUndo)

        // Undo should revert both AI + Human moves back to Human's turn (0 moves)
        vm.onUndo()
        advanceUntilIdle()

        val afterUndo = vm.uiState.value as GameUiState.Content
        assertEquals(0, afterUndo.gameState.moveCount)
        assertEquals(Player.X, afterUndo.gameState.currentPlayer)
    }

    @Test
    fun undoWhileAiThinking_cancelsAiJobAndRevertsHumanMove() = runTest {
        val matchRepo = FakeMatchRepository()
        val prefsRepo = FakePreferencesRepository()
        val slowAi = object : UltimateTttAi {
            override suspend fun chooseMove(state: GameState, difficulty: AiDifficulty): Move? {
                delay(5_000L)
                return UltimateTttEngine.legalMoves(state).firstOrNull()
            }
        }
        val vm = GameViewModel(
            initialConfig = GameConfig(mode = GameMode.PVE, humanPlayer = Player.X),
            resumeSaved = false,
            matchRepository = matchRepo,
            preferencesRepository = prefsRepo,
            ai = slowAi,
            aiMinDelayMs = 0L,
            turnTimerEnabled = false,
        )
        advanceUntilIdle()

        vm.onCellClick(0, 1)
        // Before AI finishes 5000ms delay, user presses Undo
        vm.onUndo()
        advanceUntilIdle()

        val content = vm.uiState.value as GameUiState.Content
        assertEquals(0, content.gameState.moveCount)
        assertFalse(content.isAiThinking)
        assertEquals(Player.X, content.gameState.currentPlayer)
    }

    @Test
    fun turnTimer_expiresAfter30SecondsAndAwardsTimeoutWinToOpponent() = runTest {
        val matchRepo = FakeMatchRepository()
        val prefsRepo = FakePreferencesRepository()
        val vm = GameViewModel(
            initialConfig = GameConfig(mode = GameMode.PVP),
            resumeSaved = false,
            matchRepository = matchRepo,
            preferencesRepository = prefsRepo,
            ai = DeterministicAi(),
            aiMinDelayMs = 0L,
            turnTimerEnabled = true,
            turnTimeLimitSeconds = 30,
        )
        advanceUntilIdle()

        val ended = vm.uiState.value as GameUiState.Content
        assertEquals(0, ended.turnRemainingSeconds)
        assertEquals(Player.O, ended.timeoutWinner)
        assertTrue(ended.isMatchEnded)
        assertTrue(ended.showResultDialog)
        assertEquals(1, matchRepo.recordedResults)
    }

    private class DeterministicAi : UltimateTttAi {
        override suspend fun chooseMove(state: GameState, difficulty: AiDifficulty): Move? =
            UltimateTttEngine.legalMoves(state).firstOrNull()
    }

    private class FakePreferencesRepository : PreferencesRepository {
        private val flow = MutableStateFlow(AppPreferences())
        override val preferences: Flow<AppPreferences> = flow.asStateFlow()
        override suspend fun setThemeMode(mode: ThemeMode) {
            flow.value = flow.value.copy(themeMode = mode)
        }
        override suspend fun setHapticsEnabled(enabled: Boolean) {
            flow.value = flow.value.copy(hapticsEnabled = enabled)
        }
        override suspend fun setNickname(nickname: String) {
            flow.value = flow.value.copy(nickname = nickname)
        }
        override suspend fun getOrCreateClientId(): String = "test_client"
    }

    private class FakeMatchRepository : MatchRepository {
        var saved: SavedMatch? = null
        var recordedResults = 0
        private val stateFlow = MutableStateFlow<LoadState<MatchSnapshot>>(
            LoadState.Success(MatchSnapshot(null, null, MatchStats())),
        )
        override val snapshot: Flow<LoadState<MatchSnapshot>> = stateFlow.asStateFlow()
        override suspend fun loadSavedMatch(): SavedMatch? = saved
        override suspend fun saveOngoingMatch(state: GameState) {
            saved = if (state.moveHistory.isEmpty()) null else SavedMatch(state.config, state.moveHistory)
        }
        override suspend fun clearOngoingMatch() {
            saved = null
        }
        override suspend fun recordMatchResult(state: GameState, timeoutWinner: Player?) {
            recordedResults++
            saved = null
        }
        override suspend fun loadActiveOnlineSession(nowMs: Long): SavedOnlineSession? = null
        override suspend fun saveOnlineSession(session: SavedOnlineSession) = Unit
        override suspend fun clearOnlineSession() = Unit
        override suspend fun recordOnlineResult(outcome: OnlineOutcome) = Unit
        override suspend fun clearStats() = Unit
        override suspend fun resetAllData() {
            saved = null
        }
    }
}
