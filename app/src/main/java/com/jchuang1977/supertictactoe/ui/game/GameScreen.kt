package com.jchuang1977.supertictactoe.ui.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jchuang1977.supertictactoe.R
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.game.components.GameResultDialog
import com.jchuang1977.supertictactoe.ui.game.components.GlobalBoardView
import com.jchuang1977.supertictactoe.ui.game.components.PlayerMarkCanvas
import com.jchuang1977.supertictactoe.ui.game.components.RulesBottomSheet
import com.jchuang1977.supertictactoe.ui.game.components.TurnTimerChip
import com.jchuang1977.supertictactoe.ui.game.components.boardPositionNameRes
import com.jchuang1977.supertictactoe.ui.game.components.difficultyNameRes
import com.jchuang1977.supertictactoe.ui.settings.SettingsBottomSheet
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme

@Composable
fun GameScreen(
    viewModel: GameViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    var showRules by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showRestartConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.hapticEvents.collect { event ->
            val type = when (event) {
                GameHapticEvent.MOVE_PLACED -> HapticFeedbackType.TextHandleMove
                GameHapticEvent.LOCAL_BOARD_WON -> HapticFeedbackType.LongPress
                GameHapticEvent.GAME_FINISHED -> HapticFeedbackType.LongPress
            }
            haptic.performHapticFeedback(type)
        }
    }

    GameContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onOpenRules = { showRules = true },
        onOpenSettings = { showSettings = true },
        onCellClick = viewModel::onCellClick,
        onUndo = viewModel::onUndo,
        onRequestRestart = {
            val content = uiState as? GameUiState.Content
            if (content != null && content.gameState.moveCount > 0 && !content.isMatchEnded) {
                showRestartConfirm = true
            } else {
                viewModel.onRestart()
            }
        },
        onShowResultDialog = viewModel::onShowResultDialog,
        onRetryLoad = viewModel::loadInitialGame,
    )

    val content = uiState as? GameUiState.Content
    if (content != null && content.showResultDialog && content.isMatchEnded) {
        GameResultDialog(
            gameState = content.gameState,
            timeoutWinner = content.timeoutWinner,
            onPlayAgain = viewModel::onRestart,
            onInspectBoard = viewModel::onDismissResultDialog,
            onBackHome = onNavigateBack,
        )
    }

    if (showRestartConfirm) {
        AlertDialog(
            onDismissRequest = { showRestartConfirm = false },
            title = { Text(text = stringResource(R.string.game_restart_confirm_title)) },
            text = { Text(text = stringResource(R.string.game_restart_confirm_body)) },
            dismissButton = {
                TextButton(onClick = { showRestartConfirm = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestartConfirm = false
                        viewModel.onRestart()
                    },
                ) {
                    Text(text = stringResource(R.string.game_action_restart))
                }
            },
        )
    }

    if (showRules) {
        RulesBottomSheet(onDismiss = { showRules = false })
    }

    if (showSettings && content != null) {
        SettingsBottomSheet(
            preferences = content.preferences,
            onSelectTheme = viewModel::setThemeMode,
            onToggleHaptics = viewModel::setHapticsEnabled,
            onClearStats = viewModel::clearStats,
            onDismiss = { showSettings = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameContent(
    uiState: GameUiState,
    onNavigateBack: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenSettings: () -> Unit,
    onCellClick: (boardIndex: Int, cellIndex: Int) -> Unit,
    onUndo: () -> Unit,
    onRequestRestart: () -> Unit,
    onShowResultDialog: () -> Unit,
    onRetryLoad: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    val contentState = uiState as? GameUiState.Content

    val titleText = when (val config = contentState?.gameState?.config) {
        null -> stringResource(R.string.app_name)
        else -> when (config.mode) {
            GameMode.PVP -> stringResource(R.string.game_title_pvp)
            GameMode.PVE -> stringResource(
                R.string.game_title_pve,
                stringResource(difficultyNameRes(config.aiDifficulty)),
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    IconButton(onClick = onOpenRules) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.action_rules),
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.action_settings),
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (contentState != null) {
                GameBottomBar(
                    canUndo = contentState.canUndo,
                    isFinished = contentState.isMatchEnded,
                    onUndo = onUndo,
                    onRestart = onRequestRestart,
                    onShowResult = onShowResultDialog,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            when (uiState) {
                GameUiState.Loading -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.loading_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                GameUiState.Error -> {
                    Column(
                        modifier = Modifier.padding(spacing.xl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Text(
                            text = stringResource(R.string.game_error_no_match),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = onRetryLoad,
                            modifier = Modifier.height(spacing.minTouchTarget),
                        ) {
                            Text(text = stringResource(R.string.action_retry))
                        }
                    }
                }

                is GameUiState.Content -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = spacing.md, vertical = spacing.xs),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        TurnStatusBanner(
                            gameState = uiState.gameState,
                            isAiThinking = uiState.isAiThinking,
                            turnRemainingSeconds = uiState.turnRemainingSeconds,
                            timeoutWinner = uiState.timeoutWinner,
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth(),
                        )

                        // Panoramic 9x9 Ultimate Tic-Tac-Toe Board (all 9 local boards always visible)
                        GlobalBoardView(
                            gameState = uiState.gameState,
                            isInputEnabled = !uiState.isAiThinking &&
                                !uiState.gameState.isAiTurn &&
                                !uiState.isMatchEnded,
                            onCellClick = onCellClick,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )

                        // Compact macro score legend
                        MacroBoardSummaryRow(
                            gameState = uiState.gameState,
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TurnStatusBanner(
    gameState: GameState,
    isAiThinking: Boolean,
    turnRemainingSeconds: Int,
    timeoutWinner: Player?,
    modifier: Modifier = Modifier,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors
    val isEnded = gameState.isFinished || timeoutWinner != null
    val activePlayer = when {
        timeoutWinner != null -> timeoutWinner
        gameState.status is GameStatus.Won -> gameState.status.winner
        gameState.status is GameStatus.Draw -> null
        else -> gameState.currentPlayer
    }

    val primaryLine = when {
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
        gameState.status is GameStatus.Won -> when (gameState.config.mode) {
            GameMode.PVE -> if (gameState.status.winner == gameState.config.humanPlayer) {
                stringResource(R.string.game_status_you_win)
            } else {
                stringResource(R.string.game_status_ai_wins)
            }
            GameMode.PVP -> if (gameState.status.winner == Player.X) {
                stringResource(R.string.game_status_won_x)
            } else {
                stringResource(R.string.game_status_won_o)
            }
        }
        gameState.status is GameStatus.Draw -> stringResource(R.string.game_status_draw)
        else -> when {
            isAiThinking -> stringResource(R.string.game_turn_ai_thinking, gameState.currentPlayer.name)
            gameState.config.mode == GameMode.PVE -> stringResource(
                R.string.game_turn_your,
                gameState.currentPlayer.name,
            )
            gameState.currentPlayer == Player.X -> stringResource(R.string.game_turn_x)
            else -> stringResource(R.string.game_turn_o)
        }
    }

    val directiveLine = when {
        isEnded -> stringResource(R.string.game_move_count, gameState.moveCount)
        gameState.moveCount == 0 -> stringResource(R.string.game_hint_first_move)
        gameState.activeBoardIndex == null -> stringResource(R.string.game_hint_free_move)
        else -> stringResource(
            R.string.game_hint_target_board,
            stringResource(boardPositionNameRes(gameState.activeBoardIndex)),
        )
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (gameState.isFreeMove && !isEnded) 1.5.dp else 1.dp,
            color = if (gameState.isFreeMove && !isEnded) {
                gameColors.activeBoardBorder
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            if (isAiThinking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 3.dp,
                )
            } else if (activePlayer != null) {
                val color = if (activePlayer == Player.X) gameColors.playerX else gameColors.playerO
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = MaterialTheme.shapes.small,
                    color = if (activePlayer == Player.X) {
                        gameColors.playerXContainer
                    } else {
                        gameColors.playerOContainer
                    },
                ) {
                    PlayerMarkCanvas(
                        player = activePlayer,
                        color = color,
                        strokeFraction = 0.16f,
                        insetFraction = 0.22f,
                        animate = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                Text(
                    text = primaryLine,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = directiveLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                if (!isEnded) {
                    TurnTimerChip(secondsLeft = turnRemainingSeconds)
                }
                if (gameState.isFreeMove && !isEnded) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = gameColors.activeBoardBadgeBg,
                    ) {
                        Text(
                            text = stringResource(R.string.game_free_move_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = gameColors.activeBoardBadgeText,
                            modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.game_move_count, gameState.moveCount),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MacroBoardSummaryRow(
    gameState: GameState,
    modifier: Modifier = Modifier,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors
    val xBoards = gameState.boards.count { it.winner == Player.X }
    val oBoards = gameState.boards.count { it.winner == Player.O }

    Row(
        modifier = modifier.padding(horizontal = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScorePill(
            player = Player.X,
            count = xBoards,
            isActive = !gameState.isFinished && gameState.currentPlayer == Player.X,
            markColor = gameColors.playerX,
            containerColor = gameColors.playerXContainer,
            borderColor = gameColors.playerXBorder,
            modifier = Modifier.weight(1f),
        )
        ScorePill(
            player = Player.O,
            count = oBoards,
            isActive = !gameState.isFinished && gameState.currentPlayer == Player.O,
            markColor = gameColors.playerO,
            containerColor = gameColors.playerOContainer,
            borderColor = gameColors.playerOBorder,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ScorePill(
    player: Player,
    count: Int,
    isActive: Boolean,
    markColor: androidx.compose.ui.graphics.Color,
    containerColor: androidx.compose.ui.graphics.Color,
    borderColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val spacing = SuperTttTheme.spacing
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (isActive) containerColor else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) borderColor else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                PlayerMarkCanvas(
                    player = player,
                    color = markColor,
                    strokeFraction = 0.18f,
                    insetFraction = 0.16f,
                    animate = false,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = player.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "$count / 9",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GameBottomBar(
    canUndo: Boolean,
    isFinished: Boolean,
    onUndo: () -> Unit,
    onRestart: () -> Unit,
    onShowResult: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing

    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.lg, vertical = spacing.sm),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                OutlinedButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier
                        .weight(1f)
                        .height(spacing.minTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(spacing.sm))
                    Text(text = stringResource(R.string.game_action_undo))
                }

                if (isFinished) {
                    Button(
                        onClick = onShowResult,
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(spacing.sm))
                        Text(text = stringResource(R.string.game_result_play_again))
                    }
                } else {
                    FilledTonalButton(
                        onClick = onRestart,
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(spacing.sm))
                        Text(text = stringResource(R.string.game_action_restart))
                    }
                }
            }
        }
    }
}
