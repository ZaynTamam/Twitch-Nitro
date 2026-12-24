package com.twitchnitro.app.ui.screens

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.player.PlayerPlaybackState
import com.twitchnitro.app.player.QualityOption
import com.twitchnitro.app.player.VideoPlayerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
    data class Emote(val code: String, val url: String, val isAnimated: Boolean) : ChatSegmentUi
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
)

@Immutable
data class PlayerScreenUiState(
    val channelLogin: String = "",
    val displayName: String = "",
    val title: String = "",
    val viewerCount: Long = 0L,
    val isResolvingStream: Boolean = true,
    val resolveError: String? = null,
    val qualities: List<QualityOption> = emptyList(),
    val playback: PlayerPlaybackState = PlayerPlaybackState(),
    val chatState: FfiChatConnectionState = FfiChatConnectionState.CONNECTING,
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
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PlayerScreenUiState(
            channelLogin = channelLogin,
            displayName = displayName.ifBlank { channelLogin },
            title = title,
            viewerCount = viewerCount,
            canSendChat = repo.credentials.value != null,
        ),
    )
    val uiState: StateFlow<PlayerScreenUiState> = _uiState.asStateFlow()

    private var chatSession: FfiChatSession? = null
    private var chatJob: Job? = null
    private var isChatActive: Boolean = false

    init {
        viewModelScope.launch {
            playerEngine.state.collect { playback ->
                _uiState.update { it.copy(playback = playback) }
            }
        }
        resolveAndPlay()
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
            connectChat()
        } else {
            disconnectChatInternal()
        }
    }

    private fun disconnectChatInternal() {
        chatJob?.cancel()
        chatJob = null
        val session = chatSession
        chatSession = null
        if (session != null) {
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                try {
                    session.disconnect()
                } catch (_: Throwable) {
                    // Best-effort shutdown.
                } finally {
                    try {
                        session.close()
                    } catch (_: Throwable) {
                        // Already destroyed.
                    }
                }
            }
        }
    }

    fun resolveAndPlay() {
        viewModelScope.launch {
            _uiState.update { it.copy(isResolvingStream = true, resolveError = null) }
            runCatching { repo.resolveStream(channelLogin) }
                .fold(
                    onSuccess = { resolved ->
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
                                    ),
                                )
                            }
                        }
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
                            initialQuality = options.firstOrNull(),
                        )
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isResolvingStream = false,
                                resolveError = err.message ?: "Stream unavailable",
                            )
                        }
                    },
                )
        }
    }

    private fun connectChat() {
        chatJob?.cancel()
        chatJob = viewModelScope.launch(Dispatchers.Default) {
            val session = runCatching {
                repo.joinChat(channelLogin, broadcasterId.ifBlank { null })
            }.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        chatState = FfiChatConnectionState.DISCONNECTED,
                        chatError = err.message ?: "Chat unavailable",
                    )
                }
                return@launch
            }
            chatSession = session
            _uiState.update { it.copy(canSendChat = session.canSend()) }

            var rolling = emptyList<ChatMessageUi>()
            var noticeSeq = 0L
            while (isActive) {
                val batch = runCatching { session.nextBatch(75u, 40u) }.getOrNull() ?: break
                if (batch.isEmpty()) continue

                var nextState = _uiState.value.chatState
                val ops = ArrayList<ChatMergeOp>(batch.size)

                for (event in batch) {
                    when (event) {
                        is FfiChatEvent.StateChanged -> nextState = event.state
                        is FfiChatEvent.Notice -> {
                            noticeSeq += 1L
                            ops.add(
                                ChatMergeOp.Append(
                                    ChatMessageUi(
                                        id = "notice-$noticeSeq",
                                        displayName = "",
                                        colorHex = null,
                                        badges = emptyList(),
                                        segments = listOf(ChatSegmentUi.Text(event.text)),
                                        isAction = false,
                                        isSystem = true,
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
                        messages = if (messagesChanged) rolling else state.messages,
                    )
                }
            }
        }
    }

    fun selectQuality(option: QualityOption) {
        playerEngine.selectQuality(option)
    }

    fun togglePlayPause() = playerEngine.togglePlayPause()

    fun toggleMute() = playerEngine.toggleMute()

    fun toggleSideChat() {
        _uiState.update { it.copy(showSideChatInLandscape = !it.showSideChatInLandscape) }
    }

    fun onComposerTextChange(text: String) {
        _uiState.update { it.copy(composerText = text, chatError = null) }
    }

    fun sendChatMessage() {
        val text = _uiState.value.composerText.trim()
        val session = chatSession ?: return
        if (text.isEmpty()) return

        _uiState.update { it.copy(composerText = "") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { session.sendMessage(text) }
                .onFailure { err ->
                    _uiState.update { it.copy(chatError = err.message ?: "Failed to send message") }
                }
        }
    }

    override fun onCleared() {
        isChatActive = false
        disconnectChatInternal()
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
                is FfiChatSegment.Emote -> ChatSegmentUi.Emote(seg.code, seg.url, seg.isAnimated)
            }
        },
        isAction = m.isAction,
        isSystem = m.isSystem,
    )

    class Factory(
        private val repo: NitroRepository,
        private val playerEngine: VideoPlayerEngine,
        private val channelLogin: String,
        private val displayName: String,
        private val broadcasterId: String,
        private val title: String,
        private val viewerCount: Long,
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
            ) as T
        }
    }

    companion object {
        private const val MAX_CHAT_MESSAGES = 400
    }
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
    var ordered = LinkedHashMap<String, ChatMessageUi>(maxMessages)
    for (msg in current) {
        ordered[msg.id] = msg
    }

    for (op in ops) {
        when (op) {
            is ChatMergeOp.Refresh -> {
                val next = LinkedHashMap<String, ChatMessageUi>(maxMessages)
                val refreshedIds = HashSet<String>(op.messages.size)
                for (msg in op.messages) {
                    next[msg.id] = msg
                    refreshedIds.add(msg.id)
                }
                if (ordered.isNotEmpty() && refreshedIds.isNotEmpty()) {
                    val existingList = ordered.values.toList()
                    val lastOverlapIdx = existingList.indexOfLast { it.id in refreshedIds }
                    if (lastOverlapIdx >= 0 && lastOverlapIdx < existingList.lastIndex) {
                        for (i in (lastOverlapIdx + 1)..existingList.lastIndex) {
                            val tailMsg = existingList[i]
                            if (!next.containsKey(tailMsg.id)) {
                                next[tailMsg.id] = tailMsg
                            }
                        }
                    }
                }
                while (next.size > maxMessages && next.isNotEmpty()) {
                    next.remove(next.keys.first())
                }
                ordered = next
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
