package com.twitchnitro.app.ui.screens

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twitchnitro.app.data.DirectorySortUi
import com.twitchnitro.app.data.FollowedCategory
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.normalizeFilterTag
import com.twitchnitro.app.data.suspendRunCatching
import com.twitchnitro.app.data.toUserFriendlyMessage
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uniffi.twitch_ffi.FfiCategoryClip
import uniffi.twitch_ffi.FfiCategoryDetail
import uniffi.twitch_ffi.FfiCategoryVideo
import uniffi.twitch_ffi.FfiClipPeriod
import uniffi.twitch_ffi.FfiDirectoryStreamItem
import uniffi.twitch_ffi.FfiStreamSortOrder

enum class CategoryDetailTab(val label: String) {
    Home("Home"),
    Videos("Videos"),
    Clips("Clips"),
}

internal fun DirectorySortUi.toFfiSortOrder(): FfiStreamSortOrder = when (this) {
    DirectorySortUi.Recommended -> FfiStreamSortOrder.RECOMMENDED
    DirectorySortUi.ViewersDesc -> FfiStreamSortOrder.VIEWERS_DESC
    DirectorySortUi.ViewersAsc -> FfiStreamSortOrder.VIEWERS_ASC
    DirectorySortUi.RecentlyStarted -> FfiStreamSortOrder.RECENTLY_STARTED
}

@Immutable
data class CategoryDetailUi(
    val id: String,
    val slug: String,
    val name: String,
    val displayName: String,
    val boxArtUrl: String,
    val viewerCount: Long,
    val followerCount: Long?,
    val tags: List<String>,
)

@Immutable
data class CategoryVideoUi(
    val id: String,
    val title: String,
    val thumbnailUrl: String,
    val lengthSeconds: Long,
    val viewCount: Long,
    val createdAt: String,
    val gameName: String?,
    val url: String,
    val channelLogin: String,
    val channelDisplayName: String,
    val channelAvatarUrl: String,
    val channelIsPartner: Boolean,
) {
    fun toChannelProfileUi(): ChannelProfileUi = ChannelProfileUi(
        broadcasterId = "",
        login = channelLogin,
        displayName = channelDisplayName.ifBlank { channelLogin },
        avatarUrl = channelAvatarUrl,
        bannerUrl = null,
        primaryColorHex = null,
        description = "",
        isPartner = channelIsPartner,
        followerCount = 0L,
        isLive = false,
        liveStream = null,
        panels = emptyList(),
    )

    fun toChannelVideoUi(): ChannelVideoUi = ChannelVideoUi(
        id = id,
        title = title,
        thumbnailUrl = thumbnailUrl,
        lengthSeconds = lengthSeconds,
        viewCount = viewCount,
        createdAt = createdAt,
        gameName = gameName,
        url = url,
    )
}

@Immutable
data class CategoryClipUi(
    val slug: String,
    val title: String,
    val thumbnailUrl: String,
    val durationSeconds: Int,
    val viewCount: Long,
    val createdAt: String,
    val gameName: String?,
    val curatorName: String?,
    val url: String,
    val channelLogin: String,
    val channelDisplayName: String,
    val channelAvatarUrl: String,
    val channelIsPartner: Boolean,
) {
    fun toChannelProfileUi(): ChannelProfileUi = ChannelProfileUi(
        broadcasterId = "",
        login = channelLogin,
        displayName = channelDisplayName.ifBlank { channelLogin },
        avatarUrl = channelAvatarUrl,
        bannerUrl = null,
        primaryColorHex = null,
        description = "",
        isPartner = channelIsPartner,
        followerCount = 0L,
        isLive = false,
        liveStream = null,
        panels = emptyList(),
    )

    fun toChannelClipUi(): ChannelClipUi = ChannelClipUi(
        slug = slug,
        title = title,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        viewCount = viewCount,
        createdAt = createdAt,
        gameName = gameName,
        curatorName = curatorName,
        url = url,
    )
}

@Immutable
data class CategoryDetailUiState(
    val categoryName: String = "",
    val activeTab: CategoryDetailTab = CategoryDetailTab.Home,
    val detail: CategoryDetailUi? = null,
    val isLoadingDetail: Boolean = true,
    val detailError: String? = null,
    val sortOrder: DirectorySortUi = DirectorySortUi.Recommended,
    val selectedLanguage: String? = null,
    val selectedTag: String? = null,
    val recentClips: List<CategoryClipUi> = emptyList(),
    val isLoadingRecentClips: Boolean = true,
    val liveChannels: List<LiveChannelUi> = emptyList(),
    val thumbnailRefreshToken: Long = 0L,
    val isLoadingStreams: Boolean = true,
    val streamsError: String? = null,
    val videos: List<CategoryVideoUi> = emptyList(),
    val videosLoaded: Boolean = false,
    val isLoadingVideos: Boolean = false,
    val videosError: String? = null,
    val activeClipPeriod: ClipPeriodFilter = ClipPeriodFilter.LastMonth,
    val clips: List<CategoryClipUi> = emptyList(),
    val clipsLoaded: Boolean = false,
    val isLoadingClips: Boolean = false,
    val clipsError: String? = null,
    val isRefreshing: Boolean = false,
)

class CategoryDetailViewModel(
    private val repo: NitroRepository,
    categoryName: String,
) : ViewModel() {

    private val normalizedName = categoryName.trim()
    private val _uiState = MutableStateFlow(CategoryDetailUiState(categoryName = normalizedName))
    val uiState: StateFlow<CategoryDetailUiState> = _uiState.asStateFlow()

    private val clipsCache = mutableMapOf<ClipPeriodFilter, List<CategoryClipUi>>()
    private val streamsSeq = AtomicLong(0L)
    private val clipsSeq = AtomicLong(0L)

    private var initialLoadJob: Job? = null
    private var streamsJob: Job? = null
    private var videosJob: Job? = null
    private var clipsJob: Job? = null

    init {
        repo.ensureCategoryFollowsLoaded()
        loadInitialHome(isPullToRefresh = false)
    }

    fun selectTab(tab: CategoryDetailTab) {
        if (_uiState.value.activeTab == tab) return
        _uiState.update { it.copy(activeTab = tab) }
        when (tab) {
            CategoryDetailTab.Home -> {
                if (_uiState.value.liveChannels.isEmpty() && !_uiState.value.isLoadingStreams) {
                    loadStreams()
                }
            }
            CategoryDetailTab.Videos -> {
                if (!_uiState.value.videosLoaded && !_uiState.value.isLoadingVideos) {
                    loadVideos()
                }
            }
            CategoryDetailTab.Clips -> {
                if (!_uiState.value.clipsLoaded && !_uiState.value.isLoadingClips) {
                    loadClips(_uiState.value.activeClipPeriod)
                }
            }
        }
    }

    fun selectSortOrder(sort: DirectorySortUi) {
        if (_uiState.value.sortOrder == sort) return
        _uiState.update {
            it.copy(
                sortOrder = sort,
                liveChannels = emptyList(),
                streamsError = null,
            )
        }
        loadStreams()
    }

    fun applyFilters(languageCode: String?, tag: String?) {
        val cleanLang = languageCode?.trim()?.uppercase()?.ifEmpty { null }
        val cleanTag = normalizeFilterTag(tag)
        val state = _uiState.value
        if (state.selectedLanguage == cleanLang && state.selectedTag == cleanTag) return
        _uiState.update {
            it.copy(
                selectedLanguage = cleanLang,
                selectedTag = cleanTag,
                liveChannels = emptyList(),
                streamsError = null,
            )
        }
        loadStreams()
    }

    fun clearLanguageFilter() {
        applyFilters(languageCode = null, tag = _uiState.value.selectedTag)
    }

    fun clearTagFilter() {
        applyFilters(languageCode = _uiState.value.selectedLanguage, tag = null)
    }

    fun resetFilters() {
        val state = _uiState.value
        if (state.sortOrder == DirectorySortUi.Recommended &&
            state.selectedLanguage == null &&
            state.selectedTag == null
        ) {
            return
        }
        _uiState.update {
            it.copy(
                sortOrder = DirectorySortUi.Recommended,
                selectedLanguage = null,
                selectedTag = null,
                liveChannels = emptyList(),
                streamsError = null,
            )
        }
        loadStreams()
    }

    fun selectClipPeriod(period: ClipPeriodFilter) {
        val cached = clipsCache[period]
        if (cached != null) {
            clipsJob?.cancel()
            clipsSeq.incrementAndGet()
            _uiState.update {
                it.copy(
                    activeClipPeriod = period,
                    clips = cached,
                    clipsLoaded = true,
                    isLoadingClips = false,
                    clipsError = null,
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                activeClipPeriod = period,
                clips = emptyList(),
                clipsLoaded = false,
                clipsError = null,
            )
        }
        loadClips(period)
    }

    fun toFollowedCategorySnapshot(): FollowedCategory {
        val d = _uiState.value.detail
        return FollowedCategory(
            id = d?.id.orEmpty(),
            name = d?.name?.ifBlank { normalizedName } ?: normalizedName,
            displayName = d?.displayName?.ifBlank { normalizedName } ?: normalizedName,
            boxArtUrl = d?.boxArtUrl.orEmpty(),
        )
    }

    fun refresh() {
        when (_uiState.value.activeTab) {
            CategoryDetailTab.Home -> loadInitialHome(isPullToRefresh = true)
            CategoryDetailTab.Videos -> loadVideos(isPullToRefresh = true)
            CategoryDetailTab.Clips -> {
                val period = _uiState.value.activeClipPeriod
                clipsCache.remove(period)
                loadClips(period, isPullToRefresh = true)
            }
        }
    }

    fun retryDetail() = loadInitialHome(isPullToRefresh = false)
    fun retryStreams() = loadStreams()
    fun retryVideos() = loadVideos()
    fun retryClips() = loadClips(_uiState.value.activeClipPeriod)

    fun onNetworkRestored() {
        val state = _uiState.value
        if (state.detailError != null || (state.detail == null && !state.isLoadingDetail)) {
            loadInitialHome(isPullToRefresh = false)
            return
        }
        when (state.activeTab) {
            CategoryDetailTab.Home -> {
                if (state.streamsError != null || (state.liveChannels.isEmpty() && !state.isLoadingStreams)) {
                    loadStreams()
                }
            }
            CategoryDetailTab.Videos -> {
                if (state.videosError != null || (state.videos.isEmpty() && !state.isLoadingVideos)) {
                    loadVideos()
                }
            }
            CategoryDetailTab.Clips -> {
                if (state.clipsError != null || (state.clips.isEmpty() && !state.isLoadingClips)) {
                    loadClips(state.activeClipPeriod)
                }
            }
        }
    }

    private fun loadInitialHome(isPullToRefresh: Boolean) {
        initialLoadJob?.cancel()
        streamsJob?.cancel()
        val seq = streamsSeq.incrementAndGet()
        val state = _uiState.value
        val sort = state.sortOrder
        val langs = state.selectedLanguage?.let(::listOf).orEmpty()
        val tag = state.selectedTag
        initialLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingDetail = !isPullToRefresh && it.detail == null,
                    isLoadingRecentClips = !isPullToRefresh && it.recentClips.isEmpty(),
                    isLoadingStreams = !isPullToRefresh && it.liveChannels.isEmpty(),
                    isRefreshing = isPullToRefresh,
                    detailError = null,
                    streamsError = null,
                )
            }
            try {
                val detailDeferred = async { suspendRunCatching { repo.fetchCategoryDetail(normalizedName) } }
                val clipsDeferred = async {
                    suspendRunCatching {
                        val weekly = repo.fetchCategoryClips(normalizedName, FfiClipPeriod.LAST_WEEK, 8u)
                        if (weekly.isNotEmpty()) {
                            weekly
                        } else {
                            repo.fetchCategoryClips(normalizedName, FfiClipPeriod.LAST_MONTH, 8u)
                        }
                    }
                }
                val streamsDeferred = async {
                    suspendRunCatching {
                        repo.fetchCategoryStreamsFiltered(
                            categoryName = normalizedName,
                            sort = sort.toFfiSortOrder(),
                            languages = langs,
                            tag = tag,
                            limit = 30u,
                        )
                    }
                }

                val detailRes = detailDeferred.await()
                val clipsRes = clipsDeferred.await()
                val streamsRes = streamsDeferred.await()

                detailRes.fold(
                    onSuccess = { ffi ->
                        _uiState.update {
                            it.copy(
                                detail = ffi.toUi(),
                                isLoadingDetail = false,
                                detailError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isLoadingDetail = false,
                                detailError = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )

                clipsRes.fold(
                    onSuccess = { list ->
                        _uiState.update {
                            it.copy(
                                recentClips = list.map { c -> c.toUi() },
                                isLoadingRecentClips = false,
                            )
                        }
                    },
                    onFailure = {
                        _uiState.update { it.copy(isLoadingRecentClips = false) }
                    },
                )

                if (streamsSeq.get() == seq) {
                    streamsRes.fold(
                        onSuccess = { list ->
                            _uiState.update {
                                it.copy(
                                    liveChannels = list.map { s -> s.toUi() },
                                    thumbnailRefreshToken = if (isPullToRefresh) {
                                        it.thumbnailRefreshToken + 1L
                                    } else {
                                        it.thumbnailRefreshToken
                                    },
                                    isLoadingStreams = false,
                                    streamsError = null,
                                )
                            }
                        },
                        onFailure = { err ->
                            _uiState.update {
                                it.copy(
                                    isLoadingStreams = false,
                                    streamsError = err.toUserFriendlyMessage(),
                                )
                            }
                        },
                    )
                }
            } finally {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    private fun loadStreams() {
        streamsJob?.cancel()
        val seq = streamsSeq.incrementAndGet()
        val state = _uiState.value
        val sort = state.sortOrder
        val langs = state.selectedLanguage?.let(::listOf).orEmpty()
        val tag = state.selectedTag
        streamsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingStreams = true,
                    streamsError = null,
                )
            }
            val result = suspendRunCatching {
                repo.fetchCategoryStreamsFiltered(
                    categoryName = normalizedName,
                    sort = sort.toFfiSortOrder(),
                    languages = langs,
                    tag = tag,
                    limit = 30u,
                )
            }
            if (streamsSeq.get() != seq) return@launch
            result.fold(
                onSuccess = { list ->
                    _uiState.update {
                        it.copy(
                            liveChannels = list.map { s -> s.toUi() },
                            isLoadingStreams = false,
                            streamsError = null,
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingStreams = false,
                            streamsError = err.toUserFriendlyMessage(),
                        )
                    }
                },
            )
        }
    }

    private fun loadVideos(isPullToRefresh: Boolean = false) {
        videosJob?.cancel()
        videosJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingVideos = !isPullToRefresh && it.videos.isEmpty(),
                    isRefreshing = isPullToRefresh,
                    videosError = null,
                )
            }
            try {
                suspendRunCatching { repo.fetchCategoryVideos(normalizedName, 20u) }
                    .fold(
                        onSuccess = { list ->
                            _uiState.update {
                                it.copy(
                                    videos = list.map { v -> v.toUi() },
                                    videosLoaded = true,
                                    isLoadingVideos = false,
                                    videosError = null,
                                )
                            }
                        },
                        onFailure = { err ->
                            _uiState.update {
                                it.copy(
                                    isLoadingVideos = false,
                                    videosError = err.toUserFriendlyMessage(),
                                )
                            }
                        },
                    )
            } finally {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    private fun loadClips(period: ClipPeriodFilter, isPullToRefresh: Boolean = false) {
        clipsJob?.cancel()
        val seq = clipsSeq.incrementAndGet()
        clipsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingClips = !isPullToRefresh && it.clips.isEmpty(),
                    isRefreshing = isPullToRefresh,
                    clipsError = null,
                )
            }
            try {
                val result = suspendRunCatching {
                    repo.fetchCategoryClips(normalizedName, period.ffiPeriod, 20u)
                }
                if (clipsSeq.get() != seq) return@launch
                result.fold(
                    onSuccess = { list ->
                        val mapped = list.map { c -> c.toUi() }
                        clipsCache[period] = mapped
                        _uiState.update {
                            it.copy(
                                clips = mapped,
                                clipsLoaded = true,
                                isLoadingClips = false,
                                clipsError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isLoadingClips = false,
                                clipsError = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )
            } finally {
                if (clipsSeq.get() == seq) {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }
    }

    private fun FfiCategoryDetail.toUi(): CategoryDetailUi = CategoryDetailUi(
        id = id,
        slug = slug,
        name = name,
        displayName = displayName,
        boxArtUrl = boxArtUrl,
        viewerCount = viewerCount.toLong(),
        followerCount = followerCount?.toLong(),
        tags = tags,
    )

    private fun FfiDirectoryStreamItem.toUi(): LiveChannelUi = LiveChannelUi(
        broadcasterId = broadcasterId,
        login = broadcasterLogin,
        displayName = broadcasterName,
        title = title,
        gameName = gameName,
        viewerCount = viewerCount.toLong(),
        thumbnailUrl = thumbnailUrl,
        avatarUrl = avatarUrl,
        isPartner = isPartner,
        startedAt = startedAt,
        language = language,
    )

    private fun FfiCategoryVideo.toUi(): CategoryVideoUi = CategoryVideoUi(
        id = id,
        title = title,
        thumbnailUrl = thumbnailUrl,
        lengthSeconds = lengthSeconds.toLong(),
        viewCount = viewCount.toLong(),
        createdAt = createdAt,
        gameName = gameName,
        url = url,
        channelLogin = channelLogin,
        channelDisplayName = channelDisplayName,
        channelAvatarUrl = channelAvatarUrl,
        channelIsPartner = channelIsPartner,
    )

    private fun FfiCategoryClip.toUi(): CategoryClipUi = CategoryClipUi(
        slug = slug,
        title = title,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds.toInt(),
        viewCount = viewCount.toLong(),
        createdAt = createdAt,
        gameName = gameName,
        curatorName = curatorName,
        url = url,
        channelLogin = channelLogin,
        channelDisplayName = channelDisplayName,
        channelAvatarUrl = channelAvatarUrl,
        channelIsPartner = channelIsPartner,
    )

    class Factory(
        private val repo: NitroRepository,
        private val categoryName: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CategoryDetailViewModel(repo, categoryName) as T
    }
}
