package com.twitchnitro.app.player

import android.content.Context
import androidx.annotation.OptIn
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

    private val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext)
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

    private val _state = MutableStateFlow(PlayerPlaybackState())
    override val state: StateFlow<PlayerPlaybackState> = _state.asStateFlow()

    private var currentChannelLogin = ""
    private var currentTitle = ""
    private var currentMasterUrl = ""

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val active = (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY) &&
                currentChannelLogin.isNotBlank()
            _state.update {
                it.copy(
                    hasActiveMedia = active,
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    isPlaying = exoPlayer.isPlaying,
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

    init {
        exoPlayer.addListener(listener)
    }

    override fun loadStream(
        channelLogin: String,
        title: String,
        masterPlaylistUrl: String,
        initialQuality: QualityOption?,
        availableQualities: List<QualityOption>,
    ) {
        currentChannelLogin = channelLogin
        currentTitle = title
        currentMasterUrl = masterPlaylistUrl

        val targetUrl = initialQuality?.url ?: masterPlaylistUrl
        val targetId = initialQuality?.id ?: PlayerPlaybackState.AUTO_QUALITY_ID

        _state.update {
            it.copy(
                hasActiveMedia = true,
                activeChannelLogin = channelLogin,
                activeTitle = title,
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

    private fun prepareHls(url: String, channelLogin: String, title: String) {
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

        exoPlayer.setMediaSource(hlsSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    override fun play() {
        exoPlayer.playWhenReady = true
        exoPlayer.play()
    }

    override fun pause() {
        exoPlayer.pause()
    }

    override fun togglePlayPause() {
        if (exoPlayer.isPlaying) pause() else play()
    }

    override fun setMuted(muted: Boolean) {
        exoPlayer.volume = if (muted) 0f else 1f
        _state.update { it.copy(isMuted = muted) }
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    override fun stop() {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        currentChannelLogin = ""
        currentTitle = ""
        currentMasterUrl = ""
        _state.update {
            it.copy(
                hasActiveMedia = false,
                isPlaying = false,
                isBuffering = false,
                isAudioOnly = false,
                activeQualityId = PlayerPlaybackState.AUTO_QUALITY_ID,
                availableQualities = emptyList(),
                activeChannelLogin = "",
                activeTitle = "",
                errorMessage = null,
            )
        }
    }

    override fun release() {
        exoPlayer.removeListener(listener)
        exoPlayer.release()
    }

    override fun media3Player(): Player = exoPlayer
}
