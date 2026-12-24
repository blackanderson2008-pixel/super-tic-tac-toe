package com.jchuang1977.supertictactoe.domain.ai

import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.LocalBoardStatus
import com.jchuang1977.supertictactoe.domain.model.Player

internal const val CELL_EMPTY = 0
internal const val CELL_X = 1
internal const val CELL_O = 2
internal const val STATUS_DRAW = 3

internal fun Player.toCode(): Int = if (this == Player.X) CELL_X else CELL_O
internal fun opponentCode(playerCode: Int): Int = if (playerCode == CELL_X) CELL_O else CELL_X

internal class FastBoard(
    val cells: IntArray,
    val localStatus: IntArray,
    val localFilled: IntArray,
    var activeBoard: Int,
) {
    fun copy(): FastBoard = FastBoard(
        cells = cells.copyOf(),
        localStatus = localStatus.copyOf(),
        localFilled = localFilled.copyOf(),
        activeBoard = activeBoard,
    )

    fun hasOpenBoard(): Boolean {
        for (i in 0..8) {
            if (localStatus[i] == CELL_EMPTY) return true
        }
        return false
    }

    fun checkGlobalWinner(): Int {
        for (line in WIN_LINES) {
            val a = localStatus[line[0]]
            if (a == CELL_X || a == CELL_O) {
                if (a == localStatus[line[1]] && a == localStatus[line[2]]) {
                    return a
                }
            }
        }
        return CELL_EMPTY
    }

    fun applyMoveInPlace(boardIndex: Int, cellIndex: Int, player: Int): UndoToken {
        val prevActive = activeBoard
        val prevStatus = localStatus[boardIndex]
        val offset = boardIndex * 9
        cells[offset + cellIndex] = player
        localFilled[boardIndex]++

        if (checkLocalWin(boardIndex, player)) {
            localStatus[boardIndex] = player
        } else if (localFilled[boardIndex] == 9) {
            localStatus[boardIndex] = STATUS_DRAW
        }

        activeBoard = if (localStatus[cellIndex] == CELL_EMPTY) cellIndex else -1
        return UndoToken(boardIndex, cellIndex, prevActive, prevStatus)
    }

    fun undoMoveInPlace(token: UndoToken) {
        val offset = token.boardIndex * 9
        cells[offset + token.cellIndex] = CELL_EMPTY
        localFilled[token.boardIndex]--
        localStatus[token.boardIndex] = token.prevLocalStatus
        activeBoard = token.prevActiveBoard
    }

    fun checkLocalWin(boardIndex: Int, player: Int): Boolean {
        val offset = boardIndex * 9
        for (line in WIN_LINES) {
            if (
                cells[offset + line[0]] == player &&
                cells[offset + line[1]] == player &&
                cells[offset + line[2]] == player
            ) {
                return true
            }
        }
        return false
    }

    data class UndoToken(
        val boardIndex: Int,
        val cellIndex: Int,
        val prevActiveBoard: Int,
        val prevLocalStatus: Int,
    )

    companion object {
        val WIN_LINES: Array<IntArray> = arrayOf(
            intArrayOf(0, 1, 2),
            intArrayOf(3, 4, 5),
            intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6),
            intArrayOf(1, 4, 7),
            intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8),
            intArrayOf(2, 4, 6),
        )

        fun fromGameState(state: GameState): FastBoard {
            val cells = IntArray(81)
            val localStatus = IntArray(9)
            val localFilled = IntArray(9)

            for (b in 0..8) {
                val board = state.boards[b]
                localStatus[b] = when (val status = board.status) {
                    LocalBoardStatus.Open -> CELL_EMPTY
                    is LocalBoardStatus.Won -> status.winner.toCode()
                    LocalBoardStatus.Draw -> STATUS_DRAW
                }
                var count = 0
                val offset = b * 9
                for (c in 0..8) {
                    val mark = board.cells[c]
                    if (mark != null) {
                        cells[offset + c] = mark.toCode()
                        count++
                    }
                }
                localFilled[b] = count
            }

            return FastBoard(
                cells = cells,
                localStatus = localStatus,
                localFilled = localFilled,
                activeBoard = state.activeBoardIndex ?: -1,
            )
        }
    }
}

internal object HeuristicEvaluator {
    private val BOARD_WEIGHTS = intArrayOf(
        3, 2, 3,
        2, 4, 2,
        3, 2, 3,
    )

    private val CELL_WEIGHTS = intArrayOf(
        2, 1, 2,
        1, 4, 1,
        2, 1, 2,
    )

    fun evaluate(board: FastBoard, aiPlayer: Int, sideToMove: Int): Int {
        val opp = opponentCode(aiPlayer)
        var score = 0

        // 1. Evaluate global board lines (3x3 macro structure)
        for (line in FastBoard.WIN_LINES) {
            var aiCount = 0
            var oppCount = 0
            var blocked = false
            for (idx in line) {
                when (board.localStatus[idx]) {
                    aiPlayer -> aiCount++
                    opp -> oppCount++
                    STATUS_DRAW -> blocked = true
                }
            }
            if (!blocked) {
                if (aiCount > 0 && oppCount == 0) {
                    score += when (aiCount) {
                        2 -> 380
                        1 -> 45
                        else -> 0
                    }
                } else if (oppCount > 0 && aiCount == 0) {
                    score -= when (oppCount) {
                        2 -> 380
                        1 -> 45
                        else -> 0
                    }
                }
            }
        }

        // 2. Evaluate each local board (won control or internal threats)
        for (b in 0..8) {
            val weight = BOARD_WEIGHTS[b]
            when (board.localStatus[b]) {
                aiPlayer -> score += 120 * weight
                opp -> score -= 120 * weight
                CELL_EMPTY -> {
                    score += evaluateLocalBoard(board.cells, b * 9, aiPlayer, opp) * weight
                }
            }
        }

        // 3. Free-move advantage for whoever is about to move
        if (board.activeBoard == -1) {
            score += if (sideToMove == aiPlayer) 55 else -55
        }

        return score
    }

    private fun evaluateLocalBoard(
        cells: IntArray,
        offset: Int,
        aiPlayer: Int,
        opp: Int,
    ): Int {
        var localScore = 0
        for (c in 0..8) {
            when (cells[offset + c]) {
                aiPlayer -> localScore += CELL_WEIGHTS[c]
                opp -> localScore -= CELL_WEIGHTS[c]
            }
        }
        for (line in FastBoard.WIN_LINES) {
            var aiCount = 0
            var oppCount = 0
            for (idx in line) {
                when (cells[offset + idx]) {
                    aiPlayer -> aiCount++
                    opp -> oppCount++
                }
            }
            if (aiCount == 2 && oppCount == 0) localScore += 18
            else if (oppCount == 2 && aiCount == 0) localScore -= 18
        }
        return localScore
    }
}
