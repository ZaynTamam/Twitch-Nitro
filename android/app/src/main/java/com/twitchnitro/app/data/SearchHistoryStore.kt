package com.twitchnitro.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

const val MAX_RECENT_SEARCHES = 8

private val Context.searchHistoryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nitro_search_history",
)

/**
 * Pure helper: trims [rawQuery], ignores blank input, deduplicates case-insensitively,
 * moves the entry to the front (index 0), and enforces [maxItems] (default 8).
 */
fun addRecentSearchQuery(
    current: List<String>,
    rawQuery: String,
    maxItems: Int = MAX_RECENT_SEARCHES,
): List<String> {
    val trimmed = rawQuery.trim()
    if (trimmed.isEmpty() || maxItems <= 0) return current.take(maxItems.coerceAtLeast(0))
    val normalized = trimmed.lowercase()
    return buildList(maxItems) {
        add(trimmed)
        for (item in current) {
            if (size >= maxItems) break
            val clean = item.trim()
            if (clean.isNotEmpty() && clean.lowercase() != normalized) {
                add(clean)
            }
        }
    }
}

/**
 * Pure helper: removes [rawQuery] case-insensitively from [current].
 */
fun removeRecentSearchQuery(
    current: List<String>,
    rawQuery: String,
): List<String> {
    val target = rawQuery.trim().lowercase()
    if (target.isEmpty()) return current
    return current.filterNot { it.trim().lowercase() == target }
}

internal fun encodeRecentSearches(queries: List<String>): String {
    return queries
        .map { it.trim().replace("\n", " ").replace("\r", " ") }
        .filter { it.isNotEmpty() }
        .take(MAX_RECENT_SEARCHES)
        .joinToString("\n")
}

internal fun decodeRecentSearches(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    val seen = LinkedHashSet<String>()
    val result = ArrayList<String>(MAX_RECENT_SEARCHES)
    for (line in raw.lineSequence()) {
        val clean = line.trim()
        if (clean.isEmpty()) continue
        if (seen.add(clean.lowercase())) {
            result.add(clean)
            if (result.size >= MAX_RECENT_SEARCHES) break
        }
    }
    return result
}

/**
 * Local-only DataStore persistence for up to 8 recent Search queries.
 * Kept isolated from SecureTokenStore, AppSettingsStore, and LocalBackupManager.
 */
class SearchHistoryStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore by lazy { appContext.searchHistoryDataStore }

    suspend fun loadInitial(): List<String> = withContext(Dispatchers.IO) {
        val prefs = dataStore.data.first()
        decodeRecentSearches(prefs[KEY_RECENT_QUERIES])
    }

    suspend fun saveQueries(queries: List<String>) = withContext(Dispatchers.IO) {
        val encoded = encodeRecentSearches(queries)
        dataStore.edit { prefs ->
            if (encoded.isEmpty()) {
                prefs.remove(KEY_RECENT_QUERIES)
            } else {
                prefs[KEY_RECENT_QUERIES] = encoded
            }
        }
    }

    suspend fun addQuery(query: String): List<String> = withContext(Dispatchers.IO) {
        val updated = addRecentSearchQuery(loadInitial(), query)
        saveQueries(updated)
        updated
    }

    suspend fun removeQuery(query: String): List<String> = withContext(Dispatchers.IO) {
        val updated = removeRecentSearchQuery(loadInitial(), query)
        saveQueries(updated)
        updated
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        dataStore.edit { prefs ->
            prefs.remove(KEY_RECENT_QUERIES)
        }
    }

    companion object {
        private val KEY_RECENT_QUERIES = stringPreferencesKey("recent_queries_v1")
    }
}
