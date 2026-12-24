package com.jchuang1977.supertictactoe.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class AppSpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val minTouchTarget: Dp = 48.dp,
    val boardOuterPadding: Dp = 8.dp,
    val localBoardGap: Dp = 6.dp,
    val localBoardPadding: Dp = 4.dp,
    val activeBorderWidth: Dp = 2.5.dp,
    val inactiveBorderWidth: Dp = 1.dp,
)
