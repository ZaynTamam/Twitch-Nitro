package com.twitchnitro.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Official Twitch Android Dark Palette — sampled directly from tv.twitch.android.app
 * screenshots on Android 16 (tmp-qa/twitch-ref/). Flat colors only; no neon glows.
 */
object NitroColors {
    val CanvasBlack = Color(0xFF000000)
    val Background = Color(0xFF0E0E10)
    val Surface = Color(0xFF18181B)
    val SurfaceElevated = Color(0xFF1F1F23)
    val ChipSurface = Color(0xFF242429)
    val InputSurface = Color(0xFF26262C)
    val SearchSurface = Color(0xFF34343A)
    val Hairline = Color(0xFF26262C)
    val HairlineStrong = Color(0xFF3B3B43)

    val TextPrimary = Color(0xFFEFEFF1)
    val TextSecondary = Color(0xFFADADB8)
    val TextMuted = Color(0xFF848494)

    /** Official Twitch flat lavender purple for active nav icons/labels & Browse active tab text. */
    val TwitchPurpleActive = Color(0xFFB896F8)

    /** Official Twitch flat brand purple for primary CTA buttons & Browse tab indicator. */
    val TwitchPurplePrimary = Color(0xFF9146FF)
    val TwitchPurpleUnderline = Color(0xFF772CE8)

    /** Official Twitch live crimson red (Home Live pill dot & Browse LIVE badge). */
    val LiveRed = Color(0xFFD82F20)
    val LiveBadgeCrimson = Color(0xFFD93427)

    /** High-contrast dark-mode coral red for inline validation & destructive action labels. */
    val ErrorText = Color(0xFFFF7A7A)

    /** Translucent scrims used strictly on player HUD and stream thumbnail badges. */
    val HudScrim = Color(0x73000000)
    val HudSurface = Color(0xCC18181B)
    val PillScrim = Color(0xA60E0E10)
    val BadgeScrim = Color(0xD90E0E10)
}

object NitroSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

object NitroMotion {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    const val PressMs = 120
    const val HudEnterMs = 200
    const val HudExitMs = 150
    const val SheetMs = 240
}

private val NitroColorScheme = darkColorScheme(
    primary = NitroColors.TwitchPurplePrimary,
    onPrimary = Color(0xFFFFFFFF),
    secondary = NitroColors.TwitchPurpleActive,
    onSecondary = NitroColors.Background,
    background = NitroColors.Background,
    onBackground = NitroColors.TextPrimary,
    surface = NitroColors.Surface,
    onSurface = NitroColors.TextPrimary,
    surfaceVariant = NitroColors.SurfaceElevated,
    onSurfaceVariant = NitroColors.TextSecondary,
    outline = NitroColors.Hairline,
    outlineVariant = NitroColors.Hairline,
    error = NitroColors.LiveRed,
    onError = Color(0xFFFFFFFF),
)

private val NitroTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        color = NitroColors.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        color = NitroColors.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = NitroColors.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        color = NitroColors.TextSecondary,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = NitroColors.TextSecondary,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
        color = NitroColors.TextPrimary,
    ),
)

@Composable
fun NitroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NitroColorScheme,
        typography = NitroTypography,
        content = content,
    )
}
