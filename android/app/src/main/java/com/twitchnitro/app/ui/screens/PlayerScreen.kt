package com.twitchnitro.app.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.twitchnitro.app.data.ChatFontSizePreset
import com.twitchnitro.app.player.QualityOption
import com.twitchnitro.app.player.SleepTimerController
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.player.formatSleepTimerBadgeMinutes
import com.twitchnitro.app.player.formatSleepTimerCountdown
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.components.ChatPanel
import com.twitchnitro.app.ui.components.FollowToggleButton
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.VerifiedPartnerBadge
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import kotlinx.coroutines.delay

private enum class GestureOverlayKind { Brightness, Volume }

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    state: PlayerScreenUiState,
    avatarUrl: String = "",
    isPartner: Boolean = false,
    isFollowing: Boolean = false,
    onToggleFollow: (() -> Unit)? = null,
    playerEngine: VideoPlayerEngine,
    isInPipMode: Boolean,
    onBack: () -> Unit,
    onRetryStream: () -> Unit,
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
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val currentView = LocalView.current
    val context = LocalContext.current
    var showHud by remember { mutableStateOf(true) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = isLandscape && !isInPipMode) {
        onExitFullscreen()
    }

    DisposableEffect(currentView, state.playback.isPlaying) {
        currentView.keepScreenOn = state.playback.isPlaying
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
            val window = (currentView.context as? Activity)?.window
            if (window != null) {
                val lp = window.attributes
                if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                }
            }
        }
    }

    LaunchedEffect(showHud, state.playback.isPlaying) {
        if (showHud && state.playback.isPlaying) {
            delay(3_500L)
            showHud = false
        }
    }

    if (isInPipMode) {
        Box(
            modifier = Modifier.fillMaxSize().background(NitroColors.CanvasBlack),
            contentAlignment = Alignment.Center,
        ) {
            if (state.playback.isAudioOnly) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Audio only",
                    tint = NitroColors.TextMuted,
                    modifier = Modifier.size(28.dp),
                )
            } else {
                Media3VideoSurface(playerEngine = playerEngine, modifier = Modifier.fillMaxSize())
            }
        }
        return
    }

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(NitroColors.CanvasBlack)
                .displayCutoutPadding(),
        ) {
            VideoStage(
                state = state,
                playerEngine = playerEngine,
                isLandscape = true,
                showHud = showHud,
                onToggleHud = { showHud = !showHud },
                onBack = onExitFullscreen,
                onRetry = onRetryStream,
                onTogglePlayPause = onTogglePlayPause,
                onToggleMute = onToggleMute,
                onOpenQuality = { showQualitySheet = true },
                onOpenSleepTimer = { showSleepTimerSheet = true },
                onShare = { shareStreamLink(context, state.channelLogin) },
                onToggleFullscreen = onToggleFullscreen,
                onEnterPip = onEnterPip,
                onToggleSideChat = onToggleSideChat,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            if (state.showSideChatInLandscape) {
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(NitroColors.Background)
                .statusBarsPadding(),
        ) {
            VideoStage(
                state = state,
                playerEngine = playerEngine,
                isLandscape = false,
                showHud = showHud,
                onToggleHud = { showHud = !showHud },
                onBack = onBack,
                onRetry = onRetryStream,
                onTogglePlayPause = onTogglePlayPause,
                onToggleMute = onToggleMute,
                onOpenQuality = { showQualitySheet = true },
                onOpenSleepTimer = { showSleepTimerSheet = true },
                onShare = { shareStreamLink(context, state.channelLogin) },
                onToggleFullscreen = onToggleFullscreen,
                onEnterPip = onEnterPip,
                onToggleSideChat = onToggleSideChat,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )

            StreamMetaStrip(
                channelLogin = state.channelLogin,
                displayName = state.displayName,
                avatarUrl = avatarUrl,
                isPartner = isPartner,
                title = state.title,
                viewerCount = state.viewerCount,
                isFollowing = isFollowing,
                onToggleFollow = onToggleFollow,
            )

            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)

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
) {
    val playback by playerEngine.state.collectAsStateWithLifecycle()
    val player = remember(playerEngine, playback.playerGeneration) {
        playerEngine.media3Player()
    }
    if (player != null) {
        ContentFrame(
            player = player,
            keepContentOnReset = false,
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
    onToggleHud: () -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onShare: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleSideChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    val latestStageSize by rememberUpdatedState(stageSize)
    var gestureOverlay by remember { mutableStateOf<GestureOverlayKind?>(null) }
    var gesturePercent by remember { mutableFloatStateOf(0.5f) }

    Box(
        modifier = modifier
            .background(NitroColors.CanvasBlack)
            .onSizeChanged { stageSize = it }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onToggleHud() })
            }
            .pointerInput(Unit) {
                var activeKind: GestureOverlayKind? = null
                var accum = 0f
                try {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            val currentSize = latestStageSize
                            val isLeftHalf = offset.x < (currentSize.width / 2f)
                            activeKind = if (isLeftHalf) GestureOverlayKind.Brightness else GestureOverlayKind.Volume
                            gestureOverlay = activeKind
                            accum = if (isLeftHalf) {
                                val act = context as? Activity
                                val cur = act?.window?.attributes?.screenBrightness ?: 0.5f
                                if (cur < 0f) 0.5f else cur
                            } else {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                curVol.toFloat() / maxVol.toFloat()
                            }
                            gesturePercent = accum
                        },
                        onVerticalDrag = { _, dragAmount ->
                            val height = latestStageSize.height.coerceAtLeast(1).toFloat()
                            val delta = -dragAmount / (height * 0.85f)
                            accum = (accum + delta).coerceIn(0.02f, 1f)
                            gesturePercent = accum
                            when (activeKind) {
                                GestureOverlayKind.Brightness -> {
                                    val act = context as? Activity ?: return@detectVerticalDragGestures
                                    val lp = act.window.attributes
                                    lp.screenBrightness = accum
                                    act.window.attributes = lp
                                }
                                GestureOverlayKind.Volume -> {
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    val target = (accum * maxVol).toInt().coerceIn(0, maxVol)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                                }
                                null -> Unit
                            }
                        },
                        onDragEnd = {
                            activeKind = null
                            gestureOverlay = null
                        },
                        onDragCancel = {
                            activeKind = null
                            gestureOverlay = null
                        },
                    )
                } finally {
                    gestureOverlay = null
                }
            },
    ) {
        val errorText = state.resolveError ?: state.playback.errorMessage
        val isHudVisible = showHud && errorText == null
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
            Media3VideoSurface(playerEngine = playerEngine, modifier = Modifier.fillMaxSize())
        }

        if (errorText != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(NitroColors.HudScrim, RoundedCornerShape(10.dp))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = NitroColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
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
        } else if (state.isResolvingStream || state.playback.isBuffering) {
            CircularProgressIndicator(
                color = NitroColors.TextPrimary,
                strokeWidth = 2.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(28.dp),
            )
        }

        // Gesture brightness / volume indicator
        if (gestureOverlay != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(NitroColors.HudScrim, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                    tint = NitroColors.TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "${(gesturePercent * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = NitroColors.TextPrimary,
                )
            }
        }

        // Official Twitch-styled translucent HUD overlay (ONLY when tapped)
        AnimatedVisibility(
            visible = isHudVisible,
            enter = fadeIn(tween(NitroMotion.HudEnterMs, easing = NitroMotion.EaseOut)),
            exit = fadeOut(tween(NitroMotion.HudExitMs, easing = NitroMotion.EaseOut)),
            modifier = Modifier.fillMaxSize(),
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
                    if (isLandscape) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LiveDot(size = 6.dp)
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
                    if (isLandscape) {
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

                // Center Play / Pause button (matches official Twitch HUD center control)
                if (!state.isResolvingStream && !state.playback.isBuffering && gestureOverlay == null) {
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
                }

                // Bottom HUD row: Unified Live + Viewers + Uptime pill (left) | Quality + Mute + Fullscreen (right)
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
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                        LiveDot(size = 6.dp)
                        Text(
                            text = "LIVE",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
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
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NitroColors.Background)
            .padding(horizontal = 14.dp, vertical = 10.dp),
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

private fun shareStreamLink(context: Context, channelLogin: String) {
    val cleanLogin = channelLogin.trim()
    if (cleanLogin.isEmpty()) return
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "https://twitch.tv/$cleanLogin")
    }
    try {
        context.startActivity(Intent.createChooser(sendIntent, "Share stream"))
    } catch (_: ActivityNotFoundException) {
        // No share target available on device.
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
