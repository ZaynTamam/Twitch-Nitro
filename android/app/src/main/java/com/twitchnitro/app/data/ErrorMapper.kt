package com.twitchnitro.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.twitchnitro.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import uniffi.twitch_ffi.FfiException

val DEFAULT_NETWORK_RETRY_BACKOFFS_MS: LongArray = longArrayOf(400L, 900L)

/**
 * Checks whether the active Android network advertises NET_CAPABILITY_INTERNET.
 * Returns false when offline (no active network or missing internet capability).
 */
fun hasInternetCapability(context: Context): Boolean {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching true
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)
}

/**
 * Lightweight retry helper for read-only GQL/resolve queries:
 * - Retries ONLY transient [FfiException.Network] up to [backoffDelaysMs].size times (default 2 retries = 3 total attempts).
 * - Never swallows [CancellationException].
 * - Never retries [FfiException.HttpStatus], [FfiException.ChannelOffline], or other errors.
 * - Fast-fails immediately without backoff when [isOnline] returns false.
 */
suspend fun <T> retryOnTransientNetwork(
    isOnline: () -> Boolean = { true },
    backoffDelaysMs: LongArray = DEFAULT_NETWORK_RETRY_BACKOFFS_MS,
    delayFn: suspend (Long) -> Unit = { delay(it) },
    block: suspend () -> T,
): T {
    var attempt = 0
    while (true) {
        try {
            return block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: FfiException.Network) {
            if (!isOnline() || attempt >= backoffDelaysMs.size) {
                throw err
            }
            val delayMs = backoffDelaysMs[attempt]
            attempt += 1
            delayFn(delayMs)
        }
    }
}

/**
 * Maps internal Rust/UniFFI and network exceptions to clean user-facing strings
 * so raw `msg=...` prefixes or internal URLs never leak to UI surfaces.
 * Original error details are logged via Log.w strictly in BuildConfig.DEBUG.
 */
fun Throwable.toUserFriendlyMessage(): String {
    if (BuildConfig.DEBUG) {
        runCatching {
            Log.w("NitroError", "${this::class.java.simpleName}: ${this.message}", this)
        }
    }
    return when (this) {
        is FfiException.Network -> "Couldn't reach Twitch. Check your connection and try again."
        is FfiException.HttpStatus -> {
            val code = this.status.toInt()
            if (code == 429) {
                "Too many requests. Please wait a moment."
            } else {
                "Twitch is temporarily unavailable (HTTP $code)."
            }
        }
        is FfiException.ChannelOffline -> "This channel is offline."
        is FfiException.SubscriberOnly -> "This video is for subscribers only."
        else -> "Something went wrong. Please try again."
    }
}
