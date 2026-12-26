package com.twitchnitro.app.ui.screens

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twitchnitro.app.data.AdAudioMode
import com.twitchnitro.app.data.ChatFontSizePreset
import com.twitchnitro.app.data.ChatSettings
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.suspendRunCatching
import com.twitchnitro.app.data.toUserFriendlyMessage
import com.twitchnitro.app.player.PlaybackContentKind
import com.twitchnitro.app.player.PlayerPlaybackState
import com.twitchnitro.app.player.QualityOption
import com.twitchnitro.app.player.TwitchAdBreak
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.player.selectDefaultQuality
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.twitch_ffi.FfiChatConnectionState
import uniffi.twitch_ffi.FfiChatEvent
import uniffi.twitch_ffi.FfiChatMessage
import uniffi.twitch_ffi.FfiChatSegment
import uniffi.twitch_ffi.FfiChatSession
import uniffi.twitch_ffi.FfiException

@Immutable
sealed interface ChatSegmentUi {
    @Immutable
    data class Text(val text: String) : ChatSegmentUi

    @Immutable
    data class Emote(
        val code: String,
        val url: String,
        val isAnimated: Boolean,
        val staticUrl: String? = null,
        val aspectRatio: Float = 1f,
    ) : ChatSegmentUi
}

@Immutable
data class ChatMessageUi(
    val id: String,
    val displayName: String,
    val colorHex: String?,
    val badges: List<String>,
    val segments: List<ChatSegmentUi>,
    val isAction: Boolean,
    val isSystem: Boolean,
    val timestampMs: Long = 0L,
)

@Immutable
data class ChatRoomStateUi(
    val slowModeSecs: Int = 0,
    val followersOnlyMins: Int? = null,
    val subsOnly: Boolean = false,
    val emoteOnly: Boolean = false,
)

@Immutable
data class PlayerScreenUiState(
    val contentKind: PlaybackContentKind = PlaybackContentKind.Live,
    val mediaId: String = "",
    val channelLogin: String = "",
    val displayName: String = "",
    val title: String = "",
    val viewerCount: Long = 0L,
    val startedAt: String = "",
    val gameName: String = "",
    val createdAt: String = "",
    val curatorName: String = "",
    val externalUrl: String = "",
    val isResolvingStream: Boolean = true,
    val resolveError: String? = null,
    val isSubscriberOnlyError: Boolean = false,
    val qualities: List<QualityOption> = emptyList(),
    val playback: PlayerPlaybackState = PlayerPlaybackState(),
    val sleepTimerDeadlineMs: Long? = null,
    val sleepTimerPresetMinutes: Int? = null,
    val activeAdBreak: TwitchAdBreak? = null,
    val adRemainingMs: Long = 0L,
    val adProgress: Float = 0f,
    val adAudioMode: AdAudioMode = AdAudioMode.DUCKED,
    val isAdOverlayDismissed: Boolean = false,
    val adPetCount: Int = 0,
    val chatState: FfiChatConnectionState = FfiChatConnectionState.CONNECTING,
    val roomState: ChatRoomStateUi = ChatRoomStateUi(),
    val chatSettings: ChatSettings = ChatSettings(),
    val messages: List<ChatMessageUi> = emptyList(),
    val canSendChat: Boolean = false,
    val chatError: String? = null,
    val composerText: String = "",
    val showSideChatInLandscape: Boolean = true,
)

class PlayerViewModel(
    private val repo: NitroRepository,
    val playerEngine: VideoPlayerEngine,
    private val channelLogin: String,
    displayName: String,
    private val broadcasterId: String,
    title: String,
    viewerCount: Long,
    startedAt: String = "",
    private val contentKind: PlaybackContentKind = PlaybackContentKind.Live,
    private val mediaId: String = "",
    private val durationSeconds: Long = 0L,
    gameName: String = "",
    createdAt: String = "",
    curatorName: String = "",
    externalUrl: String = "",
) : ViewModel() {

    private val initialPlayback = playerEngine.state.value
    private val attachedOnInit = canAttachToEngine(
        playback = initialPlayback,
        channelLogin = channelLogin,
        contentKind = contentKind,
        mediaId = mediaId,
    )

    private val resolvedExternalUrl = externalUrl.ifBlank {
        when (contentKind) {
            PlaybackContentKind.Live -> "https://www.twitch.tv/${channelLogin.trim().lowercase()}"
            PlaybackContentKind.Vod -> "https://www.twitch.tv/videos/${mediaId.trim()}"
            PlaybackContentKind.Clip -> "https://clips.twitch.tv/${mediaId.trim()}"
        }
    }

    private val _uiState = MutableStateFlow(
        PlayerScreenUiState(
            contentKind = contentKind,
            mediaId = mediaId,
            channelLogin = channelLogin,
            displayName = displayName.ifBlank { channelLogin },
            title = title,
            viewerCount = viewerCount,
            startedAt = startedAt.ifBlank { if (attachedOnInit) initialPlayback.activeStartedAt else "" },
            gameName = gameName,
            createdAt = createdAt,
            curatorName = curatorName,
            externalUrl = resolvedExternalUrl,
            isResolvingStream = !attachedOnInit,
            qualities = if (attachedOnInit) initialPlayback.availableQualities else emptyList(),
            playback = initialPlayback,
            sleepTimerDeadlineMs = playerEngine.sleepTimerDeadlineMs.value,
            sleepTimerPresetMinutes = playerEngine.sleepTimerPresetMinutes.value,
            activeAdBreak = if (contentKind == PlaybackContentKind.Live && attachedOnInit) initialPlayback.activeAdBreak else null,
            adAudioMode = repo.appSettings.value.adAudioMode,
            chatSettings = repo.chatSettings.value,
            canSendChat = repo.credentials.value != null,
            chatState = if (contentKind == PlaybackContentKind.Live) {
                FfiChatConnectionState.CONNECTING
            } else {
                FfiChatConnectionState.DISCONNECTED
            },
        ),
    )
    val uiState: StateFlow<PlayerScreenUiState> = _uiState.asStateFlow()

    private val sessionMutex = Mutex()
    private val noticeCounter = AtomicLong(0L)
    private var chatSession: FfiChatSession? = null
    private var chatJob: Job? = null
    private var resolveJob: Job? = null
    private var adTickerJob: Job? = null
    private var isAdOverlayVisible: Boolean = true
    private var resolveSeq: Long = 0L
    private var isChatActive: Boolean = false
    private var lastAuthToken: String? = repo.credentials.value?.accessToken

    init {
        playerEngine.setAdAudioMode(repo.appSettings.value.adAudioMode)
        viewModelScope.launch {
            repo.appSettings.collect { settings ->
                playerEngine.setAdAudioMode(settings.adAudioMode)
                _uiState.update { state ->
                    if (state.adAudioMode == settings.adAudioMode) state else state.copy(adAudioMode = settings.adAudioMode)
                }
            }
        }
        viewModelScope.launch {
            playerEngine.state.collect { playback ->
                var hasActiveLiveAd = false
                _uiState.update { state ->
                    val matchesSession = playback.contentKind == contentKind && when (contentKind) {
                        PlaybackContentKind.Live ->
                            playback.activeChannelLogin.equals(channelLogin, ignoreCase = true)
                        PlaybackContentKind.Vod, PlaybackContentKind.Clip ->
                            playback.activeMediaId == mediaId && mediaId.isNotBlank()
                    }
                    val syncedQualities = if (matchesSession && playback.availableQualities.isNotEmpty()) {
                        playback.availableQualities
                    } else {
                        state.qualities
                    }
                    val nextAd = if (contentKind == PlaybackContentKind.Live && matchesSession) {
                        playback.activeAdBreak
                    } else {
                        null
                    }
                    hasActiveLiveAd = nextAd != null
                    val epochNow = playback.adPlaybackEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                    val nextRemaining = nextAd?.remainingMsAt(epochNow) ?: 0L
                    val nextProgress = nextAd?.progressAt(epochNow) ?: 0f
                    val nextDismissed = when {
                        nextAd == null -> false
                        state.activeAdBreak?.id != nextAd.id -> false
                        else -> state.isAdOverlayDismissed
                    }
                    val nextPetCount = when {
                        nextAd == null -> 0
                        state.activeAdBreak?.id != nextAd.id -> 0
                        else -> state.adPetCount
                    }
                    state.copy(
                        playback = playback,
                        qualities = syncedQualities,
                        activeAdBreak = nextAd,
                        adRemainingMs = nextRemaining,
                        adProgress = nextProgress,
                        adAudioMode = playback.adAudioMode,
                        isAdOverlayDismissed = nextDismissed,
                        adPetCount = nextPetCount,
                    )
                }
                syncAdTicker(hasActiveLiveAd)
            }
        }
        viewModelScope.launch {
            playerEngine.sleepTimerDeadlineMs.collect { deadline ->
                _uiState.update { it.copy(sleepTimerDeadlineMs = deadline) }
            }
        }
        viewModelScope.launch {
            playerEngine.sleepTimerPresetMinutes.collect { preset ->
                _uiState.update { it.copy(sleepTimerPresetMinutes = preset) }
            }
        }
        repo.ensureChatSettingsLoaded()
        viewModelScope.launch {
            repo.chatSettings.collect { settings ->
                _uiState.update { it.copy(chatSettings = settings) }
            }
        }
        viewModelScope.launch {
            repo.credentials.collect { creds ->
                val nextToken = creds?.accessToken
                if (nextToken != lastAuthToken) {
                    lastAuthToken = nextToken
                    _uiState.update { it.copy(canSendChat = creds != null, chatError = null) }
                    if (isChatActive) {
                        startChatJob()
                    }
                }
            }
        }
        if (!attachedOnInit) {
            resolveAndPlay()
        }
        if (contentKind == PlaybackContentKind.Live) {
            setChatActive(true)
        } else {
            stopChatJob()
        }
    }

    /**
     * Connects IRC chat only while live chat UI is foregrounded.
     * Always remains disconnected for VOD/Clip playback, background audio, or PiP.
     */
    fun setChatActive(active: Boolean) {
        if (contentKind != PlaybackContentKind.Live) {
            isChatActive = false
            stopChatJob()
            return
        }
        if (isChatActive == active) return
        isChatActive = active
        if (active) {
            startChatJob()
        } else {
            stopChatJob()
        }
    }

    /**
     * Triggered strictly on `offline -> online` recovery.
     * Never interrupts a healthy playing stream; only retries if the player is in an error state,
     * and reconnects IRC chat when Expanded (Live mode only) if disconnected.
     */
    fun onNetworkRestored(isChatVisible: Boolean) {
        val state = _uiState.value
        val hasPlaybackError = (state.resolveError != null && !state.isSubscriberOnlyError) ||
            state.playback.errorMessage != null
        val isHealthyPlaying = state.playback.isPlaying && state.playback.errorMessage == null
        if (hasPlaybackError && !isHealthyPlaying && !state.isResolvingStream) {
            resolveAndPlay()
        }
        if (contentKind == PlaybackContentKind.Live &&
            isChatVisible &&
            isChatActive &&
            state.chatState != FfiChatConnectionState.CONNECTED &&
            state.chatState != FfiChatConnectionState.CONNECTING
        ) {
            startChatJob()
        }
    }

    private fun stopChatJob() {
        chatJob?.cancel()
        chatJob = null
    }

    fun resolveAndPlay() {
        resolveJob?.cancel()
        val seq = ++resolveSeq
        resolveJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isResolvingStream = true,
                    resolveError = null,
                    isSubscriberOnlyError = false,
                )
            }
            when (contentKind) {
                PlaybackContentKind.Live -> resolveLive(seq)
                PlaybackContentKind.Vod -> resolveVod(seq)
                PlaybackContentKind.Clip -> resolveClip(seq)
            }
        }
    }

    private suspend fun resolveLive(seq: Long) {
        suspendRunCatching { repo.resolveStream(channelLogin) }
            .fold(
                onSuccess = { resolved ->
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    val options = buildList {
                        add(
                            QualityOption(
                                id = PlayerPlaybackState.AUTO_QUALITY_ID,
                                label = "Auto",
                                url = resolved.masterPlaylistUrl,
                            ),
                        )
                        resolved.variants.forEachIndexed { idx, variant ->
                            add(
                                QualityOption(
                                    id = "v-$idx-${variant.name}",
                                    label = formatQualityLabel(variant.name, variant.isAudioOnly),
                                    url = variant.url,
                                    isAudioOnly = variant.isAudioOnly,
                                    height = variant.height.toInt(),
                                ),
                            )
                        }
                    }
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    val initialQuality = pickPreferredQuality(options)
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            resolveError = null,
                            isSubscriberOnlyError = false,
                            qualities = options,
                        )
                    }
                    playerEngine.loadStream(
                        channelLogin = channelLogin,
                        title = _uiState.value.title,
                        masterPlaylistUrl = resolved.masterPlaylistUrl,
                        initialQuality = initialQuality,
                        availableQualities = options,
                        displayName = _uiState.value.displayName,
                        broadcasterId = broadcasterId,
                        viewerCount = _uiState.value.viewerCount,
                        startedAt = _uiState.value.startedAt,
                    )
                },
                onFailure = { err ->
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            resolveError = err.toUserFriendlyMessage(),
                            isSubscriberOnlyError = false,
                        )
                    }
                },
            )
    }

    private suspend fun resolveVod(seq: Long) {
        suspendRunCatching { repo.resolveVodStream(mediaId) }
            .fold(
                onSuccess = { resolved ->
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    val options = buildList {
                        add(
                            QualityOption(
                                id = PlayerPlaybackState.AUTO_QUALITY_ID,
                                label = "Auto",
                                url = resolved.masterPlaylistUrl,
                            ),
                        )
                        resolved.variants.forEachIndexed { idx, variant ->
                            add(
                                QualityOption(
                                    id = "vod-$idx-${variant.name}",
                                    label = formatQualityLabel(variant.name, variant.isAudioOnly),
                                    url = variant.url,
                                    isAudioOnly = variant.isAudioOnly,
                                    height = variant.height.toInt(),
                                ),
                            )
                        }
                    }
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    val initialQuality = pickPreferredQuality(options)
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            resolveError = null,
                            isSubscriberOnlyError = false,
                            qualities = options,
                        )
                    }
                    playerEngine.loadVod(
                        videoId = mediaId,
                        channelLogin = channelLogin,
                        title = _uiState.value.title,
                        masterPlaylistUrl = resolved.masterPlaylistUrl,
                        initialQuality = initialQuality,
                        availableQualities = options,
                        displayName = _uiState.value.displayName,
                        broadcasterId = broadcasterId,
                        durationHintMs = durationSeconds.coerceAtLeast(0L) * 1_000L,
                    )
                },
                onFailure = { err ->
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            resolveError = err.toUserFriendlyMessage(),
                            isSubscriberOnlyError = err is FfiException.SubscriberOnly,
                        )
                    }
                },
            )
    }

    private suspend fun resolveClip(seq: Long) {
        suspendRunCatching { repo.resolveClipStream(mediaId) }
            .fold(
                onSuccess = { resolved ->
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    val options = resolved.qualities.mapIndexed { idx, q ->
                        val height = q.quality.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                        val fps = q.frameRate.toInt()
                        val label = when {
                            height > 0 && fps >= 50 -> "${height}p$fps"
                            height > 0 -> "${height}p"
                            else -> q.quality.ifBlank { "Source" }
                        }
                        QualityOption(
                            id = "clip-$idx-${q.quality}",
                            label = label,
                            url = q.url,
                            isAudioOnly = false,
                            height = height,
                        )
                    }
                    val initialQuality = pickPreferredQuality(options) ?: options.firstOrNull()
                    if (initialQuality == null) {
                        _uiState.update {
                            it.copy(
                                isResolvingStream = false,
                                resolveError = "Something went wrong. Please try again.",
                            )
                        }
                        return@fold
                    }
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            resolveError = null,
                            isSubscriberOnlyError = false,
                            qualities = options,
                        )
                    }
                    playerEngine.loadClip(
                        slug = mediaId,
                        channelLogin = channelLogin,
                        title = _uiState.value.title,
                        initialQuality = initialQuality,
                        availableQualities = options,
                        displayName = _uiState.value.displayName,
                        broadcasterId = broadcasterId,
                        durationHintMs = durationSeconds.coerceAtLeast(0L) * 1_000L,
                    )
                },
                onFailure = { err ->
                    if (!viewModelScope.isActive || resolveSeq != seq) return@fold
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            resolveError = err.toUserFriendlyMessage(),
                            isSubscriberOnlyError = err is FfiException.SubscriberOnly,
                        )
                    }
                },
            )
    }

    private fun pickPreferredQuality(options: List<QualityOption>): QualityOption? {
        val appSettings = repo.appSettings.value
        val preferredQuality = if (repo.isOnCellularNetwork()) {
            appSettings.defaultCellularQuality
        } else {
            appSettings.defaultWifiQuality
        }
        return selectDefaultQuality(options, preferredQuality) ?: options.firstOrNull()
    }

    private fun startChatJob() {
        val previousJob = chatJob
        previousJob?.cancel()
        chatJob = viewModelScope.launch(Dispatchers.Default) {
            previousJob?.join()
            ensureActive()

            var localSession: FfiChatSession? = null
            try {
                // Join inside NonCancellable so if cancellation lands mid-flight,
                // we still capture and deterministically close the returned FFI handle.
                val joined = suspendRunCatching {
                    withContext(NonCancellable + Dispatchers.IO) {
                        repo.joinChat(channelLogin, broadcasterId.ifBlank { null })
                    }
                }.getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            chatState = FfiChatConnectionState.DISCONNECTED,
                            chatError = err.toUserFriendlyMessage(),
                        )
                    }
                    return@launch
                }
                localSession = joined
                ensureActive()

                sessionMutex.withLock {
                    chatSession = joined
                }
                _uiState.update {
                    it.copy(
                        canSendChat = joined.canSend(),
                        chatError = null,
                    )
                }

                // Preserve existing chat history across PiP, lifecycle, and auth reconnects.
                var rolling = _uiState.value.messages
                while (isActive) {
                    val batch = suspendRunCatching {
                        withContext(Dispatchers.IO) {
                            joined.nextBatch(75u, 40u)
                        }
                    }.getOrElse { break }
                    if (batch.isEmpty()) continue

                    var nextState = _uiState.value.chatState
                    var nextRoomState = _uiState.value.roomState
                    val ops = ArrayList<ChatMergeOp>(batch.size)

                    for (event in batch) {
                        when (event) {
                            is FfiChatEvent.StateChanged -> {
                                nextState = event.state
                                if (event.state == FfiChatConnectionState.DISCONNECTED) {
                                    nextRoomState = ChatRoomStateUi()
                                }
                            }
                            is FfiChatEvent.RoomStateChanged -> {
                                nextRoomState = ChatRoomStateUi(
                                    slowModeSecs = event.roomState.slowModeSecs.toInt(),
                                    followersOnlyMins = event.roomState.followersOnlyMins?.toInt(),
                                    subsOnly = event.roomState.subsOnly,
                                    emoteOnly = event.roomState.emoteOnly,
                                )
                            }
                            is FfiChatEvent.Notice -> {
                                val seq = noticeCounter.incrementAndGet()
                                ops.add(
                                    ChatMergeOp.Append(
                                        ChatMessageUi(
                                            id = "notice-$seq",
                                            displayName = "",
                                            colorHex = null,
                                            badges = emptyList(),
                                            segments = listOf(ChatSegmentUi.Text(event.text)),
                                            isAction = false,
                                            isSystem = true,
                                            timestampMs = System.currentTimeMillis(),
                                        ),
                                    ),
                                )
                            }
                            is FfiChatEvent.HistoryRefresh -> {
                                ops.add(ChatMergeOp.Refresh(event.messages.map(::toUi)))
                            }
                            is FfiChatEvent.Message -> {
                                ops.add(ChatMergeOp.Append(toUi(event.message)))
                            }
                        }
                    }

                    val messagesChanged = ops.isNotEmpty()
                    if (messagesChanged) {
                        rolling = mergeChatBuffer(rolling, ops, MAX_CHAT_MESSAGES)
                    }

                    _uiState.update { state ->
                        state.copy(
                            chatState = nextState,
                            roomState = nextRoomState,
                            messages = if (messagesChanged) rolling else state.messages,
                        )
                    }
                }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    val toClose = sessionMutex.withLock {
                        val active = localSession ?: chatSession
                        if (chatSession === active) {
                            chatSession = null
                        }
                        active
                    }
                    if (toClose != null) {
                        try {
                            toClose.disconnect()
                        } catch (_: Throwable) {
                            // Best-effort shutdown.
                        }
                        try {
                            toClose.close()
                        } catch (_: Throwable) {
                            // Already destroyed.
                        }
                    }
                }
            }
        }
    }

    fun selectQuality(option: QualityOption) {
        playerEngine.selectQuality(option)
    }

    fun reloadLiveEdge(): Boolean = playerEngine.reloadLiveEdge()

    fun seekTo(positionMs: Long) = playerEngine.seekTo(positionMs)

    fun seekBy(deltaMs: Long) = playerEngine.seekBy(deltaMs)

    fun setPlaybackSpeed(speed: Float) = playerEngine.setPlaybackSpeed(speed)

    fun replay() = playerEngine.replay()

    fun refreshPositionSnapshot() = playerEngine.refreshPositionSnapshot()

    fun togglePlayPause() = playerEngine.togglePlayPause()

    fun toggleMute() = playerEngine.toggleMute()

    fun setSleepTimerMinutes(minutes: Int?) {
        playerEngine.setSleepTimerMinutes(minutes)
    }

    fun setAdOverlayExpanded(expanded: Boolean) {
        if (isAdOverlayVisible == expanded) return
        isAdOverlayVisible = expanded
        syncAdTicker(_uiState.value.activeAdBreak != null && contentKind == PlaybackContentKind.Live)
    }

    fun cycleAdAudioMode() {
        val next = _uiState.value.adAudioMode.next()
        playerEngine.setAdAudioMode(next)
        _uiState.update { it.copy(adAudioMode = next) }
        viewModelScope.launch {
            suspendRunCatching { repo.setAdAudioMode(next) }
        }
    }

    fun dismissAdOverlay() {
        if (_uiState.value.activeAdBreak == null) return
        _uiState.update { it.copy(isAdOverlayDismissed = true) }
    }

    fun incrementAdPetCount() {
        if (_uiState.value.activeAdBreak == null) return
        _uiState.update { it.copy(adPetCount = it.adPetCount + 1) }
    }

    private fun syncAdTicker(hasActiveLiveAd: Boolean) {
        val shouldTick = contentKind == PlaybackContentKind.Live && hasActiveLiveAd && isAdOverlayVisible
        if (!shouldTick) {
            adTickerJob?.cancel()
            adTickerJob = null
            return
        }
        if (adTickerJob?.isActive == true) return
        adTickerJob = viewModelScope.launch {
            while (isActive) {
                playerEngine.refreshActiveAdState()
                val currentAd = _uiState.value.activeAdBreak
                if (currentAd == null) break
                val epochNow = playerEngine.state.value.adPlaybackEpochMs.takeIf { it > 0L }
                    ?: System.currentTimeMillis()
                val rem = currentAd.remainingMsAt(epochNow)
                val prog = currentAd.progressAt(epochNow)
                _uiState.update { state ->
                    if (state.adRemainingMs == rem && kotlin.math.abs(state.adProgress - prog) < 0.002f) {
                        state
                    } else {
                        state.copy(adRemainingMs = rem, adProgress = prog)
                    }
                }
                delay(500L)
            }
            adTickerJob = null
        }
    }

    fun toggleSideChat() {
        _uiState.update { it.copy(showSideChatInLandscape = !it.showSideChatInLandscape) }
    }

    fun setChatFontSize(preset: ChatFontSizePreset) {
        viewModelScope.launch {
            suspendRunCatching { repo.setChatFontSize(preset) }
        }
    }

    fun setChatShowTimestamps(show: Boolean) {
        viewModelScope.launch {
            suspendRunCatching { repo.setChatShowTimestamps(show) }
        }
    }

    fun setChatAnimateEmotes(animate: Boolean) {
        viewModelScope.launch {
            suspendRunCatching { repo.setChatAnimateEmotes(animate) }
        }
    }

    fun onComposerTextChange(text: String) {
        _uiState.update { it.copy(composerText = text, chatError = null) }
    }

    fun sendChatMessage() {
        val text = _uiState.value.composerText.trim()
        if (text.isEmpty()) return

        _uiState.update { it.copy(composerText = "") }
        viewModelScope.launch(Dispatchers.IO) {
            suspendRunCatching {
                sessionMutex.withLock {
                    val session = chatSession ?: throw IllegalStateException("Chat is reconnecting")
                    session.sendMessage(text)
                }
            }.onFailure { err ->
                _uiState.update { it.copy(chatError = err.toUserFriendlyMessage()) }
            }
        }
    }

    override fun onCleared() {
        adTickerJob?.cancel()
        adTickerJob = null
        resolveJob?.cancel()
        resolveJob = null
        isChatActive = false
        stopChatJob()
        super.onCleared()
    }

    private fun toUi(m: FfiChatMessage): ChatMessageUi = ChatMessageUi(
        id = m.id,
        displayName = m.displayName,
        colorHex = m.colorHex,
        badges = m.badges.map { it.setId },
        segments = m.segments.map { seg ->
            when (seg) {
                is FfiChatSegment.Text -> ChatSegmentUi.Text(seg.text)
                is FfiChatSegment.Emote -> ChatSegmentUi.Emote(
                    code = seg.code,
                    url = seg.url,
                    isAnimated = seg.isAnimated,
                    staticUrl = seg.staticUrl,
                    aspectRatio = seg.aspectRatio.coerceIn(0.75f, 3.5f),
                )
            }
        },
        isAction = m.isAction,
        isSystem = m.isSystem,
        timestampMs = m.timestampMs.toLong(),
    )

    class Factory(
        private val repo: NitroRepository,
        private val playerEngine: VideoPlayerEngine,
        private val channelLogin: String,
        private val displayName: String,
        private val broadcasterId: String,
        private val title: String,
        private val viewerCount: Long,
        private val startedAt: String = "",
        private val contentKind: PlaybackContentKind = PlaybackContentKind.Live,
        private val mediaId: String = "",
        private val durationSeconds: Long = 0L,
        private val gameName: String = "",
        private val createdAt: String = "",
        private val curatorName: String = "",
        private val externalUrl: String = "",
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PlayerViewModel(
                repo = repo,
                playerEngine = playerEngine,
                channelLogin = channelLogin,
                displayName = displayName,
                broadcasterId = broadcasterId,
                title = title,
                viewerCount = viewerCount,
                startedAt = startedAt,
                contentKind = contentKind,
                mediaId = mediaId,
                durationSeconds = durationSeconds,
                gameName = gameName,
                createdAt = createdAt,
                curatorName = curatorName,
                externalUrl = externalUrl,
            ) as T
        }
    }

    companion object {
        private const val MAX_CHAT_MESSAGES = 400
    }
}

internal fun parseStartedAtEpochMs(startedAt: String?): Long? {
    val trimmed = startedAt?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    runCatching { Instant.parse(trimmed).toEpochMilli() }.getOrNull()?.let { return it }
    runCatching { OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }.getOrNull()?.let { return it }
    val numeric = trimmed.toLongOrNull() ?: return null
    if (numeric <= 0L) return null
    return if (numeric >= 100_000_000_000L) numeric else numeric * 1_000L
}

internal fun formatLiveUptime(
    startedAtEpochMs: Long?,
    nowEpochMs: Long = System.currentTimeMillis(),
): String? {
    if (startedAtEpochMs == null) return null
    val elapsedMs = nowEpochMs - startedAtEpochMs
    if (elapsedMs < 0L) return null
    val totalSecs = elapsedMs / 1_000L
    val hours = totalSecs / 3_600L
    val mins = (totalSecs % 3_600L) / 60L
    val secs = totalSecs % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

internal fun formatRoomStateSummary(state: ChatRoomStateUi): String? {
    val parts = buildList {
        if (state.slowModeSecs > 0) {
            add("Slow ${state.slowModeSecs}s")
        }
        state.followersOnlyMins?.let { mins ->
            add(if (mins > 0) "Followers-only (${mins}m)" else "Followers-only")
        }
        if (state.subsOnly) {
            add("Sub-only")
        }
        if (state.emoteOnly) {
            add("Emote-only")
        }
    }
    return if (parts.isEmpty()) null else parts.joinToString(" · ")
}

fun formatQualityLabel(rawName: String, isAudioOnly: Boolean): String {
    val trimmed = rawName.trim()
    if (isAudioOnly || trimmed.equals("audio_only", ignoreCase = true)) {
        return "Audio only"
    }
    return trimmed
        .replace("(source)", "(Source)", ignoreCase = true)
        .replace('_', ' ')
}

internal fun canAttachToEngine(
    playback: PlayerPlaybackState,
    channelLogin: String,
    contentKind: PlaybackContentKind = PlaybackContentKind.Live,
    mediaId: String = "",
): Boolean {
    if (!playback.hasActiveMedia ||
        playback.contentKind != contentKind ||
        playback.availableQualities.isEmpty() ||
        playback.errorMessage != null
    ) {
        return false
    }
    return when (contentKind) {
        PlaybackContentKind.Live -> playback.activeChannelLogin.equals(channelLogin, ignoreCase = true)
        PlaybackContentKind.Vod, PlaybackContentKind.Clip ->
            mediaId.isNotBlank() && playback.activeMediaId == mediaId
    }
}

internal sealed interface ChatMergeOp {
    data class Append(val message: ChatMessageUi) : ChatMergeOp
    data class Refresh(val messages: List<ChatMessageUi>) : ChatMergeOp
}

internal fun mergeChatBuffer(
    current: List<ChatMessageUi>,
    ops: List<ChatMergeOp>,
    maxMessages: Int = 400,
): List<ChatMessageUi> {
    if (maxMessages <= 0) return emptyList()
    val ordered = LinkedHashMap<String, ChatMessageUi>(maxMessages)
    for (msg in current) {
        ordered[msg.id] = msg
    }

    for (op in ops) {
        when (op) {
            is ChatMergeOp.Refresh -> {
                // Update existing messages in place (preserving chronological position and
                // pre-reconnect history) and append any newly refreshed items.
                for (msg in op.messages) {
                    ordered[msg.id] = msg
                }
                while (ordered.size > maxMessages && ordered.isNotEmpty()) {
                    ordered.remove(ordered.keys.first())
                }
            }
            is ChatMergeOp.Append -> {
                if (!ordered.containsKey(op.message.id)) {
                    while (ordered.size >= maxMessages && ordered.isNotEmpty()) {
                        ordered.remove(ordered.keys.first())
                    }
                    ordered[op.message.id] = op.message
                }
            }
        }
    }

    while (ordered.size > maxMessages && ordered.isNotEmpty()) {
        ordered.remove(ordered.keys.first())
    }
    return ordered.values.toList()
}
