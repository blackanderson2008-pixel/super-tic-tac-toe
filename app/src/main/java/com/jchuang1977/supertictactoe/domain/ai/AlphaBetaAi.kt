package com.jchuang1977.supertictactoe.domain.ai

import com.jchuang1977.supertictactoe.domain.engine.UltimateTttEngine
import com.jchuang1977.supertictactoe.domain.model.AiDifficulty
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.Move
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.random.Random

class AlphaBetaAi(
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val random: Random = Random.Default,
    private val hardBudgetMs: Long = 450L,
) : UltimateTttAi {

    private companion object {
        const val WIN_SCORE = 1_000_000
        const val INF = 2_000_000
        val POS_PRIORITY = intArrayOf(3, 1, 3, 1, 5, 1, 3, 1, 3)
    }

    override suspend fun chooseMove(
        state: GameState,
        difficulty: AiDifficulty,
    ): Move? = withContext(dispatcher) {
        if (state.status !is GameStatus.InProgress) return@withContext null
        val legal = UltimateTttEngine.legalMoves(state)
        if (legal.isEmpty()) return@withContext null
        if (legal.size == 1) return@withContext legal.first()

        val aiCode = state.currentPlayer.toCode()
        val fastBoard = FastBoard.fromGameState(state)

        // Immediate winning move check across all difficulties
        findImmediateGlobalWin(fastBoard, legal, aiCode)?.let { return@withContext it }

        when (difficulty) {
            AiDifficulty.EASY -> chooseEasyMove(fastBoard, legal, aiCode)
            AiDifficulty.MEDIUM -> chooseFixedDepthMove(fastBoard, legal, aiCode, maxDepth = 3, jitter = 12)
            AiDifficulty.HARD -> chooseIterativeDeepeningMove(fastBoard, legal, aiCode)
        }
    }

    private fun findImmediateGlobalWin(
        board: FastBoard,
        legal: List<Move>,
        playerCode: Int,
    ): Move? {
        for (move in legal) {
            val token = board.applyMoveInPlace(move.boardIndex, move.cellIndex, playerCode)
            val wins = board.checkGlobalWinner() == playerCode
            board.undoMoveInPlace(token)
            if (wins) return move
        }
        return null
    }

    private fun chooseEasyMove(
        board: FastBoard,
        legal: List<Move>,
        aiCode: Int,
    ): Move {
        // 45% of the time pick a simple 1-ply heuristic move; otherwise pick randomly
        if (random.nextFloat() < 0.45f) {
            var bestScore = Int.MIN_VALUE
            val bestMoves = ArrayList<Move>()
            val oppCode = opponentCode(aiCode)
            for (move in legal) {
                val token = board.applyMoveInPlace(move.boardIndex, move.cellIndex, aiCode)
                val score = HeuristicEvaluator.evaluate(board, aiCode, oppCode)
                board.undoMoveInPlace(token)
                if (score > bestScore) {
                    bestScore = score
                    bestMoves.clear()
                    bestMoves.add(move)
                } else if (score == bestScore) {
                    bestMoves.add(move)
                }
            }
            if (bestMoves.isNotEmpty()) {
                return bestMoves[random.nextInt(bestMoves.size)]
            }
        }
        return legal[random.nextInt(legal.size)]
    }

    private suspend fun chooseFixedDepthMove(
        board: FastBoard,
        legal: List<Move>,
        aiCode: Int,
        maxDepth: Int,
        jitter: Int,
    ): Move {
        val searchState = SearchBudget(deadlineNanos = Long.MAX_VALUE)
        val ordered = orderMoves(board, legal, aiCode)
        val oppCode = opponentCode(aiCode)

        val scoredMoves = ArrayList<Pair<Move, Int>>(ordered.size)
        var bestScore = -INF
        var alpha = -INF

        for (move in ordered) {
            currentCoroutineContext().ensureActive()
            val token = board.applyMoveInPlace(move.boardIndex, move.cellIndex, aiCode)
            val score = alphaBeta(
                board = board,
                depth = maxDepth - 1,
                ply = 1,
                alpha = alpha,
                beta = INF,
                maximizing = false,
                aiCode = aiCode,
                sideToMove = oppCode,
                budget = searchState,
            )
            board.undoMoveInPlace(token)
            scoredMoves.add(move to score)
            if (score > bestScore) {
                bestScore = score
            }
            if (score > alpha) {
                alpha = score - jitter
            }
        }

        val threshold = bestScore - jitter
        val topCandidates = scoredMoves.filter { it.second >= threshold }.map { it.first }
        return topCandidates[random.nextInt(topCandidates.size)]
    }

    private suspend fun chooseIterativeDeepeningMove(
        board: FastBoard,
        legal: List<Move>,
        aiCode: Int,
    ): Move {
        val deadline = System.nanoTime() + hardBudgetMs * 1_000_000L
        val oppCode = opponentCode(aiCode)
        var ordered = orderMoves(board, legal, aiCode)
        var bestMove = ordered.first()

        // Search depth 2..7 while time remains; keep best move from last completed depth
        for (depth in 2..7) {
            currentCoroutineContext().ensureActive()
            val budget = SearchBudget(deadlineNanos = deadline)
            var currentBestMove = ordered.first()
            var currentBestScore = -INF
            var alpha = -INF
            var completed = true

            for (move in ordered) {
                currentCoroutineContext().ensureActive()
                val token = board.applyMoveInPlace(move.boardIndex, move.cellIndex, aiCode)
                val score = alphaBeta(
                    board = board,
                    depth = depth - 1,
                    ply = 1,
                    alpha = alpha,
                    beta = INF,
                    maximizing = false,
                    aiCode = aiCode,
                    sideToMove = oppCode,
                    budget = budget,
                )
                board.undoMoveInPlace(token)

                if (budget.timedOut) {
                    completed = false
                    break
                }

                if (score > currentBestScore) {
                    currentBestScore = score
                    currentBestMove = move
                }
                if (score > alpha) {
                    alpha = score
                }
            }

            if (completed) {
                bestMove = currentBestMove
                // Promote principal variation move to front for next iteration
                ordered = buildList(ordered.size) {
                    add(bestMove)
                    for (m in ordered) {
                        if (m != bestMove) add(m)
                    }
                }
                // Found forced win; no need to search deeper
                if (currentBestScore >= WIN_SCORE - 100) break
            } else {
                break
            }
        }

        return bestMove
    }

    private suspend fun alphaBeta(
        board: FastBoard,
        depth: Int,
        ply: Int,
        alpha: Int,
        beta: Int,
        maximizing: Boolean,
        aiCode: Int,
        sideToMove: Int,
        budget: SearchBudget,
    ): Int {
        budget.nodes++
        if ((budget.nodes and 255) == 0) {
            currentCoroutineContext().ensureActive()
            if (System.nanoTime() >= budget.deadlineNanos) {
                budget.timedOut = true
                return 0
            }
        }

        val winner = board.checkGlobalWinner()
        if (winner == aiCode) return WIN_SCORE - ply
        if (winner != CELL_EMPTY) return -WIN_SCORE + ply
        if (!board.hasOpenBoard()) return 0
        if (depth == 0) return HeuristicEvaluator.evaluate(board, aiCode, sideToMove)

        var a = alpha
        var b = beta
        val nextSide = opponentCode(sideToMove)

        val moves = generateEncodedMoves(board, sideToMove)
        if (moves.isEmpty()) return 0

        if (maximizing) {
            var best = -INF
            for (encoded in moves) {
                val boardIdx = encoded ushr 4
                val cellIdx = encoded and 0xF
                val token = board.applyMoveInPlace(boardIdx, cellIdx, sideToMove)
                val value = alphaBeta(board, depth - 1, ply + 1, a, b, false, aiCode, nextSide, budget)
                board.undoMoveInPlace(token)
                if (budget.timedOut) return 0
                if (value > best) best = value
                if (best > a) a = best
                if (a >= b) break
            }
            return best
        } else {
            var best = INF
            for (encoded in moves) {
                val boardIdx = encoded ushr 4
                val cellIdx = encoded and 0xF
                val token = board.applyMoveInPlace(boardIdx, cellIdx, sideToMove)
                val value = alphaBeta(board, depth - 1, ply + 1, a, b, true, aiCode, nextSide, budget)
                board.undoMoveInPlace(token)
                if (budget.timedOut) return 0
                if (value < best) best = value
                if (best < b) b = best
                if (a >= b) break
            }
            return best
        }
    }

    private fun orderMoves(board: FastBoard, moves: List<Move>, side: Int): List<Move> {
        return moves.sortedByDescending { move ->
            scoreMoveForOrdering(board, move.boardIndex, move.cellIndex, side)
        }
    }

    private fun generateEncodedMoves(board: FastBoard, side: Int): IntArray {
        val countEstimate = if (board.activeBoard != -1) 9 else 32
        val rawMoves = IntArray(81)
        val scores = IntArray(81)
        var size = 0

        if (board.activeBoard != -1) {
            val b = board.activeBoard
            if (board.localStatus[b] == CELL_EMPTY) {
                val offset = b * 9
                for (c in 0..8) {
                    if (board.cells[offset + c] == CELL_EMPTY) {
                        rawMoves[size] = (b shl 4) or c
                        scores[size] = scoreMoveForOrdering(board, b, c, side)
                        size++
                    }
                }
            }
        } else {
            for (b in 0..8) {
                if (board.localStatus[b] != CELL_EMPTY) continue
                val offset = b * 9
                for (c in 0..8) {
                    if (board.cells[offset + c] == CELL_EMPTY) {
                        rawMoves[size] = (b shl 4) or c
                        scores[size] = scoreMoveForOrdering(board, b, c, side)
                        size++
                    }
                }
            }
        }

        // Insertion sort descending by heuristic move ordering score (fast for small arrays)
        for (i in 1 until size) {
            val keyMove = rawMoves[i]
            val keyScore = scores[i]
            var j = i - 1
            while (j >= 0 && scores[j] < keyScore) {
                rawMoves[j + 1] = rawMoves[j]
                scores[j + 1] = scores[j]
                j--
            }
            rawMoves[j + 1] = keyMove
            scores[j + 1] = keyScore
        }

        val result = IntArray(size)
        rawMoves.copyInto(result, endIndex = size)
        return result
    }

    private fun scoreMoveForOrdering(
        board: FastBoard,
        boardIndex: Int,
        cellIndex: Int,
        side: Int,
    ): Int {
        var priority = POS_PRIORITY[boardIndex] * 3 + POS_PRIORITY[cellIndex] * 2
        val offset = boardIndex * 9

        // Check if this move wins the local board
        board.cells[offset + cellIndex] = side
        val winsLocal = board.checkLocalWin(boardIndex, side)
        board.cells[offset + cellIndex] = CELL_EMPTY
        if (winsLocal) priority += 120

        // Check if this move blocks opponent from winning the local board
        val opp = opponentCode(side)
        board.cells[offset + cellIndex] = opp
        val blocksLocal = board.checkLocalWin(boardIndex, opp)
        board.cells[offset + cellIndex] = CELL_EMPTY
        if (blocksLocal) priority += 70

        // Penalize sending opponent to a closed board (giving them a free move)
        val sendsToClosed = board.localStatus[cellIndex] != CELL_EMPTY ||
            (winsLocal && cellIndex == boardIndex)
        if (sendsToClosed) priority -= 50

        return priority
    }

    private class SearchBudget(
        val deadlineNanos: Long,
        var nodes: Int = 0,
        var timedOut: Boolean = false,
    )
}
