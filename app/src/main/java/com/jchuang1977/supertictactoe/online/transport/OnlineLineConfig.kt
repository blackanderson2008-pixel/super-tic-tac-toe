package com.jchuang1977.supertictactoe.online.transport

import androidx.annotation.StringRes
import com.jchuang1977.supertictactoe.R

data class OnlineLine(
    val id: String,
    @param:StringRes val displayNameRes: Int,
    val url: String,
)

object OnlineLineConfig {
    const val CONNECT_TIMEOUT_MS: Long = 6_200L
    const val KEEP_ALIVE_SECONDS: Int = 25
    const val PING_INTERVAL_MS: Long = 18_000L

    val PUBLIC_LINES: List<OnlineLine> = listOf(
        OnlineLine(
            id = "line1",
            displayNameRes = R.string.online_line_primary,
            url = "wss://broker.emqx.io:8084/mqtt",
        ),
        OnlineLine(
            id = "line2",
            displayNameRes = R.string.online_line_backup,
            url = "wss://test.mosquitto.org:8081/mqtt",
        ),
    )

    fun orderedLines(preferredLineId: String?): List<OnlineLine> {
        if (preferredLineId == null) return PUBLIC_LINES
        val preferred = PUBLIC_LINES.firstOrNull { it.id == preferredLineId } ?: return PUBLIC_LINES
        return listOf(preferred) + PUBLIC_LINES.filter { it.id != preferredLineId }
    }
}
