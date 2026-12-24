package com.jchuang1977.supertictactoe.ui.game.components

import androidx.annotation.StringRes
import com.jchuang1977.supertictactoe.R
import com.jchuang1977.supertictactoe.domain.model.AiDifficulty

@StringRes
fun boardPositionNameRes(index: Int): Int = when (index) {
    0 -> R.string.pos_top_left
    1 -> R.string.pos_top_center
    2 -> R.string.pos_top_right
    3 -> R.string.pos_middle_left
    4 -> R.string.pos_center
    5 -> R.string.pos_middle_right
    6 -> R.string.pos_bottom_left
    7 -> R.string.pos_bottom_center
    8 -> R.string.pos_bottom_right
    else -> R.string.pos_center
}

@StringRes
fun difficultyNameRes(difficulty: AiDifficulty): Int = when (difficulty) {
    AiDifficulty.EASY -> R.string.difficulty_easy
    AiDifficulty.MEDIUM -> R.string.difficulty_medium
    AiDifficulty.HARD -> R.string.difficulty_hard
}
