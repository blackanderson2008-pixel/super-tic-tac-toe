package com.jchuang1977.supertictactoe.domain.engine

import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.LocalBoard
import com.jchuang1977.supertictactoe.domain.model.LocalBoardStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.domain.model.WinLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UltimateTttEngineTest {

    private val pvpConfig = GameConfig(mode = GameMode.PVP)

    @Test
    fun newGame_allowsXToPlayAnywhereOn81Cells() {
        val state = UltimateTttEngine.newGame(pvpConfig)
        assertEquals(Player.X, state.currentPlayer)
        assertNull(state.activeBoardIndex)
        assertFalse(state.isFreeMove)
        assertEquals(81, UltimateTttEngine.legalMoves(state).size)
        assertTrue(UltimateTttEngine.isLegalMove(state, 4, 4))
        assertTrue(UltimateTttEngine.isLegalMove(state, 0, 8))
    }

    @Test
    fun transmissionRule_restrictsOpponentToMatchingLocalBoard() {
        var state = UltimateTttEngine.newGame(pvpConfig)
        // X plays board 0, cell 2 (top-right) -> O must play in board 2
        state = UltimateTttEngine.applyMove(state, boardIndex = 0, cellIndex = 2)

        assertEquals(Player.O, state.currentPlayer)
        assertEquals(2, state.activeBoardIndex)
        assertFalse(state.isFreeMove)
        assertTrue(UltimateTttEngine.isLegalMove(state, 2, 0))
        assertFalse(UltimateTttEngine.isLegalMove(state, 0, 1))
        assertNull(UltimateTttEngine.tryApplyMove(state, 0, 1))
        assertEquals(9, UltimateTttEngine.legalMoves(state).size)
    }

    @Test
    fun winningLocalBoard_closesBoardAndGrantsFreeMoveWhenSentThere() {
        var state = UltimateTttEngine.newGame(pvpConfig)
        // Build a win for X in board 0 (cells 0, 1, 2):
        // 1. X plays (0, 0) -> O goes to board 0
        state = UltimateTttEngine.applyMove(state, 0, 0)
        // 2. O plays (0, 3) -> X goes to board 3
        state = UltimateTttEngine.applyMove(state, 0, 3)
        // 3. X plays (3, 0) -> O goes to board 0
        state = UltimateTttEngine.applyMove(state, 3, 0)
        // 4. O plays (0, 4) -> X goes to board 4
        state = UltimateTttEngine.applyMove(state, 0, 4)
        // 5. X plays (4, 0) -> O goes to board 0
        state = UltimateTttEngine.applyMove(state, 4, 0)
        // 6. O plays (0, 8) -> X goes to board 8
        state = UltimateTttEngine.applyMove(state, 0, 8)
        // 7. X plays (8, 0) -> O goes to board 0
        state = UltimateTttEngine.applyMove(state, 8, 0)
        // 8. O plays (0, 7) -> X goes to board 7
        state = UltimateTttEngine.applyMove(state, 0, 7)
        // 9. X plays (7, 0) -> O goes to board 0 (Wait: let X play into 0 twice)
        // Instead let's set up X's 2nd and 3rd mark in board 0 directly through valid play:
        var s = UltimateTttEngine.newGame(pvpConfig)
        s = UltimateTttEngine.applyMove(s, 0, 1) // X(0,1) -> O in 1
        s = UltimateTttEngine.applyMove(s, 1, 0) // O(1,0) -> X in 0
        s = UltimateTttEngine.applyMove(s, 0, 2) // X(0,2) -> O in 2
        s = UltimateTttEngine.applyMove(s, 2, 0) // O(2,0) -> X in 0
        // Now X plays (0, 0) -> completes ROW_0 (0,1,2) in board 0 AND points to board 0!
        s = UltimateTttEngine.applyMove(s, 0, 0)

        val board0Status = s.boards[0].status
        assertTrue(board0Status is LocalBoardStatus.Won)
        assertEquals(Player.X, (board0Status as LocalBoardStatus.Won).winner)
        assertEquals(WinLine.ROW_0, board0Status.winLine)
        assertTrue(s.boards[0].isClosed)

        // Because X sent O to board 0 which was JUST won/closed, O gets a Free Move!
        assertEquals(Player.O, s.currentPlayer)
        assertNull(s.activeBoardIndex)
        assertTrue(s.isFreeMove)

        // O cannot play in closed board 0 even though it still has empty cells (3..8)
        assertFalse(UltimateTttEngine.isLegalMove(s, 0, 4))
        // O CAN play in any other open board (e.g., board 5)
        assertTrue(UltimateTttEngine.isLegalMove(s, 5, 4))
    }

    @Test
    fun drawnLocalBoard_countsForNeitherPlayerAndGrantsFreeMoveWhenSentThere() {
        // Construct a board 4 with 8 cells filled so next X move at cell 8 draws board 4:
        // X O X
        // X O O
        // O X _  -> X plays cell 8 -> draw!
        val almostDrawBoard = LocalBoard(
            cells = listOf(
                Player.X, Player.O, Player.X,
                Player.X, Player.O, Player.O,
                Player.O, Player.X, null,
            ),
            status = LocalBoardStatus.Open,
        )
        val boards = List(9) { idx -> if (idx == 4) almostDrawBoard else LocalBoard() }
        val preState = GameState(
            config = pvpConfig,
            boards = boards,
            currentPlayer = Player.X,
            activeBoardIndex = 4,
            status = GameStatus.InProgress,
        )

        val afterDraw = UltimateTttEngine.applyMove(preState, boardIndex = 4, cellIndex = 8)
        assertEquals(LocalBoardStatus.Draw, afterDraw.boards[4].status)
        assertNull(afterDraw.boards[4].winner)
        assertEquals(8, afterDraw.activeBoardIndex) // board 8 is open

        // Now O plays (8, 4) sending X back to the drawn board 4 -> X gets a Free Move!
        val afterSentToDraw = UltimateTttEngine.applyMove(afterDraw, boardIndex = 8, cellIndex = 4)
        assertEquals(Player.X, afterSentToDraw.currentPlayer)
        assertNull(afterSentToDraw.activeBoardIndex)
        assertTrue(afterSentToDraw.isFreeMove)
        assertFalse(UltimateTttEngine.isLegalMove(afterSentToDraw, 4, 8))
        assertTrue(UltimateTttEngine.isLegalMove(afterSentToDraw, 0, 0))
    }

    @Test
    fun globalWin_triggersImmediatelyWhenThreeLocalBoardsConnected() {
        // Boards 0 and 1 already won by X; board 2 needs only cell 2 for X to complete ROW_0 globally.
        val wonByX = LocalBoard(
            cells = listOf(Player.X, Player.X, Player.X, null, null, null, null, null, null),
            status = LocalBoardStatus.Won(Player.X, WinLine.ROW_0),
        )
        val board2AlmostWon = LocalBoard(
            cells = listOf(Player.X, Player.X, null, Player.O, Player.O, null, null, null, null),
            status = LocalBoardStatus.Open,
        )
        val boards = List(9) { idx ->
            when (idx) {
                0, 1 -> wonByX
                2 -> board2AlmostWon
                else -> LocalBoard()
            }
        }
        val state = GameState(
            config = pvpConfig,
            boards = boards,
            currentPlayer = Player.X,
            activeBoardIndex = 2,
            status = GameStatus.InProgress,
        )

        val finalState = UltimateTttEngine.applyMove(state, boardIndex = 2, cellIndex = 2)
        assertTrue(finalState.status is GameStatus.Won)
        val won = finalState.status as GameStatus.Won
        assertEquals(Player.X, won.winner)
        assertEquals(WinLine.ROW_0, won.winLine)
        assertNull(finalState.activeBoardIndex)
        assertTrue(UltimateTttEngine.legalMoves(finalState).isEmpty())
    }

    @Test
    fun drawnLocalBoard_cannotBeUsedToFormGlobalWin() {
        val wonByX = LocalBoard(status = LocalBoardStatus.Won(Player.X, WinLine.ROW_0))
        val drawnBoard = LocalBoard(
            cells = listOf(
                Player.X, Player.O, Player.X,
                Player.X, Player.O, Player.O,
                Player.O, Player.X, Player.X,
            ),
            status = LocalBoardStatus.Draw,
        )
        val board2AlmostWon = LocalBoard(
            cells = listOf(Player.X, Player.X, null, null, null, null, null, null, null),
            status = LocalBoardStatus.Open,
        )
        // Row 0 has: X, Draw, (about to be X) -> NOT a global win!
        val boards = List(9) { idx ->
            when (idx) {
                0 -> wonByX
                1 -> drawnBoard
                2 -> board2AlmostWon
                else -> LocalBoard()
            }
        }
        val state = GameState(
            config = pvpConfig,
            boards = boards,
            currentPlayer = Player.X,
            activeBoardIndex = 2,
        )

        val next = UltimateTttEngine.applyMove(state, 2, 2)
        assertEquals(GameStatus.InProgress, next.status)
    }

    @Test
    fun globalDraw_triggersWhenLastOpenBoardClosesWithoutGlobalWinner() {
        val wonByX = LocalBoard(status = LocalBoardStatus.Won(Player.X, WinLine.ROW_0))
        val wonByO = LocalBoard(status = LocalBoardStatus.Won(Player.O, WinLine.ROW_0))
        val drawn = LocalBoard(status = LocalBoardStatus.Draw)
        val lastOpenAlmostDraw = LocalBoard(
            cells = listOf(
                Player.X, Player.O, Player.X,
                Player.X, Player.O, Player.O,
                Player.O, Player.X, null,
            ),
            status = LocalBoardStatus.Open,
        )
        // Global layout:
        // X O X
        // O X O
        // O Draw (lastOpen -> Draw)
        val boards = listOf(
            wonByX, wonByO, wonByX,
            wonByO, wonByX, wonByO,
            wonByO, drawn, lastOpenAlmostDraw,
        )
        val state = GameState(
            config = pvpConfig,
            boards = boards,
            currentPlayer = Player.X,
            activeBoardIndex = 8,
        )

        val finalState = UltimateTttEngine.applyMove(state, 8, 8)
        assertEquals(GameStatus.Draw, finalState.status)
        assertTrue(UltimateTttEngine.legalMoves(finalState).isEmpty())
    }

    @Test
    fun undoAndReplay_restoreExactPreviousState() {
        val initial = UltimateTttEngine.newGame(pvpConfig)
        val s1 = UltimateTttEngine.applyMove(initial, 4, 2)
        val s2 = UltimateTttEngine.applyMove(s1, 2, 7)
        val s3 = UltimateTttEngine.applyMove(s2, 7, 4)

        assertEquals(s2, UltimateTttEngine.undo(s3, steps = 1))
        assertEquals(s1, UltimateTttEngine.undo(s3, steps = 2))
        assertEquals(initial, UltimateTttEngine.undo(s3, steps = 5))
        assertEquals(s3, UltimateTttEngine.replay(pvpConfig, s3.moveHistory))
    }
}
