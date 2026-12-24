package com.jchuang1977.supertictactoe.ui.online

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jchuang1977.supertictactoe.R
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.online.OnlineMatchEndReason
import com.jchuang1977.supertictactoe.online.OnlineMatchState
import com.jchuang1977.supertictactoe.online.OpponentPresenceKind
import com.jchuang1977.supertictactoe.online.RematchStatus
import com.jchuang1977.supertictactoe.ui.game.GameHapticEvent
import com.jchuang1977.supertictactoe.ui.game.components.GlobalBoardView
import com.jchuang1977.supertictactoe.ui.game.components.PlayerMarkCanvas
import com.jchuang1977.supertictactoe.ui.game.components.RulesBottomSheet
import com.jchuang1977.supertictactoe.ui.game.components.TurnTimerChip
import com.jchuang1977.supertictactoe.ui.game.components.boardPositionNameRes
import com.jchuang1977.supertictactoe.ui.settings.SettingsBottomSheet
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme

@Composable
fun OnlineGameScreen(
    viewModel: OnlineGameViewModel,
    onReturnToLobby: (noticeMessage: String?) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    var showRules by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showResignConfirm by remember { mutableStateOf(false) }

    BackHandler {
        viewModel.onLeaveToLobby()
        onReturnToLobby(null)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is OnlineGameEvent.Haptic -> {
                    val feedback = when (event.type) {
                        GameHapticEvent.MOVE_PLACED -> HapticFeedbackType.TextHandleMove
                        GameHapticEvent.LOCAL_BOARD_WON,
                        GameHapticEvent.GAME_FINISHED -> HapticFeedbackType.LongPress
                    }
                    haptic.performHapticFeedback(feedback)
                }

                is OnlineGameEvent.OpponentResignedExit -> {
                    val notice = context.getString(
                        R.string.online_status_opponent_resigned,
                        event.opponentName,
                    )
                    onReturnToLobby(notice)
                }
            }
        }
    }

    OnlineGameContent(
        uiState = uiState,
        onBackClick = {
            viewModel.onLeaveToLobby()
            onReturnToLobby(null)
        },
        onOpenRules = { showRules = true },
        onOpenSettings = { showSettings = true },
        onCellClick = viewModel::onCellClick,
        onRequestResign = { showResignConfirm = true },
        onRematchClick = viewModel::onRematchClick,
        onShowResultDialog = viewModel::onShowResultDialog,
    )

    val match = uiState.match
    if (match != null && uiState.showResultDialog && match.isMatchFinished) {
        OnlineResultDialog(
            match = match,
            onRematch = viewModel::onRematchClick,
            onInspectBoard = viewModel::onDismissResultDialog,
            onBackToLobby = {
                viewModel.onLeaveToLobby()
                onReturnToLobby(null)
            },
        )
    }

    if (showResignConfirm) {
        AlertDialog(
            onDismissRequest = { showResignConfirm = false },
            title = { Text(text = stringResource(R.string.online_resign_confirm_title)) },
            text = { Text(text = stringResource(R.string.online_resign_confirm_body)) },
            dismissButton = {
                TextButton(onClick = { showResignConfirm = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResignConfirm = false
                        viewModel.onResign()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.online_action_resign),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
        )
    }

    if (showRules) {
        RulesBottomSheet(onDismiss = { showRules = false })
    }

    if (showSettings) {
        SettingsBottomSheet(
            preferences = uiState.preferences,
            onSelectTheme = viewModel::setThemeMode,
            onToggleHaptics = viewModel::setHapticsEnabled,
            onClearStats = viewModel::clearStats,
            onDismiss = { showSettings = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineGameContent(
    uiState: OnlineGameUiState,
    onBackClick: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenSettings: () -> Unit,
    onCellClick: (boardIndex: Int, cellIndex: Int) -> Unit,
    onRequestResign: () -> Unit,
    onRematchClick: () -> Unit,
    onShowResultDialog: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    val match = uiState.match

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.online_game_title),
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
            if (match != null) {
                OnlineBottomBar(
                    match = match,
                    onResign = onRequestResign,
                    onRematch = onRematchClick,
                    onBackToLobby = onBackClick,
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
            if (match == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.online_syncing_board),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.md, vertical = spacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    // Opponent Presence / Countdown bar (§1.5)
                    OpponentPresencePill(
                        match = match,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth(),
                    )

                    // Turn status banner
                    OnlineTurnBanner(
                        match = match,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth(),
                    )

                    // Panoramic 9x9 Ultimate Tic-Tac-Toe Board (scales cleanly on 16:9 to 21:9 screens)
                    GlobalBoardView(
                        gameState = match.gameState,
                        isInputEnabled = match.isMyTurn && !match.isSyncing,
                        onCellClick = onCellClick,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )

                    // Player score legend with nicknames
                    OnlineScoreRow(
                        match = match,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun OpponentPresencePill(
    match: OnlineMatchState,
    modifier: Modifier = Modifier,
) {
    val spacing = SuperTttTheme.spacing
    val (dotColor, label) = when {
        match.isSyncing -> Color(0xFFF59E0B) to stringResource(R.string.online_syncing_board)
        match.opponentPresence == OpponentPresenceKind.ONLINE -> Color(0xFF16A34A) to
            stringResource(R.string.online_opponent_online, match.opponentNickname)
        match.opponentPresence == OpponentPresenceKind.AWAY -> Color(0xFFF59E0B) to
            stringResource(
                R.string.online_opponent_away,
                match.opponentNickname,
                match.opponentTimeoutSeconds ?: 30,
            )
        else -> MaterialTheme.colorScheme.error to
            stringResource(
                R.string.online_opponent_disconnected,
                match.opponentNickname,
                match.opponentTimeoutSeconds ?: 30,
            )
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.game_move_count, match.gameState.moveCount),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OnlineTurnBanner(
    match: OnlineMatchState,
    modifier: Modifier = Modifier,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors
    val state = match.gameState
    val activePlayer = match.winnerSide ?: state.currentPlayer

    val primaryLine = when (match.endReason) {
        OnlineMatchEndReason.NORMAL_WIN ->
            if (match.winnerSide == match.mySide) stringResource(R.string.game_status_you_win)
            else stringResource(R.string.online_status_opponent_wins, match.opponentNickname)
        OnlineMatchEndReason.NORMAL_DRAW -> stringResource(R.string.game_status_draw)
        OnlineMatchEndReason.OPPONENT_TIMEOUT -> stringResource(R.string.online_status_timeout_win)
        OnlineMatchEndReason.OPPONENT_TURN_TIMEOUT -> stringResource(R.string.online_status_turn_timeout_win)
        OnlineMatchEndReason.YOU_TURN_TIMEOUT -> stringResource(R.string.online_status_turn_timeout_loss)
        OnlineMatchEndReason.YOU_RESIGNED -> stringResource(R.string.online_status_you_resigned)
        OnlineMatchEndReason.OPPONENT_RESIGNED -> stringResource(
            R.string.online_status_opponent_resigned,
            match.opponentNickname,
        )
        null -> if (match.isMyTurn) {
            stringResource(R.string.game_turn_your, match.mySide.name)
        } else {
            stringResource(
                R.string.online_turn_opponent,
                match.opponentNickname,
                state.currentPlayer.name,
            )
        }
    }

    val directiveLine = when {
        match.isMatchFinished -> if (match.rematchStatus == RematchStatus.REQUESTED_BY_OPPONENT) {
            stringResource(R.string.online_rematch_prompt, match.opponentNickname)
        } else {
            stringResource(R.string.game_move_count, state.moveCount)
        }
        state.moveCount == 0 -> stringResource(R.string.game_hint_first_move)
        state.activeBoardIndex == null -> stringResource(R.string.game_hint_free_move)
        else -> stringResource(
            R.string.game_hint_target_board,
            stringResource(boardPositionNameRes(state.activeBoardIndex)),
        )
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (state.isFreeMove && !match.isMatchFinished) 1.5.dp else 1.dp,
            color = if (state.isFreeMove && !match.isMatchFinished) {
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
            val markColor = if (activePlayer == Player.X) gameColors.playerX else gameColors.playerO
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
                    color = markColor,
                    strokeFraction = 0.16f,
                    insetFraction = 0.22f,
                    animate = false,
                    modifier = Modifier.fillMaxSize(),
                )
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
                if (!match.isMatchFinished) {
                    TurnTimerChip(secondsLeft = match.turnRemainingSeconds)
                }
                if (state.isFreeMove && !match.isMatchFinished) {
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
                }
            }
        }
    }
}

@Composable
private fun OnlineScoreRow(
    match: OnlineMatchState,
    modifier: Modifier = Modifier,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors
    val xBoards = match.gameState.boards.count { it.winner == Player.X }
    val oBoards = match.gameState.boards.count { it.winner == Player.O }
    val xLabel = if (match.mySide == Player.X) match.myNickname else match.opponentNickname
    val oLabel = if (match.mySide == Player.O) match.myNickname else match.opponentNickname

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        OnlinePlayerPill(
            player = Player.X,
            name = xLabel,
            count = xBoards,
            isActive = !match.isMatchFinished && match.gameState.currentPlayer == Player.X,
            markColor = gameColors.playerX,
            containerColor = gameColors.playerXContainer,
            borderColor = gameColors.playerXBorder,
            modifier = Modifier.weight(1f),
        )
        OnlinePlayerPill(
            player = Player.O,
            name = oLabel,
            count = oBoards,
            isActive = !match.isMatchFinished && match.gameState.currentPlayer == Player.O,
            markColor = gameColors.playerO,
            containerColor = gameColors.playerOContainer,
            borderColor = gameColors.playerOBorder,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun OnlinePlayerPill(
    player: Player,
    name: String,
    count: Int,
    isActive: Boolean,
    markColor: Color,
    containerColor: Color,
    borderColor: Color,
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
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$count/9",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OnlineBottomBar(
    match: OnlineMatchState,
    onResign: () -> Unit,
    onRematch: () -> Unit,
    onBackToLobby: () -> Unit,
    onShowResult: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing

    Surface(color = MaterialTheme.colorScheme.background) {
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
                if (!match.isMatchFinished) {
                    OutlinedButton(
                        onClick = onResign,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(spacing.minTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Flag,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(spacing.sm))
                        Text(
                            text = stringResource(R.string.online_action_resign),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onBackToLobby,
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.online_back_lobby))
                    }
                    val rematchLabel = when (match.rematchStatus) {
                        RematchStatus.NONE -> stringResource(R.string.online_rematch_request)
                        RematchStatus.SENT_BY_ME -> stringResource(R.string.online_rematch_waiting)
                        RematchStatus.REQUESTED_BY_OPPONENT -> stringResource(R.string.online_rematch_accept)
                    }
                    Button(
                        onClick = if (match.rematchStatus == RematchStatus.SENT_BY_ME) {
                            onShowResult
                        } else {
                            onRematch
                        },
                        enabled = match.rematchStatus != RematchStatus.SENT_BY_ME,
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(spacing.xs))
                        Text(text = rematchLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineResultDialog(
    match: OnlineMatchState,
    onRematch: () -> Unit,
    onInspectBoard: () -> Unit,
    onBackToLobby: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors

    val title = when (match.endReason) {
        OnlineMatchEndReason.NORMAL_WIN ->
            if (match.winnerSide == match.mySide) stringResource(R.string.game_status_you_win)
            else stringResource(R.string.online_status_opponent_wins, match.opponentNickname)
        OnlineMatchEndReason.NORMAL_DRAW -> stringResource(R.string.game_status_draw)
        OnlineMatchEndReason.OPPONENT_TIMEOUT -> stringResource(R.string.online_status_timeout_win)
        OnlineMatchEndReason.OPPONENT_TURN_TIMEOUT -> stringResource(R.string.online_status_turn_timeout_win)
        OnlineMatchEndReason.YOU_TURN_TIMEOUT -> stringResource(R.string.online_status_turn_timeout_loss)
        OnlineMatchEndReason.YOU_RESIGNED -> stringResource(R.string.online_status_you_resigned)
        OnlineMatchEndReason.OPPONENT_RESIGNED -> stringResource(
            R.string.online_status_opponent_resigned,
            match.opponentNickname,
        )
        null -> return
    }

    val rematchLabel = when (match.rematchStatus) {
        RematchStatus.NONE -> stringResource(R.string.online_rematch_request)
        RematchStatus.SENT_BY_ME -> stringResource(R.string.online_rematch_waiting)
        RematchStatus.REQUESTED_BY_OPPONENT -> stringResource(R.string.online_rematch_accept)
    }

    AlertDialog(
        onDismissRequest = onInspectBoard,
        icon = {
            val winner = match.winnerSide
            if (winner != null) {
                val color = if (winner == Player.X) gameColors.playerX else gameColors.playerO
                PlayerMarkCanvas(
                    player = winner,
                    color = color,
                    strokeFraction = 0.16f,
                    insetFraction = 0.15f,
                    animate = true,
                    modifier = Modifier.size(48.dp),
                )
            }
        },
        title = {
            Text(text = title, style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                if (match.rematchStatus == RematchStatus.REQUESTED_BY_OPPONENT) {
                    Text(
                        text = stringResource(R.string.online_rematch_prompt, match.opponentNickname),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Button(
                    onClick = onRematch,
                    enabled = match.rematchStatus != RematchStatus.SENT_BY_ME,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(spacing.minTouchTarget),
                ) {
                    Text(text = rematchLabel)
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
                        onClick = onBackToLobby,
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.online_back_lobby))
                    }
                }
            }
        },
        confirmButton = {},
    )
}
