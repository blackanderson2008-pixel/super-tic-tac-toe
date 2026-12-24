package com.jchuang1977.supertictactoe.ui.game.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jchuang1977.supertictactoe.R
import com.jchuang1977.supertictactoe.domain.model.LocalBoard
import com.jchuang1977.supertictactoe.domain.model.LocalBoardStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme

@Composable
fun LocalBoardCard(
    boardIndex: Int,
    board: LocalBoard,
    isActiveTarget: Boolean,
    isInputEnabled: Boolean,
    lastMoveCellIndex: Int?,
    onCellClick: (boardIndex: Int, cellIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gameColors = SuperTttTheme.gameColors
    val spacing = SuperTttTheme.spacing
    val reduceMotion = SuperTttTheme.reduceMotion
    val animDuration = if (reduceMotion) 0 else 180

    val targetContainerColor = when (val status = board.status) {
        is LocalBoardStatus.Won -> if (status.winner == Player.X) {
            gameColors.playerXContainer
        } else {
            gameColors.playerOContainer
        }
        LocalBoardStatus.Draw -> gameColors.drawBoardSurface
        LocalBoardStatus.Open -> if (isActiveTarget) {
            gameColors.activeBoardSurface
        } else {
            gameColors.inactiveBoardSurface
        }
    }

    val targetBorderColor = when (val status = board.status) {
        is LocalBoardStatus.Won -> if (status.winner == Player.X) {
            gameColors.playerXBorder
        } else {
            gameColors.playerOBorder
        }
        LocalBoardStatus.Draw -> gameColors.inactiveBoardBorder
        LocalBoardStatus.Open -> if (isActiveTarget) {
            gameColors.activeBoardBorder
        } else {
            gameColors.inactiveBoardBorder
        }
    }

    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = tween(animDuration),
        label = "localBoardBg",
    )
    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = tween(animDuration),
        label = "localBoardBorder",
    )

    val borderWidth = if (isActiveTarget && board.isPlayable) {
        spacing.activeBorderWidth
    } else {
        spacing.inactiveBorderWidth
    }

    val boardName = stringResource(boardPositionNameRes(boardIndex))
    val closedA11y = when (val status = board.status) {
        is LocalBoardStatus.Won -> stringResource(R.string.a11y_board_won, boardName, status.winner.name)
        LocalBoardStatus.Draw -> stringResource(R.string.a11y_board_draw, boardName)
        LocalBoardStatus.Open -> null
    }

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .then(
                if (closedA11y != null) {
                    Modifier.semantics(mergeDescendants = true) {
                        contentDescription = closedA11y
                    }
                } else {
                    Modifier
                },
            ),
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(spacing.localBoardPadding),
        ) {
            val gridAlpha = when (board.status) {
                LocalBoardStatus.Open -> if (isActiveTarget) 1f else 0.72f
                is LocalBoardStatus.Won -> 0.18f
                LocalBoardStatus.Draw -> 0.25f
            }

            // Underlying 3x3 cells grid
            LocalCellGrid(
                boardIndex = boardIndex,
                boardName = boardName,
                board = board,
                isActiveTarget = isActiveTarget,
                isInputEnabled = isInputEnabled,
                lastMoveCellIndex = lastMoveCellIndex,
                dividerColor = gameColors.cellDivider,
                onCellClick = onCellClick,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(gridAlpha),
            )

            // Non-color active target corner dot indicator for accessibility
            if (isActiveTarget && board.isPlayable) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(gameColors.activeBoardBorder),
                )
            }

            // Closed board visual overlay
            when (val status = board.status) {
                is LocalBoardStatus.Won -> {
                    val markColor = if (status.winner == Player.X) {
                        gameColors.playerX
                    } else {
                        gameColors.playerO
                    }
                    PlayerMarkCanvas(
                        player = status.winner,
                        color = markColor,
                        strokeFraction = 0.13f,
                        insetFraction = 0.16f,
                        animate = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                LocalBoardStatus.Draw -> {
                    Surface(
                        modifier = Modifier.align(Alignment.Center),
                        shape = MaterialTheme.shapes.extraSmall,
                        color = gameColors.drawBoardSurface.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, gameColors.inactiveBoardBorder),
                    ) {
                        Text(
                            text = stringResource(R.string.game_draw_board_label),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = gameColors.drawBoardContent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                LocalBoardStatus.Open -> Unit
            }
        }
    }
}

@Composable
private fun LocalCellGrid(
    boardIndex: Int,
    boardName: String,
    board: LocalBoard,
    isActiveTarget: Boolean,
    isInputEnabled: Boolean,
    lastMoveCellIndex: Int?,
    dividerColor: Color,
    onCellClick: (boardIndex: Int, cellIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gameColors = SuperTttTheme.gameColors

    Column(
        modifier = modifier.drawBehind {
            val strokePx = 1.dp.toPx()
            val thirdW = size.width / 3f
            val thirdH = size.height / 3f
            // 2 vertical dividers
            drawLine(dividerColor, Offset(thirdW, 0f), Offset(thirdW, size.height), strokePx)
            drawLine(dividerColor, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), strokePx)
            // 2 horizontal dividers
            drawLine(dividerColor, Offset(0f, thirdH), Offset(size.width, thirdH), strokePx)
            drawLine(dividerColor, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), strokePx)
        },
    ) {
        for (row in 0..2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                for (col in 0..2) {
                    val cellIndex = row * 3 + col
                    val mark = board.cells[cellIndex]
                    val isCellPlayable = board.isPlayable && isActiveTarget && isInputEnabled && mark == null
                    val isLastMove = lastMoveCellIndex == cellIndex
                    val cellName = stringResource(boardPositionNameRes(cellIndex))

                    val cellDescription = when {
                        mark != null -> stringResource(
                            R.string.a11y_cell_occupied,
                            boardName,
                            cellName,
                            mark.name,
                        )
                        isCellPlayable -> stringResource(
                            R.string.a11y_cell_empty_playable,
                            boardName,
                            cellName,
                        )
                        else -> stringResource(
                            R.string.a11y_cell_empty_locked,
                            boardName,
                            cellName,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                if (isLastMove) gameColors.lastMoveHighlight else Color.Transparent,
                            )
                            .then(
                                if (board.isPlayable) {
                                    Modifier.semantics {
                                        contentDescription = cellDescription
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .then(
                                if (isCellPlayable) {
                                    Modifier.clickable(
                                        role = Role.Button,
                                        onClick = { onCellClick(boardIndex, cellIndex) },
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (mark != null) {
                            val markColor = if (mark == Player.X) {
                                gameColors.playerX
                            } else {
                                gameColors.playerO
                            }
                            PlayerMarkCanvas(
                                player = mark,
                                color = markColor,
                                strokeFraction = 0.16f,
                                insetFraction = 0.22f,
                                animate = isLastMove,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}
