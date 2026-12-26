package com.twitchnitro.app.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import com.twitchnitro.app.data.AdAudioMode
import com.twitchnitro.app.perf.StartupProfiler
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@OptIn(UnstableApi::class)
class Media3PlayerEngine(context: Context) : VideoPlayerEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("TwitchNitro/0.1 (Android; Media3)")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(10_000)
        .setReadTimeoutMs(15_000)

    private val adBreaksLock = Any()
    private var knownAdBreaks: List<TwitchAdBreak> = emptyList()
    private var simulatedDebugAdBreak: TwitchAdBreak? = null
    private val timelineWindow = Timeline.Window()

    // Dedicated main-player-only HLS playlist parser factory (never shared with FeedPreviewController).
    private val mainAdPlaylistParserFactory = AdDetectingHlsPlaylistParserFactory { playlistText ->
        val parsed = TwitchHlsAdParser.parseAdBreaks(playlistText)
        if (parsed.isNotEmpty()) {
            synchronized(adBreaksLock) {
                knownAdBreaks = TwitchHlsAdParser.mergeAdBreaks(
                    existing = knownAdBreaks,
                    incoming = parsed,
                )
            }
        }
        mainHandler.post { evaluateActiveAdBreak() }
    }

    private var exoPlayer: ExoPlayer? = null

    private val _state = MutableStateFlow(PlayerPlaybackState())
    override val state: StateFlow<PlayerPlaybackState> = _state.asStateFlow()

    private val sleepTimer = SleepTimerController(
        onExpired = { stop() },
    )
    override val sleepTimerDeadlineMs: StateFlow<Long?> = sleepTimer.deadlineElapsedMs
    override val sleepTimerPresetMinutes: StateFlow<Int?> = sleepTimer.selectedPresetMinutes

    private var currentContentKind: PlaybackContentKind = PlaybackContentKind.Live
    private var currentMediaId = ""
    private var currentChannelLogin = ""
    private var currentTitle = ""
    private var currentMasterUrl = ""
    private var currentSelectedUrl = ""

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = exoPlayer
            if (playbackState == Player.STATE_IDLE && (player == null || player.mediaItemCount == 0)) {
                sleepTimer.cancel()
                resetMetadataToStopped()
                PlaybackService.detachAndStopIfRunning(appContext)
                return
            }
            val ended = playbackState == Player.STATE_ENDED
            val active = (playbackState == Player.STATE_BUFFERING ||
                playbackState == Player.STATE_READY ||
                ended) && currentChannelLogin.isNotBlank()
            val rawDuration = player?.duration ?: C.TIME_UNSET
            val resolvedDuration = if (rawDuration != C.TIME_UNSET && rawDuration > 0L) {
                rawDuration
            } else {
                _state.value.durationMs
            }
            val pos = if (ended && resolvedDuration > 0L) {
                resolvedDuration
            } else {
                player?.currentPosition?.coerceAtLeast(0L) ?: _state.value.positionMs
            }
            val buf = player?.bufferedPosition?.coerceAtLeast(0L) ?: _state.value.bufferedPositionMs
            _state.update {
                it.copy(
                    hasActiveMedia = active,
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    isPlaying = !ended && player?.isPlaying == true,
                    isPlaybackEnded = ended,
                    positionMs = if (currentContentKind == PlaybackContentKind.Live) 0L else pos,
                    durationMs = if (currentContentKind == PlaybackContentKind.Live) 0L else resolvedDuration,
                    bufferedPositionMs = if (currentContentKind == PlaybackContentKind.Live) 0L else buf,
                    errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage,
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update {
                it.copy(
                    isPlaying = isPlaying,
                    isPlaybackEnded = if (isPlaying) false else it.isPlaybackEnded,
                )
            }
            evaluateActiveAdBreak()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            evaluateActiveAdBreak()
        }

        override fun onPlayerError(error: PlaybackException) {
            clearAdTrackingInternal(restoreVolume = true)
            _state.update {
                it.copy(
                    hasActiveMedia = false,
                    isBuffering = false,
                    isPlaying = false,
                    isPlaybackEnded = false,
                    activeAdBreak = null,
                    adPlaybackEpochMs = 0L,
                    errorMessage = error.localizedMessage ?: "Playback failed",
                )
            }
        }
    }

    internal fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        StartupProfiler.mark("Media3PlayerEngine.ensurePlayer() creating ExoPlayer")
        val created = ExoPlayer.Builder(appContext)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 1_500,
                        /* maxBufferMs = */ 8_000,
                        /* bufferForPlaybackMs = */ 750,
                        /* bufferForPlaybackAfterRebufferMs = */ 1_500,
                    )
                    .build(),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        created.volume = computeEffectiveVolume(_state.value.isMuted, _state.value.activeAdBreak != null, _state.value.adAudioMode)
        created.addListener(listener)
        exoPlayer = created
        _state.update { it.copy(playerGeneration = it.playerGeneration + 1) }
        return created
    }

    override fun loadStream(
        channelLogin: String,
        title: String,
        masterPlaylistUrl: String,
        initialQuality: QualityOption?,
        availableQualities: List<QualityOption>,
        displayName: String,
        broadcasterId: String,
        viewerCount: Long,
        startedAt: String,
    ) {
        currentContentKind = PlaybackContentKind.Live
        currentMediaId = channelLogin.trim().lowercase()
        currentChannelLogin = channelLogin
        currentTitle = title
        currentMasterUrl = masterPlaylistUrl
        clearAdTrackingInternal(restoreVolume = true)

        val targetUrl = initialQuality?.url ?: masterPlaylistUrl
        val targetId = initialQuality?.id ?: PlayerPlaybackState.AUTO_QUALITY_ID
        currentSelectedUrl = targetUrl

        val nextSpeed = resolvePlaybackSpeedForContentKind(PlaybackContentKind.Live, _state.value.playbackSpeed)
        _state.update {
            it.copy(
                contentKind = PlaybackContentKind.Live,
                activeMediaId = currentMediaId,
                hasActiveMedia = true,
                activeChannelLogin = channelLogin,
                activeDisplayName = displayName.ifBlank { channelLogin },
                activeBroadcasterId = broadcasterId,
                activeTitle = title,
                activeViewerCount = viewerCount,
                activeStartedAt = startedAt,
                activeQualityId = targetId,
                availableQualities = availableQualities,
                isAudioOnly = initialQuality?.isAudioOnly == true,
                isBuffering = true,
                isPlaybackEnded = false,
                positionMs = 0L,
                durationMs = 0L,
                bufferedPositionMs = 0L,
                playbackSpeed = nextSpeed,
                activeAdBreak = null,
                adPlaybackEpochMs = 0L,
                errorMessage = null,
            )
        }
        prepareHls(
            url = targetUrl,
            channelLogin = channelLogin,
            title = title,
            isLive = true,
            startPositionMs = C.TIME_UNSET,
            playbackSpeed = nextSpeed,
        )
    }

    override fun loadVod(
        videoId: String,
        channelLogin: String,
        title: String,
        masterPlaylistUrl: String,
        initialQuality: QualityOption?,
        availableQualities: List<QualityOption>,
        displayName: String,
        broadcasterId: String,
        durationHintMs: Long,
    ) {
        currentContentKind = PlaybackContentKind.Vod
        currentMediaId = videoId.trim()
        currentChannelLogin = channelLogin
        currentTitle = title
        currentMasterUrl = masterPlaylistUrl
        clearAdTrackingInternal(restoreVolume = true)

        val targetUrl = initialQuality?.url ?: masterPlaylistUrl
        val targetId = initialQuality?.id ?: PlayerPlaybackState.AUTO_QUALITY_ID
        currentSelectedUrl = targetUrl

        val nextSpeed = resolvePlaybackSpeedForContentKind(PlaybackContentKind.Vod, _state.value.playbackSpeed)
        _state.update {
            it.copy(
                contentKind = PlaybackContentKind.Vod,
                activeMediaId = currentMediaId,
                hasActiveMedia = true,
                activeChannelLogin = channelLogin,
                activeDisplayName = displayName.ifBlank { channelLogin },
                activeBroadcasterId = broadcasterId,
                activeTitle = title,
                activeViewerCount = 0L,
                activeStartedAt = "",
                activeQualityId = targetId,
                availableQualities = availableQualities,
                isAudioOnly = initialQuality?.isAudioOnly == true,
                isBuffering = true,
                isPlaybackEnded = false,
                positionMs = 0L,
                durationMs = durationHintMs.coerceAtLeast(0L),
                bufferedPositionMs = 0L,
                playbackSpeed = nextSpeed,
                activeAdBreak = null,
                adPlaybackEpochMs = 0L,
                errorMessage = null,
            )
        }
        prepareHls(
            url = targetUrl,
            channelLogin = channelLogin,
            title = title,
            isLive = false,
            startPositionMs = 0L,
            playbackSpeed = nextSpeed,
        )
    }

    override fun loadClip(
        slug: String,
        channelLogin: String,
        title: String,
        initialQuality: QualityOption,
        availableQualities: List<QualityOption>,
        displayName: String,
        broadcasterId: String,
        durationHintMs: Long,
    ) {
        currentContentKind = PlaybackContentKind.Clip
        currentMediaId = slug.trim()
        currentChannelLogin = channelLogin
        currentTitle = title
        currentMasterUrl = initialQuality.url
        currentSelectedUrl = initialQuality.url
        clearAdTrackingInternal(restoreVolume = true)

        val nextSpeed = resolvePlaybackSpeedForContentKind(PlaybackContentKind.Clip, _state.value.playbackSpeed)
        _state.update {
            it.copy(
                contentKind = PlaybackContentKind.Clip,
                activeMediaId = currentMediaId,
                hasActiveMedia = true,
                activeChannelLogin = channelLogin,
                activeDisplayName = displayName.ifBlank { channelLogin },
                activeBroadcasterId = broadcasterId,
                activeTitle = title,
                activeViewerCount = 0L,
                activeStartedAt = "",
                activeQualityId = initialQuality.id,
                availableQualities = availableQualities,
                isAudioOnly = false,
                isBuffering = true,
                isPlaybackEnded = false,
                positionMs = 0L,
                durationMs = durationHintMs.coerceAtLeast(0L),
                bufferedPositionMs = 0L,
                playbackSpeed = nextSpeed,
                activeAdBreak = null,
                adPlaybackEpochMs = 0L,
                errorMessage = null,
            )
        }
        prepareProgressive(
            url = initialQuality.url,
            channelLogin = channelLogin,
            title = title,
            startPositionMs = 0L,
            playbackSpeed = nextSpeed,
        )
    }

    override fun selectQuality(option: QualityOption) {
        val url = if (option.id == PlayerPlaybackState.AUTO_QUALITY_ID) {
            currentMasterUrl
        } else {
            option.url
        }
        if (url.isBlank()) return
        currentSelectedUrl = url
        val savedPositionMs = if (currentContentKind != PlaybackContentKind.Live) {
            exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _state.value.positionMs
        } else {
            C.TIME_UNSET
        }
        val speed = resolvePlaybackSpeedForContentKind(currentContentKind, _state.value.playbackSpeed)
        _state.update {
            it.copy(
                activeQualityId = option.id,
                isAudioOnly = option.isAudioOnly,
                isBuffering = true,
                isPlaybackEnded = false,
                errorMessage = null,
            )
        }
        when (currentContentKind) {
            PlaybackContentKind.Live -> prepareHls(
                url = url,
                channelLogin = currentChannelLogin,
                title = currentTitle,
                isLive = true,
                startPositionMs = C.TIME_UNSET,
                playbackSpeed = 1.0f,
            )
            PlaybackContentKind.Vod -> prepareHls(
                url = url,
                channelLogin = currentChannelLogin,
                title = currentTitle,
                isLive = false,
                startPositionMs = savedPositionMs,
                playbackSpeed = speed,
            )
            PlaybackContentKind.Clip -> prepareProgressive(
                url = url,
                channelLogin = currentChannelLogin,
                title = currentTitle,
                startPositionMs = savedPositionMs,
                playbackSpeed = speed,
            )
        }
    }

    override fun reloadLiveEdge(): Boolean {
        if (currentContentKind != PlaybackContentKind.Live) return false
        val url = currentSelectedUrl.ifBlank { currentMasterUrl }
        if (currentChannelLogin.isBlank() || url.isBlank()) return false
        _state.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
            )
        }
        prepareHls(
            url = url,
            channelLogin = currentChannelLogin,
            title = currentTitle,
            isLive = true,
            startPositionMs = C.TIME_UNSET,
            playbackSpeed = 1.0f,
        )
        return true
    }

    override fun seekTo(positionMs: Long) {
        if (currentContentKind == PlaybackContentKind.Live) return
        val player = exoPlayer ?: return
        val rawDur = player.duration
        val effectiveDur = if (rawDur != C.TIME_UNSET && rawDur > 0L) rawDur else _state.value.durationMs
        val clamped = clampSeekPositionMs(positionMs, effectiveDur)
        player.seekTo(clamped)
        _state.update {
            it.copy(
                positionMs = clamped,
                isPlaybackEnded = false,
            )
        }
    }

    override fun seekBy(deltaMs: Long) {
        if (currentContentKind == PlaybackContentKind.Live) return
        val player = exoPlayer ?: return
        val rawDur = player.duration
        val effectiveDur = if (rawDur != C.TIME_UNSET && rawDur > 0L) rawDur else _state.value.durationMs
        val current = player.currentPosition.coerceAtLeast(0L)
        val target = computeSkipSeekTargetMs(current, deltaMs, effectiveDur)
        player.seekTo(target)
        _state.update {
            it.copy(
                positionMs = target,
                isPlaybackEnded = false,
            )
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        val next = resolvePlaybackSpeedForContentKind(currentContentKind, speed)
        exoPlayer?.setPlaybackParameters(PlaybackParameters(next))
        _state.update { it.copy(playbackSpeed = next) }
    }

    override fun replay() {
        if (currentContentKind == PlaybackContentKind.Live) return
        val player = exoPlayer ?: return
        player.seekTo(0L)
        player.playWhenReady = true
        player.play()
        _state.update {
            it.copy(
                positionMs = 0L,
                isPlaybackEnded = false,
            )
        }
    }

    override fun refreshPositionSnapshot() {
        if (currentContentKind == PlaybackContentKind.Live) return
        val player = exoPlayer ?: return
        val rawDur = player.duration
        val resolvedDur = if (rawDur != C.TIME_UNSET && rawDur > 0L) rawDur else _state.value.durationMs
        val pos = player.currentPosition.coerceAtLeast(0L)
        val buf = player.bufferedPosition.coerceAtLeast(0L)
        val ended = player.playbackState == Player.STATE_ENDED
        _state.update {
            if (it.positionMs == pos && it.durationMs == resolvedDur && it.bufferedPositionMs == buf && it.isPlaybackEnded == ended) {
                it
            } else {
                it.copy(
                    positionMs = if (ended && resolvedDur > 0L) resolvedDur else pos,
                    durationMs = resolvedDur,
                    bufferedPositionMs = buf,
                    isPlaybackEnded = ended,
                )
            }
        }
    }

    private fun prepareHls(
        url: String,
        channelLogin: String,
        title: String,
        isLive: Boolean,
        startPositionMs: Long,
        playbackSpeed: Float,
    ) {
        val player = ensurePlayer()
        val builder = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title.ifBlank { channelLogin })
                    .setArtist(channelLogin)
                    .build(),
            )
        if (isLive) {
            builder.setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(2_000)
                    .build(),
            )
        }

        val hlsFactory = HlsMediaSource.Factory(httpDataSourceFactory)
            .setAllowChunklessPreparation(true)
        if (isLive) {
            hlsFactory.setPlaylistParserFactory(mainAdPlaylistParserFactory)
        }
        val hlsSource = hlsFactory.createMediaSource(builder.build())

        player.setPlaybackParameters(PlaybackParameters(playbackSpeed))
        if (startPositionMs != C.TIME_UNSET && startPositionMs > 0L) {
            player.setMediaSource(hlsSource, startPositionMs)
        } else {
            player.setMediaSource(hlsSource)
        }
        player.prepare()
        player.playWhenReady = true
    }

    private fun prepareProgressive(
        url: String,
        channelLogin: String,
        title: String,
        startPositionMs: Long,
        playbackSpeed: Float,
    ) {
        val player = ensurePlayer()
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title.ifBlank { channelLogin })
                    .setArtist(channelLogin)
                    .build(),
            )
            .build()

        val source = ProgressiveMediaSource.Factory(httpDataSourceFactory)
            .createMediaSource(mediaItem)

        player.setPlaybackParameters(PlaybackParameters(playbackSpeed))
        if (startPositionMs > 0L) {
            player.setMediaSource(source, startPositionMs)
        } else {
            player.setMediaSource(source)
        }
        player.prepare()
        player.playWhenReady = true
    }

    override fun play() {
        val player = exoPlayer ?: return
        if (currentContentKind != PlaybackContentKind.Live &&
            (player.playbackState == Player.STATE_ENDED || _state.value.isPlaybackEnded)
        ) {
            player.seekTo(0L)
        }
        player.playWhenReady = true
        player.play()
    }

    override fun pause() {
        exoPlayer?.pause()
    }

    override fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) pause() else play()
    }

    override fun setMuted(muted: Boolean) {
        val snapshot = _state.value
        exoPlayer?.volume = computeEffectiveVolume(
            isUserMuted = muted,
            isAdActive = snapshot.activeAdBreak != null && currentContentKind == PlaybackContentKind.Live,
            adAudioMode = snapshot.adAudioMode,
        )
        _state.update { it.copy(isMuted = muted) }
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    override fun setAdAudioMode(mode: AdAudioMode) {
        val snapshot = _state.value
        _state.update { it.copy(adAudioMode = mode) }
        exoPlayer?.volume = computeEffectiveVolume(
            isUserMuted = snapshot.isMuted,
            isAdActive = snapshot.activeAdBreak != null && currentContentKind == PlaybackContentKind.Live,
            adAudioMode = mode,
        )
    }

    override fun refreshActiveAdState() {
        evaluateActiveAdBreak()
    }

    override fun simulateDebugAdBreak(adBreak: TwitchAdBreak) {
        if (currentContentKind != PlaybackContentKind.Live || currentChannelLogin.isBlank()) return
        synchronized(adBreaksLock) {
            simulatedDebugAdBreak = adBreak
        }
        mainHandler.post { evaluateActiveAdBreak() }
    }

    override fun clearSimulatedDebugAdBreak() {
        synchronized(adBreaksLock) {
            simulatedDebugAdBreak = null
        }
        mainHandler.post { evaluateActiveAdBreak() }
    }

    private fun evaluateActiveAdBreak() {
        if (currentContentKind != PlaybackContentKind.Live || currentChannelLogin.isBlank()) {
            clearAdTrackingInternal(restoreVolume = true)
            if (_state.value.activeAdBreak != null) {
                _state.update { it.copy(activeAdBreak = null, adPlaybackEpochMs = 0L) }
            }
            return
        }

        val sim = synchronized(adBreaksLock) { simulatedDebugAdBreak }
        var matchedAd: TwitchAdBreak? = null
        var playbackEpochMs = 0L

        if (sim != null) {
            val now = System.currentTimeMillis()
            if (sim.isActiveAt(now)) {
                matchedAd = sim
                playbackEpochMs = now
            } else {
                synchronized(adBreaksLock) {
                    if (simulatedDebugAdBreak?.id == sim.id) {
                        simulatedDebugAdBreak = null
                    }
                }
            }
        }

        if (matchedAd == null) {
            val player = exoPlayer
            val timeline = player?.currentTimeline
            if (player != null && timeline != null && !timeline.isEmpty) {
                val windowIndex = player.currentMediaItemIndex
                if (windowIndex in 0 until timeline.windowCount) {
                    timeline.getWindow(windowIndex, timelineWindow)
                    val windowStart = timelineWindow.windowStartTimeMs
                    if (windowStart != C.TIME_UNSET && windowStart > 0L) {
                        val posMs = player.currentPosition.coerceAtLeast(0L)
                        playbackEpochMs = windowStart + posMs
                        val activeCandidate = synchronized(adBreaksLock) {
                            knownAdBreaks = TwitchHlsAdParser.pruneExpiredAds(
                                ads = knownAdBreaks,
                                nowEpochMs = playbackEpochMs,
                            )
                            TwitchHlsAdParser.findActiveAdBreak(knownAdBreaks, playbackEpochMs)
                        }
                        matchedAd = activeCandidate
                    }
                }
            }
        }

        val snapshot = _state.value
        val desiredVolume = computeEffectiveVolume(
            isUserMuted = snapshot.isMuted,
            isAdActive = matchedAd != null,
            adAudioMode = snapshot.adAudioMode,
        )
        exoPlayer?.let { player ->
            if (kotlin.math.abs(player.volume - desiredVolume) > 0.001f) {
                player.volume = desiredVolume
            }
        }

        if (snapshot.activeAdBreak != matchedAd ||
            (matchedAd != null && snapshot.adPlaybackEpochMs != playbackEpochMs) ||
            (matchedAd == null && snapshot.adPlaybackEpochMs != 0L)
        ) {
            _state.update {
                it.copy(
                    activeAdBreak = matchedAd,
                    adPlaybackEpochMs = if (matchedAd != null) playbackEpochMs else 0L,
                )
            }
        }
    }

    private fun clearAdTrackingInternal(restoreVolume: Boolean) {
        synchronized(adBreaksLock) {
            knownAdBreaks = emptyList()
            simulatedDebugAdBreak = null
        }
        if (restoreVolume) {
            val userMuted = _state.value.isMuted
            exoPlayer?.volume = if (userMuted) 0f else 1f
        }
    }

    private fun computeEffectiveVolume(
        isUserMuted: Boolean,
        isAdActive: Boolean,
        adAudioMode: AdAudioMode,
    ): Float {
        if (isUserMuted) return 0f
        return if (isAdActive) adAudioMode.volumeFloat else 1f
    }

    override fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimer.setMinutes(minutes)
    }

    override fun cancelSleepTimer() {
        sleepTimer.cancel()
    }

    override fun stop() {
        sleepTimer.cancel()
        exoPlayer?.let { player ->
            player.stop()
            player.clearMediaItems()
        }
        resetMetadataToStopped()
        PlaybackService.detachAndStopIfRunning(appContext)
    }

    override fun release() {
        sleepTimer.cancel()
        clearAdTrackingInternal(restoreVolume = false)
        val player = exoPlayer
        exoPlayer = null
        if (player != null) {
            player.removeListener(listener)
            player.release()
        }
        currentContentKind = PlaybackContentKind.Live
        currentMediaId = ""
        currentChannelLogin = ""
        currentTitle = ""
        currentMasterUrl = ""
        currentSelectedUrl = ""
        _state.update {
            it.copy(
                playerGeneration = it.playerGeneration + 1,
                contentKind = PlaybackContentKind.Live,
                activeMediaId = "",
                hasActiveMedia = false,
                isPlaying = false,
                isBuffering = false,
                isPlaybackEnded = false,
                isAudioOnly = false,
                positionMs = 0L,
                durationMs = 0L,
                bufferedPositionMs = 0L,
                playbackSpeed = 1.0f,
                activeQualityId = PlayerPlaybackState.AUTO_QUALITY_ID,
                availableQualities = emptyList(),
                activeChannelLogin = "",
                activeDisplayName = "",
                activeBroadcasterId = "",
                activeTitle = "",
                activeViewerCount = 0L,
                activeStartedAt = "",
                activeAdBreak = null,
                adPlaybackEpochMs = 0L,
                errorMessage = null,
            )
        }
    }

    private fun resetMetadataToStopped() {
        clearAdTrackingInternal(restoreVolume = true)
        currentContentKind = PlaybackContentKind.Live
        currentMediaId = ""
        currentChannelLogin = ""
        currentTitle = ""
        currentMasterUrl = ""
        currentSelectedUrl = ""
        _state.update {
            it.copy(
                contentKind = PlaybackContentKind.Live,
                activeMediaId = "",
                hasActiveMedia = false,
                isPlaying = false,
                isBuffering = false,
                isPlaybackEnded = false,
                isAudioOnly = false,
                positionMs = 0L,
                durationMs = 0L,
                bufferedPositionMs = 0L,
                playbackSpeed = 1.0f,
                activeQualityId = PlayerPlaybackState.AUTO_QUALITY_ID,
                availableQualities = emptyList(),
                activeChannelLogin = "",
                activeDisplayName = "",
                activeBroadcasterId = "",
                activeTitle = "",
                activeViewerCount = 0L,
                activeStartedAt = "",
                activeAdBreak = null,
                adPlaybackEpochMs = 0L,
                errorMessage = null,
            )
        }
    }

    override fun media3Player(): Player? = exoPlayer
}
