package com.jchuang1977.supertictactoe.online.protocol

import androidx.compose.runtime.Immutable
import com.jchuang1977.supertictactoe.domain.model.Move
import com.jchuang1977.supertictactoe.domain.model.Player
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object OnlineJson {
    val codec: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
}

@Serializable
data class LobbyDiscoverMsg(
    val clientId: String,
    val ts: Long = System.currentTimeMillis(),
)

@Serializable
data class LobbyRoomStatusMsg(
    val open: Boolean,
    val roomId: String,
    val hostClientId: String,
    val hostName: String,
    val lineId: String,
    val ts: Long = System.currentTimeMillis(),
)

@Immutable
data class OpenRoomEntry(
    val roomId: String,
    val hostClientId: String,
    val hostName: String,
    val lineId: String,
    val lastSeenMs: Long,
)

object ControlType {
    const val JOIN = "JOIN"
    const val COMMIT = "COMMIT"
    const val NONCE_B = "NONCE_B"
    const val REVEAL_A = "REVEAL_A"
    const val RESIGN = "RESIGN"
    const val TURN_TIMEOUT = "TURN_TIMEOUT"
    const val REMATCH_REQ = "REMATCH_REQ"
    const val REMATCH_ACCEPT = "REMATCH_ACCEPT"
}

@Serializable
data class ControlMsg(
    val type: String,
    val senderId: String,
    val nickname: String = "",
    val roomId: String = "",
    val matchId: String = "",
    val hashA: String = "",
    val nonceA: String = "",
    val nonceB: String = "",
    val ts: Long = System.currentTimeMillis(),
)

@Serializable
data class MoveMsg(
    val matchId: String,
    val senderId: String,
    val ply: Int,
    val boardIndex: Int,
    val cellIndex: Int,
    val player: Player,
    val stateHash: String,
    val ts: Long = System.currentTimeMillis(),
)

object SyncType {
    const val SYNC_REQ = "SYNC_REQ"
    const val SYNC_RES = "SYNC_RES"
}

@Serializable
data class SyncMsg(
    val type: String,
    val matchId: String,
    val senderId: String,
    val fromPly: Int = 0,
    val moves: List<Move> = emptyList(),
    val ts: Long = System.currentTimeMillis(),
)

object PresenceState {
    const val ONLINE = "online"
    const val AWAY = "away"
    const val OFFLINE = "offline"
}

@Serializable
data class PresenceMsg(
    val clientId: String,
    val nickname: String,
    val online: Boolean,
    val state: String,
    val matchId: String = "",
    val ply: Int = -1,
    val stateHash: String = "",
    val ts: Long = System.currentTimeMillis(),
)
