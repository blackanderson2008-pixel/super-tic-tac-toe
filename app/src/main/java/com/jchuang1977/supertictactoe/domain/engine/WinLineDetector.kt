package com.jchuang1977.supertictactoe.domain.engine

import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.domain.model.WinLine

data class WinMatch(
    val winner: Player,
    val winLine: WinLine,
)

object WinLineDetector {
    private val allLines = WinLine.entries

    fun findWin(grid: List<Player?>): WinMatch? {
        if (grid.size != 9) return null
        for (line in allLines) {
            val a = grid[line.first] ?: continue
            if (a == grid[line.second] && a == grid[line.third]) {
                return WinMatch(winner = a, winLine = line)
            }
        }
        return null
    }
}
