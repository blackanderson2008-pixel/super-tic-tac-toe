package com.jchuang1977.supertictactoe.data.model

import androidx.compose.runtime.Immutable
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.Move
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode
import kotlinx.serialization.Serializable

@Immutable
data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val nickname: String = "",
    val clientId: String = "",
)

@Immutable
@Serializable
data class MatchStats(
    val pveWins: Int = 0,
    val pveDraws: Int = 0,
    val pveLosses: Int = 0,
    val pvpXWins: Int = 0,
    val pvpOWins: Int = 0,
    val pvpDraws: Int = 0,
    val onlineWins: Int = 0,
    val onlineDraws: Int = 0,
    val onlineLosses: Int = 0,
) {
    val pveTotal: Int
        get() = pveWins + pveDraws + pveLosses

    val pvpTotal: Int
        get() = pvpXWins + pvpOWins + pvpDraws

    val onlineTotal: Int
        get() = onlineWins + onlineDraws + onlineLosses

    val totalCompleted: Int
        get() = pveTotal + pvpTotal + onlineTotal
}

@Immutable
@Serializable
data class SavedMatch(
    val config: GameConfig,
    val moves: List<Move>,
)

@Serializable
enum class OnlineRole {
    HOST,
    GUEST,
}

@Serializable
enum class OnlineOutcome {
    WIN,
    LOSS,
    DRAW,
}

@Immutable
@Serializable
data class SavedOnlineSession(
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
    val moves: List<Move> = emptyList(),
    val updatedAtMs: Long,
    val turnStartedAtMs: Long = updatedAtMs,
) {
    fun remainingRejoinSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val elapsed = (nowMs - updatedAtMs).coerceAtLeast(0L)
        val remainingMs = (REJOIN_TTL_MS - elapsed).coerceAtLeast(0L)
        return ((remainingMs + 999L) / 1000L).toInt()
    }

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - updatedAtMs > REJOIN_TTL_MS

    companion object {
        const val REJOIN_TTL_MS: Long = 90_000L
    }
}

@Immutable
sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Success<T>(val data: T) : LoadState<T>
    data class Error(val cause: Throwable) : LoadState<Nothing>
}
