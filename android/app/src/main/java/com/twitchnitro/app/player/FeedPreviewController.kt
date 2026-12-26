package com.twitchnitro.app.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.twitchnitro.app.data.LivePreviewMode
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.suspendRunCatching
import com.twitchnitro.app.perf.StartupProfiler
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import uniffi.twitch_ffi.FfiResolvedStream

@Immutable
data class FeedPreviewState(
    val activeLogin: String? = null,
    val isRenderingFirstFrame: Boolean = false,
    val isLongPressPeek: Boolean = false,
    val playerGeneration: Int = 0,
)

@Immutable
data class ViewportCardBounds(
    val key: String,
    val topPx: Int,
    val heightPx: Int,
)

/**
 * Pure eligibility rule for inline feed autoplay previews:
 * - Never active when MiniPlayerBar is active or feed screen is not visible.
 * - OFF / LONG_PRESS_ONLY -> false
 * - WIFI_ONLY -> only on unmetered Wi-Fi
 * - ALWAYS -> true
 */
fun shouldAllowAutoplayPreview(
    mode: LivePreviewMode,
    isOnWifi: Boolean,
    isMiniPlayerActive: Boolean,
    isFeedVisible: Boolean = true,
): Boolean {
    if (!isFeedVisible || isMiniPlayerActive) return false
    return when (mode) {
        LivePreviewMode.OFF -> false
        LivePreviewMode.LONG_PRESS_ONLY -> false
        LivePreviewMode.WIFI_ONLY -> isOnWifi
        LivePreviewMode.ALWAYS -> true
    }
}

/**
 * Pure eligibility rule for Long-Press Peek previews:
 * - Active whenever mode != OFF, MiniPlayerBar is inactive, and feed is visible.
 */
fun shouldAllowLongPressPreview(
    mode: LivePreviewMode,
    isMiniPlayerActive: Boolean,
    isFeedVisible: Boolean = true,
): Boolean {
    if (!isFeedVisible || isMiniPlayerActive) return false
    return mode != LivePreviewMode.OFF
}

/**
 * Pure viewport visibility selector:
 * picks the single card with the highest vertical visibility ratio >= [minVisibleRatio],
 * or returns null when no card meets the visibility threshold.
 */
fun selectDominantVisibleCardKey(
    items: List<ViewportCardBounds>,
    viewportStartPx: Int,
    viewportEndPx: Int,
    minVisibleRatio: Float = 0.65f,
): String? {
    if (items.isEmpty() || viewportEndPx <= viewportStartPx) return null
    var bestKey: String? = null
    var bestRatio = -1f
    for (item in items) {
        if (item.heightPx <= 0) continue
        val visibleStart = max(item.topPx, viewportStartPx)
        val visibleEnd = min(item.topPx + item.heightPx, viewportEndPx)
        val visiblePx = (visibleEnd - visibleStart).coerceAtLeast(0)
        val ratio = visiblePx.toFloat() / item.heightPx.toFloat()
        if (ratio >= minVisibleRatio && ratio > bestRatio) {
            bestRatio = ratio
            bestKey = item.key
        }
    }
    return bestKey
}

internal fun selectLowBandwidthPreviewUrl(resolved: FfiResolvedStream): String {
    val lowVideoVariants = resolved.variants.filter { !it.isAudioOnly && it.height in 1u..480u }
    val preferred = lowVideoVariants.maxByOrNull { it.height }
    return preferred?.url?.takeIf { it.isNotBlank() } ?: resolved.masterPlaylistUrl
}

/**
 * Isolated single-instance preview ExoPlayer controller:
 * - Completely separate from Media3PlayerEngine and PlaybackService.
 * - Never requests audio focus (`handleAudioFocus = false`), audio track disabled at decoder level.
 * - Caps video resolution <= 854x480 with compact buffers and 25s idle auto-stop.
 * - Uses its own isolated `HlsPlaylistParserFactory` to inspect live playlists for SSAI ads:
 *   holds the static JPEG thumbnail until BOTH first frame renders AND the first media playlist
 *   passes `!hasActiveAd(...)`; immediately falls back to static JPEG if an active ad is detected.
 * - Caches resolved HLS preview URLs in memory (60s TTL, max 10 entries).
 */
@Stable
@OptIn(UnstableApi::class)
class FeedPreviewController(
    context: Context,
    private val repo: NitroRepository,
) {
    private data class CachedPreviewUrl(
        val url: String,
        val cachedAtElapsedMs: Long,
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("TwitchNitro/0.1 (Android; Media3-Preview)")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(10_000)

    private val urlCache = LinkedHashMap<String, CachedPreviewUrl>(MAX_CACHE_ENTRIES + 1, 0.75f, true)

    private var exoPlayer: ExoPlayer? = null
    private var resolveJob: Job? = null
    private var idleTimeoutJob: Job? = null

    @Volatile
    private var activeSessionToken: Long = 0L
    private var hasRenderedFirstFrame: Boolean = false
    private var hasVerifiedFirstPlaylist: Boolean = false
    private var adDetected: Boolean = false

    private val _state = MutableStateFlow(FeedPreviewState())
    val state: StateFlow<FeedPreviewState> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            if (_state.value.activeLogin != null && !adDetected) {
                hasRenderedFirstFrame = true
                if (hasVerifiedFirstPlaylist) {
                    _state.update { it.copy(isRenderingFirstFrame = true) }
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && _state.value.activeLogin != null) {
                stop()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Silently fall back to static thumbnail on preview errors.
            stop()
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        StartupProfiler.mark("FeedPreviewController.ensurePlayer() creating preview ExoPlayer")
        val created = ExoPlayer.Builder(appContext)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 2_000,
                        /* maxBufferMs = */ 4_000,
                        /* bufferForPlaybackMs = */ 1_000,
                        /* bufferForPlaybackAfterRebufferMs = */ 1_500,
                    )
                    .build(),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ false,
            )
            .build()
        created.trackSelectionParameters = created.trackSelectionParameters
            .buildUpon()
            .setMaxVideoSize(854, 480)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
        created.volume = 0f
        created.repeatMode = Player.REPEAT_MODE_OFF
        created.addListener(listener)
        exoPlayer = created
        _state.update { it.copy(playerGeneration = it.playerGeneration + 1) }
        return created
    }

    fun previewPlayer(): Player? = exoPlayer

    fun startPreview(channelLogin: String, isLongPress: Boolean) {
        val normalized = channelLogin.trim().lowercase()
        if (normalized.isEmpty()) return

        val current = _state.value
        if (current.activeLogin == normalized) {
            if (isLongPress && !current.isLongPressPeek) {
                _state.update { it.copy(isLongPressPeek = true) }
                restartIdleTimeout(normalized)
            }
            return
        }

        resolveJob?.cancel()
        idleTimeoutJob?.cancel()
        val sessionToken = ++activeSessionToken
        hasRenderedFirstFrame = false
        hasVerifiedFirstPlaylist = false
        adDetected = false
        exoPlayer?.let { player ->
            player.stop()
            player.clearMediaItems()
        }

        _state.update {
            it.copy(
                activeLogin = normalized,
                isRenderingFirstFrame = false,
                isLongPressPeek = isLongPress,
            )
        }

        resolveJob = scope.launch {
            val cachedUrl = getCachedUrl(normalized)
            val streamUrl = cachedUrl ?: suspendRunCatching {
                val resolved = repo.resolvePreviewStream(normalized)
                selectLowBandwidthPreviewUrl(resolved)
            }.getOrNull()

            if (!isActive || activeSessionToken != sessionToken || _state.value.activeLogin != normalized) {
                return@launch
            }
            if (streamUrl.isNullOrBlank()) {
                stop()
                return@launch
            }
            if (cachedUrl == null) {
                putCachedUrl(normalized, streamUrl)
            }

            preparePreviewHls(streamUrl, sessionToken, normalized)
            restartIdleTimeout(normalized)
        }
    }

    fun stopAutoplay() {
        if (_state.value.isLongPressPeek) return
        if (_state.value.activeLogin != null || resolveJob != null) {
            stop()
        }
    }

    fun stopLongPress(channelLogin: String? = null) {
        val current = _state.value
        if (!current.isLongPressPeek) return
        if (channelLogin != null && !current.activeLogin.equals(channelLogin.trim(), ignoreCase = true)) {
            return
        }
        stop()
    }

    fun stop() {
        activeSessionToken += 1L
        hasRenderedFirstFrame = false
        hasVerifiedFirstPlaylist = false
        adDetected = false
        resolveJob?.cancel()
        resolveJob = null
        idleTimeoutJob?.cancel()
        idleTimeoutJob = null
        exoPlayer?.let { player ->
            player.stop()
            player.clearMediaItems()
        }
        _state.update {
            it.copy(
                activeLogin = null,
                isRenderingFirstFrame = false,
                isLongPressPeek = false,
            )
        }
    }

    fun release() {
        stop()
        scope.cancel()
        val player = exoPlayer
        exoPlayer = null
        if (player != null) {
            player.removeListener(listener)
            player.release()
        }
        urlCache.clear()
        _state.update {
            it.copy(
                activeLogin = null,
                isRenderingFirstFrame = false,
                isLongPressPeek = false,
                playerGeneration = it.playerGeneration + 1,
            )
        }
    }

    private fun preparePreviewHls(url: String, sessionToken: Long, login: String) {
        val player = ensurePlayer()
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(2_500)
                    .build(),
            )
            .build()
        // Dedicated isolated parser factory per preview session; never touches Media3PlayerEngine.
        val previewParserFactory = AdDetectingHlsPlaylistParserFactory { playlistText ->
            if (activeSessionToken != sessionToken) return@AdDetectingHlsPlaylistParserFactory
            val activeAd = TwitchHlsAdParser.hasActiveAd(playlistText)
            mainHandler.post {
                handlePreviewPlaylistCheck(
                    sessionToken = sessionToken,
                    login = login,
                    hasActiveAd = activeAd,
                )
            }
        }
        val hlsSource = HlsMediaSource.Factory(httpDataSourceFactory)
            .setPlaylistParserFactory(previewParserFactory)
            .setAllowChunklessPreparation(true)
            .createMediaSource(mediaItem)
        player.setMediaSource(hlsSource)
        player.prepare()
        player.playWhenReady = true
    }

    private fun handlePreviewPlaylistCheck(
        sessionToken: Long,
        login: String,
        hasActiveAd: Boolean,
    ) {
        if (activeSessionToken != sessionToken || _state.value.activeLogin != login) return
        if (hasActiveAd) {
            adDetected = true
            hasVerifiedFirstPlaylist = false
            urlCache.remove(login)
            // Stop preview immediately and keep the static JPEG thumbnail visible.
            stop()
            return
        }
        hasVerifiedFirstPlaylist = true
        if (hasRenderedFirstFrame && !adDetected) {
            _state.update { it.copy(isRenderingFirstFrame = true) }
        }
    }

    private fun restartIdleTimeout(expectedLogin: String) {
        idleTimeoutJob?.cancel()
        idleTimeoutJob = scope.launch {
            delay(IDLE_TIMEOUT_MS)
            if (_state.value.activeLogin == expectedLogin) {
                stop()
            }
        }
    }

    private fun getCachedUrl(login: String): String? {
        val entry = urlCache[login] ?: return null
        val ageMs = SystemClock.elapsedRealtime() - entry.cachedAtElapsedMs
        return if (ageMs in 0L..CACHE_TTL_MS) {
            entry.url
        } else {
            urlCache.remove(login)
            null
        }
    }

    private fun putCachedUrl(login: String, url: String) {
        urlCache[login] = CachedPreviewUrl(url, SystemClock.elapsedRealtime())
        while (urlCache.size > MAX_CACHE_ENTRIES) {
            val eldestKey = urlCache.keys.firstOrNull() ?: break
            urlCache.remove(eldestKey)
        }
    }

    companion object {
        const val SCROLL_DEBOUNCE_MS = 700L
        const val IDLE_TIMEOUT_MS = 25_000L
        const val CACHE_TTL_MS = 60_000L
        const val MAX_CACHE_ENTRIES = 10
        const val MIN_VISIBLE_RATIO = 0.65f
    }
}

@Composable
fun ObserveFeedAutoplayPreview(
    listState: LazyListState,
    enabled: Boolean,
    previewController: FeedPreviewController?,
    listKey: Any,
) {
    LaunchedEffect(listState, enabled, previewController, listKey) {
        if (previewController == null) return@LaunchedEffect
        if (!enabled) {
            previewController.stopAutoplay()
            return@LaunchedEffect
        }
        snapshotFlow {
            if (listState.isScrollInProgress) {
                null to true
            } else {
                val info = listState.layoutInfo
                val cards = info.visibleItemsInfo.mapNotNull { item ->
                    val loginKey = item.key as? String ?: return@mapNotNull null
                    if (loginKey.startsWith("__")) return@mapNotNull null
                    ViewportCardBounds(
                        key = loginKey,
                        topPx = item.offset,
                        heightPx = item.size,
                    )
                }
                val winner = selectDominantVisibleCardKey(
                    items = cards,
                    viewportStartPx = info.viewportStartOffset,
                    viewportEndPx = info.viewportEndOffset,
                    minVisibleRatio = FeedPreviewController.MIN_VISIBLE_RATIO,
                )
                winner to false
            }
        }
            .distinctUntilChanged()
            .collectLatest { (winnerLogin, isScrolling) ->
                if (isScrolling) {
                    previewController.stopAutoplay()
                    return@collectLatest
                }
                if (winnerLogin == null) {
                    previewController.stopAutoplay()
                    return@collectLatest
                }
                delay(FeedPreviewController.SCROLL_DEBOUNCE_MS)
                if (!listState.isScrollInProgress) {
                    previewController.startPreview(winnerLogin, isLongPress = false)
                }
            }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun FeedPreviewTextureSurface(
    previewController: FeedPreviewController,
    playerGeneration: Int,
    modifier: Modifier = Modifier,
) {
    val player = remember(previewController, playerGeneration) {
        previewController.previewPlayer()
    }
    if (player != null) {
        ContentFrame(
            player = player,
            modifier = modifier,
            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            contentScale = ContentScale.Crop,
            keepContentOnReset = false,
        )
    }
}
