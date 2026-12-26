package com.twitchnitro.app.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Immutable
data class FollowedCategory(
    val id: String = "",
    val name: String,
    val displayName: String = name,
    val boxArtUrl: String = "",
)

private val Context.localCategoryFollowsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nitro_local_category_follows",
)

private const val FIELD_SEP = "\t"
private const val MAX_FOLLOWED_CATEGORIES = 100

/**
 * Pure helper: toggles [target] inside [current] using case-insensitive deduplication on [FollowedCategory.name].
 * Newly followed categories are prepended to index 0. Returns `(updatedList, isNowFollowing)`.
 */
fun toggleLocalCategoryFollowList(
    current: List<FollowedCategory>,
    target: FollowedCategory,
): Pair<List<FollowedCategory>, Boolean> {
    val cleanName = target.name.trim()
    if (cleanName.isEmpty()) return current to false
    val key = cleanName.lowercase()
    val exists = current.any { it.name.trim().lowercase() == key }
    if (exists) {
        return current.filterNot { it.name.trim().lowercase() == key } to false
    }
    val sanitized = FollowedCategory(
        id = target.id.trim(),
        name = cleanName,
        displayName = target.displayName.trim().ifEmpty { cleanName },
        boxArtUrl = target.boxArtUrl.trim(),
    )
    val updated = buildList(minOf(current.size + 1, MAX_FOLLOWED_CATEGORIES)) {
        add(sanitized)
        for (item in current) {
            if (size >= MAX_FOLLOWED_CATEGORIES) break
            if (item.name.trim().lowercase() != key) {
                add(item)
            }
        }
    }
    return updated to true
}

/**
 * Pure helper: checks if a category matching [nameOrId] (case-insensitive name or exact id)
 * is present in [followed].
 */
fun isCategoryFollowed(
    followed: List<FollowedCategory>,
    nameOrId: String,
): Boolean {
    val clean = nameOrId.trim()
    if (clean.isEmpty()) return false
    val lower = clean.lowercase()
    return followed.any { item ->
        item.name.trim().lowercase() == lower ||
            item.displayName.trim().lowercase() == lower ||
            (item.id.isNotBlank() && item.id == clean)
    }
}

private fun sanitizeField(value: String): String =
    value.trim().replace("\t", " ").replace("\n", " ").replace("\r", " ")

internal fun encodeFollowedCategories(categories: List<FollowedCategory>): String {
    val seen = LinkedHashSet<String>()
    val lines = ArrayList<String>(categories.size)
    for (cat in categories) {
        val name = sanitizeField(cat.name)
        if (name.isEmpty()) continue
        if (!seen.add(name.lowercase())) continue
        val id = sanitizeField(cat.id)
        val display = sanitizeField(cat.displayName).ifEmpty { name }
        val art = sanitizeField(cat.boxArtUrl)
        lines.add(listOf(id, name, display, art).joinToString(FIELD_SEP))
        if (lines.size >= MAX_FOLLOWED_CATEGORIES) break
    }
    return lines.joinToString("\n")
}

internal fun decodeFollowedCategories(raw: String?): List<FollowedCategory> {
    if (raw.isNullOrBlank()) return emptyList()
    val seen = LinkedHashSet<String>()
    val out = ArrayList<FollowedCategory>()
    for (line in raw.lineSequence()) {
        if (line.isBlank()) continue
        val parts = line.split(FIELD_SEP)
        val id = parts.getOrNull(0)?.trim().orEmpty()
        val name = parts.getOrNull(1)?.trim().orEmpty()
        if (name.isEmpty()) continue
        if (!seen.add(name.lowercase())) continue
        val display = parts.getOrNull(2)?.trim().orEmpty().ifEmpty { name }
        val art = parts.getOrNull(3)?.trim().orEmpty()
        out.add(
            FollowedCategory(
                id = id,
                name = name,
                displayName = display,
                boxArtUrl = art,
            ),
        )
        if (out.size >= MAX_FOLLOWED_CATEGORIES) break
    }
    return out
}

/**
 * Local-only lazy DataStore persistence for followed categories without login.
 * Kept isolated from SecureTokenStore, AppSettingsStore, and LocalBackupManager.
 */
class LocalCategoryFollowStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore by lazy { appContext.localCategoryFollowsDataStore }

    suspend fun loadInitial(): List<FollowedCategory> = withContext(Dispatchers.IO) {
        val prefs = dataStore.data.first()
        decodeFollowedCategories(prefs[KEY_FOLLOWED_CATEGORIES])
    }

    suspend fun saveCategories(categories: List<FollowedCategory>) = withContext(Dispatchers.IO) {
        val encoded = encodeFollowedCategories(categories)
        dataStore.edit { prefs ->
            if (encoded.isEmpty()) {
                prefs.remove(KEY_FOLLOWED_CATEGORIES)
            } else {
                prefs[KEY_FOLLOWED_CATEGORIES] = encoded
            }
        }
    }

    suspend fun toggleFollow(category: FollowedCategory): Pair<List<FollowedCategory>, Boolean> =
        withContext(Dispatchers.IO) {
            val current = loadInitial()
            val (updated, isNowFollowing) = toggleLocalCategoryFollowList(current, category)
            saveCategories(updated)
            updated to isNowFollowing
        }

    suspend fun isFollowing(nameOrId: String): Boolean = withContext(Dispatchers.IO) {
        isCategoryFollowed(loadInitial(), nameOrId)
    }

    companion object {
        private val KEY_FOLLOWED_CATEGORIES = stringPreferencesKey("followed_categories_v1")
    }
}
