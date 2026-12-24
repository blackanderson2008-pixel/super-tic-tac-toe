package com.jchuang1977.supertictactoe.ui.game.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jchuang1977.supertictactoe.R
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme

@Composable
fun GameResultDialog(
    gameState: GameState,
    timeoutWinner: Player? = null,
    onPlayAgain: () -> Unit,
    onInspectBoard: () -> Unit,
    onBackHome: () -> Unit,
) {
    val gameColors = SuperTttTheme.gameColors
    val spacing = SuperTttTheme.spacing
    val status = gameState.status

    val effectiveWinner: Player? = when (status) {
        is GameStatus.Won -> status.winner
        GameStatus.Draw -> null
        GameStatus.InProgress -> timeoutWinner
    }
    if (status is GameStatus.InProgress && timeoutWinner == null) return

    val title = when {
        timeoutWinner != null -> when (gameState.config.mode) {
            GameMode.PVE -> if (timeoutWinner == gameState.config.humanPlayer) {
                stringResource(R.string.game_status_you_win)
            } else {
                stringResource(R.string.game_status_you_timeout)
            }
            GameMode.PVP -> if (timeoutWinner == Player.O) {
                stringResource(R.string.game_status_timeout_x)
            } else {
                stringResource(R.string.game_status_timeout_o)
            }
        }
        status is GameStatus.Won -> when (gameState.config.mode) {
            GameMode.PVE -> if (status.winner == gameState.config.humanPlayer) {
                stringResource(R.string.game_status_you_win)
            } else {
                stringResource(R.string.game_status_ai_wins)
            }
            GameMode.PVP -> if (status.winner == Player.X) {
                stringResource(R.string.game_status_won_x)
            } else {
                stringResource(R.string.game_status_won_o)
            }
        }
        else -> stringResource(R.string.game_status_draw)
    }

    val subtitle = when {
        timeoutWinner != null -> stringResource(R.string.game_result_subtitle_timeout, gameState.moveCount)
        status is GameStatus.Won -> stringResource(R.string.game_result_subtitle_win, gameState.moveCount)
        else -> stringResource(R.string.game_result_subtitle_draw, gameState.moveCount)
    }

    AlertDialog(
        onDismissRequest = onInspectBoard,
        icon = {
            if (effectiveWinner != null) {
                val color = if (effectiveWinner == Player.X) gameColors.playerX else gameColors.playerO
                PlayerMarkCanvas(
                    player = effectiveWinner,
                    color = color,
                    strokeFraction = 0.16f,
                    insetFraction = 0.15f,
                    animate = true,
                    modifier = Modifier.size(48.dp),
                )
            }
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onPlayAgain,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(spacing.minTouchTarget),
                ) {
                    Text(text = stringResource(R.string.game_result_play_again))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    FilledTonalButton(
                        onClick = onInspectBoard,
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.game_result_view_board))
                    }
                    TextButton(
                        onClick = onBackHome,
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.game_result_back_home))
                    }
                }
            }
        },
        confirmButton = {},
    )
}
