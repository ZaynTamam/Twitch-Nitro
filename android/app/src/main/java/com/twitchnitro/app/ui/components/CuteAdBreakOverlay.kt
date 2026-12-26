package com.twitchnitro.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.twitchnitro.app.R
import com.twitchnitro.app.data.AdAudioMode
import com.twitchnitro.app.player.TwitchAdBreak
import com.twitchnitro.app.ui.theme.NitroMotion
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AdBadgeScrim = Color(0xBF0E0E10)
private val AdBadgeBorder = Color(0x2EFFFFFF)
private val AdHeartOutline = Color(0xFF2B1722)
private val AdHeartFill = Color(0xFFFF8FB8)
private val AdHeartHighlight = Color(0xFFFFDCE8)
private val AdSparkleGold = Color(0xFFFFE594)
private val AdSparkleCore = Color(0xFFFFF8DC)
private val AdSandGold = Color(0xFFFAD778)
private val AdSandHighlight = Color(0xFFFFF4C8)
private val AdSteamTint = Color(0xFFE6DCF5)
private val AdStarLavender = Color(0xFFD9C2FF)
private val AdStarGold = Color(0xFFFFE7A3)

private const val SCENE_ASPECT = 16f / 9f

// Exact tight-bbox UV rect of ad_cat_body_layer.webp inside ad_cat_scene_bg.webp (1280x720)
private const val CAT_LAYER_U = 0.18672f
private const val CAT_LAYER_V = 0.27917f
private const val CAT_LAYER_W = 0.38438f
private const val CAT_LAYER_H = 0.46667f

// Pivot anchored near bottom-center of paws/blanket on the wooden table
private const val CAT_PIVOT_X = 0.6163f
private const val CAT_PIVOT_Y = 0.8452f

// Scene UV anchors for hourglass, mug steam, and taiyaki steam inside the 16:9 image rect
private const val HOURGLASS_U = 0.6111f
private const val HOURGLASS_GLOW_V = 0.5903f
private const val HOURGLASS_NECK_V = 0.5583f
private const val HOURGLASS_MOUND_V = 0.6472f
private const val MUG_STEAM_U = 0.6556f
private const val MUG_STEAM_V = 0.3542f
private const val TAIYAKI_STEAM_U = 0.7431f
private const val TAIYAKI_STEAM_V = 0.4653f

private const val MAX_PET_PARTICLES = 10
private const val PARTICLE_LIFETIME_SEC = 1.30f

private val cachedCatBitmaps = ConcurrentHashMap<Int, ImageBitmap>()

// 9x8 pixel-art heart grid: '.' = empty, 'O' = dark outline, 'F' = pink fill, 'H' = highlight
private val PixelHeartGrid = arrayOf(
    ".OO...OO.",
    "OFFO.OFFO",
    "OHFFOFFFO",
    "OFFFFFFFO",
    ".OFFFFFO.",
    "..OFFFO..",
    "...OFO...",
    "....O....",
)

private data class StarSpec(
    val u: Float,
    val v: Float,
    val radiusFrac: Float,
    val speed: Float,
    val phase: Float,
    val warm: Boolean,
)

private val NightStars = listOf(
    StarSpec(0.205f, 0.255f, 0.0024f, 1.35f, 0.2f, true),
    StarSpec(0.265f, 0.195f, 0.0020f, 1.85f, 1.4f, false),
    StarSpec(0.335f, 0.160f, 0.0022f, 1.15f, 2.7f, false),
    StarSpec(0.415f, 0.145f, 0.0019f, 2.10f, 0.8f, true),
    StarSpec(0.505f, 0.150f, 0.0023f, 1.55f, 3.6f, false),
    StarSpec(0.578f, 0.178f, 0.0021f, 1.70f, 4.9f, true),
    StarSpec(0.695f, 0.192f, 0.0020f, 1.40f, 2.1f, false),
    StarSpec(0.758f, 0.248f, 0.0024f, 1.95f, 5.2f, true),
    StarSpec(0.798f, 0.345f, 0.0022f, 1.25f, 1.0f, true),
    StarSpec(0.228f, 0.340f, 0.0018f, 1.60f, 4.1f, false),
)

private data class DustMoteSpec(
    val baseU: Float,
    val baseV: Float,
    val speed: Float,
    val phase: Float,
    val swayAmp: Float,
)

private val WarmDustMotes = listOf(
    DustMoteSpec(0.31f, 0.62f, 0.11f, 0.15f, 0.014f),
    DustMoteSpec(0.47f, 0.56f, 0.09f, 0.42f, 0.012f),
    DustMoteSpec(0.60f, 0.52f, 0.12f, 0.68f, 0.010f),
    DustMoteSpec(0.71f, 0.60f, 0.10f, 0.89f, 0.013f),
    DustMoteSpec(0.54f, 0.40f, 0.08f, 0.31f, 0.011f),
)

private data class PetHeartParticle(
    val spawnSec: Float,
    val originPx: Offset,
    val swayDir: Float,
    val speedMul: Float,
    val isSparkle: Boolean,
)

internal fun formatAdBreakBadgeLabel(
    adBreak: TwitchAdBreak,
    remainingMs: Long,
    compact: Boolean = false,
): String {
    val remSec = if (remainingMs > 0L) ceil(remainingMs / 1_000.0).toInt().coerceAtLeast(1) else 0
    if (compact) {
        return if (remSec > 0) "Ad · ${remSec}s" else "Ad"
    }
    val pos = adBreak.podPosition
    val total = adBreak.podLength
    return when {
        pos != null && total != null && total > 1 && remSec > 0 -> "Ad $pos/$total · ${remSec}s"
        pos != null && total != null && total > 1 -> "Ad $pos/$total"
        remSec > 0 -> "Ad · ${remSec}s"
        else -> "Ad"
    }
}

private data class SceneFitRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

private fun computeSceneFitRect(container: IntSize): SceneFitRect {
    if (container.width <= 0 || container.height <= 0) {
        return SceneFitRect(0f, 0f, 0f, 0f)
    }
    val cw = container.width.toFloat()
    val ch = container.height.toFloat()
    val fitW: Float
    val fitH: Float
    if ((cw / ch) > SCENE_ASPECT) {
        fitH = ch
        fitW = ch * SCENE_ASPECT
    } else {
        fitW = cw
        fitH = cw / SCENE_ASPECT
    }
    return SceneFitRect(
        left = (cw - fitW) * 0.5f,
        top = (ch - fitH) * 0.5f,
        width = fitW,
        height = fitH,
    )
}

@Composable
private fun rememberCachedDrawableBitmap(resId: Int): ImageBitmap? {
    val context = LocalContext.current
    val initial = remember(resId) { cachedCatBitmaps[resId] }
    val bitmap by produceState<ImageBitmap?>(initialValue = initial, key1 = resId) {
        if (value == null) {
            val decoded = withContext(Dispatchers.IO) {
                val opts = BitmapFactory.Options().apply { inScaled = false }
                BitmapFactory.decodeResource(context.resources, resId, opts)?.asImageBitmap()
            }
            if (decoded != null) {
                cachedCatBitmaps[resId] = decoded
                value = decoded
            }
        }
    }
    return bitmap
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CuteAdBreakOverlay(
    adBreak: TwitchAdBreak,
    remainingMs: Long,
    progress: Float,
    adAudioMode: AdAudioMode,
    petCount: Int,
    isLocked: Boolean,
    isPipMode: Boolean,
    onPetCat: () -> Unit,
    onCycleAudioMode: () -> Unit,
    onDismissAdOverlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val scope = rememberCoroutineScope()
    val backdropColor = MaterialTheme.colorScheme.background

    val bgBitmap = rememberCachedDrawableBitmap(R.drawable.ad_cat_scene_bg)
    val bodyBitmap = rememberCachedDrawableBitmap(R.drawable.ad_cat_body_layer)

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val latestSize by rememberUpdatedState(containerSize)
    val fitRect = remember(containerSize) { computeSceneFitRect(containerSize) }

    // Single lightweight frame clock read ONLY inside graphicsLayer & Canvas draw scopes (0 recompositions/frame).
    val clockSecState = remember(adBreak.id, reduceMotion, isPipMode) { mutableFloatStateOf(0f) }
    LaunchedEffect(adBreak.id, reduceMotion, isPipMode) {
        if (reduceMotion) {
            clockSecState.floatValue = 0f
            return@LaunchedEffect
        }
        var startNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                clockSecState.floatValue = (frameNanos - startNanos) / 1_000_000_000f
            }
        }
    }

    // Elastic outward puff-bounce on tap (strictly >= 0f so scaleX/scaleY NEVER shrink below 1.0f -> 0 ghosting).
    val petBounce = remember(adBreak.id) { Animatable(0f) }
    val petParticles = remember(adBreak.id) { mutableStateListOf<PetHeartParticle>() }

    val animatedProgressState: State<Float> = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (reduceMotion) tween(0) else tween(450, easing = LinearEasing),
        label = "adProgressBar",
    )

    // Pre-cached radial & edge-fade brushes (rebuilt ONLY on layout size or theme change, NEVER per frame).
    val hourglassGlowBrush = remember(fitRect) {
        if (fitRect.width <= 0f) {
            null
        } else {
            val center = Offset(
                fitRect.left + fitRect.width * HOURGLASS_U,
                fitRect.top + fitRect.height * HOURGLASS_GLOW_V,
            )
            val radius = fitRect.height * 0.22f
            Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFFFD87A),
                    0.35f to Color(0x99C07CFF),
                    1.0f to Color.Transparent,
                ),
                center = center,
                radius = radius.coerceAtLeast(1f),
            )
        }
    }

    val leftFadeBrush = remember(fitRect, backdropColor) {
        if (fitRect.width <= 0f) {
            null
        } else {
            Brush.horizontalGradient(
                colors = listOf(backdropColor, Color.Transparent),
                startX = fitRect.left,
                endX = fitRect.left + fitRect.width * 0.14f,
            )
        }
    }
    val rightFadeBrush = remember(fitRect, backdropColor) {
        if (fitRect.width <= 0f) {
            null
        } else {
            Brush.horizontalGradient(
                colors = listOf(Color.Transparent, backdropColor),
                startX = fitRect.left + fitRect.width * 0.86f,
                endX = fitRect.left + fitRect.width,
            )
        }
    }
    val topFadeBrush = remember(fitRect, backdropColor) {
        if (fitRect.height <= 0f) {
            null
        } else {
            Brush.verticalGradient(
                colors = listOf(backdropColor, Color.Transparent),
                startY = fitRect.top,
                endY = fitRect.top + fitRect.height * 0.08f,
            )
        }
    }
    val bottomFadeBrush = remember(fitRect, backdropColor) {
        if (fitRect.height <= 0f) {
            null
        } else {
            Brush.verticalGradient(
                colors = listOf(Color.Transparent, backdropColor),
                startY = fitRect.top + fitRect.height * 0.92f,
                endY = fitRect.top + fitRect.height,
            )
        }
    }

    val deadzonePx = with(density) { 28.dp.toPx() }
    val sparkleOffsetXPx = with(density) { 16.dp.toPx() }
    val sparkleOffsetYPx = with(density) { 8.dp.toPx() }
    val heartMinPx = with(density) { 18.dp.toPx() }
    val heartMaxPx = with(density) { 28.dp.toPx() }

    val latestIsLocked by rememberUpdatedState(isLocked)
    val latestIsPip by rememberUpdatedState(isPipMode)
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val latestOnPetCat by rememberUpdatedState(onPetCat)

    val triggerPet: (Offset) -> Unit = remember(adBreak.id, sparkleOffsetXPx, sparkleOffsetYPx) {
        { tapPos ->
            latestOnPetCat()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (!latestReduceMotion) {
                scope.launch {
                    petBounce.snapTo(0f)
                    petBounce.animateTo(1f, tween(95, easing = NitroMotion.EaseOut))
                    petBounce.animateTo(0.28f, tween(130, easing = NitroMotion.EaseOut))
                    petBounce.animateTo(0f, tween(180, easing = NitroMotion.EaseOut))
                }
                val nowSec = clockSecState.floatValue
                petParticles.removeAll { (nowSec - it.spawnSec) > PARTICLE_LIFETIME_SEC }
                val parity = if (petParticles.size % 2 == 0) 1f else -1f
                if (petParticles.size >= MAX_PET_PARTICLES - 1) {
                    petParticles.removeAt(0)
                }
                petParticles.add(
                    PetHeartParticle(
                        spawnSec = nowSec,
                        originPx = tapPos,
                        swayDir = parity,
                        speedMul = 1.0f,
                        isSparkle = false,
                    ),
                )
                if (petParticles.size < MAX_PET_PARTICLES) {
                    petParticles.add(
                        PetHeartParticle(
                            spawnSec = nowSec,
                            originPx = Offset(
                                tapPos.x + parity * sparkleOffsetXPx,
                                tapPos.y - sparkleOffsetYPx,
                            ),
                            swayDir = -parity,
                            speedMul = 1.18f,
                            isSparkle = true,
                        ),
                    )
                }
            }
        }
    }
    val latestTriggerPet by rememberUpdatedState(triggerPet)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdropColor)
            .onSizeChanged { containerSize = it }
            // TAP-ONLY gesture: never consumes drags/swipes so drag-to-collapse and brightness/volume swipes stay unhindered.
            .pointerInput(deadzonePx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    if (latestIsLocked || latestIsPip) return@awaitEachGesture

                    val sz = latestSize
                    val inDeadzone = down.position.x < deadzonePx ||
                        down.position.x > (sz.width - deadzonePx) ||
                        down.position.y < deadzonePx ||
                        down.position.y > (sz.height - deadzonePx)
                    if (inDeadzone) return@awaitEachGesture

                    val slop = viewConfiguration.touchSlop
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            val up = event.changes.firstOrNull()
                            if (!moved && up != null && !up.isConsumed) {
                                up.consume()
                                latestTriggerPet(down.position)
                            }
                            break
                        }
                        if (pressed.size > 1) {
                            moved = true
                            break
                        }
                        val change = pressed.first()
                        if (change.isConsumed ||
                            abs(change.position.x - down.position.x) > slop ||
                            abs(change.position.y - down.position.y) > slop
                        ) {
                            moved = true
                            break
                        }
                    }
                }
            },
    ) {
        // 1. Static cozy tabletop scene (table, hourglass, mug, taiyaki, starry night) — hardware bilinear FilterQuality.Medium.
        if (bgBitmap != null) {
            Image(
                bitmap = bgBitmap,
                contentDescription = "Commercial break cat illustration",
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 2. Living cat + purple blanket cutout layer (GPU-only graphicsLayer, strictly scaleX/scaleY >= 1.0f -> 0 ghosting).
        // Note: Procedural oval eyelid patch was intentionally removed after frame-by-frame audit to preserve authentic pixel-art fur.
        if (bodyBitmap != null && fitRect.width > 0f && fitRect.height > 0f) {
            val bodyLeftPx = (fitRect.left + fitRect.width * CAT_LAYER_U).roundToInt()
            val bodyTopPx = (fitRect.top + fitRect.height * CAT_LAYER_V).roundToInt()
            val bodyWidthDp = with(density) { (fitRect.width * CAT_LAYER_W).toDp() }
            val bodyHeightDp = with(density) { (fitRect.height * CAT_LAYER_H).toDp() }

            Image(
                bitmap = bodyBitmap,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier
                    .offset { IntOffset(bodyLeftPx, bodyTopPx) }
                    .size(width = bodyWidthDp, height = bodyHeightDp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(CAT_PIVOT_X, CAT_PIVOT_Y)
                        if (reduceMotion) {
                            scaleX = 1f
                            scaleY = 1f
                        } else {
                            val t = clockSecState.floatValue
                            val breathWave = (1f - cos(t * (2f * PI.toFloat() / 3.4f))) * 0.5f
                            val bounce = petBounce.value.coerceAtLeast(0f)
                            scaleX = ((1f + 0.006f * breathWave) * (1f + 0.028f * bounce)).coerceAtLeast(1f)
                            scaleY = ((1f + 0.017f * breathWave) * (1f + 0.020f * bounce)).coerceAtLeast(1f)
                        }
                    },
            )
        }

        // 3. Single GPU-only ambient + petting Canvas (hourglass glow & falling sand, mug/taiyaki steam,
        // twinkling stars, warm dust motes, AMOLED edge fade, and chunky pixel-art pet hearts — 0 BlurMaskFilter).
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (fitRect.width <= 0f || fitRect.height <= 0f) return@Canvas
            val t = if (reduceMotion) 0f else clockSecState.floatValue

            // AMOLED seamless edge fade so #111113 scene melts cleanly into #000000 in wide 20:9 landscape.
            leftFadeBrush?.let {
                drawRect(
                    brush = it,
                    topLeft = Offset(fitRect.left, fitRect.top),
                    size = Size(fitRect.width * 0.14f, fitRect.height),
                )
            }
            rightFadeBrush?.let {
                drawRect(
                    brush = it,
                    topLeft = Offset(fitRect.left + fitRect.width * 0.86f, fitRect.top),
                    size = Size(fitRect.width * 0.14f, fitRect.height),
                )
            }
            topFadeBrush?.let {
                drawRect(
                    brush = it,
                    topLeft = Offset(fitRect.left, fitRect.top),
                    size = Size(fitRect.width, fitRect.height * 0.08f),
                )
            }
            bottomFadeBrush?.let {
                drawRect(
                    brush = it,
                    topLeft = Offset(fitRect.left, fitRect.top + fitRect.height * 0.92f),
                    size = Size(fitRect.width, fitRect.height * 0.08f),
                )
            }

            if (!reduceMotion) {
                // 3a. Soft cached radial glow around hourglass (no BlurMaskFilter)
                hourglassGlowBrush?.let { glow ->
                    val glowAlpha = 0.11f + 0.08f * (0.5f + 0.5f * sin(t * 1.45f))
                    val center = Offset(
                        fitRect.left + fitRect.width * HOURGLASS_U,
                        fitRect.top + fitRect.height * HOURGLASS_GLOW_V,
                    )
                    drawCircle(
                        brush = glow,
                        radius = fitRect.height * 0.22f,
                        center = center,
                        alpha = glowAlpha,
                    )
                }

                // 3b. Continuous falling golden sand stream inside hourglass
                drawHourglassSand(fitRect = fitRect, t = t)

                // 3c. Drifting organic steam wisps above hot cocoa mug & taiyaki plate
                drawSteamPlumes(
                    origin = Offset(
                        fitRect.left + fitRect.width * MUG_STEAM_U,
                        fitRect.top + fitRect.height * MUG_STEAM_V,
                    ),
                    risePx = fitRect.height * 0.165f,
                    swayPx = fitRect.width * 0.014f,
                    baseRadiusPx = fitRect.height * 0.022f,
                    count = 4,
                    maxAlpha = 0.20f,
                    speed = 0.34f,
                    t = t,
                )
                drawSteamPlumes(
                    origin = Offset(
                        fitRect.left + fitRect.width * TAIYAKI_STEAM_U,
                        fitRect.top + fitRect.height * TAIYAKI_STEAM_V,
                    ),
                    risePx = fitRect.height * 0.095f,
                    swayPx = fitRect.width * 0.009f,
                    baseRadiusPx = fitRect.height * 0.015f,
                    count = 2,
                    maxAlpha = 0.17f,
                    speed = 0.40f,
                    t = t + 1.3f,
                )

                // 3d. Asynchronous twinkling night stars + slow drifting warm dust motes
                drawNightStarsAndMotes(fitRect = fitRect, t = t)

                // 3e. Interactive swaying pixel-art hearts & golden sparkles on tap (density-scaled dp!)
                if (!isPipMode && petParticles.isNotEmpty()) {
                    val heartSizePx = (fitRect.height * 0.082f).coerceIn(heartMinPx, heartMaxPx)
                    drawPetParticles(
                        particles = petParticles,
                        nowSec = t,
                        risePx = fitRect.height * 0.24f,
                        heartBaseSize = heartSizePx,
                    )
                }
            }
        }

        // 4. Clean minimal header bar (no Peek, no Return to break, no bottom tips).
        if (isPipMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(AdBadgeScrim)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(
                    text = formatAdBreakBadgeLabel(adBreak, remainingMs, compact = true),
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Ad badge — hidden long-press escape hatch for false positives (resets on next ad segment)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(AdBadgeScrim)
                        .border(0.5.dp, AdBadgeBorder, RoundedCornerShape(10.dp))
                        .then(
                            if (!isLocked) {
                                Modifier.combinedClickable(
                                    onClick = {},
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onDismissAdOverlay()
                                    },
                                )
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = formatAdBreakBadgeLabel(adBreak, remainingMs, compact = false),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Subtle pet counter badge (shown only after user taps the cat)
                if (petCount > 0 && !isLocked) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(AdBadgeScrim)
                            .border(0.5.dp, AdBadgeBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "♥ $petCount",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = AdHeartFill,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (!isLocked) {
                    // Audio mode pill (15% / Mute / Full)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(AdBadgeScrim)
                            .border(0.5.dp, AdBadgeBorder, RoundedCornerShape(10.dp))
                            .clickable(onClick = onCycleAudioMode)
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = when (adAudioMode) {
                                AdAudioMode.MUTED -> Icons.AutoMirrored.Rounded.VolumeOff
                                AdAudioMode.DUCKED -> Icons.AutoMirrored.Rounded.VolumeDown
                                AdAudioMode.FULL -> Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = "Break audio mode",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = adAudioMode.pillLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }

            // 5. Thin #9146FF progress bar at the bottom edge (no bottom tip text)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color(0x38FFFFFF)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = animatedProgressState.value.coerceIn(0f, 1f)
                        }
                        .background(Color(0xFF9146FF)),
                )
            }
        }
    }
}

private fun DrawScope.drawHourglassSand(fitRect: SceneFitRect, t: Float) {
    val x = fitRect.left + fitRect.width * HOURGLASS_U
    val neckY = fitRect.top + fitRect.height * HOURGLASS_NECK_V
    val moundY = fitRect.top + fitRect.height * HOURGLASS_MOUND_V
    val spanY = (moundY - neckY).coerceAtLeast(4f)
    val grainRadius = (fitRect.height * 0.0032f).coerceIn(1.2f, 3.2f)

    // Subtle thin core stream
    drawLine(
        color = AdSandGold.copy(alpha = 0.52f),
        start = Offset(x, neckY),
        end = Offset(x, moundY),
        strokeWidth = grainRadius * 1.15f,
        cap = StrokeCap.Round,
    )

    // 6 falling micro-grains moving steadily from neck to mound
    for (i in 0 until 6) {
        val phase = (t * 1.65f + i / 6f) % 1f
        val y = neckY + spanY * phase
        val jitterX = sin((t * 7f) + i * 2.1f) * (grainRadius * 0.45f)
        drawCircle(
            color = if (i % 2 == 0) AdSandHighlight else AdSandGold,
            radius = grainRadius * (0.75f + 0.35f * sin(phase * PI.toFloat())),
            center = Offset(x + jitterX, y),
            alpha = 0.85f,
        )
    }

    // 3 tiny golden impact sparkles bouncing off the mound apex
    for (i in 0 until 3) {
        val phase = (t * 2.1f + i * 0.333f) % 1f
        val dir = (i - 1).toFloat()
        val sx = x + dir * grainRadius * (1.2f + phase * 3.4f)
        val sy = moundY - sin(phase * PI.toFloat()) * (grainRadius * 3.2f)
        val alpha = (1f - phase) * 0.72f
        drawCircle(
            color = AdSandHighlight,
            radius = grainRadius * (0.85f - 0.35f * phase),
            center = Offset(sx, sy),
            alpha = alpha,
        )
    }
}

private fun DrawScope.drawSteamPlumes(
    origin: Offset,
    risePx: Float,
    swayPx: Float,
    baseRadiusPx: Float,
    count: Int,
    maxAlpha: Float,
    speed: Float,
    t: Float,
) {
    for (i in 0 until count) {
        val phase = (t * speed + i.toFloat() / count) % 1f
        val fadeEnvelope = sin(phase * PI.toFloat()).coerceIn(0f, 1f)
        val alpha = fadeEnvelope * maxAlpha
        if (alpha <= 0.005f) continue

        val driftX = sin(phase * 2f * PI.toFloat() + i * 1.7f) * swayPx * (0.4f + 0.8f * phase)
        val cy = origin.y - risePx * phase
        val cx = origin.x + driftX + ((i % 2) * 2 - 1) * baseRadiusPx * 0.35f
        val r = baseRadiusPx * (0.65f + 0.95f * phase)

        // Two concentric soft discs simulate organic vapor with 0 BlurMaskFilter overhead
        drawCircle(
            color = AdSteamTint,
            radius = r,
            center = Offset(cx, cy),
            alpha = alpha * 0.45f,
        )
        drawCircle(
            color = AdSteamTint,
            radius = r * 0.56f,
            center = Offset(cx + r * 0.12f, cy - r * 0.14f),
            alpha = alpha * 0.65f,
        )
    }
}

private fun DrawScope.drawNightStarsAndMotes(fitRect: SceneFitRect, t: Float) {
    for (star in NightStars) {
        val twinkle = 0.18f + 0.82f * (0.5f + 0.5f * sin(t * star.speed + star.phase))
        val cx = fitRect.left + fitRect.width * star.u
        val cy = fitRect.top + fitRect.height * star.v
        val r = (fitRect.height * star.radiusFrac).coerceIn(1.2f, 3.2f)
        val tint = if (star.warm) AdStarGold else AdStarLavender
        drawCircle(
            color = tint,
            radius = r * (0.75f + 0.35f * twinkle),
            center = Offset(cx, cy),
            alpha = twinkle * 0.78f,
        )
        // Subtle 4-point cross sparkle at peak twinkle
        if (twinkle > 0.72f) {
            val crossAlpha = ((twinkle - 0.72f) / 0.28f) * 0.55f
            val arm = r * 2.2f
            drawLine(tint.copy(alpha = crossAlpha), Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = 1f)
            drawLine(tint.copy(alpha = crossAlpha), Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = 1f)
        }
    }

    // Slow drifting warm golden dust motes
    val moteR = (fitRect.height * 0.0024f).coerceIn(1.2f, 2.8f)
    for (mote in WarmDustMotes) {
        val phase = (t * mote.speed + mote.phase) % 1f
        val alpha = sin(phase * PI.toFloat()) * 0.34f
        if (alpha <= 0.01f) continue
        val u = mote.baseU + sin(phase * 2f * PI.toFloat() + mote.phase * 6f) * mote.swayAmp
        val v = mote.baseV - phase * 0.12f
        drawCircle(
            color = AdSparkleGold,
            radius = moteR,
            center = Offset(fitRect.left + fitRect.width * u, fitRect.top + fitRect.height * v),
            alpha = alpha,
        )
    }
}

private fun DrawScope.drawPetParticles(
    particles: List<PetHeartParticle>,
    nowSec: Float,
    risePx: Float,
    heartBaseSize: Float,
) {
    for (p in particles) {
        val age = nowSec - p.spawnSec
        if (age < 0f || age > PARTICLE_LIFETIME_SEC) continue
        val progress = (age / PARTICLE_LIFETIME_SEC).coerceIn(0f, 1f)
        val easeOut = 1f - (1f - progress) * (1f - progress)
        val alpha = when {
            progress < 0.12f -> (progress / 0.12f).coerceIn(0f, 1f)
            progress < 0.62f -> 1f
            else -> (1f - (progress - 0.62f) / 0.38f).coerceIn(0f, 1f)
        }
        val popScale = when {
            progress < 0.16f -> 0.45f + 0.72f * (progress / 0.16f)
            progress < 0.32f -> 1.17f - 0.17f * ((progress - 0.16f) / 0.16f)
            else -> 1.0f - 0.12f * ((progress - 0.32f) / 0.68f)
        }
        val swayX = sin(progress * 2.2f * PI.toFloat()) * heartBaseSize * 0.45f * p.swayDir
        val cx = p.originPx.x + swayX
        val cy = p.originPx.y - (heartBaseSize * 0.35f) - (risePx * p.speedMul * easeOut)
        val sz = heartBaseSize * popScale

        if (p.isSparkle) {
            drawPixelSparkle(
                center = Offset(cx, cy),
                sizePx = sz * 0.72f,
                alpha = alpha,
            )
        } else {
            drawPixelHeart(
                center = Offset(cx, cy),
                sizePx = sz,
                alpha = alpha,
            )
        }
    }
}

/**
 * Chunky 9x8 pixel-art heart with dark outline & specular pixel highlight (0 Path allocations).
 */
private fun DrawScope.drawPixelHeart(center: Offset, sizePx: Float, alpha: Float) {
    val cols = 9
    val rows = 8
    val cell = sizePx / cols.toFloat()
    val startX = center.x - (cols * cell) * 0.5f
    val startY = center.y - (rows * cell) * 0.5f
    val cellSize = Size(cell + 0.5f, cell + 0.5f)
    for (r in 0 until rows) {
        val rowStr = PixelHeartGrid[r]
        val y = startY + r * cell
        for (c in 0 until cols) {
            val ch = rowStr[c]
            if (ch == '.') continue
            val color = when (ch) {
                'O' -> AdHeartOutline.copy(alpha = alpha * 0.90f)
                'H' -> AdHeartHighlight.copy(alpha = alpha)
                else -> AdHeartFill.copy(alpha = alpha)
            }
            drawRect(
                color = color,
                topLeft = Offset(startX + c * cell, y),
                size = cellSize,
            )
        }
    }
}

/**
 * Chunky pixel-art 4-point golden sparkle with subtle dark outline (0 Path allocations).
 */
private fun DrawScope.drawPixelSparkle(center: Offset, sizePx: Float, alpha: Float) {
    val cell = sizePx / 5f
    val cellSize = Size(cell + 0.5f, cell + 0.5f)
    val outline = AdHeartOutline.copy(alpha = alpha * 0.75f)
    val gold = AdSparkleGold.copy(alpha = alpha)
    val core = AdSparkleCore.copy(alpha = alpha)
    val cx = center.x - cell * 0.5f
    val cy = center.y - cell * 0.5f
    // Subtle dark backing behind cross tips
    drawRect(outline, Offset(cx - cell * 2.15f, cy - cell * 0.15f), Size(cell * 5.3f, cell * 1.3f))
    drawRect(outline, Offset(cx - cell * 0.15f, cy - cell * 2.15f), Size(cell * 1.3f, cell * 5.3f))
    // Golden pixel cross
    drawRect(gold, Offset(cx - cell * 2f, cy), cellSize)
    drawRect(gold, Offset(cx - cell, cy), cellSize)
    drawRect(gold, Offset(cx + cell, cy), cellSize)
    drawRect(gold, Offset(cx + cell * 2f, cy), cellSize)
    drawRect(gold, Offset(cx, cy - cell * 2f), cellSize)
    drawRect(gold, Offset(cx, cy - cell), cellSize)
    drawRect(gold, Offset(cx, cy + cell), cellSize)
    drawRect(gold, Offset(cx, cy + cell * 2f), cellSize)
    // Bright cream center pixel
    drawRect(core, Offset(cx, cy), cellSize)
}
