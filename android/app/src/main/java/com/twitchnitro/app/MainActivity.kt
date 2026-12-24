package com.twitchnitro.app

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.player.PlaybackService
import com.twitchnitro.app.player.PlayerEngineRegistry
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.ui.screens.HomeScreen
import com.twitchnitro.app.ui.screens.HomeViewModel
import com.twitchnitro.app.ui.screens.LoginSheet
import com.twitchnitro.app.ui.screens.PlayerScreen
import com.twitchnitro.app.ui.screens.PlayerViewModel
import com.twitchnitro.app.ui.theme.NitroTheme

sealed interface NitroRoute {
    data object Home : NitroRoute

    data class Player(
        val login: String,
        val displayName: String,
        val broadcasterId: String,
        val title: String,
        val viewerCount: Long,
    ) : NitroRoute
}

class MainActivity : ComponentActivity() {

    private val repo: NitroRepository
        get() = (application as TwitchNitroApp).repository
    private val playerEngine by lazy { PlayerEngineRegistry.getOrCreate(applicationContext) }
    private var isInPipState by mutableStateOf(false)
    private var isWatchingStream by mutableStateOf(false)
    private var pendingAuthCallbackUri by mutableStateOf<Uri?>(null)
    private var mediaControllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var notificationPermissionPrompted = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        handleAuthIntent(intent)

        setContent {
            NitroTheme {
                TwitchNitroRoot(
                    repo = repo,
                    playerEngine = playerEngine,
                    isInPipMode = isInPipState,
                    pendingAuthCallbackUri = pendingAuthCallbackUri,
                    onConsumeAuthCallback = { pendingAuthCallbackUri = null },
                    onEnsureBackgroundSession = ::ensureBackgroundPlaybackSession,
                    onReleaseBackgroundSession = ::releaseBackgroundPlaybackSession,
                    onWatchingChanged = { watching ->
                        isWatchingStream = watching
                        updateAutoPip(watching)
                        if (watching) {
                            requestNotificationPermissionIfNeeded()
                        }
                    },
                    onToggleOrientation = ::toggleOrientation,
                    onResetOrientation = ::resetOrientation,
                    onRequestPip = ::triggerPipMode,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(intent: Intent?) {
        if (intent == null) return
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        val data = intent.data ?: return
        if (data.scheme == "twitchnitro" && data.host == "auth") {
            pendingAuthCallbackUri = data
            intent.data = null
            setIntent(intent)
        }
    }

    private fun ensureBackgroundPlaybackSession() {
        if (mediaControllerFuture != null) return
        val token = SessionToken(applicationContext, ComponentName(applicationContext, PlaybackService::class.java))
        mediaControllerFuture = MediaController.Builder(applicationContext, token).buildAsync()
    }

    private fun releaseBackgroundPlaybackSession() {
        mediaControllerFuture?.let { MediaController.releaseFuture(it) }
        mediaControllerFuture = null
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notificationPermissionPrompted) {
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionPrompted = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun updateAutoPip(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            try {
                setPictureInPictureParams(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(Rational(16, 9))
                        .setAutoEnterEnabled(enabled)
                        .build(),
                )
            } catch (_: IllegalStateException) {
                // Device or user settings disabled PiP.
            }
        }
    }

    private fun triggerPipMode() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        try {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        } catch (_: IllegalStateException) {
            // Device or user settings disabled PiP.
        }
    }

    private fun toggleOrientation() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    private fun resetOrientation() {
        if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val playback = playerEngine.state.value
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            isWatchingStream &&
            playback.isPlaying &&
            !playback.isAudioOnly
        ) {
            triggerPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipState = isInPictureInPictureMode
    }

    override fun onDestroy() {
        releaseBackgroundPlaybackSession()
        if (isFinishing) {
            val playback = playerEngine.state.value
            if (!playback.isPlaying && !playback.isBuffering) {
                PlaybackService.detachAndStopIfRunning(this)
                PlayerEngineRegistry.release()
            }
        }
        super.onDestroy()
    }
}

internal fun pushPlayerRoute(backStack: MutableList<NitroRoute>, route: NitroRoute.Player): Boolean {
    if (backStack.lastOrNull() is NitroRoute.Player) return false
    backStack.add(route)
    return true
}

@Composable
private fun TwitchNitroRoot(
    repo: NitroRepository,
    playerEngine: VideoPlayerEngine,
    isInPipMode: Boolean,
    pendingAuthCallbackUri: Uri?,
    onConsumeAuthCallback: () -> Unit,
    onEnsureBackgroundSession: () -> Unit,
    onReleaseBackgroundSession: () -> Unit,
    onWatchingChanged: (Boolean) -> Unit,
    onToggleOrientation: () -> Unit,
    onResetOrientation: () -> Unit,
    onRequestPip: () -> Unit,
) {
    val backStack = remember { mutableStateListOf<NitroRoute>(NitroRoute.Home) }
    var lastPlayedRoute by remember { mutableStateOf<NitroRoute.Player?>(null) }

    val homeVm: HomeViewModel = viewModel(factory = remember(repo) { HomeViewModel.Factory(repo) })
    val homeState by homeVm.uiState.collectAsStateWithLifecycle()
    val playbackState by playerEngine.state.collectAsStateWithLifecycle()

    LaunchedEffect(playbackState.hasActiveMedia) {
        if (playbackState.hasActiveMedia) {
            onEnsureBackgroundSession()
        } else {
            onReleaseBackgroundSession()
        }
    }

    LaunchedEffect(pendingAuthCallbackUri) {
        val uri = pendingAuthCallbackUri ?: return@LaunchedEffect
        homeVm.handleOAuthCallback(uri)
        onConsumeAuthCallback()
    }

    NavDisplay(
        backStack = backStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        onBack = {
            if (backStack.size > 1) {
                backStack.removeAt(backStack.lastIndex)
            }
        },
        entryProvider = entryProvider {
            entry<NitroRoute.Home> {
                DisposableEffect(Unit) {
                    onWatchingChanged(false)
                    onDispose {}
                }
                HomeScreen(
                    state = homeState,
                    playbackState = playbackState,
                    playerEngine = playerEngine,
                    onSelectTab = homeVm::selectTab,
                    onRefresh = { homeVm.refreshFeed(isPullToRefresh = true) },
                    onToggleSearch = homeVm::toggleSearch,
                    onSearchQueryChange = homeVm::onSearchQueryChanged,
                    onOpenLogin = homeVm::openLoginSheet,
                    onCloseLogin = homeVm::closeLoginSheet,
                    onClientIdChange = homeVm::updateClientIdInput,
                    onStartPkceSignIn = homeVm::startPkceSignIn,
                    onAuthorizeUrlLaunched = homeVm::onAuthorizeUrlLaunched,
                    onSignOut = homeVm::signOut,
                    onExpandMiniPlayer = {
                        val route = lastPlayedRoute?.takeIf {
                            it.login.equals(playbackState.activeChannelLogin, ignoreCase = true)
                        } ?: playbackState.activeChannelLogin.takeIf { it.isNotBlank() }?.let { login ->
                            NitroRoute.Player(
                                login = login,
                                displayName = playbackState.activeDisplayName.ifBlank { login },
                                broadcasterId = playbackState.activeBroadcasterId,
                                title = playbackState.activeTitle,
                                viewerCount = playbackState.activeViewerCount,
                            )
                        }
                        if (route != null) {
                            lastPlayedRoute = route
                            pushPlayerRoute(backStack, route)
                        }
                    },
                    onToggleMiniPlayPause = playerEngine::togglePlayPause,
                    onCloseMiniPlayer = {
                        onReleaseBackgroundSession()
                        playerEngine.stop()
                        lastPlayedRoute = null
                    },
                    onOpenChannel = { login, displayName, broadcasterId, title, viewerCount ->
                        val route = NitroRoute.Player(login, displayName, broadcasterId, title, viewerCount)
                        if (pushPlayerRoute(backStack, route)) {
                            lastPlayedRoute = route
                        }
                    },
                )
            }

            entry<NitroRoute.Player> { channel ->
                val playerVm: PlayerViewModel = viewModel(
                    key = "player-${channel.login}",
                    factory = remember(repo, playerEngine, channel) {
                        PlayerViewModel.Factory(
                            repo = repo,
                            playerEngine = playerEngine,
                            channelLogin = channel.login,
                            displayName = channel.displayName,
                            broadcasterId = channel.broadcasterId,
                            title = channel.title,
                            viewerCount = channel.viewerCount,
                        )
                    },
                )
                val playerState by playerVm.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current
                var isLifecycleStarted by remember { mutableStateOf(true) }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> isLifecycleStarted = true
                            Lifecycle.Event.ON_STOP -> isLifecycleStarted = false
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                LaunchedEffect(isLifecycleStarted, isInPipMode) {
                    playerVm.setChatActive(isLifecycleStarted && !isInPipMode)
                }

                val shouldAutoPip = playerState.playback.isPlaying && !playerState.playback.isAudioOnly
                DisposableEffect(channel.login, shouldAutoPip) {
                    onWatchingChanged(shouldAutoPip)
                    onDispose {}
                }

                DisposableEffect(channel.login) {
                    onDispose {
                        playerVm.setChatActive(false)
                        onResetOrientation()
                        onWatchingChanged(false)
                    }
                }

                PlayerScreen(
                    state = playerState,
                    playerEngine = playerEngine,
                    isInPipMode = isInPipMode,
                    onBack = {
                        if (backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                    },
                    onRetryStream = playerVm::resolveAndPlay,
                    onSelectQuality = playerVm::selectQuality,
                    onTogglePlayPause = playerVm::togglePlayPause,
                    onToggleMute = playerVm::toggleMute,
                    onToggleFullscreen = onToggleOrientation,
                    onExitFullscreen = onResetOrientation,
                    onEnterPip = onRequestPip,
                    onToggleSideChat = playerVm::toggleSideChat,
                    onComposerTextChange = playerVm::onComposerTextChange,
                    onSendChat = playerVm::sendChatMessage,
                    onOpenLogin = homeVm::openLoginSheet,
                )
            }
        },
    )

    if (homeState.loginFlow.isOpen) {
        LoginSheet(
            state = homeState.loginFlow,
            signedInUser = homeState.credentials?.displayName,
            onClientIdChange = homeVm::updateClientIdInput,
            onStartPkceSignIn = homeVm::startPkceSignIn,
            onAuthorizeUrlLaunched = homeVm::onAuthorizeUrlLaunched,
            onSignOut = homeVm::signOut,
            onDismiss = homeVm::closeLoginSheet,
        )
    }
}
