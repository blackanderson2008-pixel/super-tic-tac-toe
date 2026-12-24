package com.jchuang1977.supertictactoe.domain.model

import androidx.compose.runtime.Immutable

@Immutable
enum class WinLine(
    val first: Int,
    val second: Int,
    val third: Int,
) {
    ROW_0(0, 1, 2),
    ROW_1(3, 4, 5),
    ROW_2(6, 7, 8),
    COL_0(0, 3, 6),
    COL_1(1, 4, 7),
    COL_2(2, 5, 8),
    DIAG_MAIN(0, 4, 8),
    DIAG_ANTI(2, 4, 6);

    val indices: List<Int>
        get() = listOf(first, second, third)
}

@Immutable
sealed interface LocalBoardStatus {
    data object Open : LocalBoardStatus
    data class Won(val winner: Player, val winLine: WinLine) : LocalBoardStatus
    data object Draw : LocalBoardStatus
}

@Immutable
data class LocalBoard(
    val cells: List<Player?> = List(9) { null },
    val status: LocalBoardStatus = LocalBoardStatus.Open,
) {
    init {
        require(cells.size == 9) { "A local board must contain exactly 9 cells." }
    }

    val isPlayable: Boolean
        get() = status is LocalBoardStatus.Open

    val isClosed: Boolean
        get() = !isPlayable

    val winner: Player?
        get() = (status as? LocalBoardStatus.Won)?.winner
}

@Immutable
sealed interface GameStatus {
    data object InProgress : GameStatus
    data class Won(val winner: Player, val winLine: WinLine) : GameStatus
    data object Draw : GameStatus
}

@Immutable
data class GameState(
    val config: GameConfig = GameConfig(),
    val boards: List<LocalBoard> = List(9) { LocalBoard() },
    val currentPlayer: Player = Player.X,
    val activeBoardIndex: Int? = null,
    val status: GameStatus = GameStatus.InProgress,
    val moveHistory: List<Move> = emptyList(),
) {
    init {
        require(boards.size == 9) { "The global board must contain exactly 9 local boards." }
    }

    val lastMove: Move?
        get() = moveHistory.lastOrNull()

    val moveCount: Int
        get() = moveHistory.size

    val isFinished: Boolean
        get() = status !is GameStatus.InProgress

    val isFreeMove: Boolean
        get() = status is GameStatus.InProgress && activeBoardIndex == null && moveHistory.isNotEmpty()

    val isAiTurn: Boolean
        get() = status is GameStatus.InProgress &&
            config.mode == GameMode.PVE &&
            currentPlayer != config.humanPlayer

    fun isBoardPlayable(boardIndex: Int): Boolean {
        if (status !is GameStatus.InProgress) return false
        if (boardIndex !in 0..8) return false
        if (!boards[boardIndex].isPlayable) return false
        return activeBoardIndex == null || activeBoardIndex == boardIndex
    }
}
