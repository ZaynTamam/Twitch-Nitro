package com.twitchnitro.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import java.util.Locale

/** Subtle 0.97 spatial-spring press scale on GPU graphicsLayer (instant snap if Reduce Motion). */
fun Modifier.pressScale(interactionSource: MutableInteractionSource): Modifier = composed {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) NitroMotion.PressScale else 1f,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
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

/**
 * Circular channel avatar: renders profile image via Coil 3 when available,
 * or falls back cleanly to a neutral initial circle (no fake placeholder art).
 */
@Composable
fun ChannelAvatar(
    displayName: String,
    avatarUrl: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(NitroColors.InputSurface),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            color = NitroColors.TextPrimary,
            fontSize = (size.value * 0.42f).sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (avatarUrl.isNotBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = "$displayName avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

fun formatViewerCount(count: Long): String {
    return when {
        count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 10_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
        count >= 1_000L -> String.format(Locale.US, "%,d", count)
        else -> count.toString()
    }
}

/**
 * Formats streamer display names matching official Twitch:
 * - Same ASCII characters differing only in casing (e.g. `Caedrel` / `caedrel`) -> `Caedrel`
 * - Localized/non-Latin display name (e.g. `しんじさん` / `shinjifromjapanxd`) -> `しんじさん (shinjifromjapanxd)`.
 */
fun formatChannelDisplayName(displayName: String, login: String): String {
    val d = displayName.trim()
    val l = login.trim()
    if (d.isEmpty()) return l
    if (l.isEmpty() || d.equals(l, ignoreCase = true)) return d
    return "$d ($l)"
}

@Composable
fun VerifiedPartnerBadge(
    size: Dp = 15.dp,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = Icons.Rounded.Verified,
        contentDescription = "Verified partner",
        tint = NitroColors.TwitchPurpleActive,
        modifier = modifier.size(size),
    )
}

@Composable
fun FollowToggleButton(
    isFollowing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val bgColor = if (isFollowing) NitroColors.ChipSurface else NitroColors.TwitchPurplePrimary
    val contentColor = if (isFollowing) NitroColors.TextPrimary else Color.White
    val borderModifier = if (isFollowing) {
        Modifier.border(0.75.dp, NitroColors.HairlineStrong, CircleShape)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .pressScale(interaction)
            .height(30.dp)
            .clip(CircleShape)
            .background(bgColor)
            .then(borderModifier)
            .clickable(interactionSource = interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (isFollowing) "Following" else "Follow",
            color = contentColor,
            fontSize = 12.5.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
