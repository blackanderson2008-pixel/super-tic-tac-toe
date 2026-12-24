package com.jchuang1977.supertictactoe.domain.ai

import com.jchuang1977.supertictactoe.domain.engine.UltimateTttEngine
import com.jchuang1977.supertictactoe.domain.model.AiDifficulty
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.LocalBoard
import com.jchuang1977.supertictactoe.domain.model.LocalBoardStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.domain.model.WinLine
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AlphaBetaAiTest {

    @Test
    fun allDifficulties_returnLegalMovesOnInitialAndMidGameStates() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val ai = AlphaBetaAi(dispatcher = dispatcher, random = Random(42), hardBudgetMs = 200L)
        val initial = UltimateTttEngine.newGame(GameConfig(mode = GameMode.PVE))
        val afterFirst = UltimateTttEngine.applyMove(initial, 4, 2)

        for (difficulty in AiDifficulty.entries) {
            val move1 = ai.chooseMove(initial, difficulty)
            assertNotNull(move1)
            assertTrue(UltimateTttEngine.isLegalMove(initial, move1!!.boardIndex, move1.cellIndex))

            val move2 = ai.chooseMove(afterFirst, difficulty)
            assertNotNull(move2)
            assertEquals(2, move2!!.boardIndex)
            assertTrue(UltimateTttEngine.isLegalMove(afterFirst, move2.boardIndex, move2.cellIndex))
        }
    }

    @Test
    fun aiTakesImmediateGlobalWinningMove() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val ai = AlphaBetaAi(dispatcher = dispatcher, random = Random(7), hardBudgetMs = 200L)
        val wonByO = LocalBoard(status = LocalBoardStatus.Won(Player.O, WinLine.ROW_0))
        val board6AlmostWon = LocalBoard(
            cells = listOf(Player.O, Player.O, null, Player.X, null, null, null, null, null),
            status = LocalBoardStatus.Open,
        )
        // O already owns boards 0 and 3 (COL_0); winning board 6 via cell 2 wins the game!
        val boards = List(9) { idx ->
            when (idx) {
                0, 3 -> wonByO
                6 -> board6AlmostWon
                else -> LocalBoard()
            }
        }
        val state = GameState(
            config = GameConfig(mode = GameMode.PVE, humanPlayer = Player.X),
            boards = boards,
            currentPlayer = Player.O,
            activeBoardIndex = 6,
            status = GameStatus.InProgress,
        )

        for (difficulty in AiDifficulty.entries) {
            val move = ai.chooseMove(state, difficulty)
            assertNotNull(move)
            assertEquals(6, move!!.boardIndex)
            assertEquals(2, move.cellIndex)
        }
    }

    @Test
    fun mediumAndHardAi_blockImmediateGlobalWinThreat() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val ai = AlphaBetaAi(dispatcher = dispatcher, random = Random(1), hardBudgetMs = 250L)
        val wonByX = LocalBoard(status = LocalBoardStatus.Won(Player.X, WinLine.ROW_0))
        val drawn = LocalBoard(status = LocalBoardStatus.Draw)
        // X owns boards 0 and 1. All other boards (3..8) are drawn/closed.
        // Board 2 is the only open board and X threatens (0, 1, 2) to win globally.
        // Any move by O other than cell 2 sends X to a closed board (Free Move) -> X plays (2, 2) and wins immediately!
        val board2Threat = LocalBoard(
            cells = listOf(Player.X, Player.X, null, Player.O, null, null, null, null, null),
            status = LocalBoardStatus.Open,
        )
        val boards = List(9) { idx ->
            when (idx) {
                0, 1 -> wonByX
                2 -> board2Threat
                else -> drawn
            }
        }
        val state = GameState(
            config = GameConfig(mode = GameMode.PVE, humanPlayer = Player.X),
            boards = boards,
            currentPlayer = Player.O,
            activeBoardIndex = 2,
            status = GameStatus.InProgress,
        )

        val medMove = ai.chooseMove(state, AiDifficulty.MEDIUM)
        val hardMove = ai.chooseMove(state, AiDifficulty.HARD)
        assertEquals(2, medMove?.cellIndex)
        assertEquals(2, hardMove?.cellIndex)
    }

    @Test
    fun finishedGame_returnsNull() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val ai = AlphaBetaAi(dispatcher = dispatcher)
        val finished = GameState(status = GameStatus.Draw)
        assertNull(ai.chooseMove(finished))
    }
}
