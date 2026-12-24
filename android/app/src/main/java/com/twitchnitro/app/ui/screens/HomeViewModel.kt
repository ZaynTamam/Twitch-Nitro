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
import uniffi.twitch_ffi.FfiChannelSearchItem
import uniffi.twitch_ffi.FfiLiveChannel

enum class FeedTab {
    Following,
    TopLive,
}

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
    val credentials: StoredCredentials? = null,
    val channels: List<LiveChannelUi> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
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

    init {
        viewModelScope.launch {
            val savedClientId = repo.loadSavedClientId()
            _uiState.update {
                it.copy(loginFlow = it.loginFlow.copy(clientIdInput = savedClientId))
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
        _uiState.update { it.copy(activeTab = tab, errorMessage = null) }
        refreshFeed(isPullToRefresh = false)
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
                        _uiState.update {
                            it.copy(
                                channels = list.map(::toUi),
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
            val hint = _uiState.value.loginFlow.clientIdInput.ifBlank { repo.loadSavedClientId() }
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
        val clientId = _uiState.value.loginFlow.clientIdInput.trim()
        if (clientId.isEmpty()) {
            _uiState.update {
                it.copy(loginFlow = it.loginFlow.copy(errorText = "Enter your Twitch Client ID"))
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

    class Factory(private val repo: NitroRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(repo) as T
    }
}
