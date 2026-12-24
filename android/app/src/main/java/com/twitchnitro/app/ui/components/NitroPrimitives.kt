package com.twitchnitro.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import java.util.Locale

/** Subtle 0.97 press scale on GPU graphicsLayer (emil-design-eng). */
fun Modifier.pressScale(interactionSource: MutableInteractionSource): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = NitroMotion.PressMs, easing = NitroMotion.EaseOut),
        label = "pressScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun LiveDot(size: Dp = 6.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .background(NitroColors.LiveRed, CircleShape),
    )
}

fun formatViewerCount(count: Long): String {
    return when {
        count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 10_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
        count >= 1_000L -> String.format(Locale.US, "%,d", count)
        else -> count.toString()
    }
}
