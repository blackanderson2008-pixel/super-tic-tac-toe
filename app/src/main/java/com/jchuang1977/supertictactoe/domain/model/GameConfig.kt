package com.jchuang1977.supertictactoe.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class Move(
    val boardIndex: Int,
    val cellIndex: Int,
    val player: Player,
)

@Serializable
enum class GameMode {
    PVE,
    PVP,
}

@Serializable
enum class AiDifficulty {
    EASY,
    MEDIUM,
    HARD,
}

@Immutable
@Serializable
data class GameConfig(
    val mode: GameMode = GameMode.PVE,
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val humanPlayer: Player = Player.X,
)
