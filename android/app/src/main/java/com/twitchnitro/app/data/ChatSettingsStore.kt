package com.twitchnitro.app.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.chatSettingsDataStore by preferencesDataStore(name = "nitro_chat_settings")

enum class ChatFontSizePreset(
    val label: String,
    val fontSizeSp: Float,
    val lineHeightSp: Float,
) {
    Small("Small", 12f, 17f),
    Default("Default", 14f, 20f),
    Large("Large", 16f, 23f);

    companion object {
        fun fromStored(raw: String?): ChatFontSizePreset =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: Default
    }
}

@Immutable
data class ChatSettings(
    val fontSizePreset: ChatFontSizePreset = ChatFontSizePreset.Default,
    val showTimestamps: Boolean = false,
    val animateEmotes: Boolean = true,
)

/**
 * Non-sensitive Jetpack DataStore for local chat display preferences
 * (separate from SecureTokenStore and LocalFollowStore).
 */
class ChatSettingsStore(private val context: Context) {

    val settingsFlow: Flow<ChatSettings> = context.chatSettingsDataStore.data.map { prefs ->
        ChatSettings(
            fontSizePreset = ChatFontSizePreset.fromStored(prefs[KEY_FONT_SIZE]),
            showTimestamps = prefs[KEY_SHOW_TIMESTAMPS] ?: false,
            animateEmotes = prefs[KEY_ANIMATE_EMOTES] ?: true,
        )
    }

    suspend fun setFontSizePreset(preset: ChatFontSizePreset) {
        context.chatSettingsDataStore.edit { prefs ->
            prefs[KEY_FONT_SIZE] = preset.name
        }
    }

    suspend fun setShowTimestamps(show: Boolean) {
        context.chatSettingsDataStore.edit { prefs ->
            prefs[KEY_SHOW_TIMESTAMPS] = show
        }
    }

    suspend fun setAnimateEmotes(animate: Boolean) {
        context.chatSettingsDataStore.edit { prefs ->
            prefs[KEY_ANIMATE_EMOTES] = animate
        }
    }

    suspend fun loadInitial(): ChatSettings = settingsFlow.first()

    suspend fun replaceAll(settings: ChatSettings) {
        context.chatSettingsDataStore.edit { prefs ->
            prefs[KEY_FONT_SIZE] = settings.fontSizePreset.name
            prefs[KEY_SHOW_TIMESTAMPS] = settings.showTimestamps
            prefs[KEY_ANIMATE_EMOTES] = settings.animateEmotes
        }
    }

    suspend fun resetToDefaults() {
        replaceAll(ChatSettings())
    }

    companion object {
        private val KEY_FONT_SIZE = stringPreferencesKey("font_size_preset")
        private val KEY_SHOW_TIMESTAMPS = booleanPreferencesKey("show_timestamps")
        private val KEY_ANIMATE_EMOTES = booleanPreferencesKey("animate_emotes")
    }
}
