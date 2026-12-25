package com.twitchnitro.app.ui.screens

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twitchnitro.app.data.ChatFontSizePreset
import com.twitchnitro.app.data.ChatSettings
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.suspendRunCatching
import com.twitchnitro.app.data.toUserFriendlyMessage
import com.twitchnitro.app.player.PlayerPlaybackState
import com.twitchnitro.app.player.QualityOption
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.player.selectDefaultQuality
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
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
    val channelLogin: String = "",
    val displayName: String = "",
    val title: String = "",
    val viewerCount: Long = 0L,
    val startedAt: String = "",
    val isResolvingStream: Boolean = true,
    val resolveError: String? = null,
    val qualities: List<QualityOption> = emptyList(),
    val playback: PlayerPlaybackState = PlayerPlaybackState(),
    val sleepTimerDeadlineMs: Long? = null,
    val sleepTimerPresetMinutes: Int? = null,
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
) : ViewModel() {

    private val initialPlayback = playerEngine.state.value
    private val attachedOnInit = canAttachToEngine(initialPlayback, channelLogin)

    private val _uiState = MutableStateFlow(
        PlayerScreenUiState(
            channelLogin = channelLogin,
            displayName = displayName.ifBlank { channelLogin },
            title = title,
            viewerCount = viewerCount,
            startedAt = startedAt.ifBlank { if (attachedOnInit) initialPlayback.activeStartedAt else "" },
            isResolvingStream = !attachedOnInit,
            qualities = if (attachedOnInit) initialPlayback.availableQualities else emptyList(),
            playback = initialPlayback,
            sleepTimerDeadlineMs = playerEngine.sleepTimerDeadlineMs.value,
            sleepTimerPresetMinutes = playerEngine.sleepTimerPresetMinutes.value,
            chatSettings = repo.chatSettings.value,
            canSendChat = repo.credentials.value != null,
        ),
    )
    val uiState: StateFlow<PlayerScreenUiState> = _uiState.asStateFlow()

    private val sessionMutex = Mutex()
    private val noticeCounter = AtomicLong(0L)
    private var chatSession: FfiChatSession? = null
    private var chatJob: Job? = null
    private var resolveJob: Job? = null
    private var isChatActive: Boolean = false
    private var lastAuthToken: String? = repo.credentials.value?.accessToken

    init {
        viewModelScope.launch {
            playerEngine.state.collect { playback ->
                _uiState.update { state ->
                    val syncedQualities = if (
                        playback.activeChannelLogin.equals(channelLogin, ignoreCase = true) &&
                        playback.availableQualities.isNotEmpty()
                    ) {
                        playback.availableQualities
                    } else {
                        state.qualities
                    }
                    state.copy(
                        playback = playback,
                        qualities = syncedQualities,
                    )
                }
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
        setChatActive(true)
    }

    /**
     * Connects IRC chat only while chat UI is foregrounded.
     * Pauses & disconnects IRC cleanly during background audio or PiP to save battery/radio.
     */
    fun setChatActive(active: Boolean) {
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
     * and reconnects IRC chat when Expanded if disconnected.
     */
    fun onNetworkRestored(isChatVisible: Boolean) {
        val state = _uiState.value
        val hasPlaybackError = state.resolveError != null || state.playback.errorMessage != null
        val isHealthyPlaying = state.playback.isPlaying && state.playback.errorMessage == null
        if (hasPlaybackError && !isHealthyPlaying && !state.isResolvingStream) {
            resolveAndPlay()
        }
        if (isChatVisible &&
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
        var currentJob: Job? = null
        currentJob = viewModelScope.launch {
            _uiState.update { it.copy(isResolvingStream = true, resolveError = null) }
            suspendRunCatching { repo.resolveStream(channelLogin) }
                .fold(
                    onSuccess = { resolved ->
                        if (!isActive || resolveJob !== currentJob) return@fold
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
                        if (!isActive || resolveJob !== currentJob) return@fold
                        val appSettings = repo.appSettings.value
                        val preferredQuality = if (repo.isOnCellularNetwork()) {
                            appSettings.defaultCellularQuality
                        } else {
                            appSettings.defaultWifiQuality
                        }
                        val initialQuality = selectDefaultQuality(options, preferredQuality)
                            ?: options.firstOrNull()
                        _uiState.update {
                            it.copy(
                                isResolvingStream = false,
                                resolveError = null,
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
                        if (!isActive || resolveJob !== currentJob) return@fold
                        _uiState.update {
                            it.copy(
                                isResolvingStream = false,
                                resolveError = err.toUserFriendlyMessage(),
                            )
                        }
                    },
                )
        }
        resolveJob = currentJob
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

    fun togglePlayPause() = playerEngine.togglePlayPause()

    fun toggleMute() = playerEngine.toggleMute()

    fun setSleepTimerMinutes(minutes: Int?) {
        playerEngine.setSleepTimerMinutes(minutes)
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
): Boolean {
    return playback.hasActiveMedia &&
        playback.activeChannelLogin.equals(channelLogin, ignoreCase = true) &&
        playback.availableQualities.isNotEmpty() &&
        playback.errorMessage == null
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
