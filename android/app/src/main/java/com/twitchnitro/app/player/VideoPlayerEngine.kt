package com.twitchnitro.app.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.media3.common.Player
import com.twitchnitro.app.data.AdAudioMode
import kotlinx.coroutines.flow.StateFlow

enum class PlaybackContentKind {
    Live,
    Vod,
    Clip,
}

val PLAYBACK_SPEED_PRESETS: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

fun clampSeekPositionMs(targetMs: Long, durationMs: Long): Long {
    if (durationMs <= 0L) return targetMs.coerceAtLeast(0L)
    return targetMs.coerceIn(0L, durationMs)
}

fun computeSkipSeekTargetMs(currentMs: Long, deltaMs: Long, durationMs: Long): Long =
    clampSeekPositionMs(currentMs + deltaMs, durationMs)

fun clampPlaybackSpeed(speed: Float): Float {
    if (!speed.isFinite()) return 1.0f
    return speed.coerceIn(0.5f, 2.0f)
}

fun resolvePlaybackSpeedForContentKind(
    kind: PlaybackContentKind,
    currentSpeed: Float,
): Float = when (kind) {
    PlaybackContentKind.Live -> 1.0f
    PlaybackContentKind.Vod, PlaybackContentKind.Clip -> clampPlaybackSpeed(currentSpeed)
}

fun formatPlaybackSpeedLabel(speed: Float): String {
    val clamped = clampPlaybackSpeed(speed)
    return when {
        kotlin.math.abs(clamped - 1.0f) < 0.01f -> "1x"
        kotlin.math.abs(clamped - 2.0f) < 0.01f -> "2x"
        kotlin.math.abs(clamped - 0.5f) < 0.01f -> "0.5x"
        kotlin.math.abs(clamped - 0.75f) < 0.01f -> "0.75x"
        kotlin.math.abs(clamped - 1.25f) < 0.01f -> "1.25x"
        kotlin.math.abs(clamped - 1.5f) < 0.01f -> "1.5x"
        else -> "${clamped}x"
    }
}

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
    val contentKind: PlaybackContentKind = PlaybackContentKind.Live,
    val activeMediaId: String = "",
    val hasActiveMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isPlaybackEnded: Boolean = false,
    val isMuted: Boolean = false,
    val isAudioOnly: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val errorMessage: String? = null,
    val activeQualityId: String = AUTO_QUALITY_ID,
    val availableQualities: List<QualityOption> = emptyList(),
    val activeChannelLogin: String = "",
    val activeDisplayName: String = "",
    val activeBroadcasterId: String = "",
    val activeTitle: String = "",
    val activeViewerCount: Long = 0L,
    val activeStartedAt: String = "",
    val activeAdBreak: TwitchAdBreak? = null,
    val adPlaybackEpochMs: Long = 0L,
    val adAudioMode: AdAudioMode = AdAudioMode.DUCKED,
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

    fun loadVod(
        videoId: String,
        channelLogin: String,
        title: String,
        masterPlaylistUrl: String,
        initialQuality: QualityOption?,
        availableQualities: List<QualityOption> = emptyList(),
        displayName: String = channelLogin,
        broadcasterId: String = "",
        durationHintMs: Long = 0L,
    )

    fun loadClip(
        slug: String,
        channelLogin: String,
        title: String,
        initialQuality: QualityOption,
        availableQualities: List<QualityOption>,
        displayName: String = channelLogin,
        broadcasterId: String = "",
        durationHintMs: Long = 0L,
    )

    fun selectQuality(option: QualityOption)
    fun reloadLiveEdge(): Boolean
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)
    fun setPlaybackSpeed(speed: Float)
    fun replay()
    fun refreshPositionSnapshot()
    fun play()
    fun pause()
    fun togglePlayPause()
    fun setMuted(muted: Boolean)
    fun toggleMute()
    fun setAdAudioMode(mode: AdAudioMode)
    fun refreshActiveAdState()
    fun simulateDebugAdBreak(adBreak: TwitchAdBreak)
    fun clearSimulatedDebugAdBreak()
    fun setSleepTimerMinutes(minutes: Int?)
    fun cancelSleepTimer()
    fun stop()
    fun release()

    /** Returns the Media3 Player instance when backed by Media3, or null for alternative engines. */
    fun media3Player(): Player?
}
