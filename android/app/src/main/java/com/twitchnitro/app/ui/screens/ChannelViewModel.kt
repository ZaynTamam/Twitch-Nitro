package com.twitchnitro.app.ui.screens

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.suspendRunCatching
import com.twitchnitro.app.data.toUserFriendlyMessage
import com.twitchnitro.app.ui.theme.NitroColors
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uniffi.twitch_ffi.FfiChannelClip
import uniffi.twitch_ffi.FfiChannelPanel
import uniffi.twitch_ffi.FfiChannelProfile
import uniffi.twitch_ffi.FfiChannelScheduleSegment
import uniffi.twitch_ffi.FfiChannelVideo
import uniffi.twitch_ffi.FfiClipPeriod
import uniffi.twitch_ffi.FfiLiveChannel

enum class ClipPeriodFilter(
    val label: String,
    val headerLabel: String,
    val ffiPeriod: FfiClipPeriod,
) {
    LastDay("24h", "TOP CLIPS (LAST 24 HOURS)", FfiClipPeriod.LAST_DAY),
    LastWeek("7d", "TOP CLIPS (LAST 7 DAYS)", FfiClipPeriod.LAST_WEEK),
    LastMonth("30d", "TOP CLIPS (LAST 30 DAYS)", FfiClipPeriod.LAST_MONTH),
    AllTime("All", "TOP CLIPS (ALL TIME)", FfiClipPeriod.ALL_TIME),
}

enum class ChannelTab(val label: String) {
    Home("Home"),
    About("About"),
    Clips("Clips"),
    Videos("Videos"),
    Schedule("Schedule"),
}

@Immutable
data class ChannelPanelUi(
    val title: String,
    val description: String,
    val imageUrl: String?,
    val linkUrl: String?,
)

@Immutable
data class ChannelProfileUi(
    val broadcasterId: String,
    val login: String,
    val displayName: String,
    val avatarUrl: String,
    val bannerUrl: String?,
    val primaryColorHex: String?,
    val description: String,
    val isPartner: Boolean,
    val followerCount: Long,
    val isLive: Boolean,
    val liveStream: LiveChannelUi?,
    val panels: List<ChannelPanelUi>,
)

@Immutable
data class ChannelVideoUi(
    val id: String,
    val title: String,
    val thumbnailUrl: String,
    val lengthSeconds: Long,
    val viewCount: Long,
    val createdAt: String,
    val gameName: String?,
    val url: String,
)

@Immutable
data class ChannelClipUi(
    val slug: String,
    val title: String,
    val thumbnailUrl: String,
    val durationSeconds: Int,
    val viewCount: Long,
    val createdAt: String,
    val gameName: String?,
    val curatorName: String?,
    val url: String,
)

@Immutable
data class ChannelScheduleSegmentUi(
    val id: String,
    val title: String,
    val startTime: String,
    val endTime: String?,
    val categoryName: String?,
    val isCancelled: Boolean,
)

@Immutable
data class ChannelUiState(
    val login: String = "",
    val activeTab: ChannelTab = ChannelTab.Home,
    val profile: ChannelProfileUi? = null,
    val isLoadingProfile: Boolean = true,
    val profileError: String? = null,
    val recentVideos: List<ChannelVideoUi> = emptyList(),
    val isLoadingRecentVideos: Boolean = true,
    val videos: List<ChannelVideoUi> = emptyList(),
    val videosLoaded: Boolean = false,
    val isLoadingVideos: Boolean = false,
    val videosError: String? = null,
    val activeClipPeriod: ClipPeriodFilter = ClipPeriodFilter.LastMonth,
    val clips: List<ChannelClipUi> = emptyList(),
    val clipsLoaded: Boolean = false,
    val isLoadingClips: Boolean = false,
    val clipsError: String? = null,
    val schedule: List<ChannelScheduleSegmentUi> = emptyList(),
    val scheduleLoaded: Boolean = false,
    val isLoadingSchedule: Boolean = false,
    val scheduleError: String? = null,
    val thumbnailRefreshToken: Long = 0L,
    val isRefreshing: Boolean = false,
)

/**
 * Pure formatter for VOD and Clip lengths (`"3:47:46"`, `"0:45"`, `"10:05"`).
 */
fun formatMediaDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hours = safe / 3_600L
    val mins = (safe % 3_600L) / 60L
    val secs = safe % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

/**
 * Pure compact formatter for channel follower totals (`"179.2K"`, `"1.2M"`, `"420"`).
 */
fun formatFollowerCount(count: Long): String {
    val safe = count.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000L -> String.format(Locale.US, "%.1fM", safe / 1_000_000.0)
        safe >= 1_000L -> String.format(Locale.US, "%.1fK", safe / 1_000.0)
        else -> safe.toString()
    }
}

/**
 * Pure safe parser for Twitch channel `primaryColorHex` (`"#RRGGBB"` or `"RRGGBB"`).
 * Falls back cleanly to [fallback] on null, blank, wrong length, or non-hex characters.
 */
fun parsePrimaryColorHex(
    hex: String?,
    fallback: Color = NitroColors.TwitchPurplePrimary,
): Color {
    val cleaned = hex?.trim()?.removePrefix("#").orEmpty()
    if (cleaned.length != 6) return fallback
    val rgb = cleaned.toLongOrNull(16) ?: return fallback
    return Color((0xFF000000L or rgb).toInt())
}

/**
 * Strict URL safety guard for channel panel links and external browser open actions.
 * Accepts ONLY `https://` URLs with a non-empty host.
 */
fun isSafeExternalHttpsUrl(rawUrl: String?): Boolean {
    val trimmed = rawUrl?.trim().orEmpty()
    if (trimmed.isEmpty()) return false
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.trim().orEmpty()
    return scheme == "https" && host.isNotEmpty()
}

internal fun parseIsoInstant(raw: String?): Instant? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return runCatching { Instant.parse(trimmed) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(trimmed).toInstant() }.getOrNull()
}

fun formatRelativeDate(
    isoTimestamp: String,
    nowMs: Long = System.currentTimeMillis(),
): String {
    val instant = parseIsoInstant(isoTimestamp) ?: return ""
    val diffSec = ((nowMs - instant.toEpochMilli()) / 1_000L).coerceAtLeast(0L)
    return when {
        diffSec < 3_600L -> {
            val mins = (diffSec / 60L).coerceAtLeast(1L)
            if (mins < 2L) "Just now" else "${mins}m ago"
        }
        diffSec < 86_400L -> "${diffSec / 3_600L}h ago"
        diffSec < 172_800L -> "Yesterday"
        diffSec < 7 * 86_400L -> "${diffSec / 86_400L} days ago"
        diffSec < 30 * 86_400L -> "${diffSec / (7 * 86_400L)}w ago"
        diffSec < 365 * 86_400L -> "${diffSec / (30 * 86_400L)}mo ago"
        else -> "${diffSec / (365 * 86_400L)}y ago"
    }
}

fun formatScheduleDayHeader(
    isoTimestamp: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zoneId),
): String {
    val instant = parseIsoInstant(isoTimestamp) ?: return ""
    val date = instant.atZone(zoneId).toLocalDate()
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US).format(date)
    }
}

fun formatScheduleTimeRange(
    startIso: String,
    endIso: String?,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val start = parseIsoInstant(startIso)?.atZone(zoneId) ?: return ""
    val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    val startStr = fmt.format(start)
    val end = parseIsoInstant(endIso)?.atZone(zoneId)
    return if (end != null) "$startStr - ${fmt.format(end)}" else startStr
}

fun formatNextStreamHeadline(
    displayName: String,
    startIso: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String? {
    val zoned = parseIsoInstant(startIso)?.atZone(zoneId) ?: return null
    val dateStr = DateTimeFormatter.ofPattern("MMM d", Locale.US).format(zoned)
    val timeStr = DateTimeFormatter.ofPattern("HH:mm", Locale.US).format(zoned)
    val name = displayName.trim().ifEmpty { "This channel" }
    return "$name's next stream is on $dateStr at $timeStr."
}

/**
 * Filters Twitch schedule segments so only currently-running or future segments remain,
 * matching official Twitch Android behavior (which never surfaces past days in the week).
 */
fun filterUpcomingScheduleSegments(
    segments: List<ChannelScheduleSegmentUi>,
    nowMs: Long = System.currentTimeMillis(),
): List<ChannelScheduleSegmentUi> {
    return segments
        .filter { seg ->
            val cutoff = parseIsoInstant(seg.endTime) ?: parseIsoInstant(seg.startTime)
            cutoff == null || cutoff.toEpochMilli() > nowMs
        }
        .sortedBy { seg -> parseIsoInstant(seg.startTime)?.toEpochMilli() ?: Long.MAX_VALUE }
}

/**
 * Formats an offline channel's most recent broadcast timestamp (`"Last live Dec 19"`).
 */
fun formatLastLiveDate(
    isoTimestamp: String?,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String? {
    val zoned = parseIsoInstant(isoTimestamp)?.atZone(zoneId) ?: return null
    val dateStr = DateTimeFormatter.ofPattern("MMM d", Locale.US).format(zoned)
    return "Last live $dateStr"
}

class ChannelViewModel(
    private val repo: NitroRepository,
    channelLogin: String,
) : ViewModel() {

    private val normalizedLogin = channelLogin.trim().lowercase()
    private val _uiState = MutableStateFlow(ChannelUiState(login = normalizedLogin))
    val uiState: StateFlow<ChannelUiState> = _uiState.asStateFlow()

    private val clipsCache = mutableMapOf<ClipPeriodFilter, List<ChannelClipUi>>()

    private var profileJob: Job? = null
    private var videosJob: Job? = null
    private var clipsJob: Job? = null
    private var scheduleJob: Job? = null

    init {
        loadProfileAndRecentVideos(isPullToRefresh = false)
    }

    fun selectTab(tab: ChannelTab) {
        if (_uiState.value.activeTab == tab) return
        _uiState.update { it.copy(activeTab = tab) }
        ensureTabLoaded(tab)
    }

    fun selectClipPeriod(period: ClipPeriodFilter) {
        if (_uiState.value.activeClipPeriod == period && _uiState.value.clipsLoaded) return
        val cached = clipsCache[period]
        if (cached != null) {
            clipsJob?.cancel()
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
        loadClips(period = period, force = true)
    }

    fun refresh() {
        val activeTab = _uiState.value.activeTab
        loadProfileAndRecentVideos(isPullToRefresh = true)
        when (activeTab) {
            ChannelTab.Videos -> loadVideos(force = true)
            ChannelTab.Clips -> loadClips(period = _uiState.value.activeClipPeriod, force = true)
            ChannelTab.Schedule -> loadSchedule(force = true)
            ChannelTab.Home, ChannelTab.About -> Unit
        }
    }

    fun retryProfile() {
        loadProfileAndRecentVideos(isPullToRefresh = false)
    }

    fun retryVideos() {
        loadVideos(force = true)
    }

    fun retryClips() {
        loadClips(period = _uiState.value.activeClipPeriod, force = true)
    }

    fun retrySchedule() {
        loadSchedule(force = true)
    }

    fun onNetworkRestored() {
        val state = _uiState.value
        if (state.profileError != null || (state.profile == null && !state.isLoadingProfile)) {
            loadProfileAndRecentVideos(isPullToRefresh = false)
        }
        when (state.activeTab) {
            ChannelTab.Videos -> if (state.videosError != null) loadVideos(force = true)
            ChannelTab.Clips -> if (state.clipsError != null) loadClips(period = state.activeClipPeriod, force = true)
            ChannelTab.Schedule -> if (state.scheduleError != null) loadSchedule(force = true)
            ChannelTab.Home, ChannelTab.About -> Unit
        }
    }

    private fun ensureTabLoaded(tab: ChannelTab) {
        val state = _uiState.value
        when (tab) {
            ChannelTab.Videos -> if (!state.videosLoaded && !state.isLoadingVideos) loadVideos(force = false)
            ChannelTab.Clips -> if (!state.clipsLoaded && !state.isLoadingClips) {
                loadClips(period = state.activeClipPeriod, force = false)
            }
            ChannelTab.Schedule -> if (!state.scheduleLoaded && !state.isLoadingSchedule) loadSchedule(force = false)
            ChannelTab.Home, ChannelTab.About -> Unit
        }
    }

    private fun loadProfileAndRecentVideos(isPullToRefresh: Boolean) {
        profileJob?.cancel()
        profileJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingProfile = !isPullToRefresh && it.profile == null,
                    isLoadingRecentVideos = !isPullToRefresh && it.recentVideos.isEmpty(),
                    isRefreshing = isPullToRefresh,
                    profileError = null,
                )
            }
            try {
                val profileDeferred = async { suspendRunCatching { repo.fetchChannelProfile(normalizedLogin) } }
                val recentDeferred = async { suspendRunCatching { repo.fetchChannelVideos(normalizedLogin, 6u) } }

                val profileRes = profileDeferred.await()
                val recentRes = recentDeferred.await()

                profileRes.fold(
                    onSuccess = { ffiProfile ->
                        val mappedProfile = toProfileUi(ffiProfile)
                        val mappedRecent = recentRes.getOrNull()?.map(::toVideoUi)
                            ?: _uiState.value.recentVideos
                        _uiState.update {
                            it.copy(
                                profile = mappedProfile,
                                isLoadingProfile = false,
                                profileError = null,
                                recentVideos = mappedRecent,
                                isLoadingRecentVideos = false,
                                thumbnailRefreshToken = if (isPullToRefresh) {
                                    it.thumbnailRefreshToken + 1L
                                } else {
                                    it.thumbnailRefreshToken
                                },
                                isRefreshing = false,
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isLoadingProfile = false,
                                isLoadingRecentVideos = false,
                                isRefreshing = false,
                                profileError = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )
            } finally {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    private fun loadVideos(force: Boolean) {
        if (!force && (_uiState.value.videosLoaded || videosJob?.isActive == true)) return
        videosJob?.cancel()
        videosJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingVideos = true, videosError = null) }
            suspendRunCatching { repo.fetchChannelVideos(normalizedLogin, 20u) }
                .fold(
                    onSuccess = { list ->
                        val mapped = list.map(::toVideoUi)
                        _uiState.update {
                            it.copy(
                                videos = mapped,
                                recentVideos = if (it.recentVideos.isEmpty()) mapped.take(6) else it.recentVideos,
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
        }
    }

    private fun loadClips(period: ClipPeriodFilter, force: Boolean) {
        if (!force && (_uiState.value.clipsLoaded || clipsJob?.isActive == true)) return
        clipsJob?.cancel()
        clipsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingClips = true, clipsError = null) }
            suspendRunCatching {
                repo.fetchChannelClipsByPeriod(normalizedLogin, period.ffiPeriod, 20u)
            }.fold(
                onSuccess = { list ->
                    val mapped = list.map(::toClipUi)
                    clipsCache[period] = mapped
                    if (_uiState.value.activeClipPeriod == period) {
                        _uiState.update {
                            it.copy(
                                clips = mapped,
                                clipsLoaded = true,
                                isLoadingClips = false,
                                clipsError = null,
                            )
                        }
                    }
                },
                onFailure = { err ->
                    if (_uiState.value.activeClipPeriod == period) {
                        _uiState.update {
                            it.copy(
                                isLoadingClips = false,
                                clipsError = err.toUserFriendlyMessage(),
                            )
                        }
                    }
                },
            )
        }
    }

    private fun loadSchedule(force: Boolean) {
        if (!force && (_uiState.value.scheduleLoaded || scheduleJob?.isActive == true)) return
        scheduleJob?.cancel()
        scheduleJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSchedule = true, scheduleError = null) }
            suspendRunCatching { repo.fetchChannelSchedule(normalizedLogin, 15u) }
                .fold(
                    onSuccess = { list ->
                        _uiState.update {
                            it.copy(
                                schedule = list.map(::toScheduleUi),
                                scheduleLoaded = true,
                                isLoadingSchedule = false,
                                scheduleError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isLoadingSchedule = false,
                                scheduleError = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )
        }
    }

    private fun toProfileUi(p: FfiChannelProfile): ChannelProfileUi = ChannelProfileUi(
        broadcasterId = p.broadcasterId,
        login = p.login,
        displayName = p.displayName,
        avatarUrl = p.avatarUrl,
        bannerUrl = p.bannerUrl,
        primaryColorHex = p.primaryColorHex,
        description = p.description,
        isPartner = p.isPartner,
        followerCount = p.followerCount.toLong(),
        isLive = p.isLive,
        liveStream = p.liveStream?.let(::toLiveUi),
        panels = p.panels.map(::toPanelUi),
    )

    private fun toLiveUi(c: FfiLiveChannel): LiveChannelUi = LiveChannelUi(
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

    private fun toPanelUi(p: FfiChannelPanel): ChannelPanelUi = ChannelPanelUi(
        title = p.title,
        description = p.description,
        imageUrl = p.imageUrl,
        linkUrl = p.linkUrl,
    )

    private fun toVideoUi(v: FfiChannelVideo): ChannelVideoUi = ChannelVideoUi(
        id = v.id,
        title = v.title,
        thumbnailUrl = v.thumbnailUrl,
        lengthSeconds = v.lengthSeconds.toLong(),
        viewCount = v.viewCount.toLong(),
        createdAt = v.createdAt,
        gameName = v.gameName,
        url = v.url,
    )

    private fun toClipUi(c: FfiChannelClip): ChannelClipUi = ChannelClipUi(
        slug = c.slug,
        title = c.title,
        thumbnailUrl = c.thumbnailUrl,
        durationSeconds = c.durationSeconds.toInt(),
        viewCount = c.viewCount.toLong(),
        createdAt = c.createdAt,
        gameName = c.gameName,
        curatorName = c.curatorName,
        url = c.url,
    )

    private fun toScheduleUi(s: FfiChannelScheduleSegment): ChannelScheduleSegmentUi =
        ChannelScheduleSegmentUi(
            id = s.id,
            title = s.title,
            startTime = s.startTime,
            endTime = s.endTime,
            categoryName = s.categoryName,
            isCancelled = s.isCancelled,
        )

    class Factory(
        private val repo: NitroRepository,
        private val channelLogin: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ChannelViewModel(repo, channelLogin) as T
    }
}
