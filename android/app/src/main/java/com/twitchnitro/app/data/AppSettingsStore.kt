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

private val Context.appSettingsDataStore by preferencesDataStore(name = "nitro_app_settings")

enum class StartTab(val label: String) {
    HOME_LIVE("Live"),
    HOME_FOLLOWING("Following"),
    BROWSE("Browse");

    companion object {
        fun fromStored(raw: String?): StartTab =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HOME_LIVE
    }
}

enum class DefaultQualityPref(
    val label: String,
    val targetHeight: Int?,
) {
    AUTO("Auto", null),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480),
    P360("360p", 360),
    AUDIO_ONLY("Audio only", null);

    companion object {
        fun fromStored(raw: String?): DefaultQualityPref =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

enum class LivePreviewMode(val label: String) {
    OFF("Off"),
    LONG_PRESS_ONLY("Long-press"),
    WIFI_ONLY("Wi-Fi only"),
    ALWAYS("Always");

    companion object {
        fun fromStored(raw: String?): LivePreviewMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WIFI_ONLY
    }
}

enum class AdAudioMode(
    val pillLabel: String,
    val volumeFloat: Float,
) {
    MUTED("Mute", 0.0f),
    DUCKED("15%", 0.15f),
    FULL("Full", 1.0f);

    fun next(): AdAudioMode = when (this) {
        DUCKED -> MUTED
        MUTED -> FULL
        FULL -> DUCKED
    }

    companion object {
        fun fromStored(raw: String?): AdAudioMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DUCKED
    }
}

@Immutable
data class AppSettings(
    val amoledBlack: Boolean = false,
    val startTab: StartTab = StartTab.HOME_LIVE,
    val defaultWifiQuality: DefaultQualityPref = DefaultQualityPref.AUTO,
    val defaultCellularQuality: DefaultQualityPref = DefaultQualityPref.AUTO,
    val livePreviewMode: LivePreviewMode = LivePreviewMode.WIFI_ONLY,
    val adAudioMode: AdAudioMode = AdAudioMode.DUCKED,
)

/**
 * Non-sensitive Jetpack DataStore for app-level preferences
 * (separate from SecureTokenStore, LocalFollowStore, and ChatSettingsStore).
 */
class AppSettingsStore(private val context: Context) {

    val settingsFlow: Flow<AppSettings> = context.appSettingsDataStore.data.map { prefs ->
        AppSettings(
            amoledBlack = prefs[KEY_AMOLED_BLACK] ?: false,
            startTab = StartTab.fromStored(prefs[KEY_START_TAB]),
            defaultWifiQuality = DefaultQualityPref.fromStored(prefs[KEY_DEFAULT_WIFI_QUALITY]),
            defaultCellularQuality = DefaultQualityPref.fromStored(prefs[KEY_DEFAULT_CELLULAR_QUALITY]),
            livePreviewMode = LivePreviewMode.fromStored(prefs[KEY_LIVE_PREVIEW_MODE]),
            adAudioMode = AdAudioMode.fromStored(prefs[KEY_AD_AUDIO_MODE]),
        )
    }

    suspend fun loadInitial(): AppSettings = settingsFlow.first()

    suspend fun setAmoledBlack(enabled: Boolean) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_AMOLED_BLACK] = enabled
        }
    }

    suspend fun setStartTab(tab: StartTab) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_START_TAB] = tab.name
        }
    }

    suspend fun setDefaultWifiQuality(pref: DefaultQualityPref) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_WIFI_QUALITY] = pref.name
        }
    }

    suspend fun setDefaultCellularQuality(pref: DefaultQualityPref) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_CELLULAR_QUALITY] = pref.name
        }
    }

    suspend fun setLivePreviewMode(mode: LivePreviewMode) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_LIVE_PREVIEW_MODE] = mode.name
        }
    }

    suspend fun setAdAudioMode(mode: AdAudioMode) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_AD_AUDIO_MODE] = mode.name
        }
    }

    suspend fun replaceAll(settings: AppSettings) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_AMOLED_BLACK] = settings.amoledBlack
            prefs[KEY_START_TAB] = settings.startTab.name
            prefs[KEY_DEFAULT_WIFI_QUALITY] = settings.defaultWifiQuality.name
            prefs[KEY_DEFAULT_CELLULAR_QUALITY] = settings.defaultCellularQuality.name
            prefs[KEY_LIVE_PREVIEW_MODE] = settings.livePreviewMode.name
            prefs[KEY_AD_AUDIO_MODE] = settings.adAudioMode.name
        }
    }

    suspend fun resetToDefaults() {
        replaceAll(AppSettings())
    }

    companion object {
        private val KEY_AMOLED_BLACK = booleanPreferencesKey("amoled_black")
        private val KEY_START_TAB = stringPreferencesKey("start_tab")
        private val KEY_DEFAULT_WIFI_QUALITY = stringPreferencesKey("default_wifi_quality")
        private val KEY_DEFAULT_CELLULAR_QUALITY = stringPreferencesKey("default_cellular_quality")
        private val KEY_LIVE_PREVIEW_MODE = stringPreferencesKey("live_preview_mode")
        private val KEY_AD_AUDIO_MODE = stringPreferencesKey("ad_audio_mode")
    }
}
