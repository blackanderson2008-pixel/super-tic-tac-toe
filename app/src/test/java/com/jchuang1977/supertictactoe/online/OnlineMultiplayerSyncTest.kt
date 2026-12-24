package com.jchuang1977.supertictactoe.online

import com.jchuang1977.supertictactoe.data.MatchRepository
import com.jchuang1977.supertictactoe.data.MatchSnapshot
import com.jchuang1977.supertictactoe.data.PreferencesRepository
import com.jchuang1977.supertictactoe.data.model.AppPreferences
import com.jchuang1977.supertictactoe.data.model.LoadState
import com.jchuang1977.supertictactoe.data.model.MatchStats
import com.jchuang1977.supertictactoe.data.model.OnlineOutcome
import com.jchuang1977.supertictactoe.data.model.SavedMatch
import com.jchuang1977.supertictactoe.data.model.SavedOnlineSession
import com.jchuang1977.supertictactoe.domain.engine.UltimateTttEngine
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.online.protocol.OnlineJson
import com.jchuang1977.supertictactoe.online.protocol.OnlineTopics
import com.jchuang1977.supertictactoe.online.protocol.PresenceMsg
import com.jchuang1977.supertictactoe.online.protocol.PresenceState
import com.jchuang1977.supertictactoe.online.transport.ConnectionStatus
import com.jchuang1977.supertictactoe.online.transport.IncomingMessage
import com.jchuang1977.supertictactoe.online.transport.MqttWill
import com.jchuang1977.supertictactoe.online.transport.OnlineLine
import com.jchuang1977.supertictactoe.online.transport.OnlineLineConfig
import com.jchuang1977.supertictactoe.online.transport.RealtimeTransport
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineMultiplayerSyncTest {

    @Test
    fun droppedMove_selfHealsAutomaticallyViaPresencePlyReconciliation() = runBlocking {
        val bus = InMemoryBrokerBus()
        val hostTransport = InMemoryTransport(bus)
        val guestTransport = InMemoryTransport(bus)

        val hostManager = OnlineMultiplayerManager(
            transport = hostTransport,
            preferencesRepository = MemoryPrefs("sttt_host"),
            matchRepository = MemoryMatches(),
        )
        val guestManager = OnlineMultiplayerManager(
            transport = guestTransport,
            preferencesRepository = MemoryPrefs("sttt_guest"),
            matchRepository = MemoryMatches(),
        )

        // 1. Host creates room, Guest joins -> Commit-Reveal finishes
        assertTrue(hostManager.createRoom(isPublic = false, nickname = "Host"))
        val roomId = hostManager.hostingRoom.value!!.roomId
        assertTrue(guestManager.joinRoom(roomId, preferredLineId = "line1", nickname = "Guest"))

        waitUntil { hostManager.activeMatch.value != null && guestManager.activeMatch.value != null }

        val hostStart = hostManager.activeMatch.value!!
        val guestStart = guestManager.activeMatch.value!!
        assertEquals(hostStart.matchId, guestStart.matchId)
        assertEquals(hostStart.mySide.opponent(), guestStart.mySide)

        // Determine who moves first (X) and who moves second (O)
        val firstMgr = if (hostStart.isMyTurn) hostManager else guestManager
        val secondMgr = if (hostStart.isMyTurn) guestManager else hostManager
        val secondClientId = if (hostStart.isMyTurn) "sttt_guest" else "sttt_host"

        // 2. Drop all "/moves" packets on the broker to simulate a lost move!
        bus.dropMoveMessages = true
        firstMgr.submitLocalMove(boardIndex = 4, cellIndex = 2)
        delay(100L)

        // Verify deadlock state BEFORE heartbeat healing:
        // firstMgr is at ply 1 (not their turn), secondMgr is still at ply 0 (also not their turn!)
        assertEquals(1, firstMgr.activeMatch.value!!.gameState.moveCount)
        assertFalse(firstMgr.activeMatch.value!!.isMyTurn)
        assertEquals(0, secondMgr.activeMatch.value!!.gameState.moveCount)
        assertFalse(secondMgr.activeMatch.value!!.isMyTurn)

        // 3. Re-enable delivery and simulate secondMgr's 4-second presence heartbeat carrying ply=0
        bus.dropMoveMessages = false
        val laggingPresence = PresenceMsg(
            clientId = secondClientId,
            nickname = "Lagging",
            online = true,
            state = PresenceState.ONLINE,
            matchId = hostStart.matchId,
            ply = 0,
            stateHash = UltimateTttEngine.stateHash(secondMgr.activeMatch.value!!.gameState),
        )
        bus.deliver(
            topic = OnlineTopics.roomPresence(roomId, secondClientId),
            payload = OnlineJson.codec.encodeToString(laggingPresence),
            retained = true,
        )

        // firstMgr detects opponent is behind (0 < 1) -> pushes SYNC_RES -> secondMgr self-heals to ply 1!
        waitUntil { secondMgr.activeMatch.value!!.gameState.moveCount == 1 }

        val healedSecond = secondMgr.activeMatch.value!!
        assertEquals(1, healedSecond.gameState.moveCount)
        assertEquals(2, healedSecond.gameState.activeBoardIndex)
        assertTrue(healedSecond.isMyTurn)
        assertFalse(healedSecond.isSyncing)

        // 4. Now secondMgr plays Move 2 and firstMgr receives it cleanly!
        secondMgr.submitLocalMove(boardIndex = 2, cellIndex = 4)
        waitUntil { firstMgr.activeMatch.value!!.gameState.moveCount == 2 }
        assertTrue(firstMgr.activeMatch.value!!.isMyTurn)
        assertEquals(4, firstMgr.activeMatch.value!!.gameState.activeBoardIndex)

        hostManager.leaveGameScreenToLobby()
        guestManager.leaveGameScreenToLobby()
    }

    private suspend fun waitUntil(timeoutMs: Long = 2_000L, predicate: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!predicate()) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                throw AssertionError("Condition not met within ${timeoutMs}ms")
            }
            delay(25L)
        }
    }

    private class InMemoryBrokerBus {
        @Volatile
        var dropMoveMessages: Boolean = false
        private val transports = mutableListOf<InMemoryTransport>()

        fun register(t: InMemoryTransport) {
            synchronized(transports) { transports.add(t) }
        }

        fun deliver(topic: String, payload: String, retained: Boolean) {
            if (dropMoveMessages && topic.endsWith("/moves")) return
            val snapshot = synchronized(transports) { transports.toList() }
            for (t in snapshot) {
                t.dispatchIfSubscribed(topic, payload, retained)
            }
        }
    }

    private class InMemoryTransport(
        private val bus: InMemoryBrokerBus,
    ) : RealtimeTransport {
        private val _status = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Idle)
        override val connectionStatus: StateFlow<ConnectionStatus> = _status.asStateFlow()

        private val _messages = MutableSharedFlow<IncomingMessage>(extraBufferCapacity = 64)
        override val incomingMessages: SharedFlow<IncomingMessage> = _messages.asSharedFlow()

        override var activeLine: OnlineLine? = null
            private set

        private val subscriptions = mutableSetOf<String>()

        init {
            bus.register(this)
        }

        override suspend fun connectWithFailover(
            clientId: String,
            preferredLineId: String?,
            will: MqttWill?,
        ): OnlineLine {
            val line = OnlineLineConfig.PUBLIC_LINES.first()
            activeLine = line
            _status.value = ConnectionStatus.Connected(line)
            return line
        }

        override suspend fun subscribe(topics: List<String>, qos: Int): Boolean {
            synchronized(subscriptions) { subscriptions.addAll(topics) }
            return true
        }

        override suspend fun unsubscribe(topics: List<String>): Boolean {
            synchronized(subscriptions) { subscriptions.removeAll(topics.toSet()) }
            return true
        }

        override fun publish(topic: String, payload: String, qos: Int, retain: Boolean): Boolean {
            bus.deliver(topic, payload, retain)
            return true
        }

        override fun disconnectGracefully() {
            activeLine = null
            _status.value = ConnectionStatus.Idle
        }

        fun dispatchIfSubscribed(topic: String, payload: String, retained: Boolean) {
            val matched = synchronized(subscriptions) {
                subscriptions.any { filter -> topicMatches(filter, topic) }
            }
            if (matched) {
                _messages.tryEmit(IncomingMessage(topic, payload, retained))
            }
        }

        private fun topicMatches(filter: String, topic: String): Boolean {
            if (filter == topic) return true
            if (filter.endsWith("/+")) {
                val prefix = filter.removeSuffix("+")
                return topic.startsWith(prefix) && !topic.removePrefix(prefix).contains('/')
            }
            return false
        }
    }

    private class MemoryPrefs(private val cid: String) : PreferencesRepository {
        private val flow = MutableStateFlow(AppPreferences(clientId = cid))
        override val preferences: Flow<AppPreferences> = flow.asStateFlow()
        override suspend fun setThemeMode(mode: ThemeMode) = Unit
        override suspend fun setHapticsEnabled(enabled: Boolean) = Unit
        override suspend fun setNickname(nickname: String) {
            flow.value = flow.value.copy(nickname = nickname)
        }
        override suspend fun getOrCreateClientId(): String = cid
    }

    private class MemoryMatches : MatchRepository {
        private val flow = MutableStateFlow<LoadState<MatchSnapshot>>(
            LoadState.Success(MatchSnapshot(null, null, MatchStats())),
        )
        override val snapshot: Flow<LoadState<MatchSnapshot>> = flow.asStateFlow()
        override suspend fun loadSavedMatch(): SavedMatch? = null
        override suspend fun saveOngoingMatch(state: GameState) = Unit
        override suspend fun clearOngoingMatch() = Unit
        override suspend fun recordMatchResult(state: GameState, timeoutWinner: Player?) = Unit
        override suspend fun loadActiveOnlineSession(nowMs: Long): SavedOnlineSession? = null
        override suspend fun saveOnlineSession(session: SavedOnlineSession) = Unit
        override suspend fun clearOnlineSession() = Unit
        override suspend fun recordOnlineResult(outcome: OnlineOutcome) = Unit
        override suspend fun clearStats() = Unit
        override suspend fun resetAllData() = Unit
    }
}
