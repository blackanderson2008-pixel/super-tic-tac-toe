package com.jchuang1977.supertictactoe.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jchuang1977.supertictactoe.R
import com.jchuang1977.supertictactoe.data.model.MatchStats
import com.jchuang1977.supertictactoe.data.model.SavedMatch
import com.jchuang1977.supertictactoe.domain.model.AiDifficulty
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.game.components.RulesBottomSheet
import com.jchuang1977.supertictactoe.ui.game.components.difficultyNameRes
import com.jchuang1977.supertictactoe.ui.settings.SettingsBottomSheet
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onStartNewMatch: (GameConfig) -> Unit,
    onResumeMatch: () -> Unit,
    onOpenOnlineLobby: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showRules by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    HomeContent(
        uiState = uiState,
        onSelectMode = viewModel::selectMode,
        onSelectDifficulty = viewModel::selectDifficulty,
        onSelectHumanPlayer = viewModel::selectHumanPlayer,
        onStartNewMatch = onStartNewMatch,
        onResumeMatch = onResumeMatch,
        onOpenOnlineLobby = onOpenOnlineLobby,
        onOpenRules = { showRules = true },
        onOpenSettings = { showSettings = true },
        onRetryLoad = viewModel::retryLoad,
        onResetSavedData = viewModel::resetSavedData,
    )

    if (showRules) {
        RulesBottomSheet(onDismiss = { showRules = false })
    }

    val contentState = uiState as? HomeUiState.Content
    if (showSettings && contentState != null) {
        SettingsBottomSheet(
            preferences = contentState.data.preferences,
            onSelectTheme = viewModel::setThemeMode,
            onToggleHaptics = viewModel::setHapticsEnabled,
            onClearStats = viewModel::clearStats,
            onDismiss = { showSettings = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(
    uiState: HomeUiState,
    onSelectMode: (GameMode) -> Unit,
    onSelectDifficulty: (AiDifficulty) -> Unit,
    onSelectHumanPlayer: (Player) -> Unit,
    onStartNewMatch: (GameConfig) -> Unit,
    onResumeMatch: () -> Unit,
    onOpenOnlineLobby: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetryLoad: () -> Unit,
    onResetSavedData: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {},
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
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
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (uiState) {
                HomeUiState.Loading -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(spacing.md))
                        Text(
                            text = stringResource(R.string.loading_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HomeUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spacing.xl),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.error_load_title),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(spacing.sm))
                        Text(
                            text = stringResource(R.string.error_load_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(spacing.xl))
                        Button(
                            onClick = onRetryLoad,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 320.dp)
                                .height(spacing.minTouchTarget),
                        ) {
                            Text(text = stringResource(R.string.action_retry))
                        }
                        Spacer(modifier = Modifier.height(spacing.sm))
                        OutlinedButton(
                            onClick = onResetSavedData,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 320.dp)
                                .height(spacing.minTouchTarget),
                        ) {
                            Text(text = stringResource(R.string.action_reset_data))
                        }
                    }
                }

                is HomeUiState.Content -> {
                    val data = uiState.data
                    Column(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = spacing.lg, vertical = spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.lg),
                    ) {
                        HomeHeroHeader()

                        if (data.savedMatch != null) {
                            ResumeMatchCard(
                                savedMatch = data.savedMatch,
                                onResume = onResumeMatch,
                            )
                        }

                        OnlineEntryCard(
                            hasUnfinishedOnline = data.savedOnlineSession != null &&
                                !data.savedOnlineSession.isExpired(),
                            onEnterLobby = onOpenOnlineLobby,
                        )

                        NewMatchSetupCard(
                            config = data.selectedConfig,
                            onSelectMode = onSelectMode,
                            onSelectDifficulty = onSelectDifficulty,
                            onSelectHumanPlayer = onSelectHumanPlayer,
                            onStart = { onStartNewMatch(data.selectedConfig) },
                        )

                        MatchStatsCard(stats = data.stats)

                        Spacer(modifier = Modifier.height(spacing.lg))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeroHeader() {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        Surface(
            modifier = Modifier.size(64.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            MiniGridEmblem(
                xColor = gameColors.playerX,
                oColor = gameColors.playerO,
                gridColor = MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MiniGridEmblem(
    xColor: Color,
    oColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        // 3x3 grid lines
        drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke, StrokeCap.Round)
        drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), stroke, StrokeCap.Round)
        drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke, StrokeCap.Round)
        drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), stroke, StrokeCap.Round)

        val cellW = w / 3f
        val pad = cellW * 0.22f
        val markStroke = 2.4.dp.toPx()
        // X at top-left & center
        for (cell in listOf(0 to 0, 1 to 1)) {
            val l = cell.first * cellW + pad
            val t = cell.second * cellW + pad
            val r = (cell.first + 1) * cellW - pad
            val b = (cell.second + 1) * cellW - pad
            drawLine(xColor, Offset(l, t), Offset(r, b), markStroke, StrokeCap.Round)
            drawLine(xColor, Offset(r, t), Offset(l, b), markStroke, StrokeCap.Round)
        }
        // O at top-right & bottom-left
        for (cell in listOf(2 to 0, 0 to 2)) {
            val cx = (cell.first + 0.5f) * cellW
            val cy = (cell.second + 0.5f) * cellW
            drawCircle(
                color = oColor,
                radius = cellW * 0.28f,
                center = Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = markStroke),
            )
        }
    }
}

@Composable
private fun ResumeMatchCard(
    savedMatch: SavedMatch,
    onResume: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors
    val nextTurn = if (savedMatch.moves.size % 2 == 0) Player.X else Player.O
    val subtitle = when (savedMatch.config.mode) {
        GameMode.PVP -> stringResource(
            R.string.home_resume_subtitle_pvp,
            savedMatch.moves.size,
            nextTurn.name,
        )
        GameMode.PVE -> stringResource(
            R.string.home_resume_subtitle_pve,
            stringResource(difficultyNameRes(savedMatch.config.aiDifficulty)),
            savedMatch.moves.size,
            nextTurn.name,
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = gameColors.activeBoardSurface,
        border = BorderStroke(1.5.dp, gameColors.activeBoardBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.lg),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.home_resume_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(
                onClick = onResume,
                modifier = Modifier.height(spacing.minTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(spacing.xs))
                Text(text = stringResource(R.string.home_resume_cta))
            }
        }
    }
}

@Composable
private fun NewMatchSetupCard(
    config: GameConfig,
    onSelectMode: (GameMode) -> Unit,
    onSelectDifficulty: (AiDifficulty) -> Unit,
    onSelectHumanPlayer: (Player) -> Unit,
    onStart: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            Text(
                text = stringResource(R.string.home_new_game_section),
                style = MaterialTheme.typography.titleLarge,
            )

            // Game Mode segmented buttons
            val modes = listOf(GameMode.PVE, GameMode.PVP)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                modes.forEachIndexed { index, mode ->
                    val label = if (mode == GameMode.PVE) {
                        stringResource(R.string.home_mode_pve)
                    } else {
                        stringResource(R.string.home_mode_pvp)
                    }
                    SegmentedButton(
                        selected = config.mode == mode,
                        onClick = { onSelectMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    ) {
                        Text(text = label, maxLines = 1)
                    }
                }
            }

            // PvE-only options
            AnimatedVisibility(visible = config.mode == GameMode.PVE) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Text(
                            text = stringResource(R.string.home_difficulty_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            AiDifficulty.entries.forEach { diff ->
                                FilterChip(
                                    selected = config.aiDifficulty == diff,
                                    onClick = { onSelectDifficulty(diff) },
                                    label = {
                                        Text(
                                            text = stringResource(difficultyNameRes(diff)),
                                            modifier = Modifier.fillMaxWidth(),
                                            textAlign = TextAlign.Center,
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(spacing.minTouchTarget),
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Text(
                            text = stringResource(R.string.home_side_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            FilterChip(
                                selected = config.humanPlayer == Player.X,
                                onClick = { onSelectHumanPlayer(Player.X) },
                                label = {
                                    Text(
                                        text = stringResource(R.string.side_x_first),
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center,
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(spacing.minTouchTarget),
                            )
                            FilterChip(
                                selected = config.humanPlayer == Player.O,
                                onClick = { onSelectHumanPlayer(Player.O) },
                                label = {
                                    Text(
                                        text = stringResource(R.string.side_o_second),
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center,
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(spacing.minTouchTarget),
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.size(spacing.sm))
                Text(
                    text = stringResource(R.string.home_start_button),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun MatchStatsCard(
    stats: MatchStats,
) {
    val spacing = SuperTttTheme.spacing

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                text = stringResource(R.string.home_stats_title),
                style = MaterialTheme.typography.titleMedium,
            )

            if (stats.totalCompleted == 0) {
                Text(
                    text = stringResource(R.string.home_stats_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    StatBucket(
                        label = stringResource(R.string.home_stats_pve_label),
                        summary = listOf(
                            stringResource(R.string.stats_wins_format, stats.pveWins),
                            stringResource(R.string.stats_draws_format, stats.pveDraws),
                            stringResource(R.string.stats_losses_format, stats.pveLosses),
                        ).joinToString(" · "),
                        modifier = Modifier.weight(1f),
                    )
                    StatBucket(
                        label = stringResource(R.string.home_stats_pvp_label),
                        summary = listOf(
                            stringResource(R.string.stats_x_wins_format, stats.pvpXWins),
                            stringResource(R.string.stats_draws_format, stats.pvpDraws),
                            stringResource(R.string.stats_o_wins_format, stats.pvpOWins),
                        ).joinToString(" · "),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (stats.onlineTotal > 0) {
                    StatBucket(
                        label = stringResource(R.string.home_stats_online_label),
                        summary = listOf(
                            stringResource(R.string.stats_wins_format, stats.onlineWins),
                            stringResource(R.string.stats_draws_format, stats.onlineDraws),
                            stringResource(R.string.stats_losses_format, stats.onlineLosses),
                        ).joinToString(" · "),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineEntryCard(
    hasUnfinishedOnline: Boolean,
    onEnterLobby: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (hasUnfinishedOnline) {
            gameColors.activeBoardSurface
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (hasUnfinishedOnline) 1.5.dp else 1.dp,
            color = if (hasUnfinishedOnline) {
                gameColors.activeBoardBorder
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.lg),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.home_online_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (hasUnfinishedOnline) {
                        stringResource(R.string.online_rejoin_banner_title)
                    } else {
                        stringResource(R.string.home_online_card_subtitle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(
                onClick = onEnterLobby,
                modifier = Modifier.height(spacing.minTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(spacing.xs))
                Text(
                    text = if (hasUnfinishedOnline) {
                        stringResource(R.string.online_rejoin_cta)
                    } else {
                        stringResource(R.string.home_online_card_cta)
                    },
                )
            }
        }
    }
}

@Composable
private fun StatBucket(
    label: String,
    summary: String,
    modifier: Modifier = Modifier,
) {
    val spacing = SuperTttTheme.spacing
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
