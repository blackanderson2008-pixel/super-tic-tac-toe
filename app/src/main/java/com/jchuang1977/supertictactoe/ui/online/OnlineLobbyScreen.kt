package com.jchuang1977.supertictactoe.ui.online

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jchuang1977.supertictactoe.R
import com.jchuang1977.supertictactoe.data.model.SavedOnlineSession
import com.jchuang1977.supertictactoe.online.HostingRoomState
import com.jchuang1977.supertictactoe.online.protocol.OpenRoomEntry
import com.jchuang1977.supertictactoe.online.transport.ConnectionStatus
import com.jchuang1977.supertictactoe.ui.game.components.RulesBottomSheet
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme
import kotlinx.coroutines.launch

@Composable
fun OnlineLobbyScreen(
    viewModel: OnlineLobbyViewModel,
    initialNotice: String?,
    onConsumeInitialNotice: () -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToOnlineGame: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    var showRules by remember { mutableStateOf(false) }

    LaunchedEffect(initialNotice) {
        val message = initialNotice
        if (!message.isNullOrBlank()) {
            try {
                snackbarHostState.showSnackbar(message)
            } finally {
                onConsumeInitialNotice()
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.navEvents.collect { event ->
            when (event) {
                LobbyNavEvent.NavigateToOnlineGame -> onNavigateToOnlineGame()
                is LobbyNavEvent.ShowNotice -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    val copiedMessage = stringResource(R.string.online_code_copied)
    val shareSubject = stringResource(R.string.online_share_subject)

    OnlineLobbyContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onOpenRules = { showRules = true },
        onRetryConnect = viewModel::onRetryConnect,
        onRefreshRooms = viewModel::onRefreshRooms,
        onNicknameChange = viewModel::onNicknameChange,
        onSelectRoomVisibility = viewModel::onSelectRoomVisibility,
        onCreateRoom = viewModel::onCreateRoom,
        onCancelHosting = viewModel::onCancelHosting,
        onJoinCodeChange = viewModel::onJoinCodeChange,
        onJoinByCode = viewModel::onJoinByCode,
        onJoinOpenRoom = viewModel::onJoinOpenRoom,
        onCancelJoining = viewModel::onCancelJoining,
        onRejoinSavedSession = viewModel::onRejoinSavedSession,
        onAbandonSavedSession = viewModel::onAbandonSavedSession,
        onCopyRoomCode = { code ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("room_code", code))
            coroutineScope.launch { snackbarHostState.showSnackbar(copiedMessage) }
        },
        onShareInvite = { code ->
            val deepLink = "supertictactoe://join?room=$code"
            val body = context.getString(R.string.online_share_message, code, deepLink)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, shareSubject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(intent, shareSubject))
        },
    )

    if (showRules) {
        RulesBottomSheet(onDismiss = { showRules = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineLobbyContent(
    uiState: OnlineLobbyUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onOpenRules: () -> Unit,
    onRetryConnect: () -> Unit,
    onRefreshRooms: () -> Unit,
    onNicknameChange: (String) -> Unit,
    onSelectRoomVisibility: (Boolean) -> Unit,
    onCreateRoom: () -> Unit,
    onCancelHosting: () -> Unit,
    onJoinCodeChange: (String) -> Unit,
    onJoinByCode: () -> Unit,
    onJoinOpenRoom: (OpenRoomEntry) -> Unit,
    onCancelJoining: () -> Unit,
    onRejoinSavedSession: () -> Unit,
    onAbandonSavedSession: () -> Unit,
    onCopyRoomCode: (String) -> Unit,
    onShareInvite: (String) -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    val isConnected = uiState.connectionStatus is ConnectionStatus.Connected

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
                        text = stringResource(R.string.online_lobby_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    IconButton(onClick = onRefreshRooms) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_retry),
                        )
                    }
                    IconButton(onClick = onOpenRules) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.action_rules),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.lg, vertical = spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                ConnectionStatusBanner(
                    status = uiState.connectionStatus,
                    onRetry = onRetryConnect,
                )

                // 90s Auto-Rejoin Banner (§1.5)
                val savedSession = uiState.savedOnlineSession
                if (savedSession != null && uiState.rejoinSecondsLeft > 0) {
                    RejoinOnlineBanner(
                        session = savedSession,
                        secondsLeft = uiState.rejoinSecondsLeft,
                        isAbandoning = uiState.isAbandoningSession,
                        onRejoin = onRejoinSavedSession,
                        onAbandon = onAbandonSavedSession,
                    )
                }

                // Active Hosting or Joining state takes priority over lobby forms
                when {
                    uiState.hostingRoom != null -> {
                        HostingRoomCard(
                            hosting = uiState.hostingRoom,
                            onCopyCode = onCopyRoomCode,
                            onShareInvite = onShareInvite,
                            onCancel = onCancelHosting,
                        )
                    }

                    uiState.isJoiningRoom -> {
                        JoiningRoomCard(onCancel = onCancelJoining)
                    }

                    else -> {
                        // Player Nickname
                        OutlinedTextField(
                            value = uiState.nickname,
                            onValueChange = onNicknameChange,
                            label = { Text(stringResource(R.string.online_nickname_label)) },
                            placeholder = { Text(stringResource(R.string.online_nickname_placeholder)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // Create Room (Public default vs Private)
                        CreateRoomCard(
                            isPublicSelected = uiState.isPublicSelected,
                            enabled = isConnected,
                            onSelectVisibility = onSelectRoomVisibility,
                            onCreate = onCreateRoom,
                        )

                        // Open Public Rooms Directory (§1.3)
                        OpenRoomsDirectoryCard(
                            rooms = uiState.openRooms,
                            enabled = isConnected,
                            onJoinRoom = onJoinOpenRoom,
                        )

                        // Join Private Room by 6-char code
                        JoinPrivateRoomCard(
                            codeInput = uiState.joinCodeInput,
                            isError = uiState.joinCodeError,
                            enabled = isConnected,
                            onCodeChange = onJoinCodeChange,
                            onJoin = onJoinByCode,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.lg))
            }
        }
    }
}

@Composable
private fun ConnectionStatusBanner(
    status: ConnectionStatus,
    onRetry: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    val (dotColor, message, showRetry) = when (status) {
        ConnectionStatus.Idle -> Triple(
            MaterialTheme.colorScheme.outline,
            stringResource(R.string.online_status_reconnecting),
            false,
        )
        is ConnectionStatus.Connecting -> {
            val lineName = stringResource(status.line.displayNameRes)
            val text = if (status.isFailover) {
                stringResource(R.string.online_status_switching, lineName)
            } else {
                stringResource(R.string.online_status_connecting, lineName)
            }
            Triple(Color(0xFFF59E0B), text, false)
        }
        is ConnectionStatus.Connected -> Triple(
            Color(0xFF16A34A),
            stringResource(
                R.string.online_status_connected,
                stringResource(status.line.displayNameRes),
            ),
            false,
        )
        is ConnectionStatus.Disconnected -> Triple(
            MaterialTheme.colorScheme.error,
            stringResource(R.string.online_status_disconnected),
            true,
        )
        ConnectionStatus.Failed -> Triple(
            MaterialTheme.colorScheme.error,
            stringResource(R.string.online_status_error),
            true,
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (status is ConnectionStatus.Connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
            }
            if (showRetry) {
                TextButton(onClick = onRetry) {
                    Text(text = stringResource(R.string.action_retry))
                }
            }
        }
    }
}

@Composable
private fun RejoinOnlineBanner(
    session: SavedOnlineSession,
    secondsLeft: Int,
    isAbandoning: Boolean,
    onRejoin: () -> Unit,
    onAbandon: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = gameColors.activeBoardSurface,
        border = BorderStroke(1.5.dp, gameColors.activeBoardBorder),
    ) {
        Column(
            modifier = Modifier.padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.online_rejoin_banner_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(
                    R.string.online_rejoin_banner_body,
                    session.opponentNickname,
                    session.moves.size,
                    secondsLeft,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Button(
                    onClick = onRejoin,
                    enabled = !isAbandoning,
                    modifier = Modifier
                        .weight(1f)
                        .height(spacing.minTouchTarget),
                ) {
                    Text(text = stringResource(R.string.online_rejoin_cta))
                }
                OutlinedButton(
                    onClick = onAbandon,
                    enabled = !isAbandoning,
                    modifier = Modifier
                        .weight(1f)
                        .height(spacing.minTouchTarget),
                ) {
                    Text(
                        text = stringResource(R.string.online_abandon_cta),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateRoomCard(
    isPublicSelected: Boolean,
    enabled: Boolean,
    onSelectVisibility: (Boolean) -> Unit,
    onCreate: () -> Unit,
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
                text = stringResource(R.string.online_create_section),
                style = MaterialTheme.typography.titleMedium,
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = isPublicSelected,
                    onClick = { onSelectVisibility(true) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text(text = stringResource(R.string.online_room_public), maxLines = 1)
                }
                SegmentedButton(
                    selected = !isPublicSelected,
                    onClick = { onSelectVisibility(false) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text(text = stringResource(R.string.online_room_private), maxLines = 1)
                }
            }

            Text(
                text = if (isPublicSelected) {
                    stringResource(R.string.online_room_public_hint)
                } else {
                    stringResource(R.string.online_room_private_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = onCreate,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(spacing.minTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(spacing.sm))
                Text(text = stringResource(R.string.online_create_button))
            }
        }
    }
}

@Composable
private fun OpenRoomsDirectoryCard(
    rooms: List<OpenRoomEntry>,
    enabled: Boolean,
    onJoinRoom: (OpenRoomEntry) -> Unit,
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
                text = stringResource(R.string.online_open_rooms_title),
                style = MaterialTheme.typography.titleMedium,
            )

            if (rooms.isEmpty()) {
                Text(
                    text = stringResource(R.string.online_open_rooms_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    rooms.forEach { entry ->
                        key(entry.roomId) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = spacing.md, vertical = spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.online_open_rooms_host_label,
                                            entry.hostName,
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = spacing.sm),
                                    )
                                    FilledTonalButton(
                                        onClick = { onJoinRoom(entry) },
                                        enabled = enabled,
                                        modifier = Modifier.height(spacing.minTouchTarget),
                                    ) {
                                        Text(text = stringResource(R.string.online_open_rooms_join_cta))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JoinPrivateRoomCard(
    codeInput: String,
    isError: Boolean,
    enabled: Boolean,
    onCodeChange: (String) -> Unit,
    onJoin: () -> Unit,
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
                text = stringResource(R.string.online_join_private_section),
                style = MaterialTheme.typography.titleMedium,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.Top,
            ) {
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = onCodeChange,
                    label = { Text(stringResource(R.string.online_room_code_label)) },
                    isError = isError,
                    supportingText = if (isError) {
                        { Text(stringResource(R.string.online_invalid_room_code)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { if (enabled) onJoin() }),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = onJoin,
                    enabled = enabled && codeInput.length == 6,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .height(56.dp),
                ) {
                    Text(text = stringResource(R.string.online_join_button))
                }
            }
        }
    }
}

@Composable
private fun HostingRoomCard(
    hosting: HostingRoomState,
    onCopyCode: (String) -> Unit,
    onShareInvite: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(36.dp))

            if (hosting.isHandshaking) {
                Text(
                    text = stringResource(R.string.online_handshaking),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
            } else if (hosting.isPublic) {
                // Per §1.3: Public rooms do NOT display the 6-char room code
                Text(
                    text = stringResource(R.string.online_waiting_public_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.online_waiting_public_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                // Per §1.3: Private rooms display the 6-char room code + Copy & Share invite
                Text(
                    text = stringResource(R.string.online_waiting_private_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.online_waiting_private_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = hosting.roomId.toCharArray().joinToString(" "),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = spacing.xl, vertical = spacing.md),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    FilledTonalButton(
                        onClick = { onCopyCode(hosting.roomId) },
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(spacing.xs))
                        Text(text = stringResource(R.string.online_copy_code))
                    }
                    Button(
                        onClick = { onShareInvite(hosting.roomId) },
                        modifier = Modifier
                            .weight(1f)
                            .height(spacing.minTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(spacing.xs))
                        Text(text = stringResource(R.string.online_share_invite))
                    }
                }
            }

            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(spacing.minTouchTarget),
            ) {
                Text(text = stringResource(R.string.online_cancel_room))
            }
        }
    }
}

@Composable
private fun JoiningRoomCard(
    onCancel: () -> Unit,
) {
    val spacing = SuperTttTheme.spacing
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(36.dp))
            Text(
                text = stringResource(R.string.online_handshaking),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(spacing.minTouchTarget),
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    }
}
