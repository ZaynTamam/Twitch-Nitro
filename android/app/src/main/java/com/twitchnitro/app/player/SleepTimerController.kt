package com.twitchnitro.app.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monotonic-clock Sleep Timer owned by the process-level Media3PlayerEngine so countdowns
 * survive Back navigation (PlayerViewModel.onCleared), MiniPlayerBar, PiP, and screen lock.
 *
 * Uses injectable clock and scheduler for deterministic unit testing without real delays.
 */
class SleepTimerController(
    private val nowElapsedMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val scheduleDelay: (delayMs: Long, action: () -> Unit) -> () -> Unit = mainLooperScheduler(),
    private val onExpired: () -> Unit,
) {
    private val lock = Any()
    private var cancelScheduled: (() -> Unit)? = null
    private var generation: Long = 0L

    private val _deadlineElapsedMs = MutableStateFlow<Long?>(null)
    val deadlineElapsedMs: StateFlow<Long?> = _deadlineElapsedMs.asStateFlow()

    private val _selectedPresetMinutes = MutableStateFlow<Int?>(null)
    val selectedPresetMinutes: StateFlow<Int?> = _selectedPresetMinutes.asStateFlow()

    fun setMinutes(minutes: Int?) {
        if (minutes == null || minutes <= 0) {
            cancel()
            return
        }
        val delayMs = minutes.toLong() * 60_000L
        synchronized(lock) {
            cancelScheduled?.invoke()
            cancelScheduled = null
            generation += 1L
            val token = generation
            val deadline = nowElapsedMs() + delayMs
            _deadlineElapsedMs.value = deadline
            _selectedPresetMinutes.value = minutes
            cancelScheduled = scheduleDelay(delayMs) {
                var shouldTrigger = false
                synchronized(lock) {
                    if (generation == token && _deadlineElapsedMs.value != null) {
                        cancelScheduled = null
                        _deadlineElapsedMs.value = null
                        _selectedPresetMinutes.value = null
                        shouldTrigger = true
                    }
                }
                if (shouldTrigger) {
                    onExpired()
                }
            }
        }
    }

    fun cancel() {
        synchronized(lock) {
            generation += 1L
            cancelScheduled?.invoke()
            cancelScheduled = null
            _deadlineElapsedMs.value = null
            _selectedPresetMinutes.value = null
        }
    }

    fun remainingMs(): Long? {
        val deadline = _deadlineElapsedMs.value ?: return null
        return (deadline - nowElapsedMs()).coerceAtLeast(0L)
    }

    companion object {
        val PRESET_MINUTES: List<Int> = listOf(15, 30, 45, 60)

        private fun mainLooperScheduler(): (Long, () -> Unit) -> () -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { delayMs, action ->
                val runnable = Runnable { action() }
                handler.postDelayed(runnable, delayMs)
                val cancelAction: () -> Unit = { handler.removeCallbacks(runnable) }
                cancelAction
            }
        }
    }
}

internal fun formatSleepTimerCountdown(remainingMs: Long): String {
    val totalSecs = ((remainingMs + 999L) / 1000L).coerceAtLeast(0L)
    val hours = totalSecs / 3600L
    val mins = (totalSecs % 3600L) / 60L
    val secs = totalSecs % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

internal fun formatSleepTimerBadgeMinutes(remainingMs: Long): String {
    val mins = ((remainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
    return "${mins}m"
}
