package com.twitchnitro.app.data

import java.util.concurrent.atomic.AtomicLong

private val DIRECT_JUMP_LOGIN_REGEX = Regex("^[a-z0-9_]{1,25}$")

/**
 * Exact 22 reserved Twitch system paths aligned with DeepLinkParser
 * so direct-jump never routes to non-channel paths.
 */
internal val RESERVED_DIRECT_JUMP_PATHS: Set<String> = setOf(
    "directory",
    "videos",
    "clips",
    "downloads",
    "jobs",
    "turbo",
    "wallet",
    "settings",
    "subscriptions",
    "inventory",
    "drops",
    "login",
    "signup",
    "search",
    "p",
    "prime",
    "moderator",
    "u",
    "popout",
    "store",
    "friends",
    "messages",
)

/**
 * Normalizes a Search input into a valid Twitch channel login for the `Go to <login>` row:
 * - trims whitespace
 * - strips a single optional leading `@`
 * - lowercases
 * - accepts strictly `[a-z0-9_]{1,25}`
 * - rejects all 22 reserved Twitch system paths
 */
fun normalizeDirectJumpLogin(rawQuery: String?): String? {
    val trimmed = rawQuery?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val withoutAt = if (trimmed.startsWith("@")) trimmed.substring(1) else trimmed
    val login = withoutAt.lowercase()
    if (!DIRECT_JUMP_LOGIN_REGEX.matches(login)) return null
    if (login in RESERVED_DIRECT_JUMP_PATHS) return null
    return login
}

/**
 * Lightweight bounded in-memory LRU cache (default 20 normalized queries) for instant
 * autocomplete hits on backspace or repeated typing within an active session.
 */
class SearchSessionCache<T>(private val maxEntries: Int = 20) {
    private val map = LinkedHashMap<String, T>(maxEntries + 1, 0.75f, true)

    fun normalizeKey(query: String): String = query.trim().lowercase()

    @Synchronized
    fun get(query: String): T? {
        val key = normalizeKey(query)
        if (key.isEmpty()) return null
        return map[key]
    }

    @Synchronized
    fun put(query: String, value: T) {
        val key = normalizeKey(query)
        if (key.isEmpty() || maxEntries <= 0) return
        map[key] = value
        while (map.size > maxEntries) {
            val eldest = map.keys.firstOrNull() ?: break
            map.remove(eldest)
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size
}

/**
 * Monotonic sequence guard ensuring delayed autocomplete responses never overwrite
 * results belonging to a newer query.
 */
class SearchSuggestionSeqGuard {
    private val counter = AtomicLong(0L)

    fun next(): Long = counter.incrementAndGet()

    fun current(): Long = counter.get()

    fun isCurrent(seq: Long): Boolean = counter.get() == seq
}
