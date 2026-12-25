package com.twitchnitro.app.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * Apple-like precision motion tokens built on Material 3 `MotionScheme.standard()`:
 * - Spatial specs (spring physics, calm damping) for position, size, and scale.
 * - Effects specs (zero overshoot) for opacity and color transitions.
 * - Automatic instant snap when Android Reduce Motion (`ANIMATOR_DURATION_SCALE == 0f`) is enabled.
 */
object NitroMotion {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    const val PressScale = 0.97f
    const val TabEnterScale = 0.985f
    const val PressMs = 120
    const val HudEnterMs = 200
    const val HudExitMs = 150
    const val SheetMs = 240

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    val Scheme: MotionScheme = MotionScheme.standard()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    fun <T> defaultSpatialSpec(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else Scheme.defaultSpatialSpec()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    fun <T> fastSpatialSpec(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else Scheme.fastSpatialSpec()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    fun <T> defaultEffectsSpec(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else Scheme.defaultEffectsSpec()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    fun <T> fastEffectsSpec(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else Scheme.fastEffectsSpec()

    fun isReduceMotionEnabled(context: Context): Boolean {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    @Composable
    fun rememberReduceMotionEnabled(): Boolean {
        val context = LocalContext.current
        val config = LocalConfiguration.current
        return remember(context, config) { isReduceMotionEnabled(context) }
    }
}

/**
 * Pure interpolation curves driven by a single player sheet progress (`0f` = Collapsed, `1f` = Expanded).
 * All functions clamp out-of-range inputs strictly to `0f..1f`.
 */
fun playerCornerRadiusDp(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return 10f * (1f - p)
}

/**
 * Fades ChatPanel, StreamMetaStrip, and HUD out rapidly as progress drops from `1f -> 0.72f`
 * so body content never looks squished during collapse.
 */
fun playerBodyAlpha(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return ((p - 0.72f) / (1f - 0.72f)).coerceIn(0f, 1f)
}

/**
 * Fades MiniPlayerBar controls smoothly in as progress drops from `0.35f -> 0f`.
 */
fun miniPlayerControlsAlpha(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return ((0.35f - p) / 0.35f).coerceIn(0f, 1f)
}

/**
 * Fraction (`0f` = fully visible resting at bottom, `1f` = slid down off-screen)
 * for NitroBottomNavBar as the player overlay transitions between Collapsed (`0f`) and Expanded (`1f`).
 */
fun bottomBarTranslationFraction(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return ((p - 0.05f) / 0.45f).coerceIn(0f, 1f)
}

/**
 * Pure scroll state for smoothly auto-hiding the floating bottom navigation pill
 * when scrolling down feeds and revealing it immediately on upward scroll or at top.
 */
data class FloatingBarScrollState(
    val isVisible: Boolean = true,
    val accumulatedDeltaPx: Float = 0f,
)

/**
 * Reduces a feed scroll delta (`scrollDownDeltaPx > 0` when scrolling down through feed items,
 * `< 0` when scrolling back up toward the top) into the next [FloatingBarScrollState].
 */
fun reduceFloatingBarScroll(
    current: FloatingBarScrollState,
    scrollDownDeltaPx: Float,
    hideThresholdPx: Float,
    showThresholdPx: Float,
    isAtTop: Boolean = false,
): FloatingBarScrollState {
    if (isAtTop) {
        return FloatingBarScrollState(isVisible = true, accumulatedDeltaPx = 0f)
    }
    if (scrollDownDeltaPx == 0f) return current

    val hideThreshold = hideThresholdPx.coerceAtLeast(1f)
    val showThreshold = showThresholdPx.coerceAtLeast(1f)

    // Reset accumulated distance whenever scroll direction flips for instant responsiveness.
    val sameDirection = (current.accumulatedDeltaPx >= 0f && scrollDownDeltaPx > 0f) ||
        (current.accumulatedDeltaPx <= 0f && scrollDownDeltaPx < 0f)
    val nextAccum = if (sameDirection) {
        current.accumulatedDeltaPx + scrollDownDeltaPx
    } else {
        scrollDownDeltaPx
    }

    return when {
        current.isVisible && nextAccum >= hideThreshold ->
            FloatingBarScrollState(isVisible = false, accumulatedDeltaPx = 0f)
        !current.isVisible && nextAccum <= -showThreshold ->
            FloatingBarScrollState(isVisible = true, accumulatedDeltaPx = 0f)
        else ->
            current.copy(accumulatedDeltaPx = nextAccum)
    }
}

/**
 * Pure vertical drop offset (px) for the collapsed floating MiniPlayerBar when the
 * floating bottom pill auto-hides during feed scroll. Automatically fades to 0 as
 * the player sheet expands (`progress -> 1f`) so 1:1 drag/spring motion never jumps.
 */
fun miniPlayerDropOffsetPx(
    playerProgress: Float,
    chromeHiddenFraction: Float,
    pillHeightPx: Float,
    gapPx: Float,
): Float {
    val p = playerProgress.coerceIn(0f, 1f)
    val hidden = chromeHiddenFraction.coerceIn(0f, 1f)
    val travel = (pillHeightPx + gapPx).coerceAtLeast(0f)
    return travel * hidden * (1f - p)
}
