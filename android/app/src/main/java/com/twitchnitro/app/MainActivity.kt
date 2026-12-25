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
import android.os.SystemClock
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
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
import com.twitchnitro.app.data.AppSettings
import com.twitchnitro.app.data.LivePreviewMode
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.StartTab
import com.twitchnitro.app.data.suspendRunCatching
import com.twitchnitro.app.perf.StartupProfiler
import com.twitchnitro.app.player.FeedPreviewController
import com.twitchnitro.app.player.PlaybackService
import com.twitchnitro.app.player.PlayerEngineRegistry
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.player.shouldAllowAutoplayPreview
import com.twitchnitro.app.player.shouldAllowLongPressPreview
import com.twitchnitro.app.ui.components.MainNavTab
import com.twitchnitro.app.ui.components.NitroBottomNavBar
import com.twitchnitro.app.ui.screens.BrowseScreen
import com.twitchnitro.app.ui.screens.BrowseTab
import com.twitchnitro.app.ui.screens.FeedTab
import com.twitchnitro.app.ui.screens.HomeScreen
import com.twitchnitro.app.ui.screens.HomeViewModel
import com.twitchnitro.app.ui.screens.LoginSheet
import com.twitchnitro.app.ui.screens.MiniPlayerBar
import com.twitchnitro.app.ui.screens.PlayerScreen
import com.twitchnitro.app.ui.screens.PlayerViewModel
import com.twitchnitro.app.ui.screens.ProfileScreen
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroTheme

sealed interface NitroRoute {
    data object Home : NitroRoute

    data class Player(
        val login: String,
        val displayName: String,
        val broadcasterId: String,
        val title: String,
        val viewerCount: Long,
        val avatarUrl: String = "",
        val isPartner: Boolean = false,
        val startedAt: String = "",
    ) : NitroRoute
}

class MainActivity : ComponentActivity() {

    private val repo: NitroRepository
        get() = (application as TwitchNitroApp).repository
    private val playerEngine by lazy {
        StartupProfiler.measure("Media3PlayerEngine.<init> (exoPlayer=lazy)") {
            PlayerEngineRegistry.getOrCreate(applicationContext)
        }
    }
    private val feedPreviewController by lazy {
        StartupProfiler.measure("FeedPreviewController.<init> (exoPlayer=lazy)") {
            FeedPreviewController(applicationContext, repo)
        }
    }
    private var isInPipState by mutableStateOf(false)
    private var isWatchingStream by mutableStateOf(false)
    private var pendingAuthCallbackUri by mutableStateOf<Uri?>(null)
    private var mediaControllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var notificationPermissionPrompted = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashStartMs = SystemClock.elapsedRealtime()
        val splashScreen = installSplashScreen()
        StartupProfiler.mark("MainActivity.onCreate start")
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition {
            !repo.isAppSettingsLoaded &&
                (SystemClock.elapsedRealtime() - splashStartMs) < SPLASH_MAX_HOLD_MS
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        handleAuthIntent(intent)
        StartupProfiler.mark("MainActivity.onCreate pre-setContent")

        setContent {
            val appSettings by repo.appSettings.collectAsStateWithLifecycle()
            SideEffect {
                StartupProfiler.markFirstComposeFrame()
            }
            NitroTheme(amoledBlack = appSettings.amoledBlack) {
                TwitchNitroRoot(
                    repo = repo,
                    appSettings = appSettings,
                    playerEngine = playerEngine,
                    feedPreviewController = feedPreviewController,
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
        feedPreviewController.release()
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

    companion object {
        private const val SPLASH_MAX_HOLD_MS = 300L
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
    appSettings: AppSettings,
    playerEngine: VideoPlayerEngine,
    feedPreviewController: FeedPreviewController,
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
    var selectedNavTab by rememberSaveable {
        mutableStateOf(
            if (repo.isAppSettingsLoaded && repo.appSettings.value.startTab == StartTab.BROWSE) {
                MainNavTab.Browse
            } else {
                MainNavTab.Home
            },
        )
    }
    var coldStartNavApplied by rememberSaveable { mutableStateOf(repo.isAppSettingsLoaded) }

    val homeVm: HomeViewModel = viewModel(factory = remember(repo) { HomeViewModel.Factory(repo) })
    val homeState by homeVm.uiState.collectAsStateWithLifecycle()
    val playbackState by playerEngine.state.collectAsStateWithLifecycle()
    val previewState by feedPreviewController.state.collectAsStateWithLifecycle()

    val isInitialFeedReady = when (selectedNavTab) {
        MainNavTab.Home -> !homeState.isLoading || homeState.channels.isNotEmpty() || homeState.errorMessage != null
        MainNavTab.Browse -> !homeState.isLoadingCategories || homeState.categories.isNotEmpty() || homeState.categoriesError != null
        MainNavTab.Profile -> true
    }
    ReportDrawnWhen { isInitialFeedReady }
    LaunchedEffect(isInitialFeedReady) {
        if (isInitialFeedReady) {
            StartupProfiler.markFullyDrawn()
        }
    }
    val rootLifecycleOwner = LocalLifecycleOwner.current
    var isAppForeground by remember { mutableStateOf(true) }

    DisposableEffect(rootLifecycleOwner, feedPreviewController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isAppForeground = true
                Lifecycle.Event.ON_STOP -> {
                    isAppForeground = false
                    feedPreviewController.stop()
                }
                else -> Unit
            }
        }
        rootLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            rootLifecycleOwner.lifecycle.removeObserver(observer)
            feedPreviewController.stop()
        }
    }

    val isOnHomeRoute = backStack.lastOrNull() is NitroRoute.Home
    val isMiniPlayerActive = playbackState.activeChannelLogin.isNotBlank()
    val isFeedVisible = isAppForeground &&
        isOnHomeRoute &&
        !homeState.loginFlow.isOpen &&
        (
            selectedNavTab == MainNavTab.Home ||
                (
                    selectedNavTab == MainNavTab.Browse &&
                        homeState.searchQuery.isEmpty() &&
                        (
                            homeState.selectedBrowseCategory != null ||
                                homeState.activeBrowseTab == BrowseTab.LiveChannels
                        )
                )
        )
    val isOnWifi = remember(
        appSettings.livePreviewMode,
        isFeedVisible,
        isMiniPlayerActive,
        selectedNavTab,
        homeState.activeTab,
        homeState.activeBrowseTab,
        homeState.selectedBrowseCategory,
    ) {
        repo.isOnUnmeteredWifi()
    }
    val autoplayPreviewEnabled = shouldAllowAutoplayPreview(
        mode = appSettings.livePreviewMode,
        isOnWifi = isOnWifi,
        isMiniPlayerActive = isMiniPlayerActive,
        isFeedVisible = isFeedVisible,
    )
    val longPressPreviewEnabled = shouldAllowLongPressPreview(
        mode = appSettings.livePreviewMode,
        isMiniPlayerActive = isMiniPlayerActive,
        isFeedVisible = isFeedVisible,
    )

    LaunchedEffect(
        selectedNavTab,
        homeState.activeTab,
        homeState.activeBrowseTab,
        homeState.selectedBrowseCategory,
    ) {
        feedPreviewController.stop()
    }

    LaunchedEffect(
        isFeedVisible,
        isMiniPlayerActive,
        appSettings.livePreviewMode,
    ) {
        if (!isFeedVisible || isMiniPlayerActive || appSettings.livePreviewMode == LivePreviewMode.OFF) {
            feedPreviewController.stop()
        }
    }

    LaunchedEffect(Unit) {
        if (!coldStartNavApplied) {
            coldStartNavApplied = true
            val initialSettings = suspendRunCatching { repo.loadInitialAppSettings() }
                .getOrDefault(repo.appSettings.value)
            if (initialSettings.startTab == StartTab.BROWSE) {
                selectedNavTab = MainNavTab.Browse
                homeVm.ensureCategoriesLoaded()
            }
        }
    }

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
                BackHandler(enabled = selectedNavTab != MainNavTab.Home) {
                    selectedNavTab = MainNavTab.Home
                }
                val latestHomeState by rememberUpdatedState(homeState)
                val openChannel: (String, String, String, String, Long, String, Boolean) -> Unit =
                    remember(backStack, feedPreviewController) {
                        { login, displayName, broadcasterId, title, viewerCount, avatarUrl, isPartner ->
                            feedPreviewController.stop()
                            val stateSnapshot = latestHomeState
                            val startedAt = (
                                stateSnapshot.channels +
                                    stateSnapshot.browseLiveChannels +
                                    stateSnapshot.categoryStreams
                                )
                                .firstOrNull { it.login.equals(login, ignoreCase = true) && it.startedAt.isNotBlank() }
                                ?.startedAt
                                .orEmpty()
                            val route = NitroRoute.Player(
                                login = login,
                                displayName = displayName,
                                broadcasterId = broadcasterId,
                                title = title,
                                viewerCount = viewerCount,
                                avatarUrl = avatarUrl,
                                isPartner = isPartner,
                                startedAt = startedAt,
                            )
                            if (pushPlayerRoute(backStack, route)) {
                                lastPlayedRoute = route
                            }
                        }
                    }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NitroColors.Background),
                ) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (selectedNavTab) {
                            MainNavTab.Home -> HomeScreen(
                                state = homeState,
                                previewController = feedPreviewController,
                                previewState = previewState,
                                autoplayPreviewEnabled = autoplayPreviewEnabled,
                                longPressPreviewEnabled = longPressPreviewEnabled,
                                onSelectTab = homeVm::selectTab,
                                onSelectHomeCategory = homeVm::selectHomeCategory,
                                onRefresh = { homeVm.refreshFeed(isPullToRefresh = true) },
                                onOpenLogin = { selectedNavTab = MainNavTab.Profile },
                                onToggleFollow = homeVm::toggleLocalFollow,
                                onOpenChannel = openChannel,
                            )

                            MainNavTab.Browse -> BrowseScreen(
                                state = homeState,
                                previewController = feedPreviewController,
                                previewState = previewState,
                                autoplayPreviewEnabled = autoplayPreviewEnabled,
                                longPressPreviewEnabled = longPressPreviewEnabled,
                                onSelectBrowseTab = homeVm::selectBrowseTab,
                                onSelectBrowseLanguage = homeVm::selectBrowseLanguage,
                                onRefreshCategories = { homeVm.refreshCategories(isPullToRefresh = true) },
                                onOpenCategory = homeVm::openBrowseCategory,
                                onRefreshCategoryStreams = {
                                    homeVm.refreshSelectedBrowseCategory(isPullToRefresh = true)
                                },
                                onClearCategory = homeVm::clearBrowseCategory,
                                onSearchQueryChange = homeVm::onSearchQueryChanged,
                                onRefreshLiveChannels = {
                                    homeVm.refreshBrowseLiveChannels(isPullToRefresh = true)
                                },
                                onToggleFollow = homeVm::toggleLocalFollow,
                                onOpenChannel = openChannel,
                            )

                            MainNavTab.Profile -> ProfileScreen(
                                state = homeState,
                                appSettings = appSettings,
                                onSetAmoledBlack = homeVm::setAmoledBlack,
                                onSetStartTab = homeVm::setStartTab,
                                onSetDefaultWifiQuality = homeVm::setDefaultWifiQuality,
                                onSetDefaultCellularQuality = homeVm::setDefaultCellularQuality,
                                onSetLivePreviewMode = homeVm::setLivePreviewMode,
                                onClientIdChange = homeVm::updateClientIdInput,
                                onStartPkceSignIn = homeVm::startPkceSignIn,
                                onAuthorizeUrlLaunched = homeVm::onAuthorizeUrlLaunched,
                                onSignOut = homeVm::signOut,
                            )
                        }
                    }

                    if (playbackState.activeChannelLogin.isNotBlank()) {
                        MiniPlayerBar(
                            playbackState = playbackState,
                            playerEngine = playerEngine,
                            onExpand = {
                                feedPreviewController.stop()
                                val route = lastPlayedRoute?.takeIf {
                                    it.login.equals(playbackState.activeChannelLogin, ignoreCase = true)
                                } ?: playbackState.activeChannelLogin.takeIf { it.isNotBlank() }?.let { login ->
                                    NitroRoute.Player(
                                        login = login,
                                        displayName = playbackState.activeDisplayName.ifBlank { login },
                                        broadcasterId = playbackState.activeBroadcasterId,
                                        title = playbackState.activeTitle,
                                        viewerCount = playbackState.activeViewerCount,
                                        startedAt = playbackState.activeStartedAt,
                                    )
                                }
                                if (route != null) {
                                    lastPlayedRoute = route
                                    pushPlayerRoute(backStack, route)
                                }
                            },
                            onTogglePlayPause = playerEngine::togglePlayPause,
                            onClose = {
                                onReleaseBackgroundSession()
                                playerEngine.stop()
                                lastPlayedRoute = null
                            },
                        )
                    }

                    NitroBottomNavBar(
                        selectedTab = selectedNavTab,
                        onSelectTab = { tab ->
                            selectedNavTab = tab
                            if (tab == MainNavTab.Home) {
                                homeVm.ensureHomeFeedLoaded()
                            } else if (tab == MainNavTab.Browse) {
                                homeVm.ensureCategoriesLoaded()
                                if (homeState.activeBrowseTab == BrowseTab.LiveChannels &&
                                    homeState.searchQuery.isEmpty()
                                ) {
                                    homeVm.ensureBrowseLiveLoaded()
                                }
                            }
                        },
                    )
                }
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
                            startedAt = channel.startedAt,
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

                val isFollowedLocally = channel.login.lowercase() in homeState.localFavoriteLogins
                PlayerScreen(
                    state = playerState,
                    avatarUrl = channel.avatarUrl,
                    isPartner = channel.isPartner,
                    isFollowing = isFollowedLocally,
                    onToggleFollow = if (homeState.credentials == null) {
                        {
                            homeVm.toggleLocalFollow(
                                login = channel.login,
                                displayName = channel.displayName,
                                avatarUrl = channel.avatarUrl,
                                isPartner = channel.isPartner,
                            )
                        }
                    } else {
                        null
                    },
                    playerEngine = playerEngine,
                    isInPipMode = isInPipMode,
                    onBack = {
                        if (backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                    },
                    onRetryStream = playerVm::resolveAndPlay,
                    onReloadLiveEdge = playerVm::reloadLiveEdge,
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
                    onSelectChatFontSize = playerVm::setChatFontSize,
                    onToggleChatTimestamps = playerVm::setChatShowTimestamps,
                    onToggleChatAnimateEmotes = playerVm::setChatAnimateEmotes,
                    onSelectSleepTimerMinutes = playerVm::setSleepTimerMinutes,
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
