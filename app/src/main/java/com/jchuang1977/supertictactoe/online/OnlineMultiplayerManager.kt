package com.jchuang1977.supertictactoe.online

import androidx.compose.runtime.Immutable
import com.jchuang1977.supertictactoe.data.MatchRepository
import com.jchuang1977.supertictactoe.data.PreferencesRepository
import com.jchuang1977.supertictactoe.data.model.OnlineOutcome
import com.jchuang1977.supertictactoe.data.model.OnlineRole
import com.jchuang1977.supertictactoe.data.model.SavedOnlineSession
import com.jchuang1977.supertictactoe.domain.engine.UltimateTttEngine
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.GameStatus
import com.jchuang1977.supertictactoe.domain.model.LocalBoardStatus
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.online.protocol.CommitRevealHelper
import com.jchuang1977.supertictactoe.online.protocol.ControlMsg
import com.jchuang1977.supertictactoe.online.protocol.ControlType
import com.jchuang1977.supertictactoe.online.protocol.LobbyDiscoverMsg
import com.jchuang1977.supertictactoe.online.protocol.LobbyRoomStatusMsg
import com.jchuang1977.supertictactoe.online.protocol.MoveMsg
import com.jchuang1977.supertictactoe.online.protocol.OnlineJson
import com.jchuang1977.supertictactoe.online.protocol.OnlineTopics
import com.jchuang1977.supertictactoe.online.protocol.OpenRoomEntry
import com.jchuang1977.supertictactoe.online.protocol.PresenceMsg
import com.jchuang1977.supertictactoe.online.protocol.PresenceState
import com.jchuang1977.supertictactoe.online.protocol.SyncMsg
import com.jchuang1977.supertictactoe.online.protocol.SyncType
import com.jchuang1977.supertictactoe.online.transport.ConnectionStatus
import com.jchuang1977.supertictactoe.online.transport.IncomingMessage
import com.jchuang1977.supertictactoe.online.transport.MqttWill
import com.jchuang1977.supertictactoe.online.transport.RealtimeTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

@Immutable
data class HostingRoomState(
    val roomId: String,
    val isPublic: Boolean,
    val lineId: String,
    val isHandshaking: Boolean = false,
)

@Immutable
enum class OpponentPresenceKind {
    ONLINE,
    AWAY,
    DISCONNECTED,
}

@Immutable
enum class OnlineMatchEndReason {
    NORMAL_WIN,
    NORMAL_DRAW,
    OPPONENT_RESIGNED,
    YOU_RESIGNED,
    OPPONENT_TIMEOUT,
    OPPONENT_TURN_TIMEOUT,
    YOU_TURN_TIMEOUT,
}

@Immutable
enum class RematchStatus {
    NONE,
    SENT_BY_ME,
    REQUESTED_BY_OPPONENT,
}

@Immutable
data class OnlineMatchState(
    val role: OnlineRole,
    val roomId: String,
    val lineId: String,
    val matchId: String,
    val gameSeed: String,
    val hostSide: Player,
    val mySide: Player,
    val myNickname: String,
    val opponentNickname: String,
    val opponentClientId: String,
    val gameState: GameState,
    val opponentPresence: OpponentPresenceKind = OpponentPresenceKind.ONLINE,
    val opponentTimeoutSeconds: Int? = null,
    val turnRemainingSeconds: Int = OnlineMultiplayerManager.TURN_TIME_LIMIT_SECONDS,
    val isSyncing: Boolean = false,
    val endReason: OnlineMatchEndReason? = null,
    val winnerSide: Player? = null,
    val rematchStatus: RematchStatus = RematchStatus.NONE,
) {
    val isMatchFinished: Boolean
        get() = endReason != null || gameState.isFinished

    val isMyTurn: Boolean
        get() = !isMatchFinished && gameState.currentPlayer == mySide
}

sealed interface OnlineUiEvent {
    data object MatchStarted : OnlineUiEvent
    data class OpponentResignedBackToLobby(val opponentName: String) : OnlineUiEvent
    data class MoveHaptic(val isLocalWin: Boolean, val isMatchEnd: Boolean) : OnlineUiEvent
    data class ErrorNotice(val message: String) : OnlineUiEvent
}

/**
 * App-scoped coordinator managing the live public WSS connection, lobby directory,
 * Commit-Reveal fair side assignment, deterministic move sync, 4-layer presence,
 * 30s disconnect timeout, and 90s auto-rejoin / immediate resign flow.
 */
class OnlineMultiplayerManager(
    private val transport: RealtimeTransport,
    private val preferencesRepository: PreferencesRepository,
    private val matchRepository: MatchRepository,
) {
    companion object {
        const val TURN_TIME_LIMIT_SECONDS = 30
        private const val OPPONENT_TURN_GRACE_SECONDS = 2
        private const val HEARTBEAT_INTERVAL_MS = 4_000L
        private const val PUBLIC_ROOM_BROADCAST_MS = 4_000L
        private const val ROOM_PRUNE_INTERVAL_MS = 3_000L
        private const val ROOM_EXPIRY_MS = 12_000L
        private const val SILENCE_THRESHOLD_MS = 10_000L
        private const val TIMEOUT_COUNTDOWN_SECONDS = 30
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val connectionStatus: StateFlow<ConnectionStatus> = transport.connectionStatus

    private val _openRooms = MutableStateFlow<List<OpenRoomEntry>>(emptyList())
    val openRooms: StateFlow<List<OpenRoomEntry>> = _openRooms.asStateFlow()

    private val _hostingRoom = MutableStateFlow<HostingRoomState?>(null)
    val hostingRoom: StateFlow<HostingRoomState?> = _hostingRoom.asStateFlow()

    private val _isJoiningRoom = MutableStateFlow(false)
    val isJoiningRoom: StateFlow<Boolean> = _isJoiningRoom.asStateFlow()

    private val _activeMatch = MutableStateFlow<OnlineMatchState?>(null)
    val activeMatch: StateFlow<OnlineMatchState?> = _activeMatch.asStateFlow()

    private val _events = MutableSharedFlow<OnlineUiEvent>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<OnlineUiEvent> = _events.asSharedFlow()

    @Volatile
    private var myClientId: String = ""

    @Volatile
    private var myNickname: String = ""

    // Handshake ephemeral state
    private var pendingNonceA: String = ""
    private var pendingHashA: String = ""
    private var pendingNonceB: String = ""
    private var pendingMatchId: String = ""
    private var pendingRoomId: String = ""
    private var pendingRole: OnlineRole? = null
    private var pendingOpponentId: String = ""
    private var pendingOpponentName: String = ""
    private var pendingIsPublicRoom: Boolean = false

    // Background jobs
    private var pruneJob: Job? = null
    private var hostBroadcastJob: Job? = null
    private var joinRetryJob: Job? = null
    private var heartbeatJob: Job? = null
    private var watchdogJob: Job? = null
    private var reconnectJob: Job? = null
    private var syncTimeoutJob: Job? = null
    private var moveRetryJob: Job? = null
    private var resultRecordedForMatchId: String? = null

    @Volatile
    private var lastSyncReqSentAtMs: Long = 0L

    @Volatile
    private var lastSyncPushSentAtMs: Long = 0L

    // Updated silently without triggering Compose redraws (§3.4)
    @Volatile
    private var lastOpponentBeatMs: Long = 0L

    @Volatile
    private var opponentReportedAwayOrOffline: Boolean = false

    @Volatile
    private var timeoutStartedAtMs: Long? = null

    @Volatile
    private var turnStartedAtMs: Long = 0L

    init {
        scope.launch {
            transport.incomingMessages.collect { message ->
                handleIncomingMessage(message)
            }
        }
        scope.launch {
            transport.connectionStatus.collect { status ->
                if (status is ConnectionStatus.Disconnected) {
                    scheduleAutoReconnectIfNeeded()
                }
            }
        }
    }

    suspend fun ensureClientId(): String {
        if (myClientId.isBlank()) {
            myClientId = preferencesRepository.getOrCreateClientId()
        }
        return myClientId
    }

    fun updateNickname(name: String) {
        myNickname = name.trim().take(20)
    }

    suspend fun enterLobby(preferredLineId: String? = null): Boolean {
        val cid = ensureClientId()
        val line = if (transport.connectionStatus.value is ConnectionStatus.Connected &&
            (preferredLineId == null || transport.activeLine?.id == preferredLineId)
        ) {
            transport.activeLine
        } else {
            transport.connectWithFailover(clientId = cid, preferredLineId = preferredLineId)
        } ?: return false

        transport.subscribe(listOf(OnlineTopics.LOBBY_EVENTS), qos = 0)
        publishDiscover(cid)
        startRoomPruning()
        return true
    }

    fun refreshOpenRooms() {
        scope.launch {
            val cid = ensureClientId()
            if (transport.connectionStatus.value !is ConnectionStatus.Connected) {
                enterLobby()
            } else {
                publishDiscover(cid)
            }
        }
    }

    suspend fun createRoom(isPublic: Boolean, nickname: String): Boolean {
        myNickname = nickname.trim().take(20).ifBlank { "Player" }
        val cid = ensureClientId()
        cancelRoomInternal(publishClose = true)

        val roomId = CommitRevealHelper.generateRoomCode()
        val will = buildOfflineWill(roomId, cid, myNickname, matchId = "")
        val line = transport.connectWithFailover(
            clientId = cid,
            preferredLineId = transport.activeLine?.id,
            will = will,
        ) ?: return false

        val topics = buildList {
            add(OnlineTopics.LOBBY_EVENTS)
            addAll(OnlineTopics.allRoomTopics(roomId))
            if (isPublic) add(OnlineTopics.LOBBY_DISCOVER)
        }
        transport.subscribe(topics, qos = 1)

        pendingRole = OnlineRole.HOST
        pendingRoomId = roomId
        pendingIsPublicRoom = isPublic
        pendingMatchId = ""
        pendingNonceA = ""
        pendingHashA = ""
        pendingOpponentId = ""
        pendingOpponentName = ""

        _hostingRoom.value = HostingRoomState(
            roomId = roomId,
            isPublic = isPublic,
            lineId = line.id,
            isHandshaking = false,
        )

        if (isPublic) {
            publishRoomStatus(open = true, roomId = roomId, lineId = line.id)
            startHostPublicBroadcast(roomId, line.id)
        }
        return true
    }

    fun cancelHostingRoom() {
        scope.launch {
            cancelRoomInternal(publishClose = true)
            // Stay connected in lobby to browse rooms
            if (transport.connectionStatus.value is ConnectionStatus.Connected) {
                transport.subscribe(listOf(OnlineTopics.LOBBY_EVENTS), qos = 0)
                publishDiscover(ensureClientId())
            }
        }
    }

    suspend fun joinRoom(
        roomId: String,
        preferredLineId: String?,
        nickname: String,
    ): Boolean {
        val cleanRoom = CommitRevealHelper.sanitizeRoomCode(roomId)
        if (!CommitRevealHelper.isValidRoomCode(cleanRoom)) return false

        myNickname = nickname.trim().take(20).ifBlank { "Player" }
        val cid = ensureClientId()
        cancelRoomInternal(publishClose = true)

        _isJoiningRoom.value = true
        val will = buildOfflineWill(cleanRoom, cid, myNickname, matchId = "")
        val line = transport.connectWithFailover(
            clientId = cid,
            preferredLineId = preferredLineId,
            will = will,
        )
        if (line == null) {
            _isJoiningRoom.value = false
            return false
        }

        transport.subscribe(OnlineTopics.allRoomTopics(cleanRoom), qos = 1)

        pendingRole = OnlineRole.GUEST
        pendingRoomId = cleanRoom
        pendingIsPublicRoom = false
        pendingMatchId = ""
        pendingNonceA = ""
        pendingHashA = ""
        pendingNonceB = ""
        pendingOpponentId = ""
        pendingOpponentName = ""

        val joinPayload = OnlineJson.codec.encodeToString(
            ControlMsg(
                type = ControlType.JOIN,
                senderId = cid,
                nickname = myNickname,
                roomId = cleanRoom,
            ),
        )
        transport.publish(OnlineTopics.roomControl(cleanRoom), joinPayload, qos = 1)

        // Retry JOIN up to 3 times if Host hasn't responded with COMMIT yet
        joinRetryJob?.cancel()
        joinRetryJob = scope.launch {
            repeat(3) {
                delay(2_200L)
                if (_activeMatch.value != null || pendingHashA.isNotEmpty() || !_isJoiningRoom.value) {
                    return@launch
                }
                transport.publish(OnlineTopics.roomControl(cleanRoom), joinPayload, qos = 1)
            }
            if (_activeMatch.value == null && pendingHashA.isEmpty()) {
                _isJoiningRoom.value = false
            }
        }
        return true
    }

    fun cancelJoining() {
        joinRetryJob?.cancel()
        _isJoiningRoom.value = false
        pendingRole = null
        pendingRoomId = ""
    }

    suspend fun rejoinSavedSession(session: SavedOnlineSession): Boolean {
        if (session.isExpired()) {
            matchRepository.clearOnlineSession()
            return false
        }
        val cid = ensureClientId()
        myNickname = session.myNickname
        cancelRoomInternal(publishClose = false)

        val will = buildOfflineWill(session.roomId, cid, session.myNickname, session.matchId)
        val line = transport.connectWithFailover(
            clientId = cid,
            preferredLineId = session.lineId,
            will = will,
        ) ?: return false

        transport.subscribe(OnlineTopics.allRoomTopics(session.roomId), qos = 1)

        val replayed = runCatching {
            UltimateTttEngine.replay(GameConfig(mode = GameMode.PVP), session.moves)
        }.getOrElse {
            matchRepository.clearOnlineSession()
            return false
        }

        val restoredTurnStart = session.turnStartedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        turnStartedAtMs = restoredTurnStart
        val initialTurnLeft = computeTurnRemainingSeconds(restoredTurnStart)
        val match = OnlineMatchState(
            role = session.role,
            roomId = session.roomId,
            lineId = line.id,
            matchId = session.matchId,
            gameSeed = session.gameSeed,
            hostSide = session.hostSide,
            mySide = session.mySide,
            myNickname = session.myNickname,
            opponentNickname = session.opponentNickname,
            opponentClientId = session.opponentClientId,
            gameState = replayed,
            turnRemainingSeconds = initialTurnLeft,
            isSyncing = true,
        )
        _activeMatch.value = match
        resultRecordedForMatchId = null
        resetPresenceTracking()
        startMatchPresenceAndWatchdog()
        publishPresence(match.roomId, PresenceState.ONLINE, match.matchId)
        requestSync(match.roomId, match.matchId, replayed.moveCount)
        _events.tryEmit(OnlineUiEvent.MatchStarted)
        return true
    }

    /**
     * Immediate Abandon rule (§1.5): temporarily connect to room control channel,
     * send RESIGN so the waiting opponent wins immediately without waiting 30s,
     * then clear local saved online session.
     */
    suspend fun abandonSavedSession(session: SavedOnlineSession) {
        try {
            val cid = ensureClientId()
            val connected = if (transport.connectionStatus.value is ConnectionStatus.Connected &&
                transport.activeLine?.id == session.lineId
            ) {
                true
            } else {
                transport.connectWithFailover(
                    clientId = cid,
                    preferredLineId = session.lineId,
                ) != null
            }
            if (connected) {
                val resignPayload = OnlineJson.codec.encodeToString(
                    ControlMsg(
                        type = ControlType.RESIGN,
                        senderId = cid,
                        nickname = session.myNickname,
                        roomId = session.roomId,
                        matchId = session.matchId,
                    ),
                )
                transport.publish(OnlineTopics.roomControl(session.roomId), resignPayload, qos = 1)
                publishPresence(session.roomId, PresenceState.OFFLINE, session.matchId, online = false)
                delay(250L)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Even if offline, clear local saved session cleanly
        } finally {
            matchRepository.clearOnlineSession()
        }
    }

    fun submitLocalMove(boardIndex: Int, cellIndex: Int) {
        val match = _activeMatch.value ?: return
        if (!match.isMyTurn) return
        val prevState = match.gameState
        val nextState = UltimateTttEngine.tryApplyMove(prevState, boardIndex, cellIndex) ?: return
        val hash = UltimateTttEngine.stateHash(nextState)

        val localBoardJustWon = prevState.boards[boardIndex].status is LocalBoardStatus.Open &&
            nextState.boards[boardIndex].status is LocalBoardStatus.Won

        turnStartedAtMs = System.currentTimeMillis()
        val updatedMatch = applyStateToMatch(
            match.copy(turnRemainingSeconds = TURN_TIME_LIMIT_SECONDS),
            nextState,
        )
        _activeMatch.value = updatedMatch
        _events.tryEmit(OnlineUiEvent.MoveHaptic(localBoardJustWon, nextState.isFinished))

        val moveMsg = MoveMsg(
            matchId = match.matchId,
            senderId = myClientId,
            ply = prevState.moveCount,
            boardIndex = boardIndex,
            cellIndex = cellIndex,
            player = match.mySide,
            stateHash = hash,
        )
        val encodedMove = OnlineJson.codec.encodeToString(moveMsg)
        val moveTopic = OnlineTopics.roomMoves(match.roomId)
        val sentNow = transport.publish(
            topic = moveTopic,
            payload = encodedMove,
            qos = 1,
        )
        if (!sentNow) {
            scheduleAutoReconnectIfNeeded()
        }

        // Safety re-publish once after 2.2s if still at the exact same ply (receiver deduplicates cleanly)
        moveRetryJob?.cancel()
        val expectedPlyAfterMove = nextState.moveCount
        moveRetryJob = scope.launch {
            delay(2_200L)
            val current = _activeMatch.value ?: return@launch
            if (current.matchId == match.matchId && current.gameState.moveCount == expectedPlyAfterMove) {
                transport.publish(topic = moveTopic, payload = encodedMove, qos = 1)
            }
        }

        persistOrFinalizeMatch(updatedMatch)
    }

    fun resignActiveMatch() {
        val match = _activeMatch.value ?: return
        if (match.isMatchFinished) return

        val payload = OnlineJson.codec.encodeToString(
            ControlMsg(
                type = ControlType.RESIGN,
                senderId = myClientId,
                nickname = match.myNickname,
                roomId = match.roomId,
                matchId = match.matchId,
            ),
        )
        transport.publish(OnlineTopics.roomControl(match.roomId), payload, qos = 1)

        stopMatchWatchdogs()
        val finished = match.copy(
            endReason = OnlineMatchEndReason.YOU_RESIGNED,
            winnerSide = match.mySide.opponent(),
            opponentTimeoutSeconds = null,
        )
        _activeMatch.value = finished
        recordOutcomeOnce(match.matchId, OnlineOutcome.LOSS)
    }

    fun requestOrAcceptRematch() {
        val match = _activeMatch.value ?: return
        if (!match.isMatchFinished) return

        when (match.rematchStatus) {
            RematchStatus.NONE -> {
                _activeMatch.update { it?.copy(rematchStatus = RematchStatus.SENT_BY_ME) }
                val payload = OnlineJson.codec.encodeToString(
                    ControlMsg(
                        type = ControlType.REMATCH_REQ,
                        senderId = myClientId,
                        nickname = match.myNickname,
                        roomId = match.roomId,
                        matchId = match.matchId,
                    ),
                )
                transport.publish(OnlineTopics.roomControl(match.roomId), payload, qos = 1)
            }

            RematchStatus.REQUESTED_BY_OPPONENT -> {
                val payload = OnlineJson.codec.encodeToString(
                    ControlMsg(
                        type = ControlType.REMATCH_ACCEPT,
                        senderId = myClientId,
                        nickname = match.myNickname,
                        roomId = match.roomId,
                        matchId = match.matchId,
                    ),
                )
                transport.publish(OnlineTopics.roomControl(match.roomId), payload, qos = 1)
                if (match.role == OnlineRole.HOST) {
                    startHostCommitReveal(
                        roomId = match.roomId,
                        opponentId = match.opponentClientId,
                        opponentName = match.opponentNickname,
                    )
                }
            }

            RematchStatus.SENT_BY_ME -> Unit
        }
    }

    /**
     * Leaves the OnlineGameScreen back to lobby.
     * If match is still in progress, keeps SavedOnlineSession alive for 90s auto-rejoin
     * and publishes `away` so the opponent immediately sees the away state.
     */
    fun leaveGameScreenToLobby() {
        val match = _activeMatch.value
        stopMatchWatchdogs()
        if (match != null) {
            if (!match.isMatchFinished) {
                publishPresence(match.roomId, PresenceState.AWAY, match.matchId, online = true)
                scope.launch {
                    saveSessionSnapshot(match)
                }
            } else {
                scope.launch { matchRepository.clearOnlineSession() }
            }
            scope.launch {
                transport.unsubscribe(OnlineTopics.allRoomTopics(match.roomId))
            }
        }
        _activeMatch.value = null
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        val match = _activeMatch.value ?: return
        if (match.isMatchFinished) return
        if (!inForeground) {
            // Immediately notify opponent within 1 second that we switched to background (§1.5)
            publishPresence(match.roomId, PresenceState.AWAY, match.matchId, online = true)
            scope.launch { saveSessionSnapshot(match) }
        } else {
            scope.launch {
                if (transport.connectionStatus.value !is ConnectionStatus.Connected) {
                    val cid = ensureClientId()
                    val will = buildOfflineWill(match.roomId, cid, match.myNickname, match.matchId)
                    val line = transport.connectWithFailover(
                        clientId = cid,
                        preferredLineId = match.lineId,
                        will = will,
                    )
                    if (line != null) {
                        transport.subscribe(OnlineTopics.allRoomTopics(match.roomId), qos = 1)
                    }
                }
                publishPresence(match.roomId, PresenceState.ONLINE, match.matchId, online = true)
                requestSync(match.roomId, match.matchId, match.gameState.moveCount)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Incoming MQTT message dispatch
    // -------------------------------------------------------------------------

    private fun handleIncomingMessage(msg: IncomingMessage) {
        val topic = msg.topic
        when {
            topic == OnlineTopics.LOBBY_EVENTS -> handleLobbyEvent(msg.payload)
            topic == OnlineTopics.LOBBY_DISCOVER -> handleLobbyDiscover(msg.payload)
            topic.endsWith("/control") -> handleControl(topic, msg.payload)
            topic.endsWith("/moves") -> handleMove(msg.payload)
            topic.endsWith("/sync") -> handleSync(msg.payload)
            topic.contains("/presence/") -> handlePresence(msg.payload)
        }
    }

    private fun handleLobbyEvent(payload: String) {
        val status = runCatching {
            OnlineJson.codec.decodeFromString<LobbyRoomStatusMsg>(payload)
        }.getOrNull() ?: return

        if (status.hostClientId == myClientId) return
        val now = System.currentTimeMillis()
        _openRooms.update { list ->
            val filtered = list.filterNot { it.roomId == status.roomId }
            if (status.open) {
                (filtered + OpenRoomEntry(
                    roomId = status.roomId,
                    hostClientId = status.hostClientId,
                    hostName = status.hostName.ifBlank { "Player" },
                    lineId = status.lineId,
                    lastSeenMs = now,
                )).sortedByDescending { it.lastSeenMs }
            } else {
                filtered
            }
        }
    }

    private fun handleLobbyDiscover(payload: String) {
        val discover = runCatching {
            OnlineJson.codec.decodeFromString<LobbyDiscoverMsg>(payload)
        }.getOrNull() ?: return
        if (discover.clientId == myClientId) return

        val hosting = _hostingRoom.value ?: return
        if (hosting.isPublic && !hosting.isHandshaking && _activeMatch.value == null) {
            publishRoomStatus(open = true, roomId = hosting.roomId, lineId = hosting.lineId)
        }
    }

    private fun handleControl(topic: String, payload: String) {
        val ctrl = runCatching {
            OnlineJson.codec.decodeFromString<ControlMsg>(payload)
        }.getOrNull() ?: return
        if (ctrl.senderId == myClientId) return

        val active = _activeMatch.value
        when (ctrl.type) {
            ControlType.JOIN -> {
                val hosting = _hostingRoom.value ?: return
                if (active != null || hosting.isHandshaking) return
                if (ctrl.roomId.isNotEmpty() && ctrl.roomId != hosting.roomId) return
                if (hosting.isPublic) {
                    hostBroadcastJob?.cancel()
                    publishRoomStatus(open = false, roomId = hosting.roomId, lineId = hosting.lineId)
                }
                _hostingRoom.value = hosting.copy(isHandshaking = true)
                startHostCommitReveal(
                    roomId = hosting.roomId,
                    opponentId = ctrl.senderId,
                    opponentName = ctrl.nickname.ifBlank { "Player" },
                )
            }

            ControlType.COMMIT -> {
                // Guest receives Host's SHA-256 commitment
                val currentRoom = active?.roomId ?: pendingRoomId
                if (currentRoom.isEmpty() || !topic.contains("/rooms/$currentRoom/")) return
                if (active != null && active.role != OnlineRole.GUEST) return
                if (active == null && pendingRole != OnlineRole.GUEST) return
                if (ctrl.matchId == pendingMatchId && pendingNonceB.isNotEmpty()) {
                    // Resend NONCE_B if host retried COMMIT
                    publishNonceB(currentRoom, ctrl.matchId, pendingNonceB)
                    return
                }
                joinRetryJob?.cancel()
                pendingMatchId = ctrl.matchId
                pendingHashA = ctrl.hashA
                pendingOpponentId = ctrl.senderId
                pendingOpponentName = ctrl.nickname.ifBlank { "Player" }
                pendingNonceB = CommitRevealHelper.generateNonce()
                publishNonceB(currentRoom, ctrl.matchId, pendingNonceB)
            }

            ControlType.NONCE_B -> {
                // Host receives Guest's nonceB -> reveal nonceA & begin match
                val currentRoom = active?.roomId ?: _hostingRoom.value?.roomId ?: return
                if (ctrl.matchId != pendingMatchId || pendingNonceA.isEmpty()) return

                val reveal = OnlineJson.codec.encodeToString(
                    ControlMsg(
                        type = ControlType.REVEAL_A,
                        senderId = myClientId,
                        nickname = myNickname,
                        roomId = currentRoom,
                        matchId = pendingMatchId,
                        nonceA = pendingNonceA,
                    ),
                )
                transport.publish(OnlineTopics.roomControl(currentRoom), reveal, qos = 1)

                val seed = CommitRevealHelper.deriveGameSeed(pendingNonceA, ctrl.nonceB)
                val hostSide = CommitRevealHelper.deriveHostSide(seed)
                beginMatch(
                    role = OnlineRole.HOST,
                    roomId = currentRoom,
                    lineId = transport.activeLine?.id ?: "line1",
                    matchId = pendingMatchId,
                    gameSeed = seed,
                    hostSide = hostSide,
                    opponentId = ctrl.senderId,
                    opponentName = ctrl.nickname.ifBlank { pendingOpponentName.ifBlank { "Player" } },
                )
            }

            ControlType.REVEAL_A -> {
                // Guest verifies SHA256(nonceA) == hashA -> compute same seed & begin match
                val currentRoom = active?.roomId ?: pendingRoomId
                if (ctrl.matchId != pendingMatchId || pendingHashA.isEmpty() || pendingNonceB.isEmpty()) return
                if (!CommitRevealHelper.verifyCommitment(ctrl.nonceA, pendingHashA)) {
                    _isJoiningRoom.value = false
                    _events.tryEmit(OnlineUiEvent.ErrorNotice("Fairness verification failed"))
                    return
                }
                val seed = CommitRevealHelper.deriveGameSeed(ctrl.nonceA, pendingNonceB)
                val hostSide = CommitRevealHelper.deriveHostSide(seed)
                beginMatch(
                    role = OnlineRole.GUEST,
                    roomId = currentRoom,
                    lineId = transport.activeLine?.id ?: "line1",
                    matchId = pendingMatchId,
                    gameSeed = seed,
                    hostSide = hostSide,
                    opponentId = ctrl.senderId,
                    opponentName = ctrl.nickname.ifBlank { pendingOpponentName.ifBlank { "Player" } },
                )
            }

            ControlType.RESIGN -> {
                if (active == null || active.isMatchFinished) return
                if (ctrl.matchId.isNotEmpty() && ctrl.matchId != active.matchId) return
                val oppName = ctrl.nickname.ifBlank { active.opponentNickname }
                stopMatchWatchdogs()
                recordOutcomeOnce(active.matchId, OnlineOutcome.WIN)
                scope.launch {
                    transport.unsubscribe(OnlineTopics.allRoomTopics(active.roomId))
                }
                _activeMatch.value = null
                _events.tryEmit(OnlineUiEvent.OpponentResignedBackToLobby(oppName))
            }

            ControlType.TURN_TIMEOUT -> {
                if (active == null || active.isMatchFinished) return
                if (ctrl.matchId.isNotEmpty() && ctrl.matchId != active.matchId) return
                stopMatchWatchdogs()
                val finished = active.copy(
                    turnRemainingSeconds = 0,
                    endReason = OnlineMatchEndReason.OPPONENT_TURN_TIMEOUT,
                    winnerSide = active.mySide,
                    opponentTimeoutSeconds = null,
                )
                _activeMatch.value = finished
                _events.tryEmit(OnlineUiEvent.MoveHaptic(isLocalWin = false, isMatchEnd = true))
                recordOutcomeOnce(active.matchId, OnlineOutcome.WIN)
            }

            ControlType.REMATCH_REQ -> {
                if (active == null || !active.isMatchFinished) return
                if (ctrl.matchId != active.matchId) return
                if (active.rematchStatus == RematchStatus.SENT_BY_ME) {
                    // Both requested simultaneously -> Host kicks off new Commit-Reveal
                    if (active.role == OnlineRole.HOST) {
                        startHostCommitReveal(
                            roomId = active.roomId,
                            opponentId = active.opponentClientId,
                            opponentName = active.opponentNickname,
                        )
                    }
                } else {
                    _activeMatch.update { it?.copy(rematchStatus = RematchStatus.REQUESTED_BY_OPPONENT) }
                }
            }

            ControlType.REMATCH_ACCEPT -> {
                if (active == null || !active.isMatchFinished) return
                if (ctrl.matchId != active.matchId) return
                if (active.role == OnlineRole.HOST) {
                    startHostCommitReveal(
                        roomId = active.roomId,
                        opponentId = active.opponentClientId,
                        opponentName = active.opponentNickname,
                    )
                }
            }
        }
    }

    private fun handleMove(payload: String) {
        val msg = runCatching {
            OnlineJson.codec.decodeFromString<MoveMsg>(payload)
        }.getOrNull() ?: return
        if (msg.senderId == myClientId) return

        val match = _activeMatch.value ?: return
        if (msg.matchId != match.matchId || match.isMatchFinished) return

        markOpponentAliveSilently()
        val current = match.gameState

        when {
            msg.ply < current.moveCount -> return // Duplicate
            msg.ply > current.moveCount -> {
                // Missed intermediate move(s) -> request sync with auto-clear guard
                triggerSyncRequest(match)
                return
            }
        }

        if (msg.player != current.currentPlayer) {
            triggerSyncRequest(match)
            return
        }

        val nextState = UltimateTttEngine.tryApplyMove(current, msg.boardIndex, msg.cellIndex)
        if (nextState == null || UltimateTttEngine.stateHash(nextState) != msg.stateHash) {
            triggerSyncRequest(match)
            return
        }

        syncTimeoutJob?.cancel()
        moveRetryJob?.cancel()
        turnStartedAtMs = System.currentTimeMillis()
        val localBoardJustWon = current.boards[msg.boardIndex].status is LocalBoardStatus.Open &&
            nextState.boards[msg.boardIndex].status is LocalBoardStatus.Won
        val updatedMatch = applyStateToMatch(
            match.copy(isSyncing = false, turnRemainingSeconds = TURN_TIME_LIMIT_SECONDS),
            nextState,
        )
        _activeMatch.value = updatedMatch
        _events.tryEmit(OnlineUiEvent.MoveHaptic(localBoardJustWon, nextState.isFinished))
        persistOrFinalizeMatch(updatedMatch)
    }

    private fun handleSync(payload: String) {
        val msg = runCatching {
            OnlineJson.codec.decodeFromString<SyncMsg>(payload)
        }.getOrNull() ?: return
        if (msg.senderId == myClientId) return

        val match = _activeMatch.value ?: return
        if (msg.matchId != match.matchId) return
        if (!match.isMatchFinished) {
            markOpponentAliveSilently()
        }

        when (msg.type) {
            SyncType.SYNC_REQ -> {
                pushSyncResponse(match)
            }

            SyncType.SYNC_RES -> {
                syncTimeoutJob?.cancel()
                if (msg.moves.size >= match.gameState.moveCount) {
                    val replayed = runCatching {
                        UltimateTttEngine.replay(GameConfig(mode = GameMode.PVP), msg.moves)
                    }.getOrNull()
                    if (replayed != null) {
                        val advanced = replayed.moveCount > match.gameState.moveCount
                        if (advanced) {
                            turnStartedAtMs = System.currentTimeMillis()
                        }
                        val base = match.copy(
                            isSyncing = false,
                            turnRemainingSeconds = if (advanced) {
                                TURN_TIME_LIMIT_SECONDS
                            } else {
                                match.turnRemainingSeconds
                            },
                        )
                        val updated = applyStateToMatch(base, replayed)
                        _activeMatch.value = updated
                        persistOrFinalizeMatch(updated)
                        return
                    }
                }
                _activeMatch.update { it?.copy(isSyncing = false) }
            }
        }
    }

    private fun handlePresence(payload: String) {
        val presence = runCatching {
            OnlineJson.codec.decodeFromString<PresenceMsg>(payload)
        }.getOrNull() ?: return
        if (presence.clientId == myClientId) return

        val match = _activeMatch.value ?: return
        if (presence.matchId.isNotEmpty() && presence.matchId != match.matchId) return
        if (match.isMatchFinished) return

        if (presence.online && presence.state == PresenceState.ONLINE) {
            // Silent heartbeat update: do NOT emit new StateFlow value if opponent is already ONLINE (§3.4)
            markOpponentAliveSilently()

            // Self-healing ply/hash reconciliation: automatically recover from any dropped move!
            val localPly = match.gameState.moveCount
            if (presence.ply >= 0) {
                val now = System.currentTimeMillis()
                when {
                    presence.ply > localPly -> {
                        if (now - lastSyncReqSentAtMs >= 2_000L) {
                            triggerSyncRequest(match)
                        }
                    }

                    presence.ply < localPly -> {
                        if (now - lastSyncPushSentAtMs >= 2_000L) {
                            lastSyncPushSentAtMs = now
                            pushSyncResponse(match)
                        }
                    }

                    presence.stateHash.isNotEmpty() -> {
                        val localHash = UltimateTttEngine.stateHash(match.gameState)
                        if (presence.stateHash != localHash) {
                            if (now - lastSyncReqSentAtMs >= 2_500L) {
                                triggerSyncRequest(match)
                            }
                        } else if (match.isSyncing) {
                            syncTimeoutJob?.cancel()
                            _activeMatch.update { it?.copy(isSyncing = false) }
                        }
                    }
                }
            }
        } else {
            opponentReportedAwayOrOffline = true
            val kind = if (!presence.online || presence.state == PresenceState.OFFLINE) {
                OpponentPresenceKind.DISCONNECTED
            } else {
                OpponentPresenceKind.AWAY
            }
            if (timeoutStartedAtMs == null) {
                timeoutStartedAtMs = System.currentTimeMillis()
            }
            val remaining = computeRemainingTimeoutSeconds()
            _activeMatch.update { current ->
                current?.copy(
                    opponentPresence = kind,
                    opponentTimeoutSeconds = remaining,
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private fun startHostCommitReveal(roomId: String, opponentId: String, opponentName: String) {
        pendingRole = OnlineRole.HOST
        pendingRoomId = roomId
        pendingMatchId = CommitRevealHelper.generateMatchId()
        pendingNonceA = CommitRevealHelper.generateNonce()
        pendingHashA = CommitRevealHelper.sha256Hex(pendingNonceA)
        pendingOpponentId = opponentId
        pendingOpponentName = opponentName

        val commit = OnlineJson.codec.encodeToString(
            ControlMsg(
                type = ControlType.COMMIT,
                senderId = myClientId,
                nickname = myNickname,
                roomId = roomId,
                matchId = pendingMatchId,
                hashA = pendingHashA,
            ),
        )
        transport.publish(OnlineTopics.roomControl(roomId), commit, qos = 1)
    }

    private fun publishNonceB(roomId: String, matchId: String, nonceB: String) {
        val msg = OnlineJson.codec.encodeToString(
            ControlMsg(
                type = ControlType.NONCE_B,
                senderId = myClientId,
                nickname = myNickname,
                roomId = roomId,
                matchId = matchId,
                nonceB = nonceB,
            ),
        )
        transport.publish(OnlineTopics.roomControl(roomId), msg, qos = 1)
    }

    private fun beginMatch(
        role: OnlineRole,
        roomId: String,
        lineId: String,
        matchId: String,
        gameSeed: String,
        hostSide: Player,
        opponentId: String,
        opponentName: String,
    ) {
        hostBroadcastJob?.cancel()
        joinRetryJob?.cancel()
        _hostingRoom.value = null
        _isJoiningRoom.value = false
        resultRecordedForMatchId = null

        val mySide = if (role == OnlineRole.HOST) hostSide else hostSide.opponent()
        val initialState = UltimateTttEngine.newGame(GameConfig(mode = GameMode.PVP))
        turnStartedAtMs = System.currentTimeMillis()
        val match = OnlineMatchState(
            role = role,
            roomId = roomId,
            lineId = lineId,
            matchId = matchId,
            gameSeed = gameSeed,
            hostSide = hostSide,
            mySide = mySide,
            myNickname = myNickname,
            opponentNickname = opponentName,
            opponentClientId = opponentId,
            gameState = initialState,
            turnRemainingSeconds = TURN_TIME_LIMIT_SECONDS,
            rematchStatus = RematchStatus.NONE,
        )
        _activeMatch.value = match
        resetPresenceTracking()
        startMatchPresenceAndWatchdog()
        publishPresence(roomId, PresenceState.ONLINE, matchId, online = true)
        scope.launch { saveSessionSnapshot(match) }
        _events.tryEmit(OnlineUiEvent.MatchStarted)
    }

    private fun applyStateToMatch(match: OnlineMatchState, nextState: GameState): OnlineMatchState {
        return when (val status = nextState.status) {
            GameStatus.InProgress -> match.copy(gameState = nextState)
            is GameStatus.Won -> match.copy(
                gameState = nextState,
                endReason = OnlineMatchEndReason.NORMAL_WIN,
                winnerSide = status.winner,
                opponentTimeoutSeconds = null,
            )
            GameStatus.Draw -> match.copy(
                gameState = nextState,
                endReason = OnlineMatchEndReason.NORMAL_DRAW,
                winnerSide = null,
                opponentTimeoutSeconds = null,
            )
        }
    }

    private fun persistOrFinalizeMatch(match: OnlineMatchState) {
        if (match.isMatchFinished) {
            stopMatchWatchdogs()
            val outcome = when (match.endReason) {
                OnlineMatchEndReason.NORMAL_WIN ->
                    if (match.winnerSide == match.mySide) OnlineOutcome.WIN else OnlineOutcome.LOSS
                OnlineMatchEndReason.NORMAL_DRAW -> OnlineOutcome.DRAW
                OnlineMatchEndReason.OPPONENT_RESIGNED,
                OnlineMatchEndReason.OPPONENT_TIMEOUT,
                OnlineMatchEndReason.OPPONENT_TURN_TIMEOUT -> OnlineOutcome.WIN
                OnlineMatchEndReason.YOU_RESIGNED,
                OnlineMatchEndReason.YOU_TURN_TIMEOUT -> OnlineOutcome.LOSS
                null -> return
            }
            recordOutcomeOnce(match.matchId, outcome)
        } else {
            scope.launch { saveSessionSnapshot(match) }
        }
    }

    private suspend fun saveSessionSnapshot(match: OnlineMatchState) {
        if (match.isMatchFinished) return
        try {
            matchRepository.saveOnlineSession(
                SavedOnlineSession(
                    role = match.role,
                    roomId = match.roomId,
                    lineId = match.lineId,
                    matchId = match.matchId,
                    gameSeed = match.gameSeed,
                    hostSide = match.hostSide,
                    mySide = match.mySide,
                    myNickname = match.myNickname,
                    opponentNickname = match.opponentNickname,
                    opponentClientId = match.opponentClientId,
                    moves = match.gameState.moveHistory,
                    updatedAtMs = System.currentTimeMillis(),
                    turnStartedAtMs = turnStartedAtMs,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-fatal persistence failure
        }
    }

    private fun recordOutcomeOnce(matchId: String, outcome: OnlineOutcome) {
        if (resultRecordedForMatchId == matchId) return
        resultRecordedForMatchId = matchId
        scope.launch {
            try {
                matchRepository.recordOnlineResult(outcome)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal
            }
        }
    }

    private fun resetPresenceTracking() {
        lastOpponentBeatMs = System.currentTimeMillis()
        opponentReportedAwayOrOffline = false
        timeoutStartedAtMs = null
    }

    private fun markOpponentAliveSilently() {
        lastOpponentBeatMs = System.currentTimeMillis()
        val wasAwayOrCounting = opponentReportedAwayOrOffline || timeoutStartedAtMs != null
        opponentReportedAwayOrOffline = false
        timeoutStartedAtMs = null
        if (wasAwayOrCounting) {
            _activeMatch.update { current ->
                current?.copy(
                    opponentPresence = OpponentPresenceKind.ONLINE,
                    opponentTimeoutSeconds = null,
                )
            }
        }
    }

    private fun startMatchPresenceAndWatchdog() {
        stopMatchWatchdogs()

        // 4s app-layer heartbeat (§1.5)
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_INTERVAL_MS)
                val match = _activeMatch.value ?: break
                if (match.isMatchFinished) break
                publishPresence(match.roomId, PresenceState.ONLINE, match.matchId, online = true)
            }
        }

        // Combined 1s watchdog: 30s per-turn countdown + two-stage disconnect timeout (§1.5, §1.6)
        watchdogJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val match = _activeMatch.value ?: break
                if (match.isMatchFinished) break

                val now = System.currentTimeMillis()

                // 1. Per-turn 30s countdown check
                val turnElapsedSec = ((now - turnStartedAtMs) / 1_000L).toInt().coerceAtLeast(0)
                val turnRemaining = (TURN_TIME_LIMIT_SECONDS - turnElapsedSec).coerceAtLeast(0)
                if (match.isMyTurn && turnElapsedSec >= TURN_TIME_LIMIT_SECONDS) {
                    val timeoutMsg = OnlineJson.codec.encodeToString(
                        ControlMsg(
                            type = ControlType.TURN_TIMEOUT,
                            senderId = myClientId,
                            nickname = match.myNickname,
                            roomId = match.roomId,
                            matchId = match.matchId,
                        ),
                    )
                    transport.publish(OnlineTopics.roomControl(match.roomId), timeoutMsg, qos = 1)
                    val lost = match.copy(
                        turnRemainingSeconds = 0,
                        endReason = OnlineMatchEndReason.YOU_TURN_TIMEOUT,
                        winnerSide = match.mySide.opponent(),
                        opponentTimeoutSeconds = null,
                    )
                    _activeMatch.value = lost
                    _events.tryEmit(OnlineUiEvent.MoveHaptic(isLocalWin = false, isMatchEnd = true))
                    recordOutcomeOnce(match.matchId, OnlineOutcome.LOSS)
                    break
                } else if (!match.isMyTurn &&
                    turnElapsedSec >= TURN_TIME_LIMIT_SECONDS + OPPONENT_TURN_GRACE_SECONDS
                ) {
                    val won = match.copy(
                        turnRemainingSeconds = 0,
                        endReason = OnlineMatchEndReason.OPPONENT_TURN_TIMEOUT,
                        winnerSide = match.mySide,
                        opponentTimeoutSeconds = null,
                    )
                    _activeMatch.value = won
                    _events.tryEmit(OnlineUiEvent.MoveHaptic(isLocalWin = false, isMatchEnd = true))
                    recordOutcomeOnce(match.matchId, OnlineOutcome.WIN)
                    break
                } else if (match.turnRemainingSeconds != turnRemaining) {
                    _activeMatch.update { current ->
                        current?.copy(turnRemainingSeconds = turnRemaining)
                    }
                }

                // 2. Opponent presence / disconnect 30s timeout check
                val silentTooLong = (now - lastOpponentBeatMs) >= SILENCE_THRESHOLD_MS

                if (opponentReportedAwayOrOffline || silentTooLong) {
                    if (timeoutStartedAtMs == null) {
                        timeoutStartedAtMs = now
                    }
                    val remaining = computeRemainingTimeoutSeconds(now)
                    if (remaining <= 0) {
                        val latestMatch = _activeMatch.value ?: break
                        if (latestMatch.isMatchFinished) break
                        val timedOut = latestMatch.copy(
                            opponentPresence = OpponentPresenceKind.DISCONNECTED,
                            opponentTimeoutSeconds = 0,
                            endReason = OnlineMatchEndReason.OPPONENT_TIMEOUT,
                            winnerSide = latestMatch.mySide,
                        )
                        _activeMatch.value = timedOut
                        recordOutcomeOnce(latestMatch.matchId, OnlineOutcome.WIN)
                        break
                    } else {
                        val latestMatch = _activeMatch.value ?: break
                        val kind = if (latestMatch.opponentPresence == OpponentPresenceKind.AWAY) {
                            OpponentPresenceKind.AWAY
                        } else {
                            OpponentPresenceKind.DISCONNECTED
                        }
                        if (latestMatch.opponentTimeoutSeconds != remaining ||
                            latestMatch.opponentPresence != kind
                        ) {
                            _activeMatch.update { current ->
                                current?.copy(
                                    opponentPresence = kind,
                                    opponentTimeoutSeconds = remaining,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun computeTurnRemainingSeconds(startMs: Long, nowMs: Long = System.currentTimeMillis()): Int {
        val elapsedSec = ((nowMs - startMs) / 1_000L).toInt().coerceAtLeast(0)
        return (TURN_TIME_LIMIT_SECONDS - elapsedSec).coerceAtLeast(0)
    }

    private fun computeRemainingTimeoutSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val started = timeoutStartedAtMs ?: return TIMEOUT_COUNTDOWN_SECONDS
        val elapsedSec = ((nowMs - started) / 1_000L).toInt()
        return (TIMEOUT_COUNTDOWN_SECONDS - elapsedSec).coerceAtLeast(0)
    }

    private fun stopMatchWatchdogs() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        syncTimeoutJob?.cancel()
        syncTimeoutJob = null
        moveRetryJob?.cancel()
        moveRetryJob = null
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private fun triggerSyncRequest(match: OnlineMatchState) {
        lastSyncReqSentAtMs = System.currentTimeMillis()
        _activeMatch.update { it?.copy(isSyncing = true) }
        requestSync(match.roomId, match.matchId, match.gameState.moveCount)

        syncTimeoutJob?.cancel()
        syncTimeoutJob = scope.launch {
            delay(2_500L)
            val current = _activeMatch.value
            if (current != null && current.matchId == match.matchId && current.isSyncing) {
                requestSync(current.roomId, current.matchId, current.gameState.moveCount)
                delay(3_000L)
                _activeMatch.update { latest ->
                    if (latest != null && latest.matchId == match.matchId && latest.isSyncing) {
                        latest.copy(isSyncing = false)
                    } else {
                        latest
                    }
                }
            }
        }
    }

    private fun pushSyncResponse(match: OnlineMatchState) {
        val res = SyncMsg(
            type = SyncType.SYNC_RES,
            matchId = match.matchId,
            senderId = myClientId,
            fromPly = 0,
            moves = match.gameState.moveHistory,
        )
        transport.publish(
            topic = OnlineTopics.roomSync(match.roomId),
            payload = OnlineJson.codec.encodeToString(res),
            qos = 1,
        )
    }

    private fun scheduleAutoReconnectIfNeeded() {
        val match = _activeMatch.value
        val hosting = _hostingRoom.value
        if ((match == null || match.isMatchFinished) && hosting == null) return
        if (reconnectJob?.isActive == true) return

        reconnectJob = scope.launch {
            val delays = longArrayOf(1_200L, 2_500L, 4_000L, 5_000L)
            for (waitMs in delays) {
                delay(waitMs)
                if (transport.connectionStatus.value is ConnectionStatus.Connected) return@launch
                val active = _activeMatch.value
                val hostState = _hostingRoom.value
                val cid = ensureClientId()

                if (active != null && !active.isMatchFinished) {
                    val will = buildOfflineWill(active.roomId, cid, active.myNickname, active.matchId)
                    val line = transport.connectWithFailover(
                        clientId = cid,
                        preferredLineId = active.lineId,
                        will = will,
                    )
                    if (line != null) {
                        transport.subscribe(OnlineTopics.allRoomTopics(active.roomId), qos = 1)
                        publishPresence(active.roomId, PresenceState.ONLINE, active.matchId, online = true)
                        requestSync(active.roomId, active.matchId, active.gameState.moveCount)
                        // Also push our history in case our last move was dropped before disconnect
                        if (active.gameState.moveCount > 0) {
                            pushSyncResponse(active)
                        }
                        return@launch
                    }
                } else if (hostState != null) {
                    val will = buildOfflineWill(hostState.roomId, cid, myNickname, "")
                    val line = transport.connectWithFailover(
                        clientId = cid,
                        preferredLineId = hostState.lineId,
                        will = will,
                    )
                    if (line != null) {
                        val topics = buildList {
                            add(OnlineTopics.LOBBY_EVENTS)
                            addAll(OnlineTopics.allRoomTopics(hostState.roomId))
                            if (hostState.isPublic) add(OnlineTopics.LOBBY_DISCOVER)
                        }
                        transport.subscribe(topics, qos = 1)
                        if (hostState.isPublic && !hostState.isHandshaking) {
                            publishRoomStatus(open = true, roomId = hostState.roomId, lineId = line.id)
                        }
                        return@launch
                    }
                } else {
                    return@launch
                }
            }
        }
    }

    private fun startRoomPruning() {
        if (pruneJob?.isActive == true) return
        pruneJob = scope.launch {
            while (isActive) {
                delay(ROOM_PRUNE_INTERVAL_MS)
                val cutoff = System.currentTimeMillis() - ROOM_EXPIRY_MS
                _openRooms.update { list ->
                    val pruned = list.filter { it.lastSeenMs >= cutoff }
                    if (pruned.size == list.size) list else pruned
                }
            }
        }
    }

    private fun startHostPublicBroadcast(roomId: String, lineId: String) {
        hostBroadcastJob?.cancel()
        hostBroadcastJob = scope.launch {
            while (isActive) {
                delay(PUBLIC_ROOM_BROADCAST_MS)
                val hosting = _hostingRoom.value ?: break
                if (!hosting.isPublic || hosting.isHandshaking || _activeMatch.value != null) break
                publishRoomStatus(open = true, roomId = roomId, lineId = lineId)
            }
        }
    }

    private suspend fun cancelRoomInternal(publishClose: Boolean) {
        hostBroadcastJob?.cancel()
        hostBroadcastJob = null
        joinRetryJob?.cancel()
        joinRetryJob = null
        val hosting = _hostingRoom.value
        _hostingRoom.value = null
        _isJoiningRoom.value = false
        if (hosting != null) {
            if (publishClose && hosting.isPublic) {
                publishRoomStatus(open = false, roomId = hosting.roomId, lineId = hosting.lineId)
            }
            transport.unsubscribe(OnlineTopics.allRoomTopics(hosting.roomId) + OnlineTopics.LOBBY_DISCOVER)
        }
    }

    private fun publishDiscover(clientId: String) {
        val payload = OnlineJson.codec.encodeToString(LobbyDiscoverMsg(clientId = clientId))
        transport.publish(OnlineTopics.LOBBY_DISCOVER, payload, qos = 0)
    }

    private fun publishRoomStatus(open: Boolean, roomId: String, lineId: String) {
        val payload = OnlineJson.codec.encodeToString(
            LobbyRoomStatusMsg(
                open = open,
                roomId = roomId,
                hostClientId = myClientId,
                hostName = myNickname,
                lineId = lineId,
            ),
        )
        transport.publish(OnlineTopics.LOBBY_EVENTS, payload, qos = 0)
    }

    private fun publishPresence(
        roomId: String,
        state: String,
        matchId: String,
        online: Boolean = true,
    ) {
        if (myClientId.isEmpty()) return
        val currentMatch = _activeMatch.value?.takeIf { it.matchId == matchId }
        val ply = currentMatch?.gameState?.moveCount ?: -1
        val hash = currentMatch?.let { UltimateTttEngine.stateHash(it.gameState) } ?: ""
        val payload = OnlineJson.codec.encodeToString(
            PresenceMsg(
                clientId = myClientId,
                nickname = myNickname,
                online = online,
                state = state,
                matchId = matchId,
                ply = ply,
                stateHash = hash,
            ),
        )
        val sent = transport.publish(
            topic = OnlineTopics.roomPresence(roomId, myClientId),
            payload = payload,
            qos = 1,
            retain = true,
        )
        if (!sent && currentMatch != null && !currentMatch.isMatchFinished) {
            scheduleAutoReconnectIfNeeded()
        }
    }

    private fun requestSync(roomId: String, matchId: String, fromPly: Int) {
        val payload = OnlineJson.codec.encodeToString(
            SyncMsg(
                type = SyncType.SYNC_REQ,
                matchId = matchId,
                senderId = myClientId,
                fromPly = fromPly,
            ),
        )
        transport.publish(OnlineTopics.roomSync(roomId), payload, qos = 1)
    }

    private fun buildOfflineWill(
        roomId: String,
        clientId: String,
        nickname: String,
        matchId: String,
    ): MqttWill {
        val payload = OnlineJson.codec.encodeToString(
            PresenceMsg(
                clientId = clientId,
                nickname = nickname,
                online = false,
                state = PresenceState.OFFLINE,
                matchId = matchId,
            ),
        )
        return MqttWill(
            topic = OnlineTopics.roomPresence(roomId, clientId),
            payload = payload,
            qos = 1,
            retain = true,
        )
    }
}
