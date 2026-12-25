package com.twitchnitro.app.data

import java.net.URI

private val ALLOWED_TWITCH_HOSTS = setOf(
    "twitch.tv",
    "www.twitch.tv",
    "m.twitch.tv",
)

private val RESERVED_TWITCH_PATHS = setOf(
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

private val VALID_LOGIN_REGEX = Regex("^[a-z0-9_]{1,25}$")

/**
 * Pure parser for incoming Twitch web channel deep links (`https://twitch.tv/<login>`,
 * `www.twitch.tv/<login>/`, `m.twitch.tv/<login>?...`, `http://...`).
 *
 * Accepts strictly single-segment channel profile paths matching `[a-z0-9_]{1,25}`.
 * Rejects reserved Twitch system paths, multi-segment subpaths (e.g. `/clip/`, `/videos`),
 * non-Twitch hosts, and non-http(s) schemes.
 */
fun parseTwitchChannelLogin(rawUri: String?): String? {
    val trimmed = rawUri?.trim().orEmpty()
    if (trimmed.isEmpty()) return null

    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "https" && scheme != "http") return null

    val host = uri.host?.lowercase() ?: return null
    if (host !in ALLOWED_TWITCH_HOSTS) return null

    val rawPath = uri.rawPath?.trim().orEmpty()
    if (rawPath.isEmpty() || rawPath == "/") return null

    val trimmedPath = rawPath.removePrefix("/").removeSuffix("/")
    if (trimmedPath.isEmpty() || '/' in trimmedPath) return null

    val login = trimmedPath.lowercase()
    if (login in RESERVED_TWITCH_PATHS) return null
    if (!VALID_LOGIN_REGEX.matches(login)) return null

    return login
}
