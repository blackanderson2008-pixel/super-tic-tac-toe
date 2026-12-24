package com.jchuang1977.supertictactoe.domain.engine

import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.LocalBoard
import com.jchuang1977.supertictactoe.domain.model.LocalBoardStatus
import com.jchuang1977.supertictactoe.domain.model.Move
import com.jchuang1977.supertictactoe.domain.model.Player

/**
 * Pure stateless rules engine implementing standard Wikipedia Ultimate Tic-Tac-Toe rules:
 * 1. X starts first and may play in any of the 81 cells.
 * 2. The cell index played in a local board sends the opponent to the local board of the same index.
 * 3. A local board won (3-in-a-row) or completely filled (draw) is immediately closed.
 * 4. Drawn local boards count for neither player on the global board.
 * 5. Being sent to any closed local board (won or drawn) grants a Free Move in any open local board.
 * 6. First player to claim 3 local boards in a row on the global board wins; if no open local boards
 *    remain without a global winner, the game ends in a draw.
 */
object UltimateTttEngine {

    fun newGame(config: GameConfig = GameConfig()): GameState = GameState(config = config)

    fun isLegalMove(state: GameState, boardIndex: Int, cellIndex: Int): Boolean {
        if (state.status !is GameStatus.InProgress) return false
        if (boardIndex !in 0..8 || cellIndex !in 0..8) return false
        val targetBoard = state.boards[boardIndex]
        if (!targetBoard.isPlayable) return false
        if (state.activeBoardIndex != null && state.activeBoardIndex != boardIndex) return false
        return targetBoard.cells[cellIndex] == null
    }

    fun legalMoves(state: GameState): List<Move> {
        if (state.status !is GameStatus.InProgress) return emptyList()
        val candidateBoards = if (state.activeBoardIndex != null) {
            listOf(state.activeBoardIndex)
        } else {
            (0..8).filter { state.boards[it].isPlayable }
        }
        val moves = ArrayList<Move>(27)
        for (boardIndex in candidateBoards) {
            val board = state.boards[boardIndex]
            if (!board.isPlayable) continue
            for (cellIndex in 0..8) {
                if (board.cells[cellIndex] == null) {
                    moves.add(Move(boardIndex, cellIndex, state.currentPlayer))
                }
            }
        }
        return moves
    }

    fun tryApplyMove(state: GameState, boardIndex: Int, cellIndex: Int): GameState? {
        if (!isLegalMove(state, boardIndex, cellIndex)) return null
        return applyMoveUnchecked(state, boardIndex, cellIndex)
    }

    fun applyMove(state: GameState, boardIndex: Int, cellIndex: Int): GameState {
        require(isLegalMove(state, boardIndex, cellIndex)) {
            "Illegal move ($boardIndex, $cellIndex) for ${state.currentPlayer} " +
                "when activeBoardIndex=${state.activeBoardIndex} and status=${state.status}."
        }
        return applyMoveUnchecked(state, boardIndex, cellIndex)
    }

    fun undo(state: GameState, steps: Int = 1): GameState {
        if (steps <= 0 || state.moveHistory.isEmpty()) return state
        val remainingCount = (state.moveHistory.size - steps).coerceAtLeast(0)
        return replay(state.config, state.moveHistory.take(remainingCount))
    }

    fun replay(config: GameConfig, moves: List<Move>): GameState {
        var current = newGame(config)
        for (move in moves) {
            require(move.player == current.currentPlayer) {
                "Invalid replay move player: expected ${current.currentPlayer}, got ${move.player}"
            }
            current = applyMove(current, move.boardIndex, move.cellIndex)
        }
        return current
    }

    /**
     * Produces a deterministic SHA-256 hex fingerprint of the full game state
     * used to verify cross-device state consistency on every online move.
     */
    fun stateHash(state: GameState): String {
        val sb = StringBuilder(128)
        for (board in state.boards) {
            for (cell in board.cells) {
                sb.append(
                    when (cell) {
                        Player.X -> 'X'
                        Player.O -> 'O'
                        null -> '.'
                    },
                )
            }
            sb.append(
                when (val s = board.status) {
                    LocalBoardStatus.Open -> 'o'
                    is LocalBoardStatus.Won -> if (s.winner == Player.X) 'x' else 'y'
                    LocalBoardStatus.Draw -> 'd'
                },
            )
        }
        sb.append('|')
        sb.append(state.activeBoardIndex ?: -1)
        sb.append('|')
        sb.append(state.moveCount)
        sb.append('|')
        sb.append(state.currentPlayer.name)
        sb.append('|')
        sb.append(
            when (val gs = state.status) {
                GameStatus.InProgress -> "P"
                is GameStatus.Won -> "W${gs.winner.name}"
                GameStatus.Draw -> "D"
            },
        )
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(sb.toString().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun applyMoveUnchecked(state: GameState, boardIndex: Int, cellIndex: Int): GameState {
        val player = state.currentPlayer
        val oldBoard = state.boards[boardIndex]
        val updatedCells = oldBoard.cells.toMutableList().apply {
            this[cellIndex] = player
        }.toList()

        val localWin = WinLineDetector.findWin(updatedCells)
        val updatedLocalStatus = when {
            localWin != null -> LocalBoardStatus.Won(localWin.winner, localWin.winLine)
            updatedCells.all { it != null } -> LocalBoardStatus.Draw
            else -> LocalBoardStatus.Open
        }

        val updatedBoards = state.boards.toMutableList().apply {
            this[boardIndex] = LocalBoard(cells = updatedCells, status = updatedLocalStatus)
        }.toList()

        val globalWinners: List<Player?> = updatedBoards.map { it.winner }
        val globalWin = WinLineDetector.findWin(globalWinners)
        val updatedGameStatus = when {
            globalWin != null -> GameStatus.Won(globalWin.winner, globalWin.winLine)
            updatedBoards.none { it.isPlayable } -> GameStatus.Draw
            else -> GameStatus.InProgress
        }

        val nextActiveBoardIndex = if (updatedGameStatus is GameStatus.InProgress) {
            if (updatedBoards[cellIndex].isPlayable) cellIndex else null
        } else {
            null
        }

        val nextPlayer = if (updatedGameStatus is GameStatus.InProgress) {
            player.opponent()
        } else {
            player
        }

        return state.copy(
            boards = updatedBoards,
            currentPlayer = nextPlayer,
            activeBoardIndex = nextActiveBoardIndex,
            status = updatedGameStatus,
            moveHistory = state.moveHistory + Move(boardIndex, cellIndex, player),
        )
    }
}
