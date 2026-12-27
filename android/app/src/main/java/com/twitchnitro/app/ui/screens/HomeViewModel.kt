package com.twitchnitro.app.ui.screens

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twitchnitro.app.data.BackupImportSummary
import com.twitchnitro.app.data.DefaultQualityPref
import com.twitchnitro.app.data.DirectorySortUi
import com.twitchnitro.app.data.FollowedCategory
import com.twitchnitro.app.data.LivePreviewMode
import com.twitchnitro.app.data.NitroBackupPayload
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.SavedFavoriteChannel
import com.twitchnitro.app.data.SearchSessionCache
import com.twitchnitro.app.data.SearchSuggestionSeqGuard
import com.twitchnitro.app.data.StartTab
import com.twitchnitro.app.data.StoredCredentials
import com.twitchnitro.app.data.encodeBackupJson
import com.twitchnitro.app.data.normalizeFilterTag
import com.twitchnitro.app.data.suspendRunCatching
import com.twitchnitro.app.data.toUserFriendlyMessage
import com.twitchnitro.app.ui.components.MainNavTab
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uniffi.twitch_ffi.FfiCategory
import uniffi.twitch_ffi.FfiChannelSearchItem
import uniffi.twitch_ffi.FfiDirectoryStreamItem
import uniffi.twitch_ffi.FfiLiveChannel
import uniffi.twitch_ffi.FfiSearchSuggestionItem
import uniffi.twitch_ffi.FfiSearchSuggestionKind
import uniffi.twitch_ffi.FfiSearchSuggestions
import uniffi.twitch_ffi.FfiStreamSortOrder

enum class FeedTab {
    Following,
    TopLive,
}

enum class BrowseTab {
    Categories,
    LiveChannels,
}

enum class SearchMode {
    Idle,
    Suggesting,
    Submitted,
}

enum class SearchSuggestionKindUi {
    LiveChannel,
    OfflineChannel,
    Category,
}

@Immutable
data class SearchSuggestionItemUi(
    val kind: SearchSuggestionKindUi,
    val id: String,
    val title: String,
    val login: String?,
    val subtitle: String?,
    val streamTitle: String?,
    val imageUrl: String,
    val isPartner: Boolean,
    val viewerCount: Long?,
    val followerCount: Long?,
)

@Immutable
data class SearchSuggestionsUi(
    val textSuggestions: List<String> = emptyList(),
    val items: List<SearchSuggestionItemUi> = emptyList(),
)

enum class BrowseLanguage(val code: String?, val label: String) {
    All(null, "All"),
    Indonesian("id", "Indonesian"),
    English("en", "English"),
    Japanese("ja", "Japanese"),
}

@Immutable
data class CategoryUi(
    val id: String,
    val name: String,
    val boxArtUrl: String,
    val viewersCount: Long,
    val tags: List<String>,
)

@Immutable
data class LiveChannelUi(
    val broadcasterId: String,
    val login: String,
    val displayName: String,
    val title: String,
    val gameName: String,
    val viewerCount: Long,
    val thumbnailUrl: String,
    val avatarUrl: String,
    val isPartner: Boolean = false,
    val startedAt: String = "",
    val language: String? = null,
)

@Immutable
data class SearchResultUi(
    val broadcasterId: String,
    val login: String,
    val displayName: String,
    val gameName: String,
    val title: String,
    val isLive: Boolean,
    val thumbnailUrl: String,
    val avatarUrl: String = "",
    val viewerCount: Long,
    val isPartner: Boolean = false,
)

@Immutable
data class LoginFlowState(
    val isOpen: Boolean = false,
    val clientIdInput: String = "",
    val isLoading: Boolean = false,
    val pendingAuthorizeUrl: String? = null,
    val statusText: String? = null,
    val errorText: String? = null,
)

@Immutable
data class HomeUiState(
    val activeTab: FeedTab = FeedTab.TopLive,
    val selectedHomeCategory: String? = null,
    val credentials: StoredCredentials? = null,
    val localFavorites: List<SavedFavoriteChannel> = emptyList(),
    val localFavoriteLogins: Set<String> = emptySet(),
    val channels: List<LiveChannelUi> = emptyList(),
    val thumbnailRefreshToken: Long = 0L,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val activeBrowseTab: BrowseTab = BrowseTab.Categories,
    val selectedBrowseLanguage: BrowseLanguage = BrowseLanguage.All,
    val liveSortOrder: DirectorySortUi = DirectorySortUi.Recommended,
    val selectedLiveLanguage: String? = null,
    val selectedLiveTag: String? = null,
    val browseLiveChannels: List<LiveChannelUi> = emptyList(),
    val browseLiveThumbnailRefreshToken: Long = 0L,
    val isLoadingBrowseLive: Boolean = false,
    val isRefreshingBrowseLive: Boolean = false,
    val browseLiveError: String? = null,
    val followedCategories: List<FollowedCategory> = emptyList(),
    val categories: List<CategoryUi> = emptyList(),
    val isLoadingCategories: Boolean = false,
    val isRefreshingCategories: Boolean = false,
    val categoriesError: String? = null,
    val selectedBrowseCategory: String? = null,
    val categoryStreams: List<LiveChannelUi> = emptyList(),
    val isLoadingCategoryStreams: Boolean = false,
    val isRefreshingCategoryStreams: Boolean = false,
    val categoryStreamsError: String? = null,
    val isSearchActive: Boolean = false,
    val searchMode: SearchMode = SearchMode.Idle,
    val searchQuery: String = "",
    val recentSearches: List<String> = emptyList(),
    val searchTextSuggestions: List<String> = emptyList(),
    val searchSuggestionItems: List<SearchSuggestionItemUi> = emptyList(),
    val isLoadingSuggestions: Boolean = false,
    val showSuggestionsShimmer: Boolean = false,
    val suggestionError: String? = null,
    val isSearching: Boolean = false,
    val searchResults: List<SearchResultUi> = emptyList(),
    val searchError: String? = null,
    val loginFlow: LoginFlowState = LoginFlowState(),
)

class HomeViewModel(private val repo: NitroRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var feedJob: Job? = null
    private var searchJob: Job? = null
    private var suggestionJob: Job? = null
    private var categoriesJob: Job? = null
    private var categoryStreamsJob: Job? = null
    private var browseLiveJob: Job? = null
    private val browseLiveSeq = AtomicLong(0L)
    private var userSelectedFeedTab: Boolean = false
    private val suggestionCache = SearchSessionCache<SearchSuggestionsUi>(maxEntries = 20)
    private val suggestionSeqGuard = SearchSuggestionSeqGuard()

    init {
        viewModelScope.launch {
            if (!NitroRepository.hasDefaultClientId()) {
                val savedClientId = repo.loadSavedClientId()
                _uiState.update {
                    it.copy(loginFlow = it.loginFlow.copy(clientIdInput = savedClientId))
                }
            }
        }
        viewModelScope.launch {
            repo.recentSearches.collect { recent ->
                _uiState.update { it.copy(recentSearches = recent) }
            }
        }
        viewModelScope.launch {
            repo.followedCategories.collect { followed ->
                _uiState.update { it.copy(followedCategories = followed) }
            }
        }
        viewModelScope.launch {
            repo.localFavorites.collect { favorites ->
                val prevLogins = _uiState.value.localFavoriteLogins
                val nextLogins = favorites.map { it.login.lowercase() }.toSet()
                _uiState.update { state ->
                    val prunedChannels = if (state.credentials == null && state.activeTab == FeedTab.Following) {
                        state.channels.filter { it.login.lowercase() in nextLogins }
                    } else {
                        state.channels
                    }
                    state.copy(
                        localFavorites = favorites,
                        localFavoriteLogins = nextLogins,
                        channels = prunedChannels,
                    )
                }
                if (_uiState.value.credentials == null &&
                    _uiState.value.activeTab == FeedTab.Following &&
                    nextLogins != prevLogins &&
                    nextLogins.any { it !in prevLogins }
                ) {
                    refreshFeed(isPullToRefresh = false)
                }
            }
        }
        viewModelScope.launch {
            repo.credentials.collect { creds ->
                val wasSignedIn = _uiState.value.credentials != null
                _uiState.update { state ->
                    val nextTab = when {
                        creds != null && !wasSignedIn -> FeedTab.Following
                        else -> state.activeTab
                    }
                    state.copy(credentials = creds, activeTab = nextTab)
                }
                if (creds != null && !wasSignedIn) {
                    refreshFeed(isPullToRefresh = false)
                }
            }
        }
        viewModelScope.launch {
            val initialSettings = suspendRunCatching { repo.loadInitialAppSettings() }
                .getOrDefault(repo.appSettings.value)
            if (!userSelectedFeedTab && _uiState.value.credentials == null) {
                when (initialSettings.startTab) {
                    StartTab.HOME_FOLLOWING -> {
                        _uiState.update { it.copy(activeTab = FeedTab.Following) }
                        refreshFeed(isPullToRefresh = false)
                    }
                    StartTab.BROWSE -> {
                        // Fire ONLY Browse Categories on cold start; defer Home feed until Home tab is visited.
                        _uiState.update { it.copy(isLoading = false) }
                        ensureCategoriesLoaded()
                    }
                    StartTab.HOME_LIVE -> {
                        refreshFeed(isPullToRefresh = false)
                    }
                }
            } else {
                refreshFeed(isPullToRefresh = false)
            }
        }
    }

    fun ensureHomeFeedLoaded() {
        val state = _uiState.value
        if (state.channels.isNotEmpty() || state.isLoading || feedJob?.isActive == true) return
        refreshFeed(isPullToRefresh = false)
    }

    fun setAmoledBlack(enabled: Boolean) {
        viewModelScope.launch {
            suspendRunCatching { repo.setAmoledBlack(enabled) }
        }
    }

    fun setStartTab(tab: StartTab) {
        viewModelScope.launch {
            suspendRunCatching { repo.setStartTab(tab) }
        }
    }

    fun setDefaultWifiQuality(pref: DefaultQualityPref) {
        viewModelScope.launch {
            suspendRunCatching { repo.setDefaultWifiQuality(pref) }
        }
    }

    fun setDefaultCellularQuality(pref: DefaultQualityPref) {
        viewModelScope.launch {
            suspendRunCatching { repo.setDefaultCellularQuality(pref) }
        }
    }

    fun setLivePreviewMode(mode: LivePreviewMode) {
        viewModelScope.launch {
            suspendRunCatching { repo.setLivePreviewMode(mode) }
        }
    }

    suspend fun exportBackupJson(): Result<Pair<String, Int>> = suspendRunCatching {
        val payload = repo.buildBackupPayload()
        encodeBackupJson(payload) to payload.localFollows.size
    }

    suspend fun importBackupPayload(payload: NitroBackupPayload): Result<BackupImportSummary> =
        suspendRunCatching {
            repo.applyBackupPayload(payload)
        }

    suspend fun resetSettingsToDefaults(): Result<Unit> = suspendRunCatching {
        repo.resetPreferencesToDefaults()
    }

    /**
     * Triggered strictly on `offline -> online` recovery. Refreshes the active tab ONLY
     * when it is currently showing an error or empty list (never disturbs healthy feeds).
     */
    fun onNetworkRestored(selectedNavTab: MainNavTab) {
        val state = _uiState.value
        when (selectedNavTab) {
            MainNavTab.Home -> {
                if (state.errorMessage != null || (state.channels.isEmpty() && !state.isLoading)) {
                    refreshFeed(isPullToRefresh = false)
                }
            }
            MainNavTab.Browse -> {
                when {
                    state.isSearchActive && state.searchMode == SearchMode.Submitted && state.searchError != null -> {
                        submitSearch(state.searchQuery)
                    }
                    state.isSearchActive && state.searchMode == SearchMode.Suggesting && state.suggestionError != null -> {
                        onSearchQueryChanged(state.searchQuery)
                    }
                    state.selectedBrowseCategory != null -> {
                        if (state.categoryStreamsError != null ||
                            (state.categoryStreams.isEmpty() && !state.isLoadingCategoryStreams)
                        ) {
                            refreshSelectedBrowseCategory(isPullToRefresh = false)
                        }
                    }
                    state.activeBrowseTab == BrowseTab.Categories -> {
                        if (state.categoriesError != null ||
                            (state.categories.isEmpty() && !state.isLoadingCategories)
                        ) {
                            refreshCategories(isPullToRefresh = false)
                        }
                    }
                    else -> {
                        if (state.browseLiveError != null ||
                            (state.browseLiveChannels.isEmpty() && !state.isLoadingBrowseLive)
                        ) {
                            refreshBrowseLiveChannels(isPullToRefresh = false)
                        }
                    }
                }
            }
            MainNavTab.Profile -> Unit
        }
    }

    fun toggleLocalFollow(
        login: String,
        displayName: String,
        avatarUrl: String,
        isPartner: Boolean,
    ) {
        val normalized = login.trim().lowercase()
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            suspendRunCatching {
                repo.toggleLocalFavorite(
                    SavedFavoriteChannel(
                        login = normalized,
                        displayName = displayName.trim().ifEmpty { normalized },
                        avatarUrl = avatarUrl.trim(),
                        isPartner = isPartner,
                    ),
                )
            }
        }
    }

    fun selectTab(tab: FeedTab) {
        userSelectedFeedTab = true
        if (_uiState.value.activeTab == tab) return
        _uiState.update {
            it.copy(
                activeTab = tab,
                selectedHomeCategory = null,
                errorMessage = null,
            )
        }
        refreshFeed(isPullToRefresh = false)
    }

    fun selectHomeCategory(category: String?) {
        _uiState.update { it.copy(selectedHomeCategory = category) }
    }

    fun selectBrowseTab(tab: BrowseTab) {
        _uiState.update {
            it.copy(
                activeBrowseTab = tab,
                selectedBrowseCategory = if (tab == BrowseTab.LiveChannels) null else it.selectedBrowseCategory,
            )
        }
        if (tab == BrowseTab.Categories) {
            ensureCategoriesLoaded()
        } else {
            ensureBrowseLiveLoaded()
        }
    }

    fun selectBrowseLanguage(language: BrowseLanguage) {
        if (_uiState.value.selectedBrowseLanguage == language) return
        _uiState.update { it.copy(selectedBrowseLanguage = language) }
        if (_uiState.value.selectedBrowseCategory != null) {
            _uiState.update { it.copy(categoryStreams = emptyList(), categoryStreamsError = null) }
            refreshSelectedBrowseCategory(isPullToRefresh = false)
        } else if (_uiState.value.activeBrowseTab == BrowseTab.LiveChannels) {
            applyLiveDirectoryFilters(
                languageCode = language.code?.uppercase(),
                tag = _uiState.value.selectedLiveTag,
            )
        }
    }

    fun ensureCategoryFollowsLoaded() {
        repo.ensureCategoryFollowsLoaded()
    }

    fun toggleFollowedCategory(category: FollowedCategory) {
        viewModelScope.launch {
            suspendRunCatching { repo.toggleFollowedCategory(category) }
        }
    }

    fun selectLiveSortOrder(sort: DirectorySortUi) {
        if (_uiState.value.liveSortOrder == sort) return
        _uiState.update {
            it.copy(
                liveSortOrder = sort,
                browseLiveChannels = emptyList(),
                browseLiveError = null,
            )
        }
        refreshBrowseLiveChannels(isPullToRefresh = false)
    }

    fun applyLiveDirectoryFilters(languageCode: String?, tag: String?) {
        val cleanLang = languageCode?.trim()?.uppercase()?.ifEmpty { null }
        val cleanTag = normalizeFilterTag(tag)
        val state = _uiState.value
        if (state.selectedLiveLanguage == cleanLang && state.selectedLiveTag == cleanTag) return
        _uiState.update {
            it.copy(
                selectedLiveLanguage = cleanLang,
                selectedLiveTag = cleanTag,
                browseLiveChannels = emptyList(),
                browseLiveError = null,
            )
        }
        refreshBrowseLiveChannels(isPullToRefresh = false)
    }

    fun clearLiveLanguageFilter() {
        applyLiveDirectoryFilters(languageCode = null, tag = _uiState.value.selectedLiveTag)
    }

    fun clearLiveTagFilter() {
        applyLiveDirectoryFilters(languageCode = _uiState.value.selectedLiveLanguage, tag = null)
    }

    fun resetLiveDirectoryFilters() {
        val state = _uiState.value
        if (state.liveSortOrder == DirectorySortUi.Recommended &&
            state.selectedLiveLanguage == null &&
            state.selectedLiveTag == null
        ) {
            return
        }
        _uiState.update {
            it.copy(
                liveSortOrder = DirectorySortUi.Recommended,
                selectedLiveLanguage = null,
                selectedLiveTag = null,
                browseLiveChannels = emptyList(),
                browseLiveError = null,
            )
        }
        refreshBrowseLiveChannels(isPullToRefresh = false)
    }

    fun ensureBrowseLiveLoaded() {
        val state = _uiState.value
        if (state.browseLiveChannels.isNotEmpty() || state.isLoadingBrowseLive) return
        refreshBrowseLiveChannels(isPullToRefresh = false)
    }

    fun refreshBrowseLiveChannels(isPullToRefresh: Boolean = true) {
        browseLiveJob?.cancel()
        val seq = browseLiveSeq.incrementAndGet()
        val state = _uiState.value
        val sort = state.liveSortOrder
        val langs = state.selectedLiveLanguage?.let(::listOf).orEmpty()
        val tag = state.selectedLiveTag
        browseLiveJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingBrowseLive = !isPullToRefresh && it.browseLiveChannels.isEmpty(),
                    isRefreshingBrowseLive = isPullToRefresh,
                    browseLiveError = null,
                )
            }
            try {
                val result = suspendRunCatching {
                    repo.fetchPublicTopStreamsFiltered(
                        sort = sort.toFfiSortOrder(),
                        languages = langs,
                        tag = tag,
                        limit = 30u,
                    )
                }
                if (browseLiveSeq.get() != seq) return@launch
                result.fold(
                    onSuccess = { list ->
                        _uiState.update {
                            it.copy(
                                browseLiveChannels = list.map(::toDirectoryStreamUi),
                                browseLiveThumbnailRefreshToken = if (isPullToRefresh) {
                                    it.browseLiveThumbnailRefreshToken + 1L
                                } else {
                                    it.browseLiveThumbnailRefreshToken
                                },
                                isLoadingBrowseLive = false,
                                isRefreshingBrowseLive = false,
                                browseLiveError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isLoadingBrowseLive = false,
                                isRefreshingBrowseLive = false,
                                browseLiveError = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )
            } finally {
                if (browseLiveSeq.get() == seq) {
                    _uiState.update { it.copy(isRefreshingBrowseLive = false) }
                }
            }
        }
    }

    fun ensureCategoriesLoaded() {
        repo.ensureCategoryFollowsLoaded()
        val state = _uiState.value
        if (state.categories.isNotEmpty() || state.isLoadingCategories) return
        refreshCategories(isPullToRefresh = false)
    }

    fun refreshCategories(isPullToRefresh: Boolean = true) {
        categoriesJob?.cancel()
        categoriesJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingCategories = !isPullToRefresh && it.categories.isEmpty(),
                    isRefreshingCategories = isPullToRefresh,
                    categoriesError = null,
                )
            }
            try {
                suspendRunCatching { repo.fetchTopCategories(30u) }
                    .fold(
                        onSuccess = { list ->
                            _uiState.update {
                                it.copy(
                                    categories = list.map(::toCategoryUi),
                                    isLoadingCategories = false,
                                    isRefreshingCategories = false,
                                    categoriesError = null,
                                )
                            }
                        },
                        onFailure = { err ->
                            _uiState.update {
                                it.copy(
                                    isLoadingCategories = false,
                                    isRefreshingCategories = false,
                                    categoriesError = err.toUserFriendlyMessage(),
                                )
                            }
                        },
                    )
            } finally {
                _uiState.update { it.copy(isRefreshingCategories = false) }
            }
        }
    }

    fun openBrowseCategory(categoryName: String) {
        val trimmed = categoryName.trim()
        if (trimmed.isEmpty()) return
        repo.ensureCategoryFollowsLoaded()
        _uiState.update {
            it.copy(
                activeBrowseTab = BrowseTab.Categories,
                selectedBrowseCategory = trimmed,
                categoryStreams = emptyList(),
                categoryStreamsError = null,
            )
        }
    }

    fun refreshSelectedBrowseCategory(isPullToRefresh: Boolean = true) {
        val categoryName = _uiState.value.selectedBrowseCategory ?: return
        val lang = _uiState.value.selectedBrowseLanguage
        categoryStreamsJob?.cancel()
        categoryStreamsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingCategoryStreams = !isPullToRefresh && it.categoryStreams.isEmpty(),
                    isRefreshingCategoryStreams = isPullToRefresh,
                    categoryStreamsError = null,
                )
            }
            try {
                val result = suspendRunCatching {
                    repo.fetchLiveStreamsByCategory(categoryName, 30u, language = lang.code)
                }
                if (_uiState.value.selectedBrowseCategory != categoryName ||
                    _uiState.value.selectedBrowseLanguage != lang
                ) {
                    return@launch
                }
                result.fold(
                    onSuccess = { list ->
                        _uiState.update {
                            it.copy(
                                categoryStreams = list.map(::toUi),
                                isLoadingCategoryStreams = false,
                                isRefreshingCategoryStreams = false,
                                categoryStreamsError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isLoadingCategoryStreams = false,
                                isRefreshingCategoryStreams = false,
                                categoryStreamsError = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )
            } finally {
                if (_uiState.value.selectedBrowseCategory == categoryName &&
                    _uiState.value.selectedBrowseLanguage == lang
                ) {
                    _uiState.update { it.copy(isRefreshingCategoryStreams = false) }
                }
            }
        }
    }

    fun clearBrowseCategory() {
        categoryStreamsJob?.cancel()
        categoryStreamsJob = null
        _uiState.update {
            it.copy(
                selectedBrowseCategory = null,
                categoryStreams = emptyList(),
                isLoadingCategoryStreams = false,
                isRefreshingCategoryStreams = false,
                categoryStreamsError = null,
            )
        }
    }

    fun refreshFeed(isPullToRefresh: Boolean = true) {
        feedJob?.cancel()
        val tab = _uiState.value.activeTab
        feedJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isPullToRefresh && it.channels.isEmpty(),
                    isRefreshing = isPullToRefresh,
                    errorMessage = null,
                )
            }
            try {
                val result = suspendRunCatching {
                    when (tab) {
                        FeedTab.Following -> {
                            if (repo.credentials.value != null) {
                                repo.fetchFollowedLive()
                            } else {
                                val logins = repo.localFavorites.value.map { it.login }
                                if (logins.isEmpty()) emptyList()
                                else repo.fetchLiveStreamsByLogins(logins)
                            }
                        }
                        FeedTab.TopLive -> repo.fetchPublicTopStreams(30u, language = null)
                    }
                }
                if (_uiState.value.activeTab != tab) return@launch
                result.fold(
                    onSuccess = { list ->
                        val mapped = list.map(::toUi)
                        _uiState.update { state ->
                            val keepSelected = state.selectedHomeCategory != null &&
                                mapped.any { it.gameName == state.selectedHomeCategory }
                            state.copy(
                                channels = mapped,
                                thumbnailRefreshToken = if (isPullToRefresh) {
                                    state.thumbnailRefreshToken + 1L
                                } else {
                                    state.thumbnailRefreshToken
                                },
                                selectedHomeCategory = if (keepSelected) state.selectedHomeCategory else null,
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )
            } finally {
                if (_uiState.value.activeTab == tab) {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }
    }

    fun enterSearchMode() {
        repo.ensureSearchHistoryLoaded()
        _uiState.update { state ->
            val nextMode = if (state.searchQuery.trim().isEmpty()) {
                SearchMode.Idle
            } else if (state.searchMode == SearchMode.Idle) {
                SearchMode.Suggesting
            } else {
                state.searchMode
            }
            state.copy(
                isSearchActive = true,
                searchMode = nextMode,
            )
        }
    }

    fun exitSearchMode() {
        suggestionJob?.cancel()
        searchJob?.cancel()
        suggestionSeqGuard.next()
        _uiState.update {
            it.copy(
                isSearchActive = false,
                searchMode = SearchMode.Idle,
                searchQuery = "",
                searchTextSuggestions = emptyList(),
                searchSuggestionItems = emptyList(),
                isLoadingSuggestions = false,
                showSuggestionsShimmer = false,
                suggestionError = null,
                isSearching = false,
                searchResults = emptyList(),
                searchError = null,
            )
        }
    }

    fun toggleSearch(active: Boolean) {
        if (active) enterSearchMode() else exitSearchMode()
    }

    fun onSearchQueryChanged(query: String) {
        suggestionJob?.cancel()
        searchJob?.cancel()
        val seq = suggestionSeqGuard.next()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            repo.ensureSearchHistoryLoaded()
            _uiState.update {
                it.copy(
                    isSearchActive = true,
                    searchMode = SearchMode.Idle,
                    searchQuery = query,
                    searchTextSuggestions = emptyList(),
                    searchSuggestionItems = emptyList(),
                    isLoadingSuggestions = false,
                    showSuggestionsShimmer = false,
                    suggestionError = null,
                    isSearching = false,
                    searchResults = emptyList(),
                    searchError = null,
                )
            }
            return
        }

        val cached = suggestionCache.get(trimmed)
        if (cached != null) {
            _uiState.update {
                it.copy(
                    isSearchActive = true,
                    searchMode = SearchMode.Suggesting,
                    searchQuery = query,
                    searchTextSuggestions = cached.textSuggestions,
                    searchSuggestionItems = cached.items,
                    isLoadingSuggestions = false,
                    showSuggestionsShimmer = false,
                    suggestionError = null,
                    isSearching = false,
                    searchError = null,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSearchActive = true,
                searchMode = SearchMode.Suggesting,
                searchQuery = query,
                isLoadingSuggestions = true,
                showSuggestionsShimmer = false,
                suggestionError = null,
                isSearching = false,
                searchError = null,
            )
        }

        suggestionJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            if (!suggestionSeqGuard.isCurrent(seq)) return@launch

            val shimmerJob = launch {
                delay(SUGGESTION_SHIMMER_DELAY_MS)
                if (suggestionSeqGuard.isCurrent(seq) && _uiState.value.searchSuggestionItems.isEmpty()) {
                    _uiState.update { it.copy(showSuggestionsShimmer = true) }
                }
            }

            val result = suspendRunCatching {
                repo.fetchSearchSuggestions(trimmed, limit = 12u)
            }
            shimmerJob.cancel()
            if (!suggestionSeqGuard.isCurrent(seq)) return@launch

            result.fold(
                onSuccess = { ffi ->
                    val mapped = toSuggestionsUi(ffi)
                    suggestionCache.put(trimmed, mapped)
                    _uiState.update {
                        it.copy(
                            searchTextSuggestions = mapped.textSuggestions,
                            searchSuggestionItems = mapped.items,
                            isLoadingSuggestions = false,
                            showSuggestionsShimmer = false,
                            suggestionError = null,
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingSuggestions = false,
                            showSuggestionsShimmer = false,
                            suggestionError = err.toUserFriendlyMessage(),
                        )
                    }
                },
            )
        }
    }

    fun submitSearch(rawQuery: String = _uiState.value.searchQuery) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return
        suggestionJob?.cancel()
        searchJob?.cancel()
        suggestionSeqGuard.next()
        recordRecentSearch(trimmed)
        _uiState.update {
            it.copy(
                isSearchActive = true,
                searchMode = SearchMode.Submitted,
                searchQuery = trimmed,
                isLoadingSuggestions = false,
                showSuggestionsShimmer = false,
                suggestionError = null,
                isSearching = true,
                searchError = null,
            )
        }
        searchJob = viewModelScope.launch {
            suspendRunCatching { repo.searchChannels(trimmed, liveOnly = false) }
                .fold(
                    onSuccess = { list ->
                        val state = _uiState.value
                        if (state.searchMode != SearchMode.Submitted || state.searchQuery.trim() != trimmed) {
                            return@fold
                        }
                        _uiState.update {
                            it.copy(
                                isSearching = false,
                                searchResults = list.map(::toSearchUi),
                                searchError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        val state = _uiState.value
                        if (state.searchMode != SearchMode.Submitted || state.searchQuery.trim() != trimmed) {
                            return@fold
                        }
                        _uiState.update {
                            it.copy(
                                isSearching = false,
                                searchError = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )
        }
    }

    fun recordRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            suspendRunCatching { repo.addRecentSearch(trimmed) }
        }
    }

    fun removeRecentSearch(query: String) {
        viewModelScope.launch {
            suspendRunCatching { repo.removeRecentSearch(query) }
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            suspendRunCatching { repo.clearRecentSearches() }
        }
    }

    fun openLoginSheet() {
        viewModelScope.launch {
            val hint = if (NitroRepository.hasDefaultClientId()) {
                ""
            } else {
                _uiState.value.loginFlow.clientIdInput.ifBlank { repo.loadSavedClientId() }
            }
            _uiState.update {
                it.copy(
                    loginFlow = it.loginFlow.copy(
                        isOpen = true,
                        clientIdInput = hint,
                        errorText = null,
                        pendingAuthorizeUrl = null,
                    ),
                )
            }
        }
    }

    fun closeLoginSheet() {
        _uiState.update {
            it.copy(
                loginFlow = it.loginFlow.copy(
                    isOpen = false,
                    isLoading = false,
                    pendingAuthorizeUrl = null,
                    statusText = null,
                    errorText = null,
                ),
            )
        }
    }

    fun updateClientIdInput(value: String) {
        _uiState.update {
            it.copy(loginFlow = it.loginFlow.copy(clientIdInput = value, errorText = null))
        }
    }

    fun startPkceSignIn() {
        val clientId = NitroRepository.resolveEffectiveClientId(_uiState.value.loginFlow.clientIdInput)
        if (clientId.isEmpty()) {
            _uiState.update {
                it.copy(loginFlow = it.loginFlow.copy(errorText = "Enter your Twitch Client ID to continue."))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    loginFlow = it.loginFlow.copy(
                        isLoading = true,
                        errorText = null,
                        statusText = "Preparing PKCE authorization",
                    ),
                )
            }
            suspendRunCatching { repo.createPkceSignIn(clientId) }
                .fold(
                    onSuccess = { req ->
                        _uiState.update {
                            it.copy(
                                loginFlow = it.loginFlow.copy(
                                    isLoading = false,
                                    pendingAuthorizeUrl = req.authorizeUrl,
                                    statusText = "Complete sign-in in browser",
                                    errorText = null,
                                ),
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                loginFlow = it.loginFlow.copy(
                                    isLoading = false,
                                    statusText = null,
                                    errorText = err.toUserFriendlyMessage(),
                                ),
                            )
                        }
                    },
                )
        }
    }

    fun onAuthorizeUrlLaunched() {
        _uiState.update {
            it.copy(loginFlow = it.loginFlow.copy(pendingAuthorizeUrl = null))
        }
    }

    fun handleOAuthCallback(uri: Uri) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = uri.getQueryParameter("error_description") ?: error
            viewModelScope.launch {
                suspendRunCatching { repo.clearPendingPkce() }
            }
            _uiState.update {
                it.copy(
                    loginFlow = it.loginFlow.copy(
                        isOpen = true,
                        isLoading = false,
                        statusText = null,
                        errorText = desc,
                    ),
                )
            }
            return
        }

        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        if (code.isNullOrBlank() || state.isNullOrBlank()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    loginFlow = it.loginFlow.copy(
                        isOpen = true,
                        isLoading = true,
                        statusText = "Exchanging authorization code",
                        errorText = null,
                    ),
                )
            }
            suspendRunCatching { repo.completePkceCallback(code, state) }
                .fold(
                    onSuccess = {
                        _uiState.update {
                            it.copy(
                                activeTab = FeedTab.Following,
                                loginFlow = it.loginFlow.copy(
                                    isOpen = false,
                                    isLoading = false,
                                    statusText = null,
                                    errorText = null,
                                ),
                            )
                        }
                        refreshFeed(isPullToRefresh = false)
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                loginFlow = it.loginFlow.copy(
                                    isOpen = true,
                                    isLoading = false,
                                    statusText = null,
                                    errorText = err.toUserFriendlyMessage(),
                                ),
                            )
                        }
                    },
                )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            repo.signOut()
            _uiState.update { it.copy(activeTab = FeedTab.TopLive) }
            refreshFeed(isPullToRefresh = false)
        }
    }

    private fun toUi(c: FfiLiveChannel): LiveChannelUi = LiveChannelUi(
        broadcasterId = c.broadcasterId,
        login = c.broadcasterLogin,
        displayName = c.broadcasterName,
        title = c.title,
        gameName = c.gameName,
        viewerCount = c.viewerCount.toLong(),
        thumbnailUrl = c.thumbnailUrl,
        avatarUrl = c.avatarUrl,
        isPartner = c.isPartner,
        startedAt = c.startedAt,
    )

    private fun toDirectoryStreamUi(c: FfiDirectoryStreamItem): LiveChannelUi = LiveChannelUi(
        broadcasterId = c.broadcasterId,
        login = c.broadcasterLogin,
        displayName = c.broadcasterName,
        title = c.title,
        gameName = c.gameName,
        viewerCount = c.viewerCount.toLong(),
        thumbnailUrl = c.thumbnailUrl,
        avatarUrl = c.avatarUrl,
        isPartner = c.isPartner,
        startedAt = c.startedAt,
        language = c.language,
    )

    private fun toSearchUi(c: FfiChannelSearchItem): SearchResultUi = SearchResultUi(
        broadcasterId = c.broadcasterId,
        login = c.broadcasterLogin,
        displayName = c.broadcasterName,
        gameName = c.gameName,
        title = c.title,
        isLive = c.isLive,
        thumbnailUrl = c.thumbnailUrl,
        avatarUrl = c.avatarUrl,
        viewerCount = c.viewerCount.toLong(),
        isPartner = c.isPartner,
    )

    private fun toCategoryUi(c: FfiCategory): CategoryUi = CategoryUi(
        id = c.id,
        name = c.name,
        boxArtUrl = c.boxArtUrl,
        viewersCount = c.viewersCount.toLong(),
        tags = c.tags,
    )

    private fun toSuggestionsUi(ffi: FfiSearchSuggestions): SearchSuggestionsUi = SearchSuggestionsUi(
        textSuggestions = ffi.textSuggestions,
        items = ffi.items.map(::toSuggestionItemUi),
    )

    private fun toSuggestionItemUi(item: FfiSearchSuggestionItem): SearchSuggestionItemUi =
        SearchSuggestionItemUi(
            kind = when (item.kind) {
                FfiSearchSuggestionKind.LIVE_CHANNEL -> SearchSuggestionKindUi.LiveChannel
                FfiSearchSuggestionKind.OFFLINE_CHANNEL -> SearchSuggestionKindUi.OfflineChannel
                FfiSearchSuggestionKind.CATEGORY -> SearchSuggestionKindUi.Category
            },
            id = item.id,
            title = item.title,
            login = item.login,
            subtitle = item.subtitle,
            streamTitle = item.streamTitle,
            imageUrl = item.imageUrl,
            isPartner = item.isPartner,
            viewerCount = item.viewerCount?.toLong(),
            followerCount = item.followerCount?.toLong(),
        )

    class Factory(private val repo: NitroRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(repo) as T
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 280L
        private const val SUGGESTION_SHIMMER_DELAY_MS = 150L
    }
}
