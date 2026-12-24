package com.twitchnitro.app.data

import kotlinx.coroutines.CancellationException

/**
 * Like [runCatching], but always rethrows [CancellationException] so structured
 * coroutine cancellation is never swallowed or surfaced as a UI error.
 */
inline fun <R> suspendRunCatching(block: () -> R): Result<R> {
    return try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
