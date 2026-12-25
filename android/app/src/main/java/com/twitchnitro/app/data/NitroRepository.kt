package com.twitchnitro.app.data

import android.content.Context
import com.twitchnitro.app.BuildConfig
import com.twitchnitro.app.player.isOnCellularNetwork
import com.twitchnitro.app.player.isOnUnmeteredWifi
import com.twitchnitro.app.ui.theme.NitroColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.twitch_ffi.CoreHealth
import uniffi.twitch_ffi.FfiAuthSession
import uniffi.twitch_ffi.FfiCategory
import uniffi.twitch_ffi.FfiChannelSearchItem
import uniffi.twitch_ffi.FfiChatSession
import uniffi.twitch_ffi.FfiException
import uniffi.twitch_ffi.FfiLiveChannel
import uniffi.twitch_ffi.FfiPkceAuthRequest
import uniffi.twitch_ffi.FfiResolvedStream
import uniffi.twitch_ffi.NitroClient
import uniffi.twitch_ffi.pingCore

class NitroRepository(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokenStore = SecureTokenStore(appContext)
    private val localFollowStore = LocalFollowStore(appContext)
    private val chatSettingsStore = ChatSettingsStore(appContext)
    private val appSettingsStore = AppSettingsStore(appContext)
    private val client: NitroClient by lazy { NitroClient() }

    private val _credentials = MutableStateFlow<StoredCredentials?>(null)
    val credentials: StateFlow<StoredCredentials?> = _credentials.asStateFlow()

    private val _localFavorites = MutableStateFlow<List<SavedFavoriteChannel>>(emptyList())
    val localFavorites: StateFlow<List<SavedFavoriteChannel>> = _localFavorites.asStateFlow()

    private val _chatSettings = MutableStateFlow(ChatSettings())
    val chatSettings: StateFlow<ChatSettings> = _chatSettings.asStateFlow()

    private val _appSettings = MutableStateFlow(AppSettings())
    val appSettings: StateFlow<AppSettings> = _appSettings.asStateFlow()

    @Volatile
    private var pendingPkce: PendingPkceState? = null

    init {
        scope.launch {
            tokenStore.credentialsFlow.collect { creds ->
                _credentials.value = creds
            }
        }
        scope.launch {
            localFollowStore.favoritesFlow.collect { favorites ->
                _localFavorites.value = favorites
            }
        }
        scope.launch {
            chatSettingsStore.settingsFlow.collect { settings ->
                _chatSettings.value = settings
            }
        }
        scope.launch {
            appSettingsStore.settingsFlow.collect { settings ->
                _appSettings.value = settings
                NitroColors.setAmoled(settings.amoledBlack)
            }
        }
    }

    fun pingBridge(): CoreHealth = pingCore("android-compose")

    suspend fun loadSavedClientId(): String = withContext(Dispatchers.IO) {
        val saved = _credentials.value?.clientId ?: tokenStore.loadClientIdHint()
        resolveEffectiveClientId(saved)
    }

    suspend fun createPkceSignIn(clientId: String = ""): FfiPkceAuthRequest =
        withContext(Dispatchers.IO) {
            val trimmedInput = clientId.trim()
            val effective = resolveEffectiveClientId(trimmedInput)
            require(effective.isNotEmpty()) { "Twitch Client ID is required." }
            if (trimmedInput.isNotEmpty() && !hasDefaultClientId()) {
                tokenStore.saveClientIdHint(effective)
            }
            val request = client.createPkceAuthRequest(effective, OAUTH_REDIRECT_URI)
            val nextPending = PendingPkceState(
                clientId = effective,
                codeVerifier = request.codeVerifier,
                state = request.state,
                redirectUri = request.redirectUri,
            )
            pendingPkce = nextPending
            tokenStore.savePendingPkce(nextPending)
            request
        }

    suspend fun clearPendingPkce() = withContext(Dispatchers.IO) {
        pendingPkce = null
        tokenStore.clearPendingPkce()
    }

    suspend fun completePkceCallback(code: String, returnedState: String): StoredCredentials =
        withContext(Dispatchers.IO) {
            val pending = pendingPkce ?: tokenStore.loadPendingPkce()
            pendingPkce = null
            tokenStore.clearPendingPkce()
            if (pending == null) {
                throw IllegalStateException("No pending OAuth PKCE sign-in request")
            }
            if (pending.state != returnedState) {
                throw IllegalStateException("OAuth state mismatch")
            }
            val session = client.exchangePkceCode(
                clientId = pending.clientId,
                code = code,
                codeVerifier = pending.codeVerifier,
                redirectUri = pending.redirectUri,
            )
            finalizeSignIn(pending.clientId, session)
        }

    private suspend fun finalizeSignIn(clientId: String, session: FfiAuthSession): StoredCredentials {
        val user = client.getCurrentUser(clientId, session.accessToken)
        val creds = StoredCredentials(
            clientId = clientId,
            accessToken = session.accessToken,
            refreshToken = session.refreshToken,
            userId = user.id,
            login = user.login,
            displayName = user.displayName,
        )
        tokenStore.saveCredentials(creds)
        _credentials.value = creds
        return creds
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        pendingPkce = null
        tokenStore.clearSession()
        _credentials.value = null
    }

    suspend fun fetchFollowedLive(): List<FfiLiveChannel> = withContext(Dispatchers.IO) {
        val creds = _credentials.value ?: tokenStore.loadCredentials() ?: return@withContext emptyList()
        try {
            client.getFollowedLive(creds.clientId, creds.accessToken, creds.userId)
        } catch (_: FfiException.Unauthorized) {
            val refreshed = tryRefresh(creds) ?: throw FfiException.Unauthorized("Session expired")
            client.getFollowedLive(refreshed.clientId, refreshed.accessToken, refreshed.userId)
        }
    }

    suspend fun toggleLocalFavorite(channel: SavedFavoriteChannel): Boolean =
        withContext(Dispatchers.IO) {
            val (updated, isNowFollowing) = toggleLocalFollowList(_localFavorites.value, channel)
            _localFavorites.value = updated
            localFollowStore.saveFavorites(updated)
            isNowFollowing
        }

    suspend fun setChatFontSize(preset: ChatFontSizePreset) = withContext(Dispatchers.IO) {
        _chatSettings.value = _chatSettings.value.copy(fontSizePreset = preset)
        chatSettingsStore.setFontSizePreset(preset)
    }

    suspend fun setChatShowTimestamps(show: Boolean) = withContext(Dispatchers.IO) {
        _chatSettings.value = _chatSettings.value.copy(showTimestamps = show)
        chatSettingsStore.setShowTimestamps(show)
    }

    suspend fun setChatAnimateEmotes(animate: Boolean) = withContext(Dispatchers.IO) {
        _chatSettings.value = _chatSettings.value.copy(animateEmotes = animate)
        chatSettingsStore.setAnimateEmotes(animate)
    }

    suspend fun loadInitialAppSettings(): AppSettings = withContext(Dispatchers.IO) {
        val loaded = appSettingsStore.loadInitial()
        _appSettings.value = loaded
        NitroColors.setAmoled(loaded.amoledBlack)
        loaded
    }

    suspend fun setAmoledBlack(enabled: Boolean) = withContext(Dispatchers.IO) {
        _appSettings.value = _appSettings.value.copy(amoledBlack = enabled)
        NitroColors.setAmoled(enabled)
        appSettingsStore.setAmoledBlack(enabled)
    }

    suspend fun setStartTab(tab: StartTab) = withContext(Dispatchers.IO) {
        _appSettings.value = _appSettings.value.copy(startTab = tab)
        appSettingsStore.setStartTab(tab)
    }

    suspend fun setDefaultWifiQuality(pref: DefaultQualityPref) = withContext(Dispatchers.IO) {
        _appSettings.value = _appSettings.value.copy(defaultWifiQuality = pref)
        appSettingsStore.setDefaultWifiQuality(pref)
    }

    suspend fun setDefaultCellularQuality(pref: DefaultQualityPref) = withContext(Dispatchers.IO) {
        _appSettings.value = _appSettings.value.copy(defaultCellularQuality = pref)
        appSettingsStore.setDefaultCellularQuality(pref)
    }

    suspend fun setLivePreviewMode(mode: LivePreviewMode) = withContext(Dispatchers.IO) {
        _appSettings.value = _appSettings.value.copy(livePreviewMode = mode)
        appSettingsStore.setLivePreviewMode(mode)
    }

    fun isOnCellularNetwork(): Boolean = isOnCellularNetwork(appContext)

    fun isOnUnmeteredWifi(): Boolean = isOnUnmeteredWifi(appContext)

    suspend fun fetchPublicTopStreams(
        limit: UInt = 30u,
        language: String? = null,
    ): List<FfiLiveChannel> =
        withContext(Dispatchers.IO) {
            client.getPublicTopStreams(limit, language)
        }

    suspend fun fetchTopCategories(limit: UInt = 30u): List<FfiCategory> =
        withContext(Dispatchers.IO) {
            client.getTopCategories(limit)
        }

    suspend fun fetchLiveStreamsByCategory(
        categoryName: String,
        limit: UInt = 30u,
        language: String? = null,
    ): List<FfiLiveChannel> =
        withContext(Dispatchers.IO) {
            client.getLiveStreamsByCategory(categoryName, limit, language)
        }

    suspend fun fetchLiveStreamsByLogins(logins: List<String>): List<FfiLiveChannel> =
        withContext(Dispatchers.IO) {
            if (logins.isEmpty()) return@withContext emptyList()
            client.getLiveStreamsByLogins(logins)
        }

    suspend fun searchChannels(query: String, liveOnly: Boolean = false): List<FfiChannelSearchItem> =
        withContext(Dispatchers.IO) {
            val creds = _credentials.value
            if (creds != null) {
                try {
                    return@withContext client.searchChannels(
                        query = query,
                        clientId = creds.clientId,
                        accessToken = creds.accessToken,
                        liveOnly = liveOnly,
                    )
                } catch (_: FfiException.Unauthorized) {
                    val refreshed = tryRefresh(creds)
                    if (refreshed != null) {
                        return@withContext client.searchChannels(
                            query = query,
                            clientId = refreshed.clientId,
                            accessToken = refreshed.accessToken,
                            liveOnly = liveOnly,
                        )
                    }
                    // Fall back to public directory search if refresh is unavailable.
                }
            }
            client.searchChannels(
                query = query,
                clientId = null,
                accessToken = null,
                liveOnly = liveOnly,
            )
        }

    suspend fun resolveStream(channelLogin: String): FfiResolvedStream =
        withContext(Dispatchers.IO) {
            // Never pass third-party app OAuth tokens to public web GQL resolver (BUG-02).
            client.resolveStream(channelLogin, null)
        }

    suspend fun joinChat(channelLogin: String, broadcasterId: String?): FfiChatSession =
        withContext(Dispatchers.IO) {
            val creds = _credentials.value
            client.joinChat(
                channelLogin = channelLogin,
                broadcasterId = broadcasterId,
                login = creds?.login,
                accessToken = creds?.accessToken,
            )
        }

    private suspend fun tryRefresh(creds: StoredCredentials): StoredCredentials? {
        val refresh = creds.refreshToken ?: return null
        return suspendRunCatching {
            val newSession = client.refreshSession(creds.clientId, refresh)
            val updated = creds.copy(
                accessToken = newSession.accessToken,
                refreshToken = newSession.refreshToken ?: refresh,
            )
            tokenStore.saveCredentials(updated)
            _credentials.value = updated
            updated
        }.getOrNull()
    }

    companion object {
        const val OAUTH_REDIRECT_URI = "twitchnitro://auth/callback"

        fun hasDefaultClientId(): Boolean = BuildConfig.DEFAULT_TWITCH_CLIENT_ID.isNotBlank()

        fun resolveEffectiveClientId(
            customInput: String,
            defaultClientId: String = BuildConfig.DEFAULT_TWITCH_CLIENT_ID,
        ): String = customInput.trim().ifEmpty { defaultClientId.trim() }
    }
}
