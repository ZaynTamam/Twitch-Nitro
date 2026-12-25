package com.twitchnitro.app.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.media3.common.Player
import kotlinx.coroutines.flow.StateFlow

@Immutable
data class QualityOption(
    val id: String,
    val label: String,
    val url: String,
    val isAudioOnly: Boolean = false,
    val height: Int = 0,
)

@Immutable
data class PlayerPlaybackState(
    val playerGeneration: Int = 0,
    val hasActiveMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isMuted: Boolean = false,
    val isAudioOnly: Boolean = false,
    val errorMessage: String? = null,
    val activeQualityId: String = AUTO_QUALITY_ID,
    val availableQualities: List<QualityOption> = emptyList(),
    val activeChannelLogin: String = "",
    val activeDisplayName: String = "",
    val activeBroadcasterId: String = "",
    val activeTitle: String = "",
    val activeViewerCount: Long = 0L,
    val activeStartedAt: String = "",
) {
    companion object {
        const val AUTO_QUALITY_ID = "auto"
    }
}

/**
 * Abstraction over the underlying video playback engine.
 * Starts with Media3/ExoPlayer; Amazon IVS Player SDK can be plugged in without changing UI or Rust.
 */
@Stable
interface VideoPlayerEngine {
    val state: StateFlow<PlayerPlaybackState>
    val sleepTimerDeadlineMs: StateFlow<Long?>
    val sleepTimerPresetMinutes: StateFlow<Int?>

    fun loadStream(
        channelLogin: String,
        title: String,
        masterPlaylistUrl: String,
        initialQuality: QualityOption?,
        availableQualities: List<QualityOption> = emptyList(),
        displayName: String = channelLogin,
        broadcasterId: String = "",
        viewerCount: Long = 0L,
        startedAt: String = "",
    )

    fun selectQuality(option: QualityOption)
    fun reloadLiveEdge(): Boolean
    fun play()
    fun pause()
    fun togglePlayPause()
    fun setMuted(muted: Boolean)
    fun toggleMute()
    fun setSleepTimerMinutes(minutes: Int?)
    fun cancelSleepTimer()
    fun stop()
    fun release()

    /** Returns the Media3 Player instance when backed by Media3, or null for alternative engines. */
    fun media3Player(): Player?
}
