package com.twitchnitro.app.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.localFollowDataStore by preferencesDataStore(name = "nitro_local_follows")

@Immutable
data class SavedFavoriteChannel(
    val login: String,
    val displayName: String,
    val avatarUrl: String = "",
    val isPartner: Boolean = false,
)

/**
 * Non-sensitive Jetpack DataStore persistence for local followed/favorite channels
 * used when the user is browsing without a Twitch account (separate from SecureTokenStore).
 */
class LocalFollowStore(private val context: Context) {

    val favoritesFlow: Flow<List<SavedFavoriteChannel>> =
        context.localFollowDataStore.data.map { prefs ->
            decodeLocalFollows(prefs[KEY_FAVORITES].orEmpty())
        }

    suspend fun loadInitial(): List<SavedFavoriteChannel> = favoritesFlow.first()

    suspend fun saveFavorites(list: List<SavedFavoriteChannel>) {
        val normalized = normalizeLocalFollows(list)
        context.localFollowDataStore.edit { prefs ->
            prefs[KEY_FAVORITES] = encodeLocalFollows(normalized)
        }
    }

    companion object {
        private val KEY_FAVORITES = stringPreferencesKey("saved_favorites_v1")
    }
}

internal fun normalizeLocalFollows(list: List<SavedFavoriteChannel>): List<SavedFavoriteChannel> {
    val seen = LinkedHashSet<String>()
    val result = ArrayList<SavedFavoriteChannel>(list.size)
    for (item in list) {
        val login = item.login.trim().lowercase()
        if (login.isEmpty() || !seen.add(login)) continue
        result.add(
            SavedFavoriteChannel(
                login = login,
                displayName = item.displayName.trim().ifEmpty { login },
                avatarUrl = item.avatarUrl.trim(),
                isPartner = item.isPartner,
            ),
        )
    }
    return result
}

internal fun toggleLocalFollowList(
    current: List<SavedFavoriteChannel>,
    channel: SavedFavoriteChannel,
): Pair<List<SavedFavoriteChannel>, Boolean> {
    val key = channel.login.trim().lowercase()
    if (key.isEmpty()) return current to false
    val exists = current.any { it.login.equals(key, ignoreCase = true) }
    return if (exists) {
        current.filterNot { it.login.equals(key, ignoreCase = true) } to false
    } else {
        val added = SavedFavoriteChannel(
            login = key,
            displayName = channel.displayName.trim().ifEmpty { key },
            avatarUrl = channel.avatarUrl.trim(),
            isPartner = channel.isPartner,
        )
        (listOf(added) + current) to true
    }
}

private fun encodeField(sb: StringBuilder, value: String) {
    sb.append(value.length).append(':').append(value)
}

private fun decodeField(raw: String, offset: Int): Pair<String, Int>? {
    val colon = raw.indexOf(':', offset)
    if (colon <= offset) return null
    val len = raw.substring(offset, colon).toIntOrNull() ?: return null
    if (len < 0) return null
    val start = colon + 1
    val end = start + len
    if (end > raw.length) return null
    return raw.substring(start, end) to end
}

internal fun encodeLocalFollows(items: List<SavedFavoriteChannel>): String {
    val normalized = normalizeLocalFollows(items)
    val sb = StringBuilder()
    sb.append(normalized.size).append(';')
    for (item in normalized) {
        encodeField(sb, item.login)
        encodeField(sb, item.displayName)
        encodeField(sb, item.avatarUrl)
        encodeField(sb, if (item.isPartner) "1" else "0")
    }
    return sb.toString()
}

internal fun decodeLocalFollows(raw: String): List<SavedFavoriteChannel> {
    if (raw.isBlank()) return emptyList()
    val semi = raw.indexOf(';')
    if (semi <= 0) return emptyList()
    val count = raw.substring(0, semi).toIntOrNull() ?: return emptyList()
    if (count <= 0) return emptyList()

    var pos = semi + 1
    val out = ArrayList<SavedFavoriteChannel>(count.coerceAtMost(200))
    repeat(count) {
        val (login, p1) = decodeField(raw, pos) ?: return normalizeLocalFollows(out)
        val (displayName, p2) = decodeField(raw, p1) ?: return normalizeLocalFollows(out)
        val (avatarUrl, p3) = decodeField(raw, p2) ?: return normalizeLocalFollows(out)
        val (partnerFlag, p4) = decodeField(raw, p3) ?: return normalizeLocalFollows(out)
        pos = p4
        out.add(
            SavedFavoriteChannel(
                login = login,
                displayName = displayName,
                avatarUrl = avatarUrl,
                isPartner = partnerFlag == "1",
            ),
        )
    }
    return normalizeLocalFollows(out)
}
