package com.twitchnitro.app.data

import android.content.Context
import android.os.SystemClock
import com.twitchnitro.app.BuildConfig
import com.twitchnitro.app.perf.StartupProfiler
import com.twitchnitro.app.player.isOnCellularNetwork
import com.twitchnitro.app.player.isOnUnmeteredWifi
import com.twitchnitro.app.ui.theme.NitroColors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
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
import uniffi.twitch_ffi.FfiCategoryClip
import uniffi.twitch_ffi.FfiCategoryDetail
import uniffi.twitch_ffi.FfiCategoryVideo
import uniffi.twitch_ffi.FfiChannelClip
import uniffi.twitch_ffi.FfiChannelProfile
import uniffi.twitch_ffi.FfiChannelScheduleSegment
import uniffi.twitch_ffi.FfiChannelSearchItem
import uniffi.twitch_ffi.FfiChannelVideo
import uniffi.twitch_ffi.FfiChatSession
import uniffi.twitch_ffi.FfiClipPeriod
import uniffi.twitch_ffi.FfiDirectoryStreamItem
import uniffi.twitch_ffi.FfiException
import uniffi.twitch_ffi.FfiLiveChannel
import uniffi.twitch_ffi.FfiPkceAuthRequest
import uniffi.twitch_ffi.FfiResolvedClip
import uniffi.twitch_ffi.FfiResolvedStream
import uniffi.twitch_ffi.FfiResolvedVod
import uniffi.twitch_ffi.FfiSearchSuggestions
import uniffi.twitch_ffi.FfiStreamSortOrder
import uniffi.twitch_ffi.NitroClient
import uniffi.twitch_ffi.pingCore

class NitroRepository(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val appSettingsStore = AppSettingsStore(appContext)
    private val tokenStore: SecureTokenStore by lazy { SecureTokenStore(appContext) }
    private val localFollowStore: LocalFollowStore by lazy { LocalFollowStore(appContext) }
    private val chatSettingsStore: ChatSettingsStore by lazy { ChatSettingsStore(appContext) }
    private val searchHistoryStore: SearchHistoryStore by lazy { SearchHistoryStore(appContext) }
    private val localCategoryFollowStore: LocalCategoryFollowStore by lazy {
        LocalCategoryFollowStore(appContext)
    }
    private val client: NitroClient by lazy {
        val t0 = SystemClock.elapsedRealtime()
        try {
            System.loadLibrary("twitch_ffi")
        } catch (_: UnsatisfiedLinkError) {
            // Handled by UniFFI loader / JVM unit tests.
        }
        val t1 = SystemClock.elapsedRealtime()
        val created = NitroClient()
        val t2 = SystemClock.elapsedRealtime()
        StartupProfiler.markRustClientReady(loadLibMs = t1 - t0, clientInitMs = t2 - t1)
        created
    }

    private val _credentials = MutableStateFlow<StoredCredentials?>(null)
    val credentials: StateFlow<StoredCredentials?> = _credentials.asStateFlow()

    private val _localFavorites = MutableStateFlow<List<SavedFavoriteChannel>>(emptyList())
    val localFavorites: StateFlow<List<SavedFavoriteChannel>> = _localFavorites.asStateFlow()

    private val _chatSettings = MutableStateFlow(ChatSettings())
    val chatSettings: StateFlow<ChatSettings> = _chatSettings.asStateFlow()

    private val _appSettings = MutableStateFlow(AppSettings())
    val appSettings: StateFlow<AppSettings> = _appSettings.asStateFlow()

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _followedCategories = MutableStateFlow<List<FollowedCategory>>(emptyList())
    val followedCategories: StateFlow<List<FollowedCategory>> = _followedCategories.asStateFlow()

    private val initialAppSettingsDeferred = CompletableDeferred<AppSettings>()
    private val secondaryStoresStarted = AtomicBoolean(false)
    private val chatStoreStarted = AtomicBoolean(false)
    private val searchHistoryLoaded = AtomicBoolean(false)
    private val categoryFollowsLoaded = AtomicBoolean(false)
    private val prewarmStarted = AtomicBoolean(false)

    @Volatile
    var isAppSettingsLoaded: Boolean = false
        private set

    @Volatile
    private var pendingPkce: PendingPkceState? = null

    init {
        // Prioritize AppSettingsStore first so SplashScreen theme + startTab resolve with zero contention.
        scope.launch {
            val t0 = SystemClock.elapsedRealtime()
            appSettingsStore.settingsFlow.collect { settings ->
                _appSettings.value = settings
                NitroColors.setAmoled(settings.amoledBlack)
                if (!isAppSettingsLoaded) {
                    isAppSettingsLoaded = true
                    StartupProfiler.markDataStoreFirstRead("AppSettingsStore", SystemClock.elapsedRealtime() - t0)
                    initialAppSettingsDeferred.complete(settings)
                    startSecondaryStores()
                }
            }
        }
    }

    /**
     * Background startup pre-warm invoked from Application.onCreate on Dispatchers.IO.
     * Overlaps AppSettingsStore read + native twitch_ffi/NitroClient initialization with Activity creation.
     */
    fun prewarmStartup() {
        if (!prewarmStarted.compareAndSet(false, true)) return
        scope.launch {
            // Touch lazy client on IO thread so loadLibrary + rustls/reqwest init overlaps Activity inflation.
            runCatching { client }
        }
    }

    private fun startSecondaryStores() {
        if (!secondaryStoresStarted.compareAndSet(false, true)) return
        scope.launch {
            val t0 = SystemClock.elapsedRealtime()
            localFollowStore.favoritesFlow.collect { favorites ->
                StartupProfiler.markDataStoreFirstRead("LocalFollowStore", SystemClock.elapsedRealtime() - t0)
                _localFavorites.value = favorites
            }
        }
        scope.launch {
            val t0 = SystemClock.elapsedRealtime()
            tokenStore.credentialsFlow.collect { creds ->
                StartupProfiler.markDataStoreFirstRead("SecureTokenStore", SystemClock.elapsedRealtime() - t0)
                _credentials.value = creds
            }
        }
    }

    /** Lazily begins collecting ChatSettingsStore only when PlayerScreen is opened. */
    fun ensureChatSettingsLoaded() {
        if (!chatStoreStarted.compareAndSet(false, true)) return
        scope.launch {
            val t0 = SystemClock.elapsedRealtime()
            chatSettingsStore.settingsFlow.collect { settings ->
                StartupProfiler.markDataStoreFirstRead("ChatSettingsStore", SystemClock.elapsedRealtime() - t0)
                _chatSettings.value = settings
            }
        }
    }

    /** Lazily loads recent Search queries on Dispatchers.IO only when Search mode is opened. */
    fun ensureSearchHistoryLoaded() {
        if (!searchHistoryLoaded.compareAndSet(false, true)) return
        scope.launch {
            val loaded = suspendRunCatching { searchHistoryStore.loadInitial() }.getOrDefault(emptyList())
            _recentSearches.value = loaded
        }
    }

    suspend fun addRecentSearch(query: String) = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext
        val updated = searchHistoryStore.addQuery(trimmed)
        searchHistoryLoaded.set(true)
        _recentSearches.value = updated
    }

    suspend fun removeRecentSearch(query: String) = withContext(Dispatchers.IO) {
        val updated = searchHistoryStore.removeQuery(query)
        searchHistoryLoaded.set(true)
        _recentSearches.value = updated
    }

    suspend fun clearRecentSearches() = withContext(Dispatchers.IO) {
        searchHistoryStore.clearAll()
        searchHistoryLoaded.set(true)
        _recentSearches.value = emptyList()
    }

    /** Lazily loads followed categories on Dispatchers.IO only when Browse or CategoryDetail is opened. */
    fun ensureCategoryFollowsLoaded() {
        if (!categoryFollowsLoaded.compareAndSet(false, true)) return
        scope.launch {
            val loaded = suspendRunCatching { localCategoryFollowStore.loadInitial() }
                .getOrDefault(emptyList())
            _followedCategories.value = loaded
        }
    }

    suspend fun toggleFollowedCategory(category: FollowedCategory): Boolean =
        withContext(Dispatchers.IO) {
            val (updated, isNowFollowing) = localCategoryFollowStore.toggleFollow(category)
            categoryFollowsLoaded.set(true)
            _followedCategories.value = updated
            isNowFollowing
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

    suspend fun loadInitialAppSettings(): AppSettings = initialAppSettingsDeferred.await()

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

    suspend fun setAdAudioMode(mode: AdAudioMode) = withContext(Dispatchers.IO) {
        _appSettings.value = _appSettings.value.copy(adAudioMode = mode)
        appSettingsStore.setAdAudioMode(mode)
    }

    /**
     * Collects non-sensitive local state for JSON backup export.
     * Explicitly excludes SecureTokenStore (tokens, PKCE, Client ID).
     */
    suspend fun buildBackupPayload(): NitroBackupPayload = withContext(Dispatchers.IO) {
        val currentApp = appSettingsStore.loadInitial()
        val currentChat = chatSettingsStore.loadInitial()
        val currentFollows = localFollowStore.loadInitial()
        NitroBackupPayload(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            exportedAtEpochMs = System.currentTimeMillis(),
            appVersion = BuildConfig.VERSION_NAME,
            localFollows = currentFollows,
            appSettings = currentApp,
            chatSettings = currentChat,
        )
    }

    /**
     * Restores AppSettings & ChatSettings and merges LocalFollows without duplicates.
     * Never touches SecureTokenStore.
     */
    suspend fun applyBackupPayload(payload: NitroBackupPayload): BackupImportSummary =
        withContext(Dispatchers.IO) {
            appSettingsStore.replaceAll(payload.appSettings)
            _appSettings.value = payload.appSettings
            NitroColors.setAmoled(payload.appSettings.amoledBlack)

            chatSettingsStore.replaceAll(payload.chatSettings)
            _chatSettings.value = payload.chatSettings

            val persistedFollows = localFollowStore.loadInitial()
            val (mergedFollows, addedCount) = mergeLocalFollows(
                existing = persistedFollows,
                incoming = payload.localFollows,
            )
            localFollowStore.saveFavorites(mergedFollows)
            _localFavorites.value = mergedFollows

            BackupImportSummary(
                mergedTotalFollows = mergedFollows.size,
                newlyAddedFollows = addedCount,
            )
        }

    /**
     * Resets AppSettingsStore and ChatSettingsStore to defaults without touching
     * LocalFollowStore or SecureTokenStore.
     */
    suspend fun resetPreferencesToDefaults() = withContext(Dispatchers.IO) {
        val defaultApp = AppSettings()
        val defaultChat = ChatSettings()
        appSettingsStore.resetToDefaults()
        _appSettings.value = defaultApp
        NitroColors.setAmoled(defaultApp.amoledBlack)

        chatSettingsStore.resetToDefaults()
        _chatSettings.value = defaultChat
    }

    fun isOnCellularNetwork(): Boolean = isOnCellularNetwork(appContext)

    fun isOnUnmeteredWifi(): Boolean = isOnUnmeteredWifi(appContext)

    fun isOnline(): Boolean = hasInternetCapability(appContext)

    suspend fun fetchPublicTopStreams(
        limit: UInt = 30u,
        language: String? = null,
    ): List<FfiLiveChannel> =
        withContext(Dispatchers.IO) {
            val t0 = SystemClock.elapsedRealtime()
            val list = retryOnTransientNetwork(isOnline = ::isOnline) {
                client.getPublicTopStreams(limit, language)
            }
            StartupProfiler.markFirstGqlComplete("getPublicTopStreams", SystemClock.elapsedRealtime() - t0, list.size)
            list
        }

    suspend fun fetchTopCategories(limit: UInt = 30u): List<FfiCategory> =
        withContext(Dispatchers.IO) {
            val t0 = SystemClock.elapsedRealtime()
            val list = retryOnTransientNetwork(isOnline = ::isOnline) {
                client.getTopCategories(limit)
            }
            StartupProfiler.markFirstGqlComplete("getTopCategories", SystemClock.elapsedRealtime() - t0, list.size)
            list
        }

    suspend fun fetchLiveStreamsByCategory(
        categoryName: String,
        limit: UInt = 30u,
        language: String? = null,
    ): List<FfiLiveChannel> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.getLiveStreamsByCategory(categoryName, limit, language)
            }
        }

    suspend fun fetchLiveStreamsByLogins(logins: List<String>): List<FfiLiveChannel> =
        withContext(Dispatchers.IO) {
            if (logins.isEmpty()) return@withContext emptyList()
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.getLiveStreamsByLogins(logins)
            }
        }

    suspend fun fetchChannelProfile(login: String): FfiChannelProfile =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchChannelProfile(login.trim().lowercase())
            }
        }

    suspend fun fetchChannelVideos(
        login: String,
        limit: UInt = 20u,
    ): List<FfiChannelVideo> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchChannelVideos(login.trim().lowercase(), limit)
            }
        }

    suspend fun fetchChannelClips(
        login: String,
        limit: UInt = 20u,
    ): List<FfiChannelClip> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchChannelClips(login.trim().lowercase(), limit)
            }
        }

    suspend fun fetchChannelClipsByPeriod(
        login: String,
        period: FfiClipPeriod,
        limit: UInt = 20u,
    ): List<FfiChannelClip> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchChannelClipsByPeriod(login.trim().lowercase(), period, limit)
            }
        }

    suspend fun fetchChannelSchedule(
        login: String,
        limit: UInt = 15u,
    ): List<FfiChannelScheduleSegment> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchChannelSchedule(login.trim().lowercase(), limit)
            }
        }

    suspend fun fetchSearchSuggestions(
        query: String,
        limit: UInt = 12u,
    ): FfiSearchSuggestions =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext FfiSearchSuggestions(
                    textSuggestions = emptyList(),
                    items = emptyList(),
                )
            }
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchSearchSuggestions(trimmed, limit)
            }
        }

    suspend fun fetchPublicTopStreamsFiltered(
        sort: FfiStreamSortOrder,
        languages: List<String> = emptyList(),
        tag: String? = null,
        limit: UInt = 30u,
    ): List<FfiDirectoryStreamItem> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchPublicTopStreamsFiltered(sort, languages, tag, limit)
            }
        }

    suspend fun fetchCategoryDetail(categoryName: String): FfiCategoryDetail =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchCategoryDetail(categoryName.trim())
            }
        }

    suspend fun fetchCategoryStreamsFiltered(
        categoryName: String,
        sort: FfiStreamSortOrder,
        languages: List<String> = emptyList(),
        tag: String? = null,
        limit: UInt = 30u,
    ): List<FfiDirectoryStreamItem> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchCategoryStreamsFiltered(categoryName.trim(), sort, languages, tag, limit)
            }
        }

    suspend fun fetchCategoryVideos(
        categoryName: String,
        limit: UInt = 20u,
    ): List<FfiCategoryVideo> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchCategoryVideos(categoryName.trim(), limit)
            }
        }

    suspend fun fetchCategoryClips(
        categoryName: String,
        period: FfiClipPeriod,
        limit: UInt = 20u,
    ): List<FfiCategoryClip> =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.fetchCategoryClips(categoryName.trim(), period, limit)
            }
        }

    suspend fun searchChannels(query: String, liveOnly: Boolean = false): List<FfiChannelSearchItem> =
        withContext(Dispatchers.IO) {
            val creds = _credentials.value
            if (creds != null) {
                try {
                    return@withContext retryOnTransientNetwork(isOnline = ::isOnline) {
                        client.searchChannels(
                            query = query,
                            clientId = creds.clientId,
                            accessToken = creds.accessToken,
                            liveOnly = liveOnly,
                        )
                    }
                } catch (_: FfiException.Unauthorized) {
                    val refreshed = tryRefresh(creds)
                    if (refreshed != null) {
                        return@withContext retryOnTransientNetwork(isOnline = ::isOnline) {
                            client.searchChannels(
                                query = query,
                                clientId = refreshed.clientId,
                                accessToken = refreshed.accessToken,
                                liveOnly = liveOnly,
                            )
                        }
                    }
                    // Fall back to public directory search if refresh is unavailable.
                }
            }
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.searchChannels(
                    query = query,
                    clientId = null,
                    accessToken = null,
                    liveOnly = liveOnly,
                )
            }
        }

    suspend fun resolveStream(
        channelLogin: String,
        allowNetworkRetry: Boolean = true,
    ): FfiResolvedStream =
        withContext(Dispatchers.IO) {
            // Never pass third-party app OAuth tokens to public web GQL resolver (BUG-02).
            if (allowNetworkRetry) {
                retryOnTransientNetwork(isOnline = ::isOnline) {
                    client.resolveStream(channelLogin, null)
                }
            } else {
                client.resolveStream(channelLogin, null)
            }
        }

    suspend fun resolvePreviewStream(channelLogin: String): FfiResolvedStream =
        withContext(Dispatchers.IO) {
            // Feed preview never retries on transient failures and uses playerType="autoplay" / platform="android".
            client.resolvePreviewStream(channelLogin)
        }

    suspend fun resolveVodStream(videoId: String): FfiResolvedVod =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.resolveVodStream(videoId.trim())
            }
        }

    suspend fun resolveClipStream(slug: String): FfiResolvedClip =
        withContext(Dispatchers.IO) {
            retryOnTransientNetwork(isOnline = ::isOnline) {
                client.resolveClipStream(slug.trim())
            }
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
