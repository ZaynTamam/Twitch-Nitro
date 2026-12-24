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

object NitroColors {
    val CanvasBlack = Color(0xFF000000)
    val Background = Color(0xFF09090B)
    val Surface = Color(0xFF121215)
    val SurfaceElevated = Color(0xFF18181B)
    val Hairline = Color(0xFF27272A)
    val HairlineStrong = Color(0xFF3F3F46)

    val TextPrimary = Color(0xFFF4F4F5)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF71717A)

    /** Single restrained functional live indicator. */
    val LiveRed = Color(0xFFE11D48)

    /** Translucent scrim used strictly for player HUD overlay. */
    val HudScrim = Color(0xB309090B)
    val HudSurface = Color(0xCC121215)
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
    primary = NitroColors.TextPrimary,
    onPrimary = NitroColors.Background,
    secondary = NitroColors.TextSecondary,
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
    onError = NitroColors.TextPrimary,
)

private val NitroTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        color = NitroColors.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = NitroColors.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = NitroColors.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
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
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
        color = NitroColors.TextSecondary,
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
