package com.twitchnitro.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.media.AudioManager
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
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.twitchnitro.app.player.QualityOption
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.ui.components.ChatPanel
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import kotlinx.coroutines.delay

private enum class GestureOverlayKind { Brightness, Volume }

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    state: PlayerScreenUiState,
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
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val currentView = LocalView.current
    var showHud by remember { mutableStateOf(true) }
    var showQualitySheet by remember { mutableStateOf(false) }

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
                    canSend = state.canSendChat,
                    composerText = state.composerText,
                    chatError = state.chatError,
                    onComposerTextChange = onComposerTextChange,
                    onSend = onSendChat,
                    onOpenLogin = onOpenLogin,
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
                onToggleFullscreen = onToggleFullscreen,
                onEnterPip = onEnterPip,
                onToggleSideChat = onToggleSideChat,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )

            StreamMetaStrip(
                displayName = state.displayName,
                title = state.title,
                viewerCount = state.viewerCount,
            )

            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)

            ChatPanel(
                messages = state.messages,
                connectionState = state.chatState,
                canSend = state.canSendChat,
                composerText = state.composerText,
                chatError = state.chatError,
                onComposerTextChange = onComposerTextChange,
                onSend = onSendChat,
                onOpenLogin = onOpenLogin,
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

        // Translucent HUD overlay ONLY when tapped
        AnimatedVisibility(
            visible = showHud && errorText == null,
            enter = fadeIn(tween(NitroMotion.HudEnterMs, easing = NitroMotion.EaseOut)),
            exit = fadeOut(tween(NitroMotion.HudExitMs, easing = NitroMotion.EaseOut)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NitroColors.HudScrim),
            ) {
                // Top HUD row
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = NitroColors.TextPrimary,
                        )
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LiveDot(size = 6.dp)
                        Text(
                            text = state.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onEnterPip) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Picture in Picture",
                            tint = NitroColors.TextPrimary,
                        )
                    }
                    if (isLandscape) {
                        IconButton(onClick = onToggleSideChat) {
                            Icon(
                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = "Toggle chat",
                                tint = if (state.showSideChatInLandscape) NitroColors.TextPrimary else NitroColors.TextMuted,
                            )
                        }
                    }
                    IconButton(onClick = onOpenQuality) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Stream quality",
                            tint = NitroColors.TextPrimary,
                        )
                    }
                }

                // Bottom HUD row
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onTogglePlayPause) {
                        Icon(
                            imageVector = if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.playback.isPlaying) "Pause" else "Play",
                            tint = NitroColors.TextPrimary,
                        )
                    }
                    IconButton(onClick = onToggleMute) {
                        Icon(
                            imageVector = if (state.playback.isMuted) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = if (state.playback.isMuted) "Unmute" else "Mute",
                            tint = NitroColors.TextPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    val activeLabel = state.qualities
                        .firstOrNull { it.id == state.playback.activeQualityId }
                        ?.label ?: "Auto"
                    Text(
                        text = activeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = NitroColors.TextPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenQuality)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                    IconButton(onClick = onToggleFullscreen) {
                        Icon(
                            imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = if (isLandscape) "Exit fullscreen" else "Fullscreen",
                            tint = NitroColors.TextPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamMetaStrip(
    displayName: String,
    title: String,
    viewerCount: Long,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NitroColors.Surface)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (title.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = NitroColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (viewerCount > 0L) {
            Spacer(modifier = Modifier.width(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                LiveDot(size = 6.dp)
                Text(
                    text = formatViewerCount(viewerCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = NitroColors.TextSecondary,
                )
            }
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
                text = "Stream quality",
                style = MaterialTheme.typography.titleMedium,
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) NitroColors.TextPrimary else NitroColors.TextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = NitroColors.TextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
