package com.jchuang1977.supertictactoe.ui.game.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.jchuang1977.supertictactoe.domain.model.Player
import com.jchuang1977.supertictactoe.domain.model.WinLine
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme

@Composable
fun PlayerMarkCanvas(
    player: Player,
    color: Color,
    modifier: Modifier = Modifier,
    strokeFraction: Float = 0.14f,
    insetFraction: Float = 0.22f,
    animate: Boolean = true,
) {
    val reduceMotion = SuperTttTheme.reduceMotion
    val shouldAnimate = animate && !reduceMotion
    val progress = remember(player, shouldAnimate) {
        Animatable(if (shouldAnimate) 0f else 1f)
    }

    LaunchedEffect(player, shouldAnimate) {
        if (shouldAnimate) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            )
        } else {
            progress.snapTo(1f)
        }
    }

    Canvas(modifier = modifier) {
        val minDim = size.minDimension
        val strokePx = (minDim * strokeFraction).coerceAtLeast(2f)
        val inset = minDim * insetFraction
        val p = progress.value

        when (player) {
            Player.X -> {
                val firstProgress = (p * 2f).coerceIn(0f, 1f)
                val secondProgress = ((p - 0.5f) * 2f).coerceIn(0f, 1f)

                val left = inset
                val top = inset
                val right = size.width - inset
                val bottom = size.height - inset

                if (firstProgress > 0f) {
                    drawLine(
                        color = color,
                        start = Offset(left, top),
                        end = Offset(
                            x = left + (right - left) * firstProgress,
                            y = top + (bottom - top) * firstProgress,
                        ),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                }
                if (secondProgress > 0f) {
                    drawLine(
                        color = color,
                        start = Offset(right, top),
                        end = Offset(
                            x = right - (right - left) * secondProgress,
                            y = top + (bottom - top) * secondProgress,
                        ),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                }
            }

            Player.O -> {
                val diameter = minDim - inset * 2f
                val topLeft = Offset(
                    x = (size.width - diameter) / 2f,
                    y = (size.height - diameter) / 2f,
                )
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * p,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(diameter, diameter),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
    }
}

@Composable
fun WinLineCanvas(
    winLine: WinLine,
    color: Color,
    modifier: Modifier = Modifier,
    strokeFraction: Float = 0.032f,
) {
    val reduceMotion = SuperTttTheme.reduceMotion
    val progress = remember(winLine, reduceMotion) {
        Animatable(if (reduceMotion) 1f else 0f)
    }

    LaunchedEffect(winLine, reduceMotion) {
        if (!reduceMotion) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        } else {
            progress.snapTo(1f)
        }
    }

    Canvas(modifier = modifier) {
        val (startNorm, endNorm) = winLine.normalizedEndpoints()
        val start = Offset(startNorm.x * size.width, startNorm.y * size.height)
        val end = Offset(endNorm.x * size.width, endNorm.y * size.height)
        val currentEnd = Offset(
            x = start.x + (end.x - start.x) * progress.value,
            y = start.y + (end.y - start.y) * progress.value,
        )
        drawLine(
            color = color,
            start = start,
            end = currentEnd,
            strokeWidth = (size.minDimension * strokeFraction).coerceAtLeast(4f),
            cap = StrokeCap.Round,
        )
    }
}

private fun WinLine.normalizedEndpoints(): Pair<Offset, Offset> {
    val startRow = first / 3
    val startCol = first % 3
    val endRow = third / 3
    val endCol = third % 3
    return Offset((startCol + 0.5f) / 3f, (startRow + 0.5f) / 3f) to
        Offset((endCol + 0.5f) / 3f, (endRow + 0.5f) / 3f)
}
