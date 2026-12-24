package com.jchuang1977.supertictactoe.ui.game.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme

@Composable
fun GlobalBoardView(
    gameState: GameState,
    isInputEnabled: Boolean,
    onCellClick: (boardIndex: Int, cellIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gameColors = SuperTttTheme.gameColors
    val spacing = SuperTttTheme.spacing

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val boardSize = minOf(maxWidth, maxHeight, 520.dp)
        Surface(
            modifier = Modifier.size(boardSize),
            shape = MaterialTheme.shapes.large,
            color = gameColors.globalBoardContainer,
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(spacing.boardOuterPadding),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(spacing.localBoardGap),
            ) {
                for (bigRow in 0..2) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(spacing.localBoardGap),
                    ) {
                        for (bigCol in 0..2) {
                            val boardIndex = bigRow * 3 + bigCol
                            val localBoard = gameState.boards[boardIndex]
                            val isActiveTarget = gameState.isBoardPlayable(boardIndex)
                            val lastMoveCell = gameState.lastMove
                                ?.takeIf { it.boardIndex == boardIndex }
                                ?.cellIndex

                            LocalBoardCard(
                                boardIndex = boardIndex,
                                board = localBoard,
                                isActiveTarget = isActiveTarget,
                                isInputEnabled = isInputEnabled,
                                lastMoveCellIndex = lastMoveCell,
                                onCellClick = onCellClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Global 3-in-a-row victory strike-through overlay
            val status = gameState.status
            if (status is GameStatus.Won) {
                val lineColor = if (status.winner == Player.X) {
                    gameColors.playerX
                } else {
                    gameColors.playerO
                }
                WinLineCanvas(
                    winLine = status.winLine,
                    color = lineColor,
                    strokeFraction = 0.036f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        }
    }
}
