package com.twitchnitro.app.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.twitchnitro.app.MainActivity

/**
 * Shared singleton holder so MainActivity UI and PlaybackService (background audio)
 * attach to the exact same stable Media3PlayerEngine wrapper and StateFlow.
 * Releasing destroys only the internal ExoPlayer while preserving the StateFlow wrapper.
 */
object PlayerEngineRegistry {
    @Volatile
    private var instance: Media3PlayerEngine? = null

    fun getOrCreate(context: Context): VideoPlayerEngine = getOrCreateMedia3(context)

    internal fun getOrCreateMedia3(context: Context): Media3PlayerEngine {
        return instance ?: synchronized(this) {
            instance ?: Media3PlayerEngine(context.applicationContext).also { instance = it }
        }
    }

    fun release() {
        synchronized(this) {
            instance?.release()
        }
    }
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)
        activeInstance = this
        val player = PlayerEngineRegistry.getOrCreateMedia3(this).ensurePlayer()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val state = PlayerEngineRegistry.getOrCreate(this).state.value
        if (!state.isPlaying && !state.isBuffering) {
            detachSessionAndStop()
        }
    }

    private fun detachSessionAndStop() {
        mediaSession?.let { session ->
            if (isSessionAdded(session)) {
                removeSession(session)
            }
            session.release()
        }
        mediaSession = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        mediaSession?.let { session ->
            if (isSessionAdded(session)) {
                removeSession(session)
            }
            session.release()
        }
        mediaSession = null
        val state = PlayerEngineRegistry.getOrCreate(this).state.value
        if (!state.isPlaying && !state.isBuffering) {
            PlayerEngineRegistry.release()
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var activeInstance: PlaybackService? = null

        fun detachAndStopIfRunning(context: Context) {
            activeInstance?.detachSessionAndStop()
            context.applicationContext.stopService(Intent(context.applicationContext, PlaybackService::class.java))
        }
    }
}
