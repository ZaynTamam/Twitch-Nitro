package com.twitchnitro.app.ui.screens

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.StoredCredentials
import com.twitchnitro.app.data.suspendRunCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uniffi.twitch_ffi.FfiCategory
import uniffi.twitch_ffi.FfiChannelSearchItem
import uniffi.twitch_ffi.FfiLiveChannel

enum class FeedTab {
    Following,
    TopLive,
}

enum class BrowseTab {
    Categories,
    LiveChannels,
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
    val viewerCount: Long,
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
    val channels: List<LiveChannelUi> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val activeBrowseTab: BrowseTab = BrowseTab.Categories,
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
    val searchQuery: String = "",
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
    private var categoriesJob: Job? = null
    private var categoryStreamsJob: Job? = null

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
            repo.credentials.collect { creds ->
                val wasSignedIn = _uiState.value.credentials != null
                _uiState.update { state ->
                    val nextTab = when {
                        creds == null && state.activeTab == FeedTab.Following -> FeedTab.TopLive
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
        refreshFeed(isPullToRefresh = false)
    }

    fun selectTab(tab: FeedTab) {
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
        } else if (_uiState.value.activeTab != FeedTab.TopLive) {
            selectTab(FeedTab.TopLive)
        }
    }

    fun ensureCategoriesLoaded() {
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
                                    categoriesError = err.message ?: "Unable to load categories",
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
        _uiState.update {
            it.copy(
                activeBrowseTab = BrowseTab.Categories,
                selectedBrowseCategory = trimmed,
                categoryStreams = emptyList(),
                categoryStreamsError = null,
            )
        }
        refreshSelectedBrowseCategory(isPullToRefresh = false)
    }

    fun refreshSelectedBrowseCategory(isPullToRefresh: Boolean = true) {
        val categoryName = _uiState.value.selectedBrowseCategory ?: return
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
                val result = suspendRunCatching { repo.fetchLiveStreamsByCategory(categoryName, 30u) }
                if (_uiState.value.selectedBrowseCategory != categoryName) return@launch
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
                                categoryStreamsError = err.message ?: "Unable to load category streams",
                            )
                        }
                    },
                )
            } finally {
                if (_uiState.value.selectedBrowseCategory == categoryName) {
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
                            if (repo.credentials.value == null) emptyList()
                            else repo.fetchFollowedLive()
                        }
                        FeedTab.TopLive -> repo.fetchPublicTopStreams(30u)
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
                                errorMessage = err.message ?: "Unable to load live channels",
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

    fun toggleSearch(active: Boolean) {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (active) it.searchQuery else "",
                searchResults = if (active) it.searchResults else emptyList(),
                isSearching = false,
                searchError = null,
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query, searchError = null) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300L)
            _uiState.update { it.copy(isSearching = true, searchError = null) }
            suspendRunCatching { repo.searchChannels(trimmed, liveOnly = false) }
                .fold(
                    onSuccess = { list ->
                        if (_uiState.value.searchQuery.trim() != trimmed) return@fold
                        _uiState.update {
                            it.copy(
                                isSearching = false,
                                searchResults = list.map(::toSearchUi),
                            )
                        }
                    },
                    onFailure = { err ->
                        if (_uiState.value.searchQuery.trim() != trimmed) return@fold
                        _uiState.update {
                            it.copy(
                                isSearching = false,
                                searchError = err.message ?: "Search failed",
                            )
                        }
                    },
                )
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
                                    errorText = err.message ?: "PKCE sign-in failed",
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
                                    errorText = err.message ?: "Token exchange failed",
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
    )

    private fun toSearchUi(c: FfiChannelSearchItem): SearchResultUi = SearchResultUi(
        broadcasterId = c.broadcasterId,
        login = c.broadcasterLogin,
        displayName = c.broadcasterName,
        gameName = c.gameName,
        title = c.title,
        isLive = c.isLive,
        thumbnailUrl = c.thumbnailUrl,
        viewerCount = c.viewerCount.toLong(),
    )

    private fun toCategoryUi(c: FfiCategory): CategoryUi = CategoryUi(
        id = c.id,
        name = c.name,
        boxArtUrl = c.boxArtUrl,
        viewersCount = c.viewersCount.toLong(),
        tags = c.tags,
    )

    class Factory(private val repo: NitroRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(repo) as T
    }
}
