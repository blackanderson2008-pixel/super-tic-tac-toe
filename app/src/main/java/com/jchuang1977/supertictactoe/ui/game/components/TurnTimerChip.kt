package com.jchuang1977.supertictactoe.ui.game.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jchuang1977.supertictactoe.R
import com.jchuang1977.supertictactoe.ui.theme.SuperTttTheme

@Composable
fun TurnTimerChip(
    secondsLeft: Int,
    modifier: Modifier = Modifier,
) {
    val spacing = SuperTttTheme.spacing
    val gameColors = SuperTttTheme.gameColors
    val clamped = secondsLeft.coerceAtLeast(0)

    val (bgColor, contentColor, borderColor) = when {
        clamped <= 5 -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error,
        )
        clamped <= 10 -> Triple(
            gameColors.activeBoardBadgeBg,
            gameColors.activeBoardBadgeText,
            gameColors.activeBoardBorder,
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurface,
            MaterialTheme.colorScheme.outlineVariant,
        )
    }

    val a11yText = stringResource(R.string.game_turn_timer_a11y, clamped)

    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = a11yText
        },
        shape = MaterialTheme.shapes.small,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Icon(
                imageVector = Icons.Rounded.Timer,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.game_turn_timer_seconds, clamped),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Bold,
                ),
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}
