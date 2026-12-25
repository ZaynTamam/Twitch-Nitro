package com.twitchnitro.app.perf

import android.os.SystemClock
import android.util.Log
import com.twitchnitro.app.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight startup timing profiler active ONLY in BuildConfig.DEBUG.
 * Uses SystemClock.elapsedRealtime() relative to Application.onCreate.
 * Zero logging or overhead in release builds.
 */
object StartupProfiler {
    private const val TAG = "NitroStartup"

    @Volatile
    private var appStartElapsedMs: Long = SystemClock.elapsedRealtime()
    private val firstFrameLogged = AtomicBoolean(false)
    private val fullyDrawnLogged = AtomicBoolean(false)
    private val firstGqlLogged = AtomicBoolean(false)
    private val dsAppLogged = AtomicBoolean(false)
    private val dsFollowLogged = AtomicBoolean(false)
    private val dsChatLogged = AtomicBoolean(false)
    private val dsTokenLogged = AtomicBoolean(false)
    private val rustInitLogged = AtomicBoolean(false)

    fun markAppOnCreateStart() {
        if (!BuildConfig.DEBUG) return
        appStartElapsedMs = SystemClock.elapsedRealtime()
        Log.i(TAG, "[+0ms] Application.onCreate start")
    }

    fun mark(event: String, durationMs: Long? = null) {
        if (!BuildConfig.DEBUG) return
        val sinceStart = SystemClock.elapsedRealtime() - appStartElapsedMs
        val durSuffix = if (durationMs != null) " (dur=${durationMs}ms)" else ""
        Log.i(TAG, "[+${sinceStart}ms] $event$durSuffix")
    }

    inline fun <T> measure(event: String, block: () -> T): T {
        if (!BuildConfig.DEBUG) return block()
        val t0 = SystemClock.elapsedRealtime()
        val result = block()
        val dur = SystemClock.elapsedRealtime() - t0
        mark(event, dur)
        return result
    }

    fun markDataStoreFirstRead(storeName: String, durationMs: Long? = null) {
        if (!BuildConfig.DEBUG) return
        val flag = when (storeName) {
            "AppSettingsStore" -> dsAppLogged
            "LocalFollowStore" -> dsFollowLogged
            "ChatSettingsStore" -> dsChatLogged
            "SecureTokenStore" -> dsTokenLogged
            else -> return
        }
        if (flag.compareAndSet(false, true)) {
            mark("DataStore first emit: $storeName", durationMs)
        }
    }

    fun markRustClientReady(loadLibMs: Long, clientInitMs: Long) {
        if (!BuildConfig.DEBUG) return
        if (rustInitLogged.compareAndSet(false, true)) {
            mark("Rust FFI ready (loadLibrary=${loadLibMs}ms, NitroClient=${clientInitMs}ms)", loadLibMs + clientInitMs)
        }
    }

    fun markFirstGqlComplete(operation: String, durationMs: Long, itemCount: Int) {
        if (!BuildConfig.DEBUG) return
        if (firstGqlLogged.compareAndSet(false, true)) {
            mark("First GQL complete: $operation (items=$itemCount)", durationMs)
        }
    }

    fun markFirstComposeFrame() {
        if (!BuildConfig.DEBUG) return
        if (firstFrameLogged.compareAndSet(false, true)) {
            mark("Compose first frame (TTID)")
        }
    }

    fun markFullyDrawn() {
        if (!BuildConfig.DEBUG) return
        if (fullyDrawnLogged.compareAndSet(false, true)) {
            mark("reportFullyDrawn() called (TTFD)")
        }
    }
}
