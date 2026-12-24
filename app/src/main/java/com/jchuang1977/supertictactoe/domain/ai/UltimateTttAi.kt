package com.jchuang1977.supertictactoe.domain.ai

import com.jchuang1977.supertictactoe.domain.model.AiDifficulty
import com.jchuang1977.supertictactoe.domain.model.GameState
import com.jchuang1977.supertictactoe.domain.model.Move

interface UltimateTttAi {
    suspend fun chooseMove(
        state: GameState,
        difficulty: AiDifficulty = state.config.aiDifficulty,
    ): Move?
}
