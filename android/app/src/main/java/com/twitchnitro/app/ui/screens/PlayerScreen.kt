package com.twitchnitro.app.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.twitchnitro.app.data.ChatFontSizePreset
import com.twitchnitro.app.player.PLAYBACK_SPEED_PRESETS
import com.twitchnitro.app.player.PlaybackContentKind
import com.twitchnitro.app.player.QualityOption
import com.twitchnitro.app.player.SleepTimerController
import com.twitchnitro.app.player.VideoAspectRatioMode
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.player.formatPlaybackSpeedLabel
import com.twitchnitro.app.player.formatSleepTimerBadgeMinutes
import com.twitchnitro.app.player.formatSleepTimerCountdown
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.components.ChatPanel
import com.twitchnitro.app.ui.components.CuteAdBreakOverlay
import com.twitchnitro.app.ui.components.FloatingPillBottomMargin
import com.twitchnitro.app.ui.components.FloatingPillHeight
import com.twitchnitro.app.ui.components.FollowToggleButton
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.MiniPlayerFloatingGap
import com.twitchnitro.app.ui.components.MiniPlayerFloatingHorizontalInset
import com.twitchnitro.app.ui.components.VerifiedPartnerBadge
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.components.nitroGlassSurface
import com.twitchnitro.app.ui.components.pressScale
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import com.twitchnitro.app.ui.theme.miniPlayerControlsAlpha
import com.twitchnitro.app.ui.theme.miniPlayerDropOffsetPx
import com.twitchnitro.app.ui.theme.playerBodyAlpha
import com.twitchnitro.app.ui.theme.playerCornerRadiusDp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

enum class PlayerSheetAnchor {
    Expanded,
    Collapsed,
}

private enum class GestureOverlayKind { Brightness, Volume }
private enum class ActiveStageGesture { None, Brightness, Volume, Minimize, Pinch, Ignored }

val MiniPlayerOverlayHeight = 68.dp
private val MiniPlayerThumbWidth = 96.dp
private val MiniPlayerThumbHeight = 54.dp
private val MiniPlayerThumbStartPad = 8.dp
private val MiniPlayerThumbTopPad = 7.dp
private val MiniPlayerCardCornerRadius = 18.dp

private data class VideoStageSlotParams(
    val state: PlayerScreenUiState,
    val isLandscape: Boolean,
    val isPipMode: Boolean,
    val showHud: Boolean,
    val allowAdOverlay: Boolean,
    val isLocked: Boolean,
    val showUnlockPill: Boolean,
    val aspectMode: VideoAspectRatioMode,
    val aspectToastLabel: String?,
    val gesturesEnabled: Boolean,
    val modifier: Modifier,
)

@OptIn(UnstableApi::class)
@Composable
fun PersistentPlayerOverlay(
    state: PlayerScreenUiState,
    dragState: AnchoredDraggableState<PlayerSheetAnchor>,
    predictiveBackProgress: Animatable<Float, *>,
    bottomBarHeightPx: Float,
    bottomChromeHiddenFractionProvider: () -> Float = { 0f },
    maxCollapseOffsetPx: Float,
    onUpdateMaxCollapseOffset: (Float) -> Unit,
    onMiniPlayerInteract: () -> Unit = {},
    avatarUrl: String = "",
    isPartner: Boolean = false,
    isFollowing: Boolean = false,
    onToggleFollow: (() -> Unit)? = null,
    playerEngine: VideoPlayerEngine,
    isInPipMode: Boolean,
    onCollapse: () -> Unit,
    onExpand: () -> Unit,
    onOpenChannelProfile: () -> Unit = {},
    onCloseStream: () -> Unit,
    onRetryStream: () -> Unit,
    onReloadLiveEdge: () -> Boolean = { false },
    onSeekTo: (Long) -> Unit = {},
    onSeekBy: (Long) -> Unit = {},
    onSelectPlaybackSpeed: (Float) -> Unit = {},
    onReplay: () -> Unit = {},
    onRefreshPosition: () -> Unit = {},
    onSelectQuality: (QualityOption) -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleSideChat: () -> Unit,
    onComposerTextChange: (String) -> Unit,
    onSendChat: () -> Unit,
    onOpenLogin: () -> Unit,
    onSelectChatFontSize: (ChatFontSizePreset) -> Unit = {},
    onToggleChatTimestamps: (Boolean) -> Unit = {},
    onToggleChatAnimateEmotes: (Boolean) -> Unit = {},
    onSelectSleepTimerMinutes: (Int?) -> Unit = {},
    onPetAdCat: () -> Unit = {},
    onCycleAdAudioMode: () -> Unit = {},
    onDismissAdOverlay: () -> Unit = {},
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val currentView = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val scope = rememberCoroutineScope()

    var showHud by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }
    var unlockPillSeq by remember { mutableIntStateOf(0) }
    var aspectMode by remember { mutableStateOf(VideoAspectRatioMode.Fit) }
    var aspectToastLabel by remember { mutableStateOf<String?>(null) }
    var aspectToastSeq by remember { mutableIntStateOf(0) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var isScrubbingSeekBar by remember { mutableStateOf(false) }
    var dragHapticArmed by remember { mutableStateOf(false) }

    val initialBrightness = remember(currentView) {
        (currentView.context as? Activity)?.window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }

    val isExpandedSettled by remember(dragState) {
        derivedStateOf {
            dragState.settledValue == PlayerSheetAnchor.Expanded &&
                dragState.targetValue == PlayerSheetAnchor.Expanded &&
                !dragState.isAnimationRunning
        }
    }
    val isMiniBarDragEnabled by remember(dragState) {
        derivedStateOf {
            dragState.settledValue == PlayerSheetAnchor.Collapsed
        }
    }
    val isBodyMounted by remember(dragState, maxCollapseOffsetPx) {
        derivedStateOf {
            if (isLandscape || isInPipMode) {
                true
            } else {
                val offset = dragState.offset
                val progress = if (offset.isNaN() || maxCollapseOffsetPx <= 0f) {
                    if (dragState.currentValue == PlayerSheetAnchor.Expanded) 1f else 0f
                } else {
                    (1f - (offset / maxCollapseOffsetPx)).coerceIn(0f, 1f)
                }
                dragState.currentValue == PlayerSheetAnchor.Expanded ||
                    dragState.targetValue == PlayerSheetAnchor.Expanded ||
                    dragState.settledValue == PlayerSheetAnchor.Expanded ||
                    dragState.isAnimationRunning ||
                    progress > 0.001f
            }
        }
    }

    val applyAspectMode: (VideoAspectRatioMode) -> Unit = { nextMode ->
        aspectMode = nextMode
        aspectToastLabel = nextMode.label
        aspectToastSeq += 1
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    LaunchedEffect(isLandscape) {
        if (!isLandscape && aspectMode != VideoAspectRatioMode.Fit) {
            aspectMode = VideoAspectRatioMode.Fit
        }
    }

    LaunchedEffect(aspectToastSeq) {
        if (aspectToastSeq == 0) return@LaunchedEffect
        delay(800L)
        aspectToastLabel = null
    }

    LaunchedEffect(isLocked, showUnlockPill, unlockPillSeq) {
        if (isLocked && showUnlockPill) {
            delay(3_000L)
            showUnlockPill = false
        }
    }

    // Reset brightness & lock cleanly whenever collapsing to MiniPlayerBar.
    LaunchedEffect(isBodyMounted) {
        if (!isBodyMounted) {
            isLocked = false
            showUnlockPill = false
            aspectMode = VideoAspectRatioMode.Fit
            val window = (currentView.context as? Activity)?.window
            if (window != null) {
                val lp = window.attributes
                if (lp.screenBrightness != initialBrightness) {
                    lp.screenBrightness = initialBrightness
                    window.attributes = lp
                }
            }
        }
    }

    // Arm selective haptic whenever user actively drags the sheet via anchoredDraggable or VideoStage.
    LaunchedEffect(dragState) {
        snapshotFlow { dragState.offset to dragState.isAnimationRunning }
            .distinctUntilChanged()
            .collect { (offset, isAnimating) ->
                if (!isAnimating && !offset.isNaN() && maxCollapseOffsetPx > 0f &&
                    offset > 12f && offset < (maxCollapseOffsetPx - 12f)
                ) {
                    dragHapticArmed = true
                }
            }
    }

    // Selective haptic when sheet snaps into Collapsed or Expanded after a user drag.
    LaunchedEffect(dragState) {
        snapshotFlow { dragState.settledValue }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                if (dragHapticArmed) {
                    dragHapticArmed = false
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
    }

    // Predictive Back via non-deprecated NavigationBackHandler (androidx.navigationevent.compose 1.1.1)
    val isPredictiveBackEnabled = isBodyMounted && !isLandscape && !isLocked && !isInPipMode
    val navEventState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(
        state = navEventState,
        isBackEnabled = isPredictiveBackEnabled,
        onBackCancelled = {
            scope.launch {
                if (reduceMotion) {
                    predictiveBackProgress.snapTo(0f)
                } else {
                    predictiveBackProgress.animateTo(0f, NitroMotion.defaultSpatialSpec(false))
                }
            }
        },
        onBackCompleted = {
            scope.launch {
                if (reduceMotion) {
                    dragState.snapTo(PlayerSheetAnchor.Collapsed)
                    predictiveBackProgress.snapTo(0f)
                } else {
                    // Preserve visual continuity from the pulled predictive-back position into spring collapse.
                    val pb = predictiveBackProgress.value
                    if (pb > 0f && maxCollapseOffsetPx > 0f) {
                        val currentOffset = dragState.offset.takeIf { !it.isNaN() } ?: 0f
                        val pulledOffset = (currentOffset + maxCollapseOffsetPx * (0.35f * pb))
                            .coerceIn(0f, maxCollapseOffsetPx)
                        dragState.dispatchRawDelta(pulledOffset - currentOffset)
                    }
                    predictiveBackProgress.snapTo(0f)
                    dragState.animateTo(PlayerSheetAnchor.Collapsed, NitroMotion.defaultSpatialSpec(false))
                }
            }
        },
    )
    LaunchedEffect(navEventState) {
        snapshotFlow { navEventState.transitionState }.collect { transition ->
            if (transition is NavigationEventTransitionState.InProgress) {
                predictiveBackProgress.snapTo(transition.latestEvent.progress.coerceIn(0f, 1f))
            }
        }
    }

    BackHandler(enabled = isLandscape && !isInPipMode) {
        isLocked = false
        showUnlockPill = false
        onExitFullscreen()
    }

    BackHandler(enabled = isBodyMounted && !isLandscape && isLocked && !isInPipMode) {
        isLocked = false
        showUnlockPill = false
        showHud = true
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    DisposableEffect(currentView, state.playback.isPlaying, isBodyMounted) {
        currentView.keepScreenOn = state.playback.isPlaying && isBodyMounted
        onDispose { currentView.keepScreenOn = false }
    }

    DisposableEffect(isLandscape, currentView) {
        val window = (currentView.context as? Activity)?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, currentView) }
        if (controller != null) {
            if (isLandscape) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(currentView) {
        onDispose {
            isLocked = false
            showUnlockPill = false
            aspectMode = VideoAspectRatioMode.Fit
            val window = (currentView.context as? Activity)?.window
            if (window != null) {
                val lp = window.attributes
                if (lp.screenBrightness != initialBrightness) {
                    lp.screenBrightness = initialBrightness
                    window.attributes = lp
                }
            }
        }
    }

    LaunchedEffect(showHud, isLocked, state.playback.isPlaying, isExpandedSettled, isScrubbingSeekBar) {
        if (showHud && !isLocked && state.playback.isPlaying && isExpandedSettled && !isScrubbingSeekBar) {
            delay(3_500L)
            showHud = false
        }
    }

    // Battery-friendly 500ms position polling ONLY when VOD/Clip is playing, Expanded/Landscape, and not scrubbing.
    val latestOnRefreshPosition by rememberUpdatedState(onRefreshPosition)
    LaunchedEffect(
        state.contentKind,
        state.playback.isPlaying,
        isExpandedSettled,
        isLandscape,
        isScrubbingSeekBar,
    ) {
        if (state.contentKind == PlaybackContentKind.Live) return@LaunchedEffect
        if (isExpandedSettled || isLandscape) {
            latestOnRefreshPosition()
        }
        if (!state.playback.isPlaying || (!isExpandedSettled && !isLandscape) || isScrubbingSeekBar) {
            return@LaunchedEffect
        }
        while (true) {
            delay(500L)
            latestOnRefreshPosition()
        }
    }

    LaunchedEffect(showHud, state.contentKind) {
        if (showHud && state.contentKind != PlaybackContentKind.Live) {
            latestOnRefreshPosition()
        }
    }

    val effectiveProgress: () -> Float = {
        val base = if (isLandscape || isInPipMode) {
            1f
        } else {
            val offset = dragState.offset
            if (offset.isNaN() || maxCollapseOffsetPx <= 0f) {
                if (dragState.currentValue == PlayerSheetAnchor.Expanded) 1f else 0f
            } else {
                (1f - (offset / maxCollapseOffsetPx)).coerceIn(0f, 1f)
            }
        }
        val pb = predictiveBackProgress.value
        if (pb > 0f && base > 0f && !isLandscape && !isInPipMode) {
            (base * (1f - 0.35f * pb)).coerceIn(0f, 1f)
        } else {
            base
        }
    }

    val settleFromDrag: (Float) -> Unit = { velocityY ->
        dragHapticArmed = true
        val offset = dragState.offset
        val target = when {
            velocityY > 650f -> PlayerSheetAnchor.Collapsed
            velocityY < -650f -> PlayerSheetAnchor.Expanded
            !offset.isNaN() && maxCollapseOffsetPx > 0f && offset >= maxCollapseOffsetPx * 0.35f ->
                PlayerSheetAnchor.Collapsed
            else -> PlayerSheetAnchor.Expanded
        }
        scope.launch {
            if (reduceMotion) {
                dragState.snapTo(target)
            } else {
                dragState.animateTo(target, NitroMotion.defaultSpatialSpec(false))
            }
        }
    }

    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(
        state = dragState,
        positionalThreshold = { distance -> distance * 0.35f },
        animationSpec = NitroMotion.defaultSpatialSpec(reduceMotion),
    )

    // Single persistent VideoStage kept alive via movableContentOf across Expanded, Collapsed, Landscape, and PiP.
    val persistentVideoStage = remember(playerEngine) {
        movableContentOf<VideoStageSlotParams> { params ->
            if (params.isPipMode) {
                Box(
                    modifier = params.modifier.background(NitroColors.CanvasBlack),
                    contentAlignment = Alignment.Center,
                ) {
                    if (params.state.playback.isAudioOnly) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Audio only",
                            tint = NitroColors.TextMuted,
                            modifier = Modifier.size(28.dp),
                        )
                    } else {
                        Media3VideoSurface(playerEngine = playerEngine, modifier = Modifier.fillMaxSize())
                    }
                    val pipAd = params.state.activeAdBreak
                    if (params.state.contentKind == PlaybackContentKind.Live &&
                        pipAd != null &&
                        !params.state.isAdOverlayDismissed
                    ) {
                        CuteAdBreakOverlay(
                            adBreak = pipAd,
                            remainingMs = params.state.adRemainingMs,
                            progress = params.state.adProgress,
                            adAudioMode = params.state.adAudioMode,
                            petCount = params.state.adPetCount,
                            isLocked = true,
                            isPipMode = true,
                            onPetCat = {},
                            onCycleAudioMode = {},
                            onDismissAdOverlay = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            } else {
                VideoStage(
                    state = params.state,
                    playerEngine = playerEngine,
                    isLandscape = params.isLandscape,
                    showHud = params.showHud,
                    allowAdOverlay = params.allowAdOverlay,
                    isLocked = params.isLocked,
                    showUnlockPill = params.showUnlockPill,
                    aspectMode = params.aspectMode,
                    aspectToastLabel = params.aspectToastLabel,
                    gesturesEnabled = params.gesturesEnabled,
                    hudAlphaProvider = {
                        if (params.isLandscape) 1f else playerBodyAlpha(effectiveProgress())
                    },
                    adOverlayAlphaProvider = {
                        if (params.isLandscape) {
                            1f
                        } else {
                            ((effectiveProgress() - 0.15f) / 0.35f).coerceIn(0f, 1f)
                        }
                    },
                    onStageTap = {
                        if (params.isLocked) {
                            showUnlockPill = !showUnlockPill
                            if (showUnlockPill) unlockPillSeq += 1
                        } else {
                            showHud = !showHud
                        }
                    },
                    onLockScreen = {
                        isLocked = true
                        showHud = false
                        showUnlockPill = true
                        unlockPillSeq += 1
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onUnlockScreen = {
                        isLocked = false
                        showUnlockPill = false
                        showHud = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onCycleAspectMode = { applyAspectMode(params.aspectMode.next()) },
                    onPinchZoom = { zoomToFill ->
                        val target = if (zoomToFill) VideoAspectRatioMode.Fill else VideoAspectRatioMode.Fit
                        if (params.aspectMode != target) {
                            applyAspectMode(target)
                        }
                    },
                    onBack = if (params.isLandscape) onExitFullscreen else onCollapse,
                    onSheetDragDelta = { dragY ->
                        dragHapticArmed = true
                        dragState.dispatchRawDelta(dragY)
                    },
                    onSheetDragEnd = settleFromDrag,
                    onRetry = onRetryStream,
                    onReloadLiveEdge = onReloadLiveEdge,
                    onSeekTo = onSeekTo,
                    onSeekBy = onSeekBy,
                    onReplay = onReplay,
                    onScrubbingChanged = { scrubbing -> isScrubbingSeekBar = scrubbing },
                    onTogglePlayPause = onTogglePlayPause,
                    onToggleMute = onToggleMute,
                    onOpenQuality = { showQualitySheet = true },
                    onOpenSpeed = { showSpeedSheet = true },
                    onOpenSleepTimer = { showSleepTimerSheet = true },
                    onShare = { shareMediaLink(context, params.state) },
                    onOpenExternalBrowser = { openExternalMediaBrowser(context, params.state.externalUrl) },
                    onToggleFullscreen = onToggleFullscreen,
                    onEnterPip = onEnterPip,
                    onToggleSideChat = onToggleSideChat,
                    onPetAdCat = onPetAdCat,
                    onCycleAdAudioMode = onCycleAdAudioMode,
                    onDismissAdOverlay = onDismissAdOverlay,
                    modifier = params.modifier,
                )
            }
        }
    }

    if (isInPipMode) {
        persistentVideoStage(
            VideoStageSlotParams(
                state = state,
                isLandscape = false,
                isPipMode = true,
                showHud = false,
                allowAdOverlay = true,
                isLocked = false,
                showUnlockPill = false,
                aspectMode = VideoAspectRatioMode.Fit,
                aspectToastLabel = null,
                gesturesEnabled = false,
                modifier = Modifier.fillMaxSize(),
            ),
        )
        return
    }

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(NitroColors.CanvasBlack)
                .displayCutoutPadding(),
        ) {
            persistentVideoStage(
                VideoStageSlotParams(
                    state = state,
                    isLandscape = true,
                    isPipMode = false,
                    showHud = showHud,
                    allowAdOverlay = true,
                    isLocked = isLocked,
                    showUnlockPill = showUnlockPill,
                    aspectMode = aspectMode,
                    aspectToastLabel = aspectToastLabel,
                    gesturesEnabled = true,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ),
            )
            if (state.contentKind == PlaybackContentKind.Live && state.showSideChatInLandscape) {
                VerticalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
                ChatPanel(
                    messages = state.messages,
                    connectionState = state.chatState,
                    roomState = state.roomState,
                    chatSettings = state.chatSettings,
                    canSend = state.canSendChat,
                    composerText = state.composerText,
                    chatError = state.chatError,
                    onComposerTextChange = onComposerTextChange,
                    onSend = onSendChat,
                    onOpenLogin = onOpenLogin,
                    onSelectFontSize = onSelectChatFontSize,
                    onToggleTimestamps = onToggleChatTimestamps,
                    onToggleAnimateEmotes = onToggleChatAnimateEmotes,
                    modifier = Modifier.width(300.dp).fillMaxHeight(),
                )
            }
        }
    } else {
        val statusBarTopPx = with(density) {
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx()
        }
        val navBarBottomPx = with(density) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx()
        }
        val pillHeightPx = with(density) { FloatingPillHeight.toPx() }
        val pillBottomMarginPx = with(density) { FloatingPillBottomMargin.toPx() }
        val miniGapPx = with(density) { MiniPlayerFloatingGap.toPx() }
        val miniHorizontalInsetPx = with(density) { MiniPlayerFloatingHorizontalInset.toPx() }
        val miniBarHeightPx = with(density) { MiniPlayerOverlayHeight.toPx() }
        val miniThumbWidthPx = with(density) { MiniPlayerThumbWidth.toPx() }
        val miniThumbStartInsideBarPx = with(density) { MiniPlayerThumbStartPad.toPx() }
        val miniThumbScreenStartPx = miniHorizontalInsetPx + miniThumbStartInsideBarPx
        val miniThumbTopPadPx = with(density) { MiniPlayerThumbTopPad.toPx() }
        val effectiveBottomBarPx = if (bottomBarHeightPx > 0f) {
            bottomBarHeightPx
        } else {
            navBarBottomPx + pillBottomMarginPx + pillHeightPx
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fullWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val fullHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val fullVideoHeightPx = fullWidthPx * 9f / 16f
            val miniBarTopY = (fullHeightPx - effectiveBottomBarPx - miniGapPx - miniBarHeightPx)
                .coerceAtLeast(statusBarTopPx)
            val computedMaxCollapse = (miniBarTopY - statusBarTopPx).coerceAtLeast(1f)

            LaunchedEffect(computedMaxCollapse) {
                onUpdateMaxCollapseOffset(computedMaxCollapse)
                dragState.updateAnchors(
                    DraggableAnchors {
                        PlayerSheetAnchor.Expanded at 0f
                        PlayerSheetAnchor.Collapsed at computedMaxCollapse
                    },
                )
                if (!dragState.isAnimationRunning) {
                    dragState.snapTo(dragState.settledValue)
                }
            }

            // 1. Full-screen Player backdrop + StreamMetaStrip + ChatPanel (mounted only when Expanded or dragging)
            // Backdrop stays opaque until body text has already faded out (p = 0.72f) to prevent ghosted text over feed.
            if (isBodyMounted) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset {
                            val p = effectiveProgress()
                            IntOffset(0, ((1f - p) * computedMaxCollapse).roundToInt())
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = effectiveProgress()
                                alpha = ((p - 0.50f) / 0.25f).coerceIn(0f, 1f)
                            }
                            .background(NitroColors.Background),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = playerBodyAlpha(effectiveProgress())
                            }
                            .statusBarsPadding(),
                    ) {
                        // Reserve exact 16:9 space occupied by the persistent GPU-transformed VideoStage above.
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f),
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .anchoredDraggable(
                                    state = dragState,
                                    orientation = Orientation.Vertical,
                                    enabled = !isLocked,
                                    flingBehavior = flingBehavior,
                                ),
                        ) {
                            StreamMetaStrip(
                                channelLogin = state.channelLogin,
                                displayName = state.displayName,
                                avatarUrl = avatarUrl,
                                isPartner = isPartner,
                                title = if (state.contentKind == PlaybackContentKind.Live) state.title else "",
                                viewerCount = if (state.contentKind == PlaybackContentKind.Live) state.viewerCount else 0L,
                                isFollowing = isFollowing,
                                onToggleFollow = onToggleFollow,
                                onOpenChannelProfile = onOpenChannelProfile,
                            )
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)

                        if (state.contentKind == PlaybackContentKind.Live) {
                            ChatPanel(
                                messages = state.messages,
                                connectionState = state.chatState,
                                roomState = state.roomState,
                                chatSettings = state.chatSettings,
                                canSend = state.canSendChat,
                                composerText = state.composerText,
                                chatError = state.chatError,
                                onComposerTextChange = onComposerTextChange,
                                onSend = onSendChat,
                                onOpenLogin = onOpenLogin,
                                onSelectFontSize = onSelectChatFontSize,
                                onToggleTimestamps = onToggleChatTimestamps,
                                onToggleAnimateEmotes = onToggleChatAnimateEmotes,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        } else {
                            VodClipDetailsPanel(
                                state = state,
                                onShare = { shareMediaLink(context, state) },
                                onOpenInBrowser = { openExternalMediaBrowser(context, state.externalUrl) },
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 2. Floating smoked-glass MiniPlayerBar chrome: glides smoothly down when the floating pill auto-hides,
            //    while anchoredDraggable coordinates stay rock-solid across upward expand drags; text row shifts right
            //    ahead of the shrinking video edge for zero overlap.
            val minScale = (miniThumbWidthPx / fullWidthPx).coerceIn(0.15f, 1f)
            val collapsedVideoTopY = miniBarTopY + miniThumbTopPadPx
            val collapsedVideoHeightRatio = (with(density) { MiniPlayerThumbHeight.toPx() } / fullVideoHeightPx)
                .coerceIn(0.15f, 1f)
            val targetMinScale = (minScale + collapsedVideoHeightRatio) / 2f
            val miniBarShape = RoundedCornerShape(MiniPlayerCardCornerRadius)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MiniPlayerFloatingHorizontalInset)
                    .height(MiniPlayerOverlayHeight)
                    .offset {
                        val p = effectiveProgress()
                        val dropPx = miniPlayerDropOffsetPx(
                            playerProgress = p,
                            chromeHiddenFraction = bottomChromeHiddenFractionProvider(),
                            pillHeightPx = pillHeightPx,
                            gapPx = miniGapPx,
                        )
                        IntOffset(0, (miniBarTopY + dropPx).roundToInt())
                    }
                    .graphicsLayer {
                        val p = effectiveProgress()
                        alpha = miniPlayerControlsAlpha(p)
                    }
                    .nitroGlassSurface(
                        shape = miniBarShape,
                        isAmoled = NitroColors.isAmoled,
                        reduceMotion = reduceMotion,
                        highContrastOverlay = true,
                    )
                    .anchoredDraggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        enabled = isMiniBarDragEnabled && !isLocked,
                        flingBehavior = flingBehavior,
                    )
                    .then(
                        if (isMiniBarDragEnabled) {
                            Modifier.clickable {
                                onMiniPlayerInteract()
                                onExpand()
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = MiniPlayerThumbStartPad + MiniPlayerThumbWidth + 10.dp,
                            end = 4.dp,
                        )
                        .graphicsLayer {
                            val p = effectiveProgress()
                            val currentScale = targetMinScale + (1f - targetMinScale) * p
                            val videoRightX = miniThumbScreenStartPx * (1f - p) + fullWidthPx * currentScale
                            val thumbDockedRightX = miniThumbScreenStartPx + miniThumbWidthPx
                            translationX = (videoRightX - thumbDockedRightX).coerceAtLeast(0f)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (state.contentKind == PlaybackContentKind.Live) {
                                LiveDot(size = 5.dp)
                            }
                            Text(
                                text = state.displayName.ifBlank { state.channelLogin },
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (state.contentKind != PlaybackContentKind.Live) {
                                Text(
                                    text = if (state.contentKind == PlaybackContentKind.Vod) "· Video" else "· Clip",
                                    color = NitroColors.TwitchPurpleActive,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            } else if (state.activeAdBreak != null) {
                                Text(
                                    text = "· Ad break",
                                    color = NitroColors.TwitchPurpleActive,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (state.title.isNotBlank()) {
                            Text(
                                text = state.title,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = NitroColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = {
                        onMiniPlayerInteract()
                        if (state.playback.isPlaybackEnded) {
                            onReplay()
                        } else {
                            onTogglePlayPause()
                        }
                    }) {
                        Icon(
                            imageVector = when {
                                state.playback.isPlaybackEnded -> Icons.Rounded.Replay
                                state.playback.isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = when {
                                state.playback.isPlaybackEnded -> "Replay"
                                state.playback.isPlaying -> "Pause"
                                else -> "Play"
                            },
                            tint = NitroColors.TextPrimary,
                        )
                    }
                    IconButton(onClick = {
                        onMiniPlayerInteract()
                        onCloseStream()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Stop stream",
                            tint = NitroColors.TextSecondary,
                        )
                    }
                }
            }

            // 3. Single persistent VideoStage: GPU scale + translation + rounded corner clip (0 recomposition/frame)

            persistentVideoStage(
                VideoStageSlotParams(
                    state = state,
                    isLandscape = false,
                    isPipMode = false,
                    showHud = showHud && isExpandedSettled,
                    allowAdOverlay = isBodyMounted,
                    isLocked = isLocked,
                    showUnlockPill = showUnlockPill && isExpandedSettled,
                    aspectMode = aspectMode,
                    aspectToastLabel = aspectToastLabel,
                    gesturesEnabled = isExpandedSettled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .graphicsLayer {
                            val p = effectiveProgress()
                            val dropPx = miniPlayerDropOffsetPx(
                                playerProgress = p,
                                chromeHiddenFraction = bottomChromeHiddenFractionProvider(),
                                pillHeightPx = pillHeightPx,
                                gapPx = miniGapPx,
                            )
                            val s = targetMinScale + (1f - targetMinScale) * p
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = s
                            scaleY = s
                            translationX = miniThumbScreenStartPx * (1f - p)
                            translationY = collapsedVideoTopY + (statusBarTopPx - collapsedVideoTopY) * p + dropPx
                            val cornerDp = playerCornerRadiusDp(p)
                            if (cornerDp > 0.05f) {
                                shape = RoundedCornerShape((cornerDp / s).dp)
                                clip = true
                            } else {
                                clip = false
                            }
                        },
                ),
            )
        }
    }

    if (showQualitySheet) {
        QualityBottomSheet(
            qualities = state.qualities,
            activeQualityId = state.playback.activeQualityId,
            onSelect = {
                onSelectQuality(it)
                showQualitySheet = false
            },
            onDismiss = { showQualitySheet = false },
        )
    }

    if (showSpeedSheet) {
        PlaybackSpeedBottomSheet(
            activeSpeed = state.playback.playbackSpeed,
            onSelect = { speed ->
                onSelectPlaybackSpeed(speed)
                showSpeedSheet = false
            },
            onDismiss = { showSpeedSheet = false },
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerBottomSheet(
            deadlineElapsedMs = state.sleepTimerDeadlineMs,
            activePresetMinutes = state.sleepTimerPresetMinutes,
            onSelectMinutes = { mins ->
                onSelectSleepTimerMinutes(mins)
                showSleepTimerSheet = false
            },
            onDismiss = { showSleepTimerSheet = false },
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
fun Media3VideoSurface(
    playerEngine: VideoPlayerEngine,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val playback by playerEngine.state.collectAsStateWithLifecycle()
    val player = remember(playerEngine, playback.playerGeneration) {
        playerEngine.media3Player()
    }
    if (player != null) {
        ContentFrame(
            player = player,
            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            keepContentOnReset = false,
            contentScale = contentScale,
            modifier = modifier,
        )
    }
}

@Composable
private fun VideoStage(
    state: PlayerScreenUiState,
    playerEngine: VideoPlayerEngine,
    isLandscape: Boolean,
    showHud: Boolean,
    allowAdOverlay: Boolean,
    isLocked: Boolean,
    showUnlockPill: Boolean,
    aspectMode: VideoAspectRatioMode,
    aspectToastLabel: String?,
    gesturesEnabled: Boolean = true,
    hudAlphaProvider: () -> Float = { 1f },
    adOverlayAlphaProvider: () -> Float = { 1f },
    onStageTap: () -> Unit,
    onLockScreen: () -> Unit,
    onUnlockScreen: () -> Unit,
    onCycleAspectMode: () -> Unit,
    onPinchZoom: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSheetDragDelta: (Float) -> Unit,
    onSheetDragEnd: (Float) -> Unit,
    onRetry: () -> Unit,
    onReloadLiveEdge: () -> Boolean,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onReplay: () -> Unit,
    onScrubbingChanged: (Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onShare: () -> Unit,
    onOpenExternalBrowser: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleSideChat: () -> Unit,
    onPetAdCat: () -> Unit,
    onCycleAdAudioMode: () -> Unit,
    onDismissAdOverlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    val latestStageSize by rememberUpdatedState(stageSize)
    val latestIsLocked by rememberUpdatedState(isLocked)
    val latestIsLandscape by rememberUpdatedState(isLandscape)
    val latestGesturesEnabled by rememberUpdatedState(gesturesEnabled)
    val latestContentKind by rememberUpdatedState(state.contentKind)
    val latestOnStageTap by rememberUpdatedState(onStageTap)
    val latestOnSeekBy by rememberUpdatedState(onSeekBy)
    val latestOnPinchZoom by rememberUpdatedState(onPinchZoom)
    val latestOnSheetDragDelta by rememberUpdatedState(onSheetDragDelta)
    val latestOnSheetDragEnd by rememberUpdatedState(onSheetDragEnd)

    var gestureOverlay by remember { mutableStateOf<GestureOverlayKind?>(null) }
    var gesturePercent by remember { mutableFloatStateOf(0.5f) }
    var isDraggingOsd by remember { mutableStateOf(false) }
    var osdTriggerSeq by remember { mutableIntStateOf(0) }

    var doubleTapSeekSide by remember { mutableIntStateOf(0) } // -1 = left (-10s), +1 = right (+10s)
    var doubleTapSeekSeq by remember { mutableIntStateOf(0) }
    var pendingSingleTapJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lastTapMs by remember { mutableStateOf(0L) }
    var lastTapSide by remember { mutableIntStateOf(0) }

    var liveSyncStatus by remember { mutableStateOf<String?>(null) }
    var liveSyncSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(doubleTapSeekSeq) {
        if (doubleTapSeekSeq == 0) return@LaunchedEffect
        delay(650L)
        doubleTapSeekSide = 0
    }

    LaunchedEffect(isDraggingOsd, osdTriggerSeq) {
        if (!isDraggingOsd && gestureOverlay != null) {
            delay(600L)
            gestureOverlay = null
        }
    }

    LaunchedEffect(liveSyncSeq) {
        if (liveSyncSeq == 0) return@LaunchedEffect
        liveSyncStatus = "Syncing..."
        delay(350L)
        var waitedMs = 350L
        while (state.playback.isBuffering && waitedMs < 950L) {
            delay(100L)
            waitedMs += 100L
        }
        liveSyncStatus = "Synced"
        delay(750L)
        liveSyncStatus = null
    }

    val deadzonePx = with(density) { 28.dp.toPx() }

    Box(
        modifier = modifier
            .background(NitroColors.CanvasBlack)
            .onSizeChanged { stageSize = it }
            .pointerInput(deadzonePx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestGesturesEnabled) return@awaitEachGesture
                    val currentSize = latestStageSize
                    val locked = latestIsLocked
                    val landscape = latestIsLandscape
                    val touchSlop = viewConfiguration.touchSlop

                    val inDeadzone = down.position.x < deadzonePx ||
                        down.position.x > (currentSize.width - deadzonePx) ||
                        down.position.y < deadzonePx ||
                        down.position.y > (currentSize.height - deadzonePx)

                    var activeMode = ActiveStageGesture.None
                    var movedBeyondSlop = false
                    var accum = 0.5f
                    var pinchZoom = 1f
                    var pinchCommitted = false
                    var minimizeTotalY = 0f
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedChanges = event.changes.filter { it.pressed }
                            if (pressedChanges.isEmpty()) {
                                if (activeMode == ActiveStageGesture.None && !movedBeyondSlop) {
                                    val upChange = event.changes.firstOrNull()
                                    if (upChange == null || !upChange.isConsumed) {
                                        val isSeekable = latestContentKind != PlaybackContentKind.Live
                                        val width = currentSize.width.coerceAtLeast(1).toFloat()
                                        val xRatio = down.position.x / width
                                        val side = when {
                                            !isSeekable || locked || inDeadzone -> 0
                                            xRatio <= 0.35f -> -1
                                            xRatio >= 0.65f -> 1
                                            else -> 0
                                        }
                                        val now = SystemClock.uptimeMillis()
                                        if (side != 0 && side == lastTapSide && (now - lastTapMs) <= 260L) {
                                            pendingSingleTapJob?.cancel()
                                            pendingSingleTapJob = null
                                            lastTapMs = 0L
                                            lastTapSide = 0
                                            doubleTapSeekSide = side
                                            doubleTapSeekSeq += 1
                                            latestOnSeekBy(if (side < 0) -10_000L else 10_000L)
                                        } else if (side != 0) {
                                            lastTapMs = now
                                            lastTapSide = side
                                            pendingSingleTapJob?.cancel()
                                            pendingSingleTapJob = scope.launch {
                                                delay(230L)
                                                lastTapSide = 0
                                                latestOnStageTap()
                                            }
                                        } else {
                                            pendingSingleTapJob?.cancel()
                                            pendingSingleTapJob = null
                                            lastTapSide = 0
                                            latestOnStageTap()
                                        }
                                    }
                                } else if (activeMode == ActiveStageGesture.Minimize) {
                                    val vy = velocityTracker.calculateVelocity().y
                                    latestOnSheetDragEnd(vy)
                                }
                                break
                            }

                            if (locked) {
                                val primary = pressedChanges.first()
                                if (
                                    abs(primary.position.x - down.position.x) > touchSlop ||
                                    abs(primary.position.y - down.position.y) > touchSlop
                                ) {
                                    movedBeyondSlop = true
                                }
                                continue
                            }

                            if (pressedChanges.size >= 2) {
                                if (activeMode == ActiveStageGesture.Minimize) {
                                    latestOnSheetDragEnd(0f)
                                }
                                if (activeMode != ActiveStageGesture.Pinch) {
                                    activeMode = ActiveStageGesture.Pinch
                                    movedBeyondSlop = true
                                    isDraggingOsd = false
                                    pinchZoom = 1f
                                    pinchCommitted = false
                                }
                                val zoomChange = event.calculateZoom()
                                if (zoomChange != 1f) {
                                    pinchZoom *= zoomChange
                                    pressedChanges.forEach { it.consume() }
                                    if (!pinchCommitted) {
                                        if (pinchZoom >= 1.12f) {
                                            pinchCommitted = true
                                            latestOnPinchZoom(true)
                                        } else if (pinchZoom <= 0.88f) {
                                            pinchCommitted = true
                                            latestOnPinchZoom(false)
                                        }
                                    }
                                }
                                continue
                            }

                            if (activeMode == ActiveStageGesture.Pinch) {
                                continue
                            }

                            val change = pressedChanges.first()
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y

                            if (activeMode == ActiveStageGesture.None) {
                                if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                                    movedBeyondSlop = true
                                    if (inDeadzone || abs(dx) > abs(dy)) {
                                        activeMode = ActiveStageGesture.Ignored
                                    } else {
                                        val width = currentSize.width.coerceAtLeast(1).toFloat()
                                        val xRatio = down.position.x / width
                                        activeMode = when {
                                            xRatio <= 0.35f -> {
                                                val act = context as? Activity
                                                val curWin = act?.window?.attributes?.screenBrightness ?: -1f
                                                accum = if (curWin >= 0f) {
                                                    curWin.coerceIn(0.05f, 1.0f)
                                                } else {
                                                    readSystemBrightnessNormalized(context)
                                                }
                                                gestureOverlay = GestureOverlayKind.Brightness
                                                gesturePercent = accum
                                                isDraggingOsd = true
                                                osdTriggerSeq += 1
                                                ActiveStageGesture.Brightness
                                            }
                                            xRatio >= 0.65f -> {
                                                val maxVol = audioManager
                                                    .getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                                    .coerceAtLeast(1)
                                                val curVol = audioManager
                                                    .getStreamVolume(AudioManager.STREAM_MUSIC)
                                                accum = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
                                                gestureOverlay = GestureOverlayKind.Volume
                                                gesturePercent = accum
                                                isDraggingOsd = true
                                                osdTriggerSeq += 1
                                                ActiveStageGesture.Volume
                                            }
                                            !landscape && dy > 0f -> {
                                                ActiveStageGesture.Minimize
                                            }
                                            else -> ActiveStageGesture.Ignored
                                        }
                                    }
                                }
                            }

                            when (activeMode) {
                                ActiveStageGesture.Brightness -> {
                                    val height = currentSize.height.coerceAtLeast(1).toFloat()
                                    val dragY = change.position.y - change.previousPosition.y
                                    val delta = -dragY / (height * 0.85f)
                                    accum = (accum + delta).coerceIn(0.05f, 1.0f)
                                    gesturePercent = accum
                                    osdTriggerSeq += 1
                                    val act = context as? Activity
                                    if (act != null) {
                                        val lp = act.window.attributes
                                        lp.screenBrightness = accum
                                        act.window.attributes = lp
                                    }
                                    change.consume()
                                }
                                ActiveStageGesture.Volume -> {
                                    val height = currentSize.height.coerceAtLeast(1).toFloat()
                                    val dragY = change.position.y - change.previousPosition.y
                                    val delta = -dragY / (height * 0.85f)
                                    accum = (accum + delta).coerceIn(0f, 1f)
                                    val maxVol = audioManager
                                        .getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                        .coerceAtLeast(1)
                                    val target = (accum * maxVol).roundToInt().coerceIn(0, maxVol)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                                    gesturePercent = target.toFloat() / maxVol.toFloat()
                                    osdTriggerSeq += 1
                                    change.consume()
                                }
                                ActiveStageGesture.Minimize -> {
                                    val dragY = change.position.y - change.previousPosition.y
                                    minimizeTotalY += dragY
                                    velocityTracker.addPosition(
                                        change.uptimeMillis,
                                        Offset(change.position.x, down.position.y + minimizeTotalY),
                                    )
                                    latestOnSheetDragDelta(dragY)
                                    change.consume()
                                }
                                ActiveStageGesture.None,
                                ActiveStageGesture.Pinch,
                                ActiveStageGesture.Ignored,
                                -> Unit
                            }
                        }
                    } finally {
                        if (isDraggingOsd) {
                            isDraggingOsd = false
                            osdTriggerSeq += 1
                        }
                    }
                }
            },
    ) {
        val errorText = state.resolveError ?: state.playback.errorMessage
        val activeLiveAd = if (state.contentKind == PlaybackContentKind.Live && allowAdOverlay && errorText == null) {
            state.activeAdBreak
        } else {
            null
        }
        val isAdOverlayShown = activeLiveAd != null && !state.isAdOverlayDismissed
        val isHudVisible = !isLocked && showHud && errorText == null && !isAdOverlayShown
        val startedAtEpochMs = remember(state.startedAt) { parseStartedAtEpochMs(state.startedAt) }
        var uptimeText by remember(startedAtEpochMs) {
            mutableStateOf(formatLiveUptime(startedAtEpochMs))
        }
        var sleepBadgeText by remember(state.sleepTimerDeadlineMs) {
            mutableStateOf(
                state.sleepTimerDeadlineMs?.let { deadline ->
                    formatSleepTimerBadgeMinutes((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                },
            )
        }

        // Tick uptime 1s loop ONLY while HUD is visible; stops completely when HUD hides.
        LaunchedEffect(isHudVisible, startedAtEpochMs) {
            if (!isHudVisible || startedAtEpochMs == null) return@LaunchedEffect
            while (true) {
                uptimeText = formatLiveUptime(startedAtEpochMs)
                delay(1_000L)
            }
        }

        // Keep Sleep Timer badge fresh ONLY while HUD is visible and timer is active.
        LaunchedEffect(isHudVisible, state.sleepTimerDeadlineMs) {
            val deadline = state.sleepTimerDeadlineMs
            if (!isHudVisible || deadline == null) {
                if (deadline == null) sleepBadgeText = null
                return@LaunchedEffect
            }
            while (true) {
                val rem = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                sleepBadgeText = formatSleepTimerBadgeMinutes(rem)
                delay(15_000L)
            }
        }
        if (state.playback.isAudioOnly) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NitroColors.CanvasBlack),
                contentAlignment = Alignment.Center,
            ) {
                if (errorText == null && !state.isResolvingStream && !state.playback.isBuffering) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = NitroColors.TextMuted,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "Audio only",
                            style = MaterialTheme.typography.labelMedium,
                            color = NitroColors.TextSecondary,
                        )
                    }
                }
            }
        } else {
            val contentScale = when (aspectMode) {
                VideoAspectRatioMode.Fit -> ContentScale.Fit
                VideoAspectRatioMode.Fill -> ContentScale.Crop
                VideoAspectRatioMode.Stretch -> ContentScale.FillBounds
            }
            Media3VideoSurface(
                playerEngine = playerEngine,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (errorText != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .background(NitroColors.HudScrim, RoundedCornerShape(10.dp))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = NitroColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!state.isSubscriberOnlyError) {
                        TextButton(onClick = onRetry) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = NitroColors.TextPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", color = NitroColors.TextPrimary)
                        }
                    }
                    if (state.contentKind != PlaybackContentKind.Live &&
                        isSafeExternalHttpsUrl(state.externalUrl)
                    ) {
                        TextButton(onClick = onOpenExternalBrowser) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = NitroColors.TwitchPurpleActive,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open in browser", color = NitroColors.TwitchPurpleActive)
                        }
                    }
                }
            }
        } else if (state.isResolvingStream || state.playback.isBuffering) {
            CircularProgressIndicator(
                color = NitroColors.TextPrimary,
                strokeWidth = 2.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(28.dp),
            )
        }

        // Double-tap left/right seek feedback pill (-10s / +10s)
        if (doubleTapSeekSide != 0 && gestureOverlay == null) {
            Row(
                modifier = Modifier
                    .align(if (doubleTapSeekSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 28.dp)
                    .background(NitroColors.HudSurface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (doubleTapSeekSide < 0) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (doubleTapSeekSide < 0) "-10s" else "+10s",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        }

        // Gesture brightness / volume indicator
        if (gestureOverlay != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(NitroColors.HudSurface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (gestureOverlay == GestureOverlayKind.Brightness) {
                        Icons.Rounded.Brightness6
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "${(gesturePercent * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        } else if (aspectToastLabel != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(NitroColors.HudSurface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = aspectToastLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        }

        // Interactive cozy cat overlay during Live SSAI commercial breaks (Expanded/Landscape only)
        if (activeLiveAd != null && !state.isAdOverlayDismissed) {
            CuteAdBreakOverlay(
                adBreak = activeLiveAd,
                remainingMs = state.adRemainingMs,
                progress = state.adProgress,
                adAudioMode = state.adAudioMode,
                petCount = state.adPetCount,
                isLocked = isLocked,
                isPipMode = false,
                onPetCat = onPetAdCat,
                onCycleAudioMode = onCycleAdAudioMode,
                onDismissAdOverlay = onDismissAdOverlay,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = adOverlayAlphaProvider() },
            )
        }

        // Minimalist bottom-center Unlock pill when Screen Lock is active
        AnimatedVisibility(
            visible = isLocked && showUnlockPill,
            enter = fadeIn(tween(NitroMotion.HudEnterMs, easing = NitroMotion.EaseOut)),
            exit = fadeOut(tween(NitroMotion.HudExitMs, easing = NitroMotion.EaseOut)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(NitroColors.HudSurface)
                    .border(0.5.dp, NitroColors.HairlineStrong, RoundedCornerShape(20.dp))
                    .clickable(onClick = onUnlockScreen)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Unlock",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Official Twitch-styled translucent HUD overlay (ONLY when tapped, fades fast during drag)
        AnimatedVisibility(
            visible = isHudVisible,
            enter = fadeIn(tween(NitroMotion.HudEnterMs, easing = NitroMotion.EaseOut)),
            exit = fadeOut(tween(NitroMotion.HudExitMs, easing = NitroMotion.EaseOut)),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = hudAlphaProvider() },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NitroColors.HudScrim),
            ) {
                // Top HUD row: Collapse/Back (left) | Share + Sleep Timer + PiP + SideChat + Quality (right)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(42.dp)) {
                        Icon(
                            imageVector = if (isLandscape) {
                                Icons.AutoMirrored.Rounded.ArrowBack
                            } else {
                                Icons.Rounded.KeyboardArrowDown
                            },
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(if (isLandscape) 24.dp else 28.dp),
                        )
                    }
                    IconButton(onClick = onLockScreen, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.LockOpen,
                            contentDescription = "Lock screen",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    if (isLandscape) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (state.contentKind == PlaybackContentKind.Live) {
                                LiveDot(size = 6.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(NitroColors.PillScrim)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = if (state.contentKind == PlaybackContentKind.Vod) "VOD" else "CLIP",
                                        color = NitroColors.TwitchPurpleActive,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Text(
                                text = state.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = "Share stream",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    val sleepActive = state.sleepTimerDeadlineMs != null
                    if (sleepActive && sleepBadgeText != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(NitroColors.PillScrim)
                                .clickable(onClick = onOpenSleepTimer)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Bedtime,
                                contentDescription = "Sleep timer",
                                tint = NitroColors.TwitchPurpleActive,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = sleepBadgeText.orEmpty(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = NitroColors.TwitchPurpleActive,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                maxLines = 1,
                            )
                        }
                    } else {
                        IconButton(onClick = onOpenSleepTimer, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Bedtime,
                                contentDescription = "Sleep timer",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(onClick = onEnterPip, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Picture in Picture",
                            tint = Color.White,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    if (isLandscape && state.contentKind == PlaybackContentKind.Live) {
                        IconButton(onClick = onToggleSideChat, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = "Toggle chat",
                                tint = if (state.showSideChatInLandscape) Color.White else NitroColors.TextMuted,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                    IconButton(onClick = onOpenQuality, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Stream quality",
                            tint = Color.White,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

                // Center transport controls: Live -> Play/Pause; VOD/Clip -> -10s / Play-Pause (or Replay) / +10s
                if (!state.isResolvingStream && !state.playback.isBuffering && gestureOverlay == null) {
                    if (state.contentKind == PlaybackContentKind.Live) {
                        IconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(56.dp),
                        ) {
                            Icon(
                                imageVector = if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.playback.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    } else if (state.playback.isPlaybackEnded) {
                        IconButton(
                            onClick = onReplay,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(NitroColors.HudSurface),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = "Replay",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(26.dp),
                        ) {
                            IconButton(
                                onClick = { onSeekBy(-10_000L) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay10,
                                    contentDescription = "Rewind 10 seconds",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            IconButton(
                                onClick = onTogglePlayPause,
                                modifier = Modifier.size(56.dp),
                            ) {
                                Icon(
                                    imageVector = if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (state.playback.isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                            IconButton(
                                onClick = { onSeekBy(10_000L) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forward10,
                                    contentDescription = "Forward 10 seconds",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    }
                }

                // Bottom HUD area
                if (state.contentKind == PlaybackContentKind.Live) {
                    // Live bottom row: Unified Live + Viewers + Uptime pill (left) | Quality + Mute + Fullscreen (right)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(NitroColors.PillScrim)
                                    .clickable {
                                        if (onReloadLiveEdge()) {
                                            liveSyncSeq += 1
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                LiveDot(size = 6.dp)
                                Text(
                                    text = liveSyncStatus ?: "LIVE",
                                    color = if (liveSyncStatus != null) NitroColors.TwitchPurpleActive else Color.White,
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                                if (liveSyncStatus == null) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Catch up to live",
                                        tint = NitroColors.TextSecondary,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                                if (state.viewerCount > 0L) {
                                    Text(
                                        text = "·",
                                        color = NitroColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                    )
                                    Text(
                                        text = formatViewerCount(state.viewerCount),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                                val uptime = uptimeText
                                if (!uptime.isNullOrEmpty()) {
                                    Text(
                                        text = "·",
                                        color = NitroColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                    )
                                    Text(
                                        text = uptime,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        val activeLabel = state.qualities
                            .firstOrNull { it.id == state.playback.activeQualityId }
                            ?.label ?: "Auto"
                        Text(
                            text = activeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .clickable(onClick = onOpenQuality)
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                        )
                        if (isLandscape) {
                            IconButton(onClick = onCycleAspectMode, modifier = Modifier.size(40.dp)) {
                                Icon(
                                    imageVector = Icons.Outlined.AspectRatio,
                                    contentDescription = "Aspect ratio (${aspectMode.label})",
                                    tint = if (aspectMode != VideoAspectRatioMode.Fit) {
                                        NitroColors.TwitchPurpleActive
                                    } else {
                                        Color.White
                                    },
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                        IconButton(onClick = onToggleMute, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = if (state.playback.isMuted) {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = if (state.playback.isMuted) "Unmute" else "Mute",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isLandscape) "Exit fullscreen" else "Fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                } else {
                    // VOD / Clip bottom area: Interactive seekbar + timecode / speed / quality / mute / fullscreen
                    var dragFraction by remember { mutableStateOf<Float?>(null) }
                    val durationMs = state.playback.durationMs.coerceAtLeast(0L)
                    val displayPosMs = if (dragFraction != null && durationMs > 0L) {
                        (dragFraction!! * durationMs).toLong().coerceIn(0L, durationMs)
                    } else {
                        state.playback.positionMs.coerceAtLeast(0L)
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 6.dp, bottom = 4.dp),
                    ) {
                        VodClipSeekBar(
                            positionMs = displayPosMs,
                            bufferedMs = state.playback.bufferedPositionMs,
                            durationMs = durationMs,
                            onScrubFractionChange = { frac ->
                                dragFraction = frac
                                onScrubbingChanged(frac != null)
                            },
                            onCommitSeek = { targetMs ->
                                dragFraction = null
                                onScrubbingChanged(false)
                                onSeekTo(targetMs)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${formatMediaDuration(displayPosMs / 1_000L)} / ${formatMediaDuration(durationMs / 1_000L)}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                            )

                            val speedLabel = formatPlaybackSpeedLabel(state.playback.playbackSpeed)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(
                                        if (state.playback.playbackSpeed != 1.0f) {
                                            NitroColors.TwitchPurplePrimary.copy(alpha = 0.85f)
                                        } else {
                                            NitroColors.PillScrim
                                        },
                                    )
                                    .clickable(onClick = onOpenSpeed)
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = speedLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                )
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            val activeLabel = state.qualities
                                .firstOrNull { it.id == state.playback.activeQualityId }
                                ?.label ?: "Auto"
                            Text(
                                text = activeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .clickable(onClick = onOpenQuality)
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                            )
                            if (isLandscape) {
                                IconButton(onClick = onCycleAspectMode, modifier = Modifier.size(38.dp)) {
                                    Icon(
                                        imageVector = Icons.Outlined.AspectRatio,
                                        contentDescription = "Aspect ratio (${aspectMode.label})",
                                        tint = if (aspectMode != VideoAspectRatioMode.Fit) {
                                            NitroColors.TwitchPurpleActive
                                        } else {
                                            Color.White
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            IconButton(onClick = onToggleMute, modifier = Modifier.size(38.dp)) {
                                Icon(
                                    imageVector = if (state.playback.isMuted) {
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    },
                                    contentDescription = if (state.playback.isMuted) "Unmute" else "Mute",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(38.dp)) {
                                Icon(
                                    imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = if (isLandscape) "Exit fullscreen" else "Fullscreen",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamMetaStrip(
    channelLogin: String,
    displayName: String,
    avatarUrl: String,
    isPartner: Boolean,
    title: String,
    viewerCount: Long,
    isFollowing: Boolean,
    onToggleFollow: (() -> Unit)?,
    onOpenChannelProfile: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NitroColors.Background)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenChannelProfile),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelAvatar(
                displayName = displayName,
                avatarUrl = avatarUrl,
                size = 40.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = formatChannelDisplayName(displayName, channelLogin),
                        color = NitroColors.TextPrimary,
                        fontSize = 15.5.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isPartner) {
                        VerifiedPartnerBadge(size = 15.dp)
                    }
                    if (viewerCount > 0L) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            LiveDot(size = 6.dp)
                            Text(
                                text = formatViewerCount(viewerCount),
                                color = NitroColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                if (title.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = title,
                        color = NitroColors.TextSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (onToggleFollow != null) {
            Spacer(modifier = Modifier.width(10.dp))
            FollowToggleButton(
                isFollowing = isFollowing,
                onClick = onToggleFollow,
            )
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QualityBottomSheet(
    qualities: List<QualityOption>,
    activeQualityId: String,
    onSelect: (QualityOption) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = NitroColors.Surface,
        contentColor = NitroColors.TextPrimary,
        scrimColor = NitroColors.CanvasBlack.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Video Quality",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = NitroColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
            qualities.forEach { option ->
                val selected = option.id == activeQualityId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable { onSelect(option) }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.label,
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) NitroColors.TwitchPurpleActive else NitroColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = NitroColors.TwitchPurpleActive,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun readSystemBrightnessNormalized(context: Context): Float {
    return runCatching {
        val raw = Settings.System.getInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            128,
        )
        (raw / 255f).coerceIn(0.05f, 1.0f)
    }.getOrDefault(0.5f)
}

private fun shareMediaLink(context: Context, state: PlayerScreenUiState) {
    val targetUrl = when {
        state.contentKind != PlaybackContentKind.Live && isSafeExternalHttpsUrl(state.externalUrl) ->
            state.externalUrl
        state.channelLogin.isNotBlank() -> "https://twitch.tv/${state.channelLogin.trim()}"
        else -> return
    }
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, targetUrl)
    }
    try {
        context.startActivity(Intent.createChooser(sendIntent, "Share"))
    } catch (_: ActivityNotFoundException) {
        // No share target available on device.
    }
}

private fun openExternalMediaBrowser(context: Context, rawUrl: String) {
    if (!isSafeExternalHttpsUrl(rawUrl)) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl))
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No browser installed.
    }
}

@Composable
private fun VodClipSeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onScrubFractionChange: (Float?) -> Unit,
    onCommitSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var localFraction by remember { mutableFloatStateOf(0f) }

    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestOnScrubChange by rememberUpdatedState(onScrubFractionChange)
    val latestOnCommitSeek by rememberUpdatedState(onCommitSeek)

    val playedFraction = if (isDragging) {
        localFraction
    } else if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferedFraction = if (durationMs > 0L) {
        (bufferedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = modifier
            .height(26.dp)
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val dur = latestDurationMs
                    if (dur <= 0L) return@detectTapGestures
                    val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                    latestOnCommitSeek((frac * dur).toLong())
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (latestDurationMs <= 0L) return@detectHorizontalDragGestures
                        isDragging = true
                        localFraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                        latestOnScrubChange(localFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        if (!isDragging) return@detectHorizontalDragGestures
                        change.consume()
                        localFraction = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                        latestOnScrubChange(localFraction)
                    },
                    onDragEnd = {
                        if (!isDragging) return@detectHorizontalDragGestures
                        isDragging = false
                        val dur = latestDurationMs
                        latestOnCommitSeek((localFraction * dur).toLong())
                    },
                    onDragCancel = {
                        if (!isDragging) return@detectHorizontalDragGestures
                        isDragging = false
                        latestOnScrubChange(null)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
        ) {
            val barH = if (isDragging) 4.dp.toPx() else 3.dp.toPx()
            val topY = (size.height - barH) / 2f
            val radius = CornerRadius(barH / 2f, barH / 2f)

            // Unplayed track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, topY),
                size = Size(size.width, barH),
                cornerRadius = radius,
            )
            // Buffered segment
            if (bufferedFraction > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.48f),
                    topLeft = Offset(0f, topY),
                    size = Size(size.width * bufferedFraction, barH),
                    cornerRadius = radius,
                )
            }
            // Active played segment
            if (playedFraction > 0f) {
                drawRoundRect(
                    color = NitroColors.TwitchPurplePrimary,
                    topLeft = Offset(0f, topY),
                    size = Size(size.width * playedFraction, barH),
                    cornerRadius = radius,
                )
            }
            // Thumb
            val thumbRadius = if (isDragging) 7.dp.toPx() else 5.5.dp.toPx()
            val thumbX = (size.width * playedFraction).coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(thumbX, size.height / 2f),
            )
        }
    }
}

@Composable
private fun VodClipDetailsPanel(
    state: PlayerScreenUiState,
    onShare: () -> Unit,
    onOpenInBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isVod = state.contentKind == PlaybackContentKind.Vod
    val relativeDate = remember(state.createdAt) { formatRelativeDate(state.createdAt) }
    val durationSec = (state.playback.durationMs / 1_000L).coerceAtLeast(0L)
    val metaParts = buildList {
        if (state.viewerCount > 0L) add("${formatViewerCount(state.viewerCount)} views")
        if (relativeDate.isNotBlank()) add(relativeDate)
        if (durationSec > 0L) add(formatMediaDuration(durationSec))
    }

    Column(
        modifier = modifier
            .background(NitroColors.Background)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = state.title.ifBlank { if (isVod) "Past Broadcast" else "Clip" },
            color = NitroColors.TextPrimary,
            fontSize = 16.5.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
        )

        if (metaParts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = metaParts.joinToString(" · "),
                color = NitroColors.TextSecondary,
                fontSize = 13.sp,
            )
        }

        if (!isVod && state.curatorName.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Clipped by ${state.curatorName}",
                color = NitroColors.TextMuted,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        if (state.gameName.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(NitroColors.ChipSurface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FilterNone,
                    contentDescription = null,
                    tint = NitroColors.TextPrimary,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = state.gameName,
                    color = NitroColors.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val shareInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .pressScale(shareInteraction)
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(NitroColors.ChipSurface)
                    .border(0.75.dp, NitroColors.HairlineStrong, CircleShape)
                    .clickable(
                        interactionSource = shareInteraction,
                        indication = null,
                        onClick = onShare,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    tint = NitroColors.TextPrimary,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Share",
                    color = NitroColors.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (isSafeExternalHttpsUrl(state.externalUrl)) {
                val browserInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(browserInteraction)
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(NitroColors.ChipSurface)
                        .border(0.75.dp, NitroColors.HairlineStrong, CircleShape)
                        .clickable(
                            interactionSource = browserInteraction,
                            indication = null,
                            onClick = onOpenInBrowser,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = NitroColors.TwitchPurpleActive,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open in browser",
                        color = NitroColors.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        if (isVod) {
            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "VOD chat replay is not supported yet.",
                color = NitroColors.TextMuted,
                fontSize = 13.sp,
            )
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackSpeedBottomSheet(
    activeSpeed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = NitroColors.Surface,
        contentColor = NitroColors.TextPrimary,
        scrimColor = NitroColors.CanvasBlack.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Playback Speed",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = NitroColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
            PLAYBACK_SPEED_PRESETS.forEach { preset ->
                val selected = abs(preset - activeSpeed) < 0.01f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable { onSelect(preset) }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (abs(preset - 1.0f) < 0.01f) "1x (Normal)" else formatPlaybackSpeedLabel(preset),
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) NitroColors.TwitchPurpleActive else NitroColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = NitroColors.TwitchPurpleActive,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerBottomSheet(
    deadlineElapsedMs: Long?,
    activePresetMinutes: Int?,
    onSelectMinutes: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var remainingMs by remember(deadlineElapsedMs) {
        mutableStateOf(
            deadlineElapsedMs?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0L) },
        )
    }

    // Tick countdown ONLY while this sheet is open and a timer is active.
    LaunchedEffect(deadlineElapsedMs) {
        if (deadlineElapsedMs == null) {
            remainingMs = null
            return@LaunchedEffect
        }
        while (true) {
            val rem = (deadlineElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            remainingMs = rem
            if (rem <= 0L) break
            delay(1_000L)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = NitroColors.Surface,
        contentColor = NitroColors.TextPrimary,
        scrimColor = NitroColors.CanvasBlack.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Sleep Timer",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = NitroColors.TextPrimary,
                )
                val rem = remainingMs
                if (rem != null && rem > 0L) {
                    Text(
                        text = "Stops in ${formatSleepTimerCountdown(rem)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = NitroColors.TwitchPurpleActive,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)

            val options: List<Pair<Int?, String>> = listOf(null to "Off") +
                SleepTimerController.PRESET_MINUTES.map { it to "$it min" }

            options.forEach { (minutes, label) ->
                val selected = if (minutes == null) {
                    deadlineElapsedMs == null
                } else {
                    deadlineElapsedMs != null && activePresetMinutes == minutes
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable { onSelectMinutes(minutes) }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) NitroColors.TwitchPurpleActive else NitroColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = NitroColors.TwitchPurpleActive,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
