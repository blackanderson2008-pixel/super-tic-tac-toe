package com.jchuang1977.supertictactoe.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light palette (Crisp Paper & Ink tabletop aesthetic)
private val LightBackground = Color(0xFFF8FAFC)
private val LightSurface = Color(0xFFFFFFFF)
private val LightSurfaceVariant = Color(0xFFF1F5F9)
private val LightSurfaceContainer = Color(0xFFEFF3F8)
private val LightSurfaceContainerHigh = Color(0xFFE2E8F0)
private val LightOnSurface = Color(0xFF0F172A)
private val LightOnSurfaceVariant = Color(0xFF475569)
private val LightPrimary = Color(0xFF0F172A)
private val LightOnPrimary = Color(0xFFF8FAFC)
private val LightPrimaryContainer = Color(0xFFE2E8F0)
private val LightOnPrimaryContainer = Color(0xFF0F172A)
private val LightSecondary = Color(0xFF0369A1)
private val LightOnSecondary = Color(0xFFFFFFFF)
private val LightSecondaryContainer = Color(0xFFE0F2FE)
private val LightOnSecondaryContainer = Color(0xFF0C4A6E)
private val LightTertiary = Color(0xFFB45309)
private val LightOnTertiary = Color(0xFFFFFFFF)
private val LightTertiaryContainer = Color(0xFFFEF3C7)
private val LightOnTertiaryContainer = Color(0xFF78350F)
private val LightOutline = Color(0xFF94A3B8)
private val LightOutlineVariant = Color(0xFFCBD5E1)
private val LightError = Color(0xFFB91C1C)
private val LightOnError = Color(0xFFFFFFFF)
private val LightErrorContainer = Color(0xFFFEE2E2)
private val LightOnErrorContainer = Color(0xFF7F1D1D)

// Dark palette (Deep Slate tabletop aesthetic)
private val DarkBackground = Color(0xFF0B1120)
private val DarkSurface = Color(0xFF131C31)
private val DarkSurfaceVariant = Color(0xFF1E293B)
private val DarkSurfaceContainer = Color(0xFF172236)
private val DarkSurfaceContainerHigh = Color(0xFF233046)
private val DarkOnSurface = Color(0xFFF1F5F9)
private val DarkOnSurfaceVariant = Color(0xFF94A3B8)
private val DarkPrimary = Color(0xFF38BDF8)
private val DarkOnPrimary = Color(0xFF082F49)
private val DarkPrimaryContainer = Color(0xFF0C4A6E)
private val DarkOnPrimaryContainer = Color(0xFFE0F2FE)
private val DarkSecondary = Color(0xFFF87171)
private val DarkOnSecondary = Color(0xFF450A0A)
private val DarkSecondaryContainer = Color(0xFF7F1D1D)
private val DarkOnSecondaryContainer = Color(0xFFFEE2E2)
private val DarkTertiary = Color(0xFFFBBF24)
private val DarkOnTertiary = Color(0xFF451A03)
private val DarkTertiaryContainer = Color(0xFF78350F)
private val DarkOnTertiaryContainer = Color(0xFFFEF3C7)
private val DarkOutline = Color(0xFF475569)
private val DarkOutlineVariant = Color(0xFF334155)
private val DarkError = Color(0xFFFCA5A5)
private val DarkOnError = Color(0xFF450A0A)
private val DarkErrorContainer = Color(0xFF7F1D1D)
private val DarkOnErrorContainer = Color(0xFFFEE2E2)

val LightAppColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
)

val DarkAppColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)

@Immutable
data class GameColorTokens(
    val playerX: Color,
    val playerXContainer: Color,
    val playerXBorder: Color,
    val playerO: Color,
    val playerOContainer: Color,
    val playerOBorder: Color,
    val activeBoardBorder: Color,
    val activeBoardSurface: Color,
    val activeBoardBadgeBg: Color,
    val activeBoardBadgeText: Color,
    val inactiveBoardSurface: Color,
    val inactiveBoardBorder: Color,
    val drawBoardSurface: Color,
    val drawBoardContent: Color,
    val lastMoveHighlight: Color,
    val cellDivider: Color,
    val globalBoardContainer: Color,
    val globalWinLine: Color,
)

val LightGameColors = GameColorTokens(
    playerX = Color(0xFFDC2626),
    playerXContainer = Color(0xFFFEF2F2),
    playerXBorder = Color(0xFFFCA5A5),
    playerO = Color(0xFF0284C7),
    playerOContainer = Color(0xFFF0F9FF),
    playerOBorder = Color(0xFF7DD3FC),
    activeBoardBorder = Color(0xFFD97706),
    activeBoardSurface = Color(0xFFFFFBEB),
    activeBoardBadgeBg = Color(0xFFFEF3C7),
    activeBoardBadgeText = Color(0xFF92400E),
    inactiveBoardSurface = Color(0xFFFFFFFF),
    inactiveBoardBorder = Color(0xFFCBD5E1),
    drawBoardSurface = Color(0xFFE2E8F0),
    drawBoardContent = Color(0xFF475569),
    lastMoveHighlight = Color(0xFFFDE68A),
    cellDivider = Color(0xFFCBD5E1),
    globalBoardContainer = Color(0xFFE2E8F0),
    globalWinLine = Color(0xFF0F172A),
)

val DarkGameColors = GameColorTokens(
    playerX = Color(0xFFF87171),
    playerXContainer = Color(0xFF3B161B),
    playerXBorder = Color(0xFFB91C1C),
    playerO = Color(0xFF38BDF8),
    playerOContainer = Color(0xFF0E293D),
    playerOBorder = Color(0xFF0284C7),
    activeBoardBorder = Color(0xFFFBBF24),
    activeBoardSurface = Color(0xFF231F14),
    activeBoardBadgeBg = Color(0xFF78350F),
    activeBoardBadgeText = Color(0xFFFEF3C7),
    inactiveBoardSurface = Color(0xFF172236),
    inactiveBoardBorder = Color(0xFF334155),
    drawBoardSurface = Color(0xFF1E293B),
    drawBoardContent = Color(0xFF94A3B8),
    lastMoveHighlight = Color(0xFF4D3B14),
    cellDivider = Color(0xFF334155),
    globalBoardContainer = Color(0xFF0F172A),
    globalWinLine = Color(0xFFF8FAFC),
)
