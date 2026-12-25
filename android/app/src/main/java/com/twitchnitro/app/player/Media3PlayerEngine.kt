package com.twitchnitro.app.player

import android.content.Context
import androidx.annotation.OptIn
import com.twitchnitro.app.perf.StartupProfiler
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@OptIn(UnstableApi::class)
class Media3PlayerEngine(context: Context) : VideoPlayerEngine {

    private val appContext = context.applicationContext
    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("TwitchNitro/0.1 (Android; Media3)")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(10_000)
        .setReadTimeoutMs(15_000)

    private var exoPlayer: ExoPlayer? = null

    private val _state = MutableStateFlow(PlayerPlaybackState())
    override val state: StateFlow<PlayerPlaybackState> = _state.asStateFlow()

    private val sleepTimer = SleepTimerController(
        onExpired = { stop() },
    )
    override val sleepTimerDeadlineMs: StateFlow<Long?> = sleepTimer.deadlineElapsedMs
    override val sleepTimerPresetMinutes: StateFlow<Int?> = sleepTimer.selectedPresetMinutes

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
            val active = (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY) &&
                currentChannelLogin.isNotBlank()
            _state.update {
                it.copy(
                    hasActiveMedia = active,
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    isPlaying = player?.isPlaying == true,
                    errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage,
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(
                    hasActiveMedia = false,
                    isBuffering = false,
                    isPlaying = false,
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
        created.volume = if (_state.value.isMuted) 0f else 1f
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
        currentChannelLogin = channelLogin
        currentTitle = title
        currentMasterUrl = masterPlaylistUrl

        val targetUrl = initialQuality?.url ?: masterPlaylistUrl
        val targetId = initialQuality?.id ?: PlayerPlaybackState.AUTO_QUALITY_ID
        currentSelectedUrl = targetUrl

        _state.update {
            it.copy(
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
                errorMessage = null,
            )
        }
        prepareHls(targetUrl, channelLogin, title)
    }

    override fun selectQuality(option: QualityOption) {
        val url = if (option.id == PlayerPlaybackState.AUTO_QUALITY_ID) {
            currentMasterUrl
        } else {
            option.url
        }
        if (url.isBlank()) return
        currentSelectedUrl = url
        _state.update {
            it.copy(
                activeQualityId = option.id,
                isAudioOnly = option.isAudioOnly,
                isBuffering = true,
                errorMessage = null,
            )
        }
        prepareHls(url, currentChannelLogin, currentTitle)
    }

    override fun reloadLiveEdge(): Boolean {
        val url = currentSelectedUrl.ifBlank { currentMasterUrl }
        if (currentChannelLogin.isBlank() || url.isBlank()) return false
        _state.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
            )
        }
        prepareHls(url, currentChannelLogin, currentTitle)
        return true
    }

    private fun prepareHls(url: String, channelLogin: String, title: String) {
        val player = ensurePlayer()
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(2_000)
                    .build(),
            )
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title.ifBlank { channelLogin })
                    .setArtist(channelLogin)
                    .build(),
            )
            .build()

        val hlsSource = HlsMediaSource.Factory(httpDataSourceFactory)
            .setAllowChunklessPreparation(true)
            .createMediaSource(mediaItem)

        player.setMediaSource(hlsSource)
        player.prepare()
        player.playWhenReady = true
    }

    override fun play() {
        val player = exoPlayer ?: return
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
        exoPlayer?.volume = if (muted) 0f else 1f
        _state.update { it.copy(isMuted = muted) }
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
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
        val player = exoPlayer
        exoPlayer = null
        if (player != null) {
            player.removeListener(listener)
            player.release()
        }
        currentChannelLogin = ""
        currentTitle = ""
        currentMasterUrl = ""
        currentSelectedUrl = ""
        _state.update {
            it.copy(
                playerGeneration = it.playerGeneration + 1,
                hasActiveMedia = false,
                isPlaying = false,
                isBuffering = false,
                isAudioOnly = false,
                activeQualityId = PlayerPlaybackState.AUTO_QUALITY_ID,
                availableQualities = emptyList(),
                activeChannelLogin = "",
                activeDisplayName = "",
                activeBroadcasterId = "",
                activeTitle = "",
                activeViewerCount = 0L,
                activeStartedAt = "",
                errorMessage = null,
            )
        }
    }

    private fun resetMetadataToStopped() {
        currentChannelLogin = ""
        currentTitle = ""
        currentMasterUrl = ""
        currentSelectedUrl = ""
        _state.update {
            it.copy(
                hasActiveMedia = false,
                isPlaying = false,
                isBuffering = false,
                isAudioOnly = false,
                activeQualityId = PlayerPlaybackState.AUTO_QUALITY_ID,
                availableQualities = emptyList(),
                activeChannelLogin = "",
                activeDisplayName = "",
                activeBroadcasterId = "",
                activeTitle = "",
                activeViewerCount = 0L,
                activeStartedAt = "",
                errorMessage = null,
            )
        }
    }

    override fun media3Player(): Player? = exoPlayer
}
