package com.twitchnitro.app

import android.Manifest
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.twitchnitro.app.data.AppSettings
import com.twitchnitro.app.data.LivePreviewMode
import com.twitchnitro.app.data.NetworkMonitor
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.StartTab
import com.twitchnitro.app.data.isCategoryFollowed
import com.twitchnitro.app.data.parseTwitchChannelLogin
import com.twitchnitro.app.data.shouldTriggerAutoReconnect
import com.twitchnitro.app.data.suspendRunCatching
import com.twitchnitro.app.perf.StartupProfiler
import com.twitchnitro.app.player.FeedPreviewController
import com.twitchnitro.app.player.PlaybackContentKind
import com.twitchnitro.app.player.PlaybackService
import com.twitchnitro.app.player.PlayerEngineRegistry
import com.twitchnitro.app.player.TwitchAdBreak
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.player.shouldAllowAutoplayPreview
import com.twitchnitro.app.player.shouldAllowLongPressPreview
import com.twitchnitro.app.ui.components.FloatingPillBottomMargin
import com.twitchnitro.app.ui.components.FloatingPillHeight
import com.twitchnitro.app.ui.components.LocalLiveThumbnailTimeBucket
import com.twitchnitro.app.ui.components.MainNavTab
import com.twitchnitro.app.ui.components.MiniPlayerFloatingGap
import com.twitchnitro.app.ui.components.NitroBottomNavBar
import com.twitchnitro.app.ui.components.OfflineStatusBanner
import com.twitchnitro.app.ui.components.computeLiveThumbnailTimeBucket
import com.twitchnitro.app.ui.screens.BrowseScreen
import com.twitchnitro.app.ui.screens.BrowseTab
import com.twitchnitro.app.ui.screens.CategoryDetailScreen
import com.twitchnitro.app.ui.screens.CategoryDetailViewModel
import com.twitchnitro.app.ui.screens.ChannelClipUi
import com.twitchnitro.app.ui.screens.ChannelProfileUi
import com.twitchnitro.app.ui.screens.ChannelScreen
import com.twitchnitro.app.ui.screens.ChannelVideoUi
import com.twitchnitro.app.ui.screens.ChannelViewModel
import com.twitchnitro.app.ui.screens.FeedTab
import com.twitchnitro.app.ui.screens.HomeScreen
import com.twitchnitro.app.ui.screens.HomeViewModel
import com.twitchnitro.app.ui.screens.LoginSheet
import com.twitchnitro.app.ui.screens.MiniPlayerOverlayHeight
import com.twitchnitro.app.ui.screens.PersistentPlayerOverlay
import com.twitchnitro.app.ui.screens.PlayerSheetAnchor
import com.twitchnitro.app.ui.screens.PlayerViewModel
import com.twitchnitro.app.ui.screens.ProfileScreen
import com.twitchnitro.app.ui.theme.FloatingBarScrollState
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import com.twitchnitro.app.ui.theme.NitroTheme
import com.twitchnitro.app.ui.theme.bottomBarTranslationFraction
import com.twitchnitro.app.ui.theme.reduceFloatingBarScroll
import kotlinx.coroutines.launch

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
        val contentKind: PlaybackContentKind = PlaybackContentKind.Live,
        val mediaId: String = "",
        val durationSeconds: Long = 0L,
        val createdAt: String = "",
        val gameName: String = "",
        val curatorName: String = "",
        val externalUrl: String = "",
    ) : NitroRoute {
        val sessionKey: String
            get() = when (contentKind) {
                PlaybackContentKind.Live -> "live-${login.trim().lowercase()}"
                PlaybackContentKind.Vod -> "vod-${mediaId.trim()}"
                PlaybackContentKind.Clip -> "clip-${mediaId.trim()}"
            }
    }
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
    private val networkMonitor by lazy { NetworkMonitor(applicationContext) }
    private var isInPipState by mutableStateOf(false)
    private var isWatchingStream by mutableStateOf(false)
    private var liveThumbnailTimeBucket by mutableLongStateOf(
        computeLiveThumbnailTimeBucket(System.currentTimeMillis()),
    )
    private var pendingAuthCallbackUri by mutableStateOf<Uri?>(null)
    private var pendingDeepLinkLogin by mutableStateOf<String?>(null)
    private var mediaControllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var notificationPermissionPrompted = false
    private var debugAdReceiver: BroadcastReceiver? = null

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
        handleIncomingIntent(intent)
        registerDebugAdReceiverIfDebug()
        StartupProfiler.mark("MainActivity.onCreate pre-setContent")

        setContent {
            val appSettings by repo.appSettings.collectAsStateWithLifecycle()
            SideEffect {
                StartupProfiler.markFirstComposeFrame()
            }
            NitroTheme(amoledBlack = appSettings.amoledBlack) {
                CompositionLocalProvider(
                    LocalLiveThumbnailTimeBucket provides liveThumbnailTimeBucket,
                ) {
                    TwitchNitroRoot(
                        repo = repo,
                        appSettings = appSettings,
                        playerEngine = playerEngine,
                        feedPreviewController = feedPreviewController,
                        networkMonitor = networkMonitor,
                        isInPipMode = isInPipState,
                        pendingAuthCallbackUri = pendingAuthCallbackUri,
                        onConsumeAuthCallback = { pendingAuthCallbackUri = null },
                        pendingDeepLinkLogin = pendingDeepLinkLogin,
                        onConsumeDeepLink = { pendingDeepLinkLogin = null },
                        onRefreshLiveThumbnailBucket = ::refreshLiveThumbnailTimeBucket,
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
    }

    override fun onStart() {
        super.onStart()
        networkMonitor.start()
    }

    override fun onResume() {
        super.onResume()
        refreshLiveThumbnailTimeBucket()
    }

    override fun onStop() {
        networkMonitor.stop()
        super.onStop()
    }

    private fun refreshLiveThumbnailTimeBucket() {
        val nextBucket = computeLiveThumbnailTimeBucket(System.currentTimeMillis())
        if (nextBucket != liveThumbnailTimeBucket) {
            liveThumbnailTimeBucket = nextBucket
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        val data = intent.data ?: return
        if (data.scheme == "twitchnitro" && data.host == "auth") {
            pendingAuthCallbackUri = data
            intent.data = null
            setIntent(intent)
            return
        }
        if (intent.action == Intent.ACTION_VIEW) {
            val login = parseTwitchChannelLogin(data.toString())
            if (login != null) {
                pendingDeepLinkLogin = login
                intent.data = null
                setIntent(intent)
            }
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
        unregisterDebugAdReceiverIfDebug()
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

    private fun registerDebugAdReceiverIfDebug() {
        if (!BuildConfig.DEBUG || debugAdReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != ACTION_DEBUG_SIMULATE_AD) return
                val clear = intent.getBooleanExtra("clear", false)
                if (clear) {
                    playerEngine.clearSimulatedDebugAdBreak()
                    return
                }
                val pos = intent.getIntExtra("pos", 1).takeIf { it > 0 }
                val total = intent.getIntExtra("total", 1).takeIf { it > 0 }
                val durationSec = intent.getIntExtra("durationSec", 15).coerceAtLeast(5)
                val nowMs = System.currentTimeMillis()
                playerEngine.simulateDebugAdBreak(
                    TwitchAdBreak(
                        id = "debug-ad-$nowMs",
                        startEpochMs = nowMs,
                        durationSec = durationSec.toDouble(),
                        podPosition = pos,
                        podLength = total,
                        rollType = "PREROLL",
                    ),
                )
            }
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(ACTION_DEBUG_SIMULATE_AD),
            ContextCompat.RECEIVER_EXPORTED,
        )
        debugAdReceiver = receiver
    }

    private fun unregisterDebugAdReceiverIfDebug() {
        val receiver = debugAdReceiver ?: return
        debugAdReceiver = null
        try {
            unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // Receiver already unregistered.
        }
    }

    companion object {
        private const val SPLASH_MAX_HOLD_MS = 300L
        private const val ACTION_DEBUG_SIMULATE_AD = "com.twitchnitro.app.DEBUG_SIMULATE_AD"
    }
}

internal fun pushPlayerRoute(backStack: MutableList<NitroRoute>, route: NitroRoute.Player): Boolean {
    if (backStack.lastOrNull() is NitroRoute.Player) return false
    backStack.add(route)
    return true
}

@Composable
private fun rememberChannelViewModelStoreOwner(channelKey: String): ViewModelStoreOwner {
    val store = remember(channelKey) { ViewModelStore() }
    DisposableEffect(channelKey) {
        onDispose { store.clear() }
    }
    return remember(store) {
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
    }
}

@Composable
private fun TwitchNitroRoot(
    repo: NitroRepository,
    appSettings: AppSettings,
    playerEngine: VideoPlayerEngine,
    feedPreviewController: FeedPreviewController,
    networkMonitor: NetworkMonitor,
    isInPipMode: Boolean,
    pendingAuthCallbackUri: Uri?,
    onConsumeAuthCallback: () -> Unit,
    pendingDeepLinkLogin: String?,
    onConsumeDeepLink: () -> Unit,
    onRefreshLiveThumbnailBucket: () -> Unit,
    onEnsureBackgroundSession: () -> Unit,
    onReleaseBackgroundSession: () -> Unit,
    onWatchingChanged: (Boolean) -> Unit,
    onToggleOrientation: () -> Unit,
    onResetOrientation: () -> Unit,
    onRequestPip: () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val scope = rememberCoroutineScope()

    var activePlayerSession by remember { mutableStateOf<NitroRoute.Player?>(null) }
    var activeChannelProfileLogin by rememberSaveable { mutableStateOf<String?>(null) }
    val playerDragState = remember {
        AnchoredDraggableState(initialValue = PlayerSheetAnchor.Expanded)
    }
    val predictiveBackProgress = remember { Animatable(0f) }
    var bottomBarHeightPx by remember { mutableFloatStateOf(0f) }
    var maxCollapseOffsetPx by remember { mutableFloatStateOf(1f) }
    var floatingBarScrollState by remember { mutableStateOf(FloatingBarScrollState()) }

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
    val isOnline by networkMonitor.isOnline.collectAsStateWithLifecycle()
    var wasOnline by remember { mutableStateOf(isOnline) }

    LaunchedEffect(isOnline) {
        if (shouldTriggerAutoReconnect(wasOnline = wasOnline, isNowOnline = isOnline)) {
            homeVm.onNetworkRestored(selectedNavTab)
        }
        wasOnline = isOnline
    }

    // Re-attach cleanly when returning to the app while background audio is still active (BUG-07).
    LaunchedEffect(playbackState.activeChannelLogin) {
        val activeLogin = playbackState.activeChannelLogin
        if (activePlayerSession == null && activeLogin.isNotBlank()) {
            activePlayerSession = NitroRoute.Player(
                login = activeLogin,
                displayName = playbackState.activeDisplayName.ifBlank { activeLogin },
                broadcasterId = playbackState.activeBroadcasterId,
                title = playbackState.activeTitle,
                viewerCount = playbackState.activeViewerCount,
                startedAt = playbackState.activeStartedAt,
            )
            playerDragState.snapTo(PlayerSheetAnchor.Collapsed)
        }
    }

    val isInitialFeedReady = when (selectedNavTab) {
        MainNavTab.Home -> !homeState.isLoading || homeState.channels.isNotEmpty() || homeState.errorMessage != null
        MainNavTab.Browse -> !homeState.isLoadingCategories || homeState.categories.isNotEmpty() || homeState.categoriesError != null || homeState.browseLiveError != null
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

    val isPlayerExpandedOrDragging by remember(playerDragState, activePlayerSession, isLandscape, isInPipMode) {
        derivedStateOf {
            activePlayerSession != null && (
                isLandscape ||
                    isInPipMode ||
                    playerDragState.currentValue == PlayerSheetAnchor.Expanded ||
                    playerDragState.targetValue == PlayerSheetAnchor.Expanded
                )
        }
    }
    val isSearchScreenOpen = selectedNavTab == MainNavTab.Browse &&
        homeState.isSearchActive &&
        homeState.selectedBrowseCategory == null
    val isPlayerOverlayActive = activePlayerSession != null || playbackState.activeChannelLogin.isNotBlank()
    val isFeedVisible = isAppForeground &&
        !isPlayerExpandedOrDragging &&
        activeChannelProfileLogin == null &&
        !homeState.loginFlow.isOpen &&
        !isSearchScreenOpen &&
        (
            homeState.selectedBrowseCategory != null ||
                selectedNavTab == MainNavTab.Home ||
                (
                    selectedNavTab == MainNavTab.Browse &&
                        homeState.searchQuery.isEmpty() &&
                        homeState.activeBrowseTab == BrowseTab.LiveChannels
                )
        )
    val isOnWifi = remember(
        appSettings.livePreviewMode,
        isFeedVisible,
        isPlayerOverlayActive,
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
        isMiniPlayerActive = isPlayerOverlayActive,
        isFeedVisible = isFeedVisible,
    )
    val longPressPreviewEnabled = shouldAllowLongPressPreview(
        mode = appSettings.livePreviewMode,
        isMiniPlayerActive = isPlayerOverlayActive,
        isFeedVisible = isFeedVisible,
    )

    val revealBottomChrome: () -> Unit = remember {
        {
            if (!floatingBarScrollState.isVisible || floatingBarScrollState.accumulatedDeltaPx != 0f) {
                floatingBarScrollState = FloatingBarScrollState(isVisible = true, accumulatedDeltaPx = 0f)
            }
        }
    }
    val hideThresholdPx = with(density) { 26.dp.toPx() }
    val showThresholdPx = with(density) { 10.dp.toPx() }
    val onFeedScrollDelta: (Float, Boolean) -> Unit = remember(hideThresholdPx, showThresholdPx) {
        { scrollDownDeltaPx, isAtTop ->
            val next = reduceFloatingBarScroll(
                current = floatingBarScrollState,
                scrollDownDeltaPx = scrollDownDeltaPx,
                hideThresholdPx = hideThresholdPx,
                showThresholdPx = showThresholdPx,
                isAtTop = isAtTop,
            )
            if (next != floatingBarScrollState) {
                floatingBarScrollState = next
            }
        }
    }
    val isBottomChromeVisible = !isSearchScreenOpen && (
        floatingBarScrollState.isVisible ||
            selectedNavTab == MainNavTab.Profile ||
            isPlayerExpandedOrDragging
        )
    val bottomChromeHiddenFraction by animateFloatAsState(
        targetValue = if (isBottomChromeVisible) 0f else 1f,
        animationSpec = NitroMotion.defaultSpatialSpec(reduceMotion),
        label = "floatingPillAutoHide",
    )

    LaunchedEffect(
        selectedNavTab,
        activeChannelProfileLogin,
        homeState.activeTab,
        homeState.activeBrowseTab,
        homeState.selectedBrowseCategory,
        homeState.isSearchActive,
        homeState.searchQuery.isNotEmpty(),
    ) {
        revealBottomChrome()
        feedPreviewController.stop()
        onRefreshLiveThumbnailBucket()
    }

    LaunchedEffect(
        isFeedVisible,
        isPlayerOverlayActive,
        appSettings.livePreviewMode,
    ) {
        if (!isFeedVisible || isPlayerOverlayActive || appSettings.livePreviewMode == LivePreviewMode.OFF) {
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

    BackHandler(enabled = !isPlayerExpandedOrDragging && activeChannelProfileLogin != null) {
        activeChannelProfileLogin = null
    }

    BackHandler(
        enabled = !isPlayerExpandedOrDragging &&
            activeChannelProfileLogin == null &&
            homeState.selectedBrowseCategory != null,
    ) {
        homeVm.clearBrowseCategory()
    }

    BackHandler(
        enabled = !isPlayerExpandedOrDragging &&
            activeChannelProfileLogin == null &&
            homeState.selectedBrowseCategory == null &&
            selectedNavTab != MainNavTab.Home,
    ) {
        selectedNavTab = MainNavTab.Home
    }

    val latestHomeState by rememberUpdatedState(homeState)
    val openChannel: (String, String, String, String, Long, String, Boolean) -> Unit =
        remember(feedPreviewController, reduceMotion) {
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
                val sameChannel = activePlayerSession?.sessionKey == route.sessionKey
                activePlayerSession = route
                scope.launch {
                    predictiveBackProgress.snapTo(0f)
                    if (sameChannel) {
                        if (reduceMotion) {
                            playerDragState.snapTo(PlayerSheetAnchor.Expanded)
                        } else {
                            playerDragState.animateTo(
                                PlayerSheetAnchor.Expanded,
                                NitroMotion.defaultSpatialSpec(false),
                            )
                        }
                    } else {
                        playerDragState.snapTo(PlayerSheetAnchor.Expanded)
                    }
                }
            }
        }

    val openVod: (ChannelProfileUi, ChannelVideoUi) -> Unit =
        remember(feedPreviewController, reduceMotion) {
            { profile, video ->
                feedPreviewController.stop()
                val route = NitroRoute.Player(
                    login = profile.login,
                    displayName = profile.displayName,
                    broadcasterId = profile.broadcasterId,
                    title = video.title,
                    viewerCount = video.viewCount,
                    avatarUrl = profile.avatarUrl,
                    isPartner = profile.isPartner,
                    contentKind = PlaybackContentKind.Vod,
                    mediaId = video.id,
                    durationSeconds = video.lengthSeconds,
                    createdAt = video.createdAt,
                    gameName = video.gameName.orEmpty(),
                    externalUrl = video.url,
                )
                val sameSession = activePlayerSession?.sessionKey == route.sessionKey
                activePlayerSession = route
                scope.launch {
                    predictiveBackProgress.snapTo(0f)
                    if (sameSession) {
                        if (reduceMotion) {
                            playerDragState.snapTo(PlayerSheetAnchor.Expanded)
                        } else {
                            playerDragState.animateTo(
                                PlayerSheetAnchor.Expanded,
                                NitroMotion.defaultSpatialSpec(false),
                            )
                        }
                    } else {
                        playerDragState.snapTo(PlayerSheetAnchor.Expanded)
                    }
                }
            }
        }

    val openClip: (ChannelProfileUi, ChannelClipUi) -> Unit =
        remember(feedPreviewController, reduceMotion) {
            { profile, clip ->
                feedPreviewController.stop()
                val route = NitroRoute.Player(
                    login = profile.login,
                    displayName = profile.displayName,
                    broadcasterId = profile.broadcasterId,
                    title = clip.title,
                    viewerCount = clip.viewCount,
                    avatarUrl = profile.avatarUrl,
                    isPartner = profile.isPartner,
                    contentKind = PlaybackContentKind.Clip,
                    mediaId = clip.slug,
                    durationSeconds = clip.durationSeconds.toLong(),
                    createdAt = clip.createdAt,
                    gameName = clip.gameName.orEmpty(),
                    curatorName = clip.curatorName.orEmpty(),
                    externalUrl = clip.url,
                )
                val sameSession = activePlayerSession?.sessionKey == route.sessionKey
                activePlayerSession = route
                scope.launch {
                    predictiveBackProgress.snapTo(0f)
                    if (sameSession) {
                        if (reduceMotion) {
                            playerDragState.snapTo(PlayerSheetAnchor.Expanded)
                        } else {
                            playerDragState.animateTo(
                                PlayerSheetAnchor.Expanded,
                                NitroMotion.defaultSpatialSpec(false),
                            )
                        }
                    } else {
                        playerDragState.snapTo(PlayerSheetAnchor.Expanded)
                    }
                }
            }
        }

    val latestOpenChannel by rememberUpdatedState(openChannel)
    LaunchedEffect(pendingDeepLinkLogin) {
        val login = pendingDeepLinkLogin ?: return@LaunchedEffect
        onConsumeDeepLink()
        latestOpenChannel(login, login, "", "", 0L, "", false)
    }

    val openChannelProfile: (String) -> Unit = remember(feedPreviewController, revealBottomChrome) {
        { login ->
            val cleaned = login.trim().lowercase()
            if (cleaned.isNotEmpty()) {
                feedPreviewController.stop()
                revealBottomChrome()
                activeChannelProfileLogin = cleaned
            }
        }
    }

    val overlayEffectiveProgress: () -> Float = {
        if (activePlayerSession == null) {
            0f
        } else if (isLandscape || isInPipMode) {
            1f
        } else {
            val offset = playerDragState.offset
            val base = if (offset.isNaN() || maxCollapseOffsetPx <= 0f) {
                if (playerDragState.currentValue == PlayerSheetAnchor.Expanded) 1f else 0f
            } else {
                (1f - (offset / maxCollapseOffsetPx)).coerceIn(0f, 1f)
            }
            val pb = predictiveBackProgress.value
            if (pb > 0f && base > 0f) {
                (base * (1f - 0.35f * pb)).coerceIn(0f, 1f)
            } else {
                base
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NitroColors.Background),
    ) {
        // Layer 1: Edge-to-edge Main Content (Home / Browse / Profile) + Floating Glass Pill Nav Bar
        val navBarBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val isMiniPlayerDocked = activePlayerSession != null && !isPlayerExpandedOrDragging
        val baseChromeClearance = navBarBottomDp + FloatingPillHeight + FloatingPillBottomMargin + 18.dp
        val feedBottomContentPadding = if (isMiniPlayerDocked) {
            baseChromeClearance + MiniPlayerOverlayHeight + MiniPlayerFloatingGap
        } else {
            baseChromeClearance
        }

        AnimatedContent(
            targetState = selectedNavTab,
            transitionSpec = {
                val enter = fadeIn(NitroMotion.fastEffectsSpec(reduceMotion)) +
                    scaleIn(
                        initialScale = if (reduceMotion) 1f else NitroMotion.TabEnterScale,
                        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
                    )
                val exit = fadeOut(NitroMotion.fastEffectsSpec(reduceMotion))
                enter togetherWith exit
            },
            label = "mainTabTransition",
            modifier = Modifier.fillMaxSize(),
        ) { tab ->
            when (tab) {
                MainNavTab.Home -> HomeScreen(
                    state = homeState,
                    previewController = feedPreviewController,
                    previewState = previewState,
                    autoplayPreviewEnabled = autoplayPreviewEnabled,
                    longPressPreviewEnabled = longPressPreviewEnabled,
                    bottomContentPadding = feedBottomContentPadding,
                    onFeedScrollDelta = onFeedScrollDelta,
                    onSelectTab = homeVm::selectTab,
                    onSelectHomeCategory = homeVm::selectHomeCategory,
                    onRefresh = { homeVm.refreshFeed(isPullToRefresh = true) },
                    onOpenLogin = { selectedNavTab = MainNavTab.Profile },
                    onToggleFollow = homeVm::toggleLocalFollow,
                    onOpenChannel = openChannel,
                    onOpenChannelProfile = openChannelProfile,
                )

                MainNavTab.Browse -> BrowseScreen(
                    state = homeState,
                    previewController = feedPreviewController,
                    previewState = previewState,
                    autoplayPreviewEnabled = autoplayPreviewEnabled,
                    longPressPreviewEnabled = longPressPreviewEnabled,
                    bottomContentPadding = feedBottomContentPadding,
                    onFeedScrollDelta = onFeedScrollDelta,
                    onSelectBrowseTab = homeVm::selectBrowseTab,
                    onSelectLiveSortOrder = homeVm::selectLiveSortOrder,
                    onApplyLiveFilters = homeVm::applyLiveDirectoryFilters,
                    onClearLiveLanguageFilter = homeVm::clearLiveLanguageFilter,
                    onClearLiveTagFilter = homeVm::clearLiveTagFilter,
                    onResetLiveFilters = homeVm::resetLiveDirectoryFilters,
                    onRefreshCategories = { homeVm.refreshCategories(isPullToRefresh = true) },
                    onOpenCategory = homeVm::openBrowseCategory,
                    onEnterSearchMode = homeVm::enterSearchMode,
                    onExitSearchMode = homeVm::exitSearchMode,
                    onSearchQueryChange = homeVm::onSearchQueryChanged,
                    onSubmitSearch = homeVm::submitSearch,
                    onRecordRecentSearch = homeVm::recordRecentSearch,
                    onRemoveRecentSearch = homeVm::removeRecentSearch,
                    onClearRecentSearches = homeVm::clearRecentSearches,
                    onRefreshLiveChannels = {
                        homeVm.refreshBrowseLiveChannels(isPullToRefresh = true)
                    },
                    onToggleFollow = homeVm::toggleLocalFollow,
                    onOpenChannel = openChannel,
                    onOpenChannelProfile = openChannelProfile,
                )

                MainNavTab.Profile -> ProfileScreen(
                    state = homeState,
                    appSettings = appSettings,
                    bottomContentPadding = feedBottomContentPadding,
                    onSetAmoledBlack = homeVm::setAmoledBlack,
                    onSetStartTab = homeVm::setStartTab,
                    onSetDefaultWifiQuality = homeVm::setDefaultWifiQuality,
                    onSetDefaultCellularQuality = homeVm::setDefaultCellularQuality,
                    onSetLivePreviewMode = homeVm::setLivePreviewMode,
                    onExportBackupJson = homeVm::exportBackupJson,
                    onImportBackupPayload = homeVm::importBackupPayload,
                    onResetSettings = homeVm::resetSettingsToDefaults,
                    onClientIdChange = homeVm::updateClientIdInput,
                    onStartPkceSignIn = homeVm::startPkceSignIn,
                    onAuthorizeUrlLaunched = homeVm::onAuthorizeUrlLaunched,
                    onSignOut = homeVm::signOut,
                )
            }
        }

        val categoryDetailName = homeState.selectedBrowseCategory
        if (categoryDetailName != null) {
            val categoryStoreOwner = rememberChannelViewModelStoreOwner(
                "category-detail-${categoryDetailName.lowercase()}",
            )
            val categoryVm: CategoryDetailViewModel = viewModel(
                viewModelStoreOwner = categoryStoreOwner,
                key = "category-detail-${categoryDetailName.lowercase()}",
                factory = remember(repo, categoryDetailName) {
                    CategoryDetailViewModel.Factory(repo = repo, categoryName = categoryDetailName)
                },
            )
            val categoryState by categoryVm.uiState.collectAsStateWithLifecycle()
            var categoryWasOnline by remember(categoryDetailName) { mutableStateOf(isOnline) }
            LaunchedEffect(categoryDetailName, isOnline) {
                if (shouldTriggerAutoReconnect(wasOnline = categoryWasOnline, isNowOnline = isOnline)) {
                    categoryVm.onNetworkRestored()
                }
                categoryWasOnline = isOnline
            }
            val isCategoryFollowedNow = remember(homeState.followedCategories, categoryDetailName, categoryState.detail) {
                isCategoryFollowed(
                    homeState.followedCategories,
                    categoryState.detail?.name?.ifBlank { categoryDetailName } ?: categoryDetailName,
                )
            }
            CategoryDetailScreen(
                state = categoryState,
                isFollowingCategory = isCategoryFollowedNow,
                localFavoriteLogins = homeState.localFavoriteLogins,
                canToggleLocalChannelFollow = homeState.credentials == null,
                previewController = feedPreviewController,
                previewState = previewState,
                autoplayPreviewEnabled = autoplayPreviewEnabled,
                longPressPreviewEnabled = longPressPreviewEnabled,
                bottomContentPadding = feedBottomContentPadding,
                onFeedScrollDelta = onFeedScrollDelta,
                onBack = { homeVm.clearBrowseCategory() },
                onToggleFollowCategory = {
                    homeVm.toggleFollowedCategory(categoryVm.toFollowedCategorySnapshot())
                },
                onSelectTab = categoryVm::selectTab,
                onSelectSortOrder = categoryVm::selectSortOrder,
                onApplyFilters = categoryVm::applyFilters,
                onClearLanguageFilter = categoryVm::clearLanguageFilter,
                onClearTagFilter = categoryVm::clearTagFilter,
                onResetFilters = categoryVm::resetFilters,
                onSelectClipPeriod = categoryVm::selectClipPeriod,
                onRefresh = categoryVm::refresh,
                onRetryDetail = categoryVm::retryDetail,
                onRetryStreams = categoryVm::retryStreams,
                onRetryVideos = categoryVm::retryVideos,
                onRetryClips = categoryVm::retryClips,
                onToggleFollowChannel = homeVm::toggleLocalFollow,
                onOpenLiveChannel = openChannel,
                onOpenChannelProfile = openChannelProfile,
                onOpenVod = { video ->
                    openVod(video.toChannelProfileUi(), video.toChannelVideoUi())
                },
                onOpenClip = { clip ->
                    openClip(clip.toChannelProfileUi(), clip.toChannelClipUi())
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        val profileLogin = activeChannelProfileLogin
        if (profileLogin != null) {
            val profileStoreOwner = rememberChannelViewModelStoreOwner("channel-profile-$profileLogin")
            val channelVm: ChannelViewModel = viewModel(
                viewModelStoreOwner = profileStoreOwner,
                key = "channel-profile-$profileLogin",
                factory = remember(repo, profileLogin) {
                    ChannelViewModel.Factory(repo = repo, channelLogin = profileLogin)
                },
            )
            val channelState by channelVm.uiState.collectAsStateWithLifecycle()
            var channelWasOnline by remember(profileLogin) { mutableStateOf(isOnline) }
            LaunchedEffect(profileLogin, isOnline) {
                if (shouldTriggerAutoReconnect(wasOnline = channelWasOnline, isNowOnline = isOnline)) {
                    channelVm.onNetworkRestored()
                }
                channelWasOnline = isOnline
            }
            val isChannelFollowed = profileLogin in homeState.localFavoriteLogins
            ChannelScreen(
                state = channelState,
                isFollowing = isChannelFollowed,
                canToggleLocalFollow = homeState.credentials == null,
                bottomContentPadding = feedBottomContentPadding,
                onFeedScrollDelta = onFeedScrollDelta,
                onBack = { activeChannelProfileLogin = null },
                onSelectTab = channelVm::selectTab,
                onSelectClipPeriod = channelVm::selectClipPeriod,
                onRefresh = channelVm::refresh,
                onRetryProfile = channelVm::retryProfile,
                onRetryVideos = channelVm::retryVideos,
                onRetryClips = channelVm::retryClips,
                onRetrySchedule = channelVm::retrySchedule,
                onToggleFollow = homeVm::toggleLocalFollow,
                onOpenLiveStream = { live ->
                    openChannel(
                        live.login,
                        live.displayName,
                        live.broadcasterId,
                        live.title,
                        live.viewerCount,
                        live.avatarUrl,
                        live.isPartner,
                    )
                },
                onOpenVod = openVod,
                onOpenClip = openClip,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (!isLandscape && !isInPipMode) {
            NitroBottomNavBar(
                selectedTab = selectedNavTab,
                onSelectTab = { tab ->
                    revealBottomChrome()
                    activeChannelProfileLogin = null
                    homeVm.clearBrowseCategory()
                    if (tab != MainNavTab.Browse && homeState.isSearchActive) {
                        homeVm.exitSearchMode()
                    }
                    selectedNavTab = tab
                    if (tab == MainNavTab.Home) {
                        homeVm.ensureHomeFeedLoaded()
                    } else if (tab == MainNavTab.Browse) {
                        homeVm.ensureCategoriesLoaded()
                        if (homeState.activeBrowseTab == BrowseTab.LiveChannels &&
                            !homeState.isSearchActive &&
                            homeState.searchQuery.isEmpty()
                        ) {
                            homeVm.ensureBrowseLiveLoaded()
                        }
                    }
                },
                isInteractive = isBottomChromeVisible && !isPlayerExpandedOrDragging,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { bottomBarHeightPx = it.height.toFloat() }
                    .graphicsLayer {
                        val p = overlayEffectiveProgress()
                        val playerSlide = bottomBarTranslationFraction(p)
                        val effectiveHide = maxOf(playerSlide, bottomChromeHiddenFraction)
                        translationY = (bottomBarHeightPx + 16f) * effectiveHide
                        alpha = (1f - effectiveHide * 1.15f).coerceIn(0f, 1f)
                    },
            )
        }

        // Layer 2: Persistent Draggable Player Overlay (Single VideoStage across Expanded <-> MiniPlayerBar)
        val channel = activePlayerSession
        if (channel != null) {
            val channelStoreOwner = rememberChannelViewModelStoreOwner(channel.sessionKey)
            val playerVm: PlayerViewModel = viewModel(
                viewModelStoreOwner = channelStoreOwner,
                key = "player-${channel.sessionKey}",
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
                        contentKind = channel.contentKind,
                        mediaId = channel.mediaId,
                        durationSeconds = channel.durationSeconds,
                        gameName = channel.gameName,
                        createdAt = channel.createdAt,
                        curatorName = channel.curatorName,
                        externalUrl = channel.externalUrl,
                    )
                },
            )
            val playerState by playerVm.uiState.collectAsStateWithLifecycle()

            // Dismiss overlay cleanly when SleepTimer or external notification stops playback.
            var sawActiveMediaForSession by remember(channel.sessionKey) { mutableStateOf(false) }
            LaunchedEffect(
                channel.sessionKey,
                playbackState.hasActiveMedia,
                playbackState.contentKind,
                playbackState.activeChannelLogin,
                playbackState.activeMediaId,
                playbackState.errorMessage,
            ) {
                val matchesThisSession = playbackState.contentKind == channel.contentKind &&
                    when (channel.contentKind) {
                        PlaybackContentKind.Live ->
                            playbackState.activeChannelLogin.equals(channel.login, ignoreCase = true)
                        PlaybackContentKind.Vod, PlaybackContentKind.Clip ->
                            playbackState.activeMediaId == channel.mediaId && channel.mediaId.isNotBlank()
                    }
                if (playbackState.hasActiveMedia && matchesThisSession) {
                    sawActiveMediaForSession = true
                } else if (
                    sawActiveMediaForSession &&
                    playbackState.activeChannelLogin.isBlank() &&
                    !playbackState.hasActiveMedia &&
                    playbackState.errorMessage == null
                ) {
                    activePlayerSession = null
                }
            }

            // Connect IRC chat ONLY for Live mode while app is foregrounded, not in PiP, and overlay is Expanded (BUG-10).
            LaunchedEffect(channel.sessionKey, isAppForeground, isInPipMode, isPlayerExpandedOrDragging) {
                playerVm.setChatActive(
                    channel.contentKind == PlaybackContentKind.Live &&
                        isAppForeground &&
                        !isInPipMode &&
                        isPlayerExpandedOrDragging,
                )
                playerVm.setAdOverlayExpanded(
                    channel.contentKind == PlaybackContentKind.Live &&
                        isAppForeground &&
                        (isPlayerExpandedOrDragging || isInPipMode),
                )
            }

            // Safely recover errored player/chat on offline -> online transition without touching healthy streams.
            var playerWasOnline by remember(channel.sessionKey) { mutableStateOf(isOnline) }
            LaunchedEffect(channel.sessionKey, isOnline) {
                if (shouldTriggerAutoReconnect(wasOnline = playerWasOnline, isNowOnline = isOnline)) {
                    playerVm.onNetworkRestored(
                        isChatVisible = channel.contentKind == PlaybackContentKind.Live &&
                            isAppForeground &&
                            !isInPipMode &&
                            isPlayerExpandedOrDragging,
                    )
                }
                playerWasOnline = isOnline
            }

            // Enable Auto-PiP ONLY while Expanded, actively playing, and NOT Audio only (BUG-09).
            val shouldAutoPip = isPlayerExpandedOrDragging &&
                playerState.playback.isPlaying &&
                !playerState.playback.isAudioOnly
            DisposableEffect(channel.sessionKey, shouldAutoPip) {
                onWatchingChanged(shouldAutoPip)
                onDispose {}
            }

            DisposableEffect(channel.sessionKey) {
                onDispose {
                    playerVm.setChatActive(false)
                    onResetOrientation()
                    onWatchingChanged(false)
                }
            }

            val isFollowedLocally = channel.login.lowercase() in homeState.localFavoriteLogins
            PersistentPlayerOverlay(
                state = playerState,
                dragState = playerDragState,
                predictiveBackProgress = predictiveBackProgress,
                bottomBarHeightPx = bottomBarHeightPx,
                bottomChromeHiddenFractionProvider = { bottomChromeHiddenFraction },
                maxCollapseOffsetPx = maxCollapseOffsetPx,
                onUpdateMaxCollapseOffset = { maxCollapseOffsetPx = it },
                onMiniPlayerInteract = revealBottomChrome,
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
                onCollapse = {
                    scope.launch {
                        predictiveBackProgress.snapTo(0f)
                        if (reduceMotion) {
                            playerDragState.snapTo(PlayerSheetAnchor.Collapsed)
                        } else {
                            playerDragState.animateTo(
                                PlayerSheetAnchor.Collapsed,
                                NitroMotion.defaultSpatialSpec(false),
                            )
                        }
                    }
                },
                onExpand = {
                    revealBottomChrome()
                    feedPreviewController.stop()
                    scope.launch {
                        predictiveBackProgress.snapTo(0f)
                        if (reduceMotion) {
                            playerDragState.snapTo(PlayerSheetAnchor.Expanded)
                        } else {
                            playerDragState.animateTo(
                                PlayerSheetAnchor.Expanded,
                                NitroMotion.defaultSpatialSpec(false),
                            )
                        }
                    }
                },
                onOpenChannelProfile = {
                    openChannelProfile(channel.login)
                    scope.launch {
                        predictiveBackProgress.snapTo(0f)
                        if (reduceMotion) {
                            playerDragState.snapTo(PlayerSheetAnchor.Collapsed)
                        } else {
                            playerDragState.animateTo(
                                PlayerSheetAnchor.Collapsed,
                                NitroMotion.defaultSpatialSpec(false),
                            )
                        }
                    }
                },
                onCloseStream = {
                    onReleaseBackgroundSession()
                    onResetOrientation()
                    onWatchingChanged(false)
                    playerEngine.stop()
                    activePlayerSession = null
                },
                onRetryStream = playerVm::resolveAndPlay,
                onReloadLiveEdge = playerVm::reloadLiveEdge,
                onSeekTo = playerVm::seekTo,
                onSeekBy = playerVm::seekBy,
                onSelectPlaybackSpeed = playerVm::setPlaybackSpeed,
                onReplay = playerVm::replay,
                onRefreshPosition = playerVm::refreshPositionSnapshot,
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
                onPetAdCat = playerVm::incrementAdPetCount,
                onCycleAdAudioMode = playerVm::cycleAdAudioMode,
                onDismissAdOverlay = playerVm::dismissAdOverlay,
            )
        } else {
            DisposableEffect(Unit) {
                onWatchingChanged(false)
                onDispose {}
            }
        }

        // Layer 3: Subtle top offline status banner (hidden in landscape fullscreen and PiP)
        OfflineStatusBanner(
            visible = !isOnline && !isLandscape && !isInPipMode,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding(),
        )
    }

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
