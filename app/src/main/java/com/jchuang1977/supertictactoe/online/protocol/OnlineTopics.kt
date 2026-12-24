package com.jchuang1977.supertictactoe.online.protocol

object OnlineTopics {
    private const val PREFIX = "supertictactoe/v1"

    const val LOBBY_DISCOVER = "$PREFIX/lobby/discover"
    const val LOBBY_EVENTS = "$PREFIX/lobby/events"

    fun roomControl(roomId: String): String = "$PREFIX/rooms/$roomId/control"
    fun roomMoves(roomId: String): String = "$PREFIX/rooms/$roomId/moves"
    fun roomSync(roomId: String): String = "$PREFIX/rooms/$roomId/sync"
    fun roomPresence(roomId: String, clientId: String): String =
        "$PREFIX/rooms/$roomId/presence/$clientId"
    fun roomPresenceWildcard(roomId: String): String = "$PREFIX/rooms/$roomId/presence/+"

    fun allRoomTopics(roomId: String): List<String> = listOf(
        roomControl(roomId),
        roomMoves(roomId),
        roomSync(roomId),
        roomPresenceWildcard(roomId),
    )
}
