package com.twitchnitro.app.player

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Shared singleton holder so MainActivity UI and PlaybackService (background audio)
 * attach to the exact same Media3 engine with zero rebuffering on background transition.
 */
object PlayerEngineRegistry {
    @Volatile
    private var instance: VideoPlayerEngine? = null

    fun getOrCreate(context: Context): VideoPlayerEngine {
        return instance ?: synchronized(this) {
            instance ?: Media3PlayerEngine(context.applicationContext).also { instance = it }
        }
    }

    fun release() {
        synchronized(this) {
            instance?.release()
            instance = null
        }
    }
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = PlayerEngineRegistry.getOrCreate(this).media3Player()
        if (player != null) {
            mediaSession = MediaSession.Builder(this, player).build()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
