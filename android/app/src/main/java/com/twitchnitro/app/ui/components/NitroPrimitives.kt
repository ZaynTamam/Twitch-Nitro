package com.twitchnitro.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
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

/**
 * Translucent smoked dark-glass surface for floating navigation chrome ONLY
 * (`NitroBottomNavBar` floating pill and collapsed `MiniPlayerBar`).
 *
 * Architectural note: Never applies `Modifier.blur()` to child content and avoids
 * offscreen `GraphicsLayer` backdrop capture over `TextureView` video feeds so 120Hz
 * frame times stay strictly under 8.3ms without video-layer clipping or bleed.
 * Uses a high-contrast smoked scrim, subtle top inner sheen, and a 0.65dp vertical
 * specular rim tuned separately for Dark (`#0E0E10`) and AMOLED (`#000000`).
 */
fun Modifier.nitroGlassSurface(
    shape: Shape,
    isAmoled: Boolean = NitroColors.isAmoled,
    reduceMotion: Boolean = false,
    highContrastOverlay: Boolean = false,
): Modifier {
    val fillColor = when {
        highContrastOverlay && isAmoled && reduceMotion -> Color(0xFC0F0F12)
        highContrastOverlay && isAmoled -> Color(0xF70F0F12) // ~97% alpha for MiniPlayerBar over #000000
        highContrastOverlay && reduceMotion -> Color(0xFA1A1A20)
        highContrastOverlay -> Color(0xF51A1A20) // ~96% alpha for MiniPlayerBar over #0E0E10
        isAmoled && reduceMotion -> Color(0xFA0F0F12) // ~98% alpha Reduce Motion over #000000
        isAmoled -> Color(0xF00F0F12) // ~94% alpha smoked glass pill over #000000
        reduceMotion -> Color(0xF71A1A20) // ~97% alpha Reduce Motion over #0E0E10
        else -> Color(0xE61A1A20) // ~90% alpha smoked glass pill over #0E0E10
    }
    val borderTopAlpha = if (isAmoled) 0.18f else 0.16f
    val borderBottomAlpha = if (isAmoled) 0.05f else 0.04f
    val elevation = if (isAmoled) 6.dp else 10.dp

    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.55f),
            spotColor = Color.Black.copy(alpha = 0.65f),
            clip = false,
        )
        .clip(shape)
        .background(fillColor)
        .drawWithCache {
            val sheenBrush = if (reduceMotion) {
                null
            } else {
                Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = if (isAmoled) 0.06f else 0.055f),
                    0.45f to Color.Transparent,
                    startY = 0f,
                    endY = size.height,
                )
            }
            onDrawBehind {
                if (sheenBrush != null) {
                    drawRect(brush = sheenBrush)
                }
            }
        }
        .border(
            width = 0.65.dp,
            brush = Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = borderTopAlpha),
                1.0f to Color.White.copy(alpha = borderBottomAlpha),
            ),
            shape = shape,
        )
}

enum class ScrollEdge {
    Top,
    Bottom,
}

/**
 * Ultra-lightweight GPU fading edge gradient anchored at the top or bottom of feed viewports
 * so stream cards and category art soften gently under sticky headers and floating navigation chrome.
 */
@Composable
fun ScrollEdgeFadeOverlay(
    edge: ScrollEdge,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val base = NitroColors.Background
    val brush = remember(edge, base) {
        if (edge == ScrollEdge.Top) {
            Brush.verticalGradient(
                0.0f to base,
                0.45f to base.copy(alpha = 0.65f),
                1.0f to Color.Transparent,
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.42f to base.copy(alpha = 0.78f),
                0.82f to base.copy(alpha = 0.96f),
                1.0f to base,
            )
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(brush),
    )
}

/**
 * Lightweight monochrome shimmer brush tuned for Dark (`#18181B <-> #242429`) and
 * AMOLED (`#0F0F12 <-> #1B1B20`). Automatically becomes a static solid block when
 * Android Reduce Motion is enabled.
 */
@Composable
fun rememberNitroShimmerBrush(): Brush {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val isAmoled = NitroColors.isAmoled
    val baseColor = if (isAmoled) Color(0xFF0F0F12) else Color(0xFF18181B)
    val highlightColor = if (isAmoled) Color(0xFF1B1B20) else Color(0xFF242429)

    if (reduceMotion) {
        return remember(baseColor) { SolidColor(baseColor) }
    }

    val transition = rememberInfiniteTransition(label = "nitroShimmer")
    val progress by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "nitroShimmerSweep",
    )
    return Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(progress * 900f - 300f, 0f),
        end = Offset(progress * 900f + 300f, 220f),
    )
}

@Composable
fun StreamFeedSkeletonList(
    bottomContentPadding: Dp = 96.dp,
    modifier: Modifier = Modifier,
) {
    val shimmer = rememberNitroShimmerBrush()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = false,
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomContentPadding),
    ) {
        items(3) { index ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.52f)
                        .background(shimmer),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(shimmer),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .width(136.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(shimmer),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .height(13.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(shimmer),
                    )
                }
            }
            if (index < 2) {
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }
}

@Composable
fun CategoryGridSkeleton(
    bottomContentPadding: Dp = 96.dp,
    modifier: Modifier = Modifier,
) {
    val shimmer = rememberNitroShimmerBrush()
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        userScrollEnabled = false,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 14.dp,
            bottom = bottomContentPadding,
        ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(9) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmer),
                )
                Spacer(modifier = Modifier.height(7.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.82f)
                        .height(13.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmer),
                )
                Spacer(modifier = Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmer),
                )
            }
        }
    }
}

@Composable
fun OfflineStatusBanner(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(NitroMotion.fastEffectsSpec(reduceMotion)) +
            expandVertically(NitroMotion.fastSpatialSpec(reduceMotion)),
        exit = fadeOut(NitroMotion.fastEffectsSpec(reduceMotion)) +
            shrinkVertically(NitroMotion.fastSpatialSpec(reduceMotion)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.SurfaceElevated)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.WifiOff,
                    contentDescription = null,
                    tint = NitroColors.TextSecondary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "No internet connection",
                    color = NitroColors.TextPrimary,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
        }
    }
}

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
            val avatarModel = rememberLiveThumbnailRequest(url = avatarUrl)
            AsyncImage(
                model = avatarModel,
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
