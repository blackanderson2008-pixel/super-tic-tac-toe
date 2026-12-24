package com.jchuang1977.supertictactoe.ui.online

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jchuang1977.supertictactoe.AppContainer
import com.jchuang1977.supertictactoe.data.MatchRepository
import com.jchuang1977.supertictactoe.data.PreferencesRepository
import com.jchuang1977.supertictactoe.data.model.AppPreferences
import com.jchuang1977.supertictactoe.data.model.LoadState
import com.jchuang1977.supertictactoe.data.model.SavedOnlineSession
import com.jchuang1977.supertictactoe.online.HostingRoomState
import com.jchuang1977.supertictactoe.online.OnlineMultiplayerManager
import com.jchuang1977.supertictactoe.online.OnlineUiEvent
import com.jchuang1977.supertictactoe.online.protocol.CommitRevealHelper
import com.jchuang1977.supertictactoe.online.protocol.OpenRoomEntry
import com.jchuang1977.supertictactoe.online.transport.ConnectionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class OnlineLobbyUiState(
    val connectionStatus: ConnectionStatus = ConnectionStatus.Idle,
    val nickname: String = "",
    val isPublicSelected: Boolean = true,
    val joinCodeInput: String = "",
    val joinCodeError: Boolean = false,
    val openRooms: List<OpenRoomEntry> = emptyList(),
    val hostingRoom: HostingRoomState? = null,
    val isJoiningRoom: Boolean = false,
    val savedOnlineSession: SavedOnlineSession? = null,
    val rejoinSecondsLeft: Int = 0,
    val isAbandoningSession: Boolean = false,
    val preferences: AppPreferences = AppPreferences(),
)

sealed interface LobbyNavEvent {
    data object NavigateToOnlineGame : LobbyNavEvent
    data class ShowNotice(val text: String) : LobbyNavEvent
}

class OnlineLobbyViewModel(
    private val initialDeepLinkRoom: String?,
    private val manager: OnlineMultiplayerManager,
    private val preferencesRepository: PreferencesRepository,
    private val matchRepository: MatchRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnlineLobbyUiState())
    val uiState: StateFlow<OnlineLobbyUiState> = _uiState.asStateFlow()

    private val _navEvents = MutableSharedFlow<LobbyNavEvent>(extraBufferCapacity = 4)
    val navEvents: SharedFlow<LobbyNavEvent> = _navEvents.asSharedFlow()

    private var nicknameInitialized = false
    private var deepLinkHandled = false

    init {
        observeState()
        observeManagerEvents()
        startRejoinCountdownTicker()
        connectOnEntry()
    }

    private fun observeState() {
        viewModelScope.launch {
            combine(
                manager.connectionStatus,
                manager.openRooms,
                manager.hostingRoom,
                manager.isJoiningRoom,
                preferencesRepository.preferences,
            ) { conn, rooms, hosting, joining, prefs ->
                LobbyCoreBundle(conn, rooms, hosting, joining, prefs)
            }.combine(matchRepository.snapshot) { core, snapshotState ->
                val savedSession = (snapshotState as? LoadState.Success)?.data?.savedOnlineSession
                    ?.takeUnless { it.isExpired() }
                core to savedSession
            }.collect { (core, savedSession) ->
                if (!nicknameInitialized) {
                    nicknameInitialized = true
                    val defaultName = core.prefs.nickname.ifBlank {
                        val cid = manager.ensureClientId()
                        "Player ${cid.takeLast(4).uppercase()}"
                    }
                    manager.updateNickname(defaultName)
                    _uiState.update { it.copy(nickname = defaultName) }
                }
                _uiState.update { current ->
                    current.copy(
                        connectionStatus = core.conn,
                        openRooms = core.rooms,
                        hostingRoom = core.hosting,
                        isJoiningRoom = core.joining,
                        preferences = core.prefs,
                        savedOnlineSession = savedSession,
                        rejoinSecondsLeft = savedSession?.remainingRejoinSeconds() ?: 0,
                    )
                }
            }
        }
    }

    private fun observeManagerEvents() {
        viewModelScope.launch {
            manager.events.collect { event ->
                when (event) {
                    OnlineUiEvent.MatchStarted -> _navEvents.tryEmit(LobbyNavEvent.NavigateToOnlineGame)
                    is OnlineUiEvent.ErrorNotice -> _navEvents.tryEmit(LobbyNavEvent.ShowNotice(event.message))
                    else -> Unit
                }
            }
        }
    }

    private fun startRejoinCountdownTicker() {
        viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                // Do not expire or delete saved session while a match is actively being played
                if (manager.activeMatch.value != null) continue
                val session = _uiState.value.savedOnlineSession ?: continue
                val remaining = session.remainingRejoinSeconds()
                if (remaining <= 0) {
                    _uiState.update { it.copy(savedOnlineSession = null, rejoinSecondsLeft = 0) }
                    matchRepository.clearOnlineSession()
                } else {
                    _uiState.update { it.copy(rejoinSecondsLeft = remaining) }
                }
            }
        }
    }

    private fun connectOnEntry() {
        viewModelScope.launch {
            try {
                val prefs = preferencesRepository.preferences.first()
                val cid = manager.ensureClientId()
                val resolvedNick = prefs.nickname.ifBlank { "Player ${cid.takeLast(4).uppercase()}" }
                manager.updateNickname(resolvedNick)
                if (!nicknameInitialized) {
                    nicknameInitialized = true
                    _uiState.update { it.copy(nickname = resolvedNick) }
                }

                val deepLinkCode = initialDeepLinkRoom?.let { CommitRevealHelper.sanitizeRoomCode(it) }
                if (!deepLinkHandled && !deepLinkCode.isNullOrEmpty() && CommitRevealHelper.isValidRoomCode(deepLinkCode)) {
                    deepLinkHandled = true
                    _uiState.update { it.copy(joinCodeInput = deepLinkCode) }
                    manager.joinRoom(deepLinkCode, preferredLineId = null, nickname = resolvedNick)
                } else {
                    manager.enterLobby()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // ConnectionStatus reflects failure state cleanly
            }
        }
    }

    fun onRetryConnect() {
        viewModelScope.launch {
            try {
                manager.enterLobby()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Handled via connectionStatus
            }
        }
    }

    fun onRefreshRooms() {
        manager.refreshOpenRooms()
    }

    fun onNicknameChange(value: String) {
        val clipped = value.take(20)
        _uiState.update { it.copy(nickname = clipped) }
        manager.updateNickname(clipped)
        viewModelScope.launch {
            try {
                preferencesRepository.setNickname(clipped)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal
            }
        }
    }

    fun onSelectRoomVisibility(isPublic: Boolean) {
        _uiState.update { it.copy(isPublicSelected = isPublic) }
    }

    fun onJoinCodeChange(raw: String) {
        val sanitized = CommitRevealHelper.sanitizeRoomCode(raw)
        _uiState.update { it.copy(joinCodeInput = sanitized, joinCodeError = false) }
    }

    fun onCreateRoom() {
        val state = _uiState.value
        val nick = state.nickname.trim().ifBlank { "Player" }
        viewModelScope.launch {
            try {
                preferencesRepository.setNickname(nick)
                manager.createRoom(isPublic = state.isPublicSelected, nickname = nick)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // ConnectionStatus updates automatically
            }
        }
    }

    fun onCancelHosting() {
        manager.cancelHostingRoom()
    }

    fun onJoinOpenRoom(entry: OpenRoomEntry) {
        val nick = _uiState.value.nickname.trim().ifBlank { "Player" }
        viewModelScope.launch {
            try {
                preferencesRepository.setNickname(nick)
                manager.joinRoom(
                    roomId = entry.roomId,
                    preferredLineId = entry.lineId,
                    nickname = nick,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Handled via state
            }
        }
    }

    fun onJoinByCode() {
        val state = _uiState.value
        val code = CommitRevealHelper.sanitizeRoomCode(state.joinCodeInput)
        if (!CommitRevealHelper.isValidRoomCode(code)) {
            _uiState.update { it.copy(joinCodeError = true) }
            return
        }
        val nick = state.nickname.trim().ifBlank { "Player" }
        viewModelScope.launch {
            try {
                preferencesRepository.setNickname(nick)
                manager.joinRoom(
                    roomId = code,
                    preferredLineId = null,
                    nickname = nick,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Handled via state
            }
        }
    }

    fun onCancelJoining() {
        manager.cancelJoining()
    }

    fun onRejoinSavedSession() {
        val session = _uiState.value.savedOnlineSession ?: return
        viewModelScope.launch {
            try {
                manager.rejoinSavedSession(session)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Handled via connectionStatus
            }
        }
    }

    fun onAbandonSavedSession() {
        val session = _uiState.value.savedOnlineSession ?: return
        _uiState.update { it.copy(isAbandoningSession = true) }
        viewModelScope.launch {
            try {
                manager.abandonSavedSession(session)
            } catch (e: CancellationException) {
                throw e
            } finally {
                _uiState.update {
                    it.copy(
                        isAbandoningSession = false,
                        savedOnlineSession = null,
                        rejoinSecondsLeft = 0,
                    )
                }
            }
        }
    }

    override fun onCleared() {
        if (manager.activeMatch.value == null && manager.hostingRoom.value != null) {
            manager.cancelHostingRoom()
        }
        super.onCleared()
    }

    private data class LobbyCoreBundle(
        val conn: ConnectionStatus,
        val rooms: List<OpenRoomEntry>,
        val hosting: HostingRoomState?,
        val joining: Boolean,
        val prefs: AppPreferences,
    )

    companion object {
        fun factory(
            container: AppContainer,
            initialDeepLinkRoom: String?,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return OnlineLobbyViewModel(
                    initialDeepLinkRoom = initialDeepLinkRoom,
                    manager = container.onlineManager,
                    preferencesRepository = container.preferencesRepository,
                    matchRepository = container.matchRepository,
                ) as T
            }
        }
    }
}
