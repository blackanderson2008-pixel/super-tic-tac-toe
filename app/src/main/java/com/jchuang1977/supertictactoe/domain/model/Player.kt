package com.jchuang1977.supertictactoe.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class Player {
    X,
    O;

    fun opponent(): Player = when (this) {
        X -> O
        O -> X
    }
}
