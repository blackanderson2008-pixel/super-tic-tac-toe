package com.jchuang1977.supertictactoe.ui.navigation

import com.jchuang1977.supertictactoe.domain.model.AiDifficulty
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.Player
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data class GameRoute(
    val resumeSaved: Boolean = false,
    val modeName: String = GameMode.PVE.name,
    val difficultyName: String = AiDifficulty.MEDIUM.name,
    val humanPlayerName: String = Player.X.name,
) {
    fun toGameConfig(): GameConfig = GameConfig(
        mode = GameMode.entries.firstOrNull { it.name == modeName } ?: GameMode.PVE,
        aiDifficulty = AiDifficulty.entries.firstOrNull { it.name == difficultyName } ?: AiDifficulty.MEDIUM,
        humanPlayer = Player.entries.firstOrNull { it.name == humanPlayerName } ?: Player.X,
    )

    companion object {
        fun fromConfig(config: GameConfig): GameRoute = GameRoute(
            resumeSaved = false,
            modeName = config.mode.name,
            difficultyName = config.aiDifficulty.name,
            humanPlayerName = config.humanPlayer.name,
        )

        fun resume(): GameRoute = GameRoute(resumeSaved = true)
    }
}

@Serializable
data class OnlineLobbyRoute(
    val deepLinkRoom: String? = null,
)

@Serializable
data object OnlineGameRoute
