package com.twitchnitro.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.decode.BitmapFactoryDecoder
import coil3.request.ImageRequest
import com.twitchnitro.app.data.ChatFontSizePreset
import com.twitchnitro.app.data.ChatSettings
import com.twitchnitro.app.ui.screens.ChatMessageUi
import com.twitchnitro.app.ui.screens.ChatRoomStateUi
import com.twitchnitro.app.ui.screens.ChatSegmentUi
import com.twitchnitro.app.ui.screens.formatRoomStateSummary
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import uniffi.twitch_ffi.FfiChatConnectionState

private val CHAT_TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun formatChatTimestamp(
    timestampMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (timestampMs <= 0L) return ""
    return Instant.ofEpochMilli(timestampMs).atZone(zoneId).format(CHAT_TIMESTAMP_FORMATTER)
}

@Composable
fun ChatPanel(
    messages: List<ChatMessageUi>,
    connectionState: FfiChatConnectionState,
    roomState: ChatRoomStateUi = ChatRoomStateUi(),
    chatSettings: ChatSettings = ChatSettings(),
    canSend: Boolean,
    composerText: String,
    chatError: String?,
    onComposerTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onOpenLogin: () -> Unit,
    onSelectFontSize: (ChatFontSizePreset) -> Unit = {},
    onToggleTimestamps: (Boolean) -> Unit = {},
    onToggleAnimateEmotes: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isAutoScrollEnabled by remember { mutableStateOf(true) }
    var showChatSettingsSheet by remember { mutableStateOf(false) }

    val isAtBottom by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }

    // Re-enable auto-scroll only once user settles back at the newest message (index 0, offset 0).
    LaunchedEffect(isAtBottom, listState.isScrollInProgress) {
        if (!isAutoScrollEnabled && isAtBottom && !listState.isScrollInProgress) {
            isAutoScrollEnabled = true
        }
    }

    // With reverseLayout = true and stable key = { id }, new messages prepend at index 0
    // and shift firstVisibleItemIndex upward. Snap instantly to index 0 while auto-scroll is active.
    val latestMessageId = messages.lastOrNull()?.id
    LaunchedEffect(latestMessageId, messages.size, isAutoScrollEnabled) {
        if (isAutoScrollEnabled && messages.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    val nestedScrollConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // In reverseLayout = true, dragging finger downward (available.y > 0) scrolls
                // toward older history (away from newest message at index 0).
                if (source == NestedScrollSource.UserInput && available.y > 0f && listState.canScrollForward) {
                    isAutoScrollEnabled = false
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput && consumed.y > 0f) {
                    isAutoScrollEnabled = false
                }
                return Offset.Zero
            }
        }
    }

    Column(
        modifier = modifier
            .background(NitroColors.Background)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        if (connectionState != FfiChatConnectionState.CONNECTED) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.Surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when (connectionState) {
                        FfiChatConnectionState.CONNECTING -> "Connecting to chat"
                        FfiChatConnectionState.RECONNECTING -> "Reconnecting to chat"
                        FfiChatConnectionState.DISCONNECTED -> "Chat disconnected"
                        FfiChatConnectionState.CONNECTED -> ""
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = NitroColors.TextMuted,
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(nestedScrollConnection),
        ) {
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
            ) {
                items(
                    count = messages.size,
                    key = { revIdx -> messages[messages.lastIndex - revIdx].id },
                ) { revIdx ->
                    val msg = messages[messages.lastIndex - revIdx]
                    ChatMessageRow(message = msg, settings = chatSettings)
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !isAutoScrollEnabled && messages.isNotEmpty(),
                enter = fadeIn(tween(NitroMotion.HudEnterMs, easing = NitroMotion.EaseOut)),
                exit = fadeOut(tween(NitroMotion.HudExitMs, easing = NitroMotion.EaseOut)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(NitroColors.InputSurface)
                        .border(0.5.dp, NitroColors.HairlineStrong, RoundedCornerShape(16.dp))
                        .clickable {
                            isAutoScrollEnabled = true
                            scope.launch {
                                listState.scrollToItem(0)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = NitroColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Latest messages",
                        style = MaterialTheme.typography.labelMedium,
                        color = NitroColors.TextPrimary,
                    )
                }
            }
        }

        if (chatError != null) {
            Text(
                text = chatError,
                style = MaterialTheme.typography.labelMedium,
                color = NitroColors.ErrorText,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        val roomStateSummary = remember(roomState) { formatRoomStateSummary(roomState) }
        if (roomStateSummary != null) {
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.Surface)
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = roomStateSummary,
                    color = NitroColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)

        if (canSend) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.Background)
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(NitroColors.InputSurface)
                        .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (composerText.isEmpty()) {
                            Text(
                                text = "Send a message",
                                color = NitroColors.TextSecondary,
                                fontSize = 14.5.sp,
                            )
                        }
                        BasicTextField(
                            value = composerText,
                            onValueChange = onComposerTextChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = NitroColors.TextPrimary,
                                fontSize = 14.5.sp,
                            ),
                            cursorBrush = SolidColor(NitroColors.TwitchPurpleActive),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { onSend() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IconButton(
                        onClick = onSend,
                        enabled = composerText.isNotBlank(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send chat message",
                            tint = if (composerText.isNotBlank()) {
                                NitroColors.TwitchPurpleActive
                            } else {
                                NitroColors.TextMuted
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                IconButton(onClick = { showChatSettingsSheet = true }) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Chat settings",
                        tint = NitroColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.Background)
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(NitroColors.InputSurface)
                        .clickable(onClick = onOpenLogin)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Sign in to chat",
                        color = NitroColors.TextSecondary,
                        fontSize = 14.sp,
                    )
                    Text(
                        text = "Sign in",
                        color = NitroColors.TwitchPurpleActive,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                IconButton(onClick = { showChatSettingsSheet = true }) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Chat settings",
                        tint = NitroColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }

    if (showChatSettingsSheet) {
        ChatSettingsBottomSheet(
            settings = chatSettings,
            onSelectFontSize = onSelectFontSize,
            onToggleTimestamps = onToggleTimestamps,
            onToggleAnimateEmotes = onToggleAnimateEmotes,
            onDismiss = { showChatSettingsSheet = false },
        )
    }
}

@Composable
private fun ChatMessageRow(
    message: ChatMessageUi,
    settings: ChatSettings,
) {
    val context = LocalContext.current
    val nameColor = remember(message.colorHex, message.displayName) {
        parseUserColor(message.colorHex, message.displayName)
    }
    val fontSizeSp = settings.fontSizePreset.fontSizeSp
    val lineHeightSp = settings.fontSizePreset.lineHeightSp
    val emoteHeightSp = fontSizeSp * 1.45f
    val showTimestamps = settings.showTimestamps
    val animateEmotes = settings.animateEmotes

    val (annotated, inlineContent) = remember(
        message.id,
        message.segments,
        message.timestampMs,
        fontSizeSp,
        showTimestamps,
        animateEmotes,
    ) {
        val inlineMap = HashMap<String, InlineTextContent>()
        val text = buildAnnotatedString {
            if (showTimestamps && message.timestampMs > 0L) {
                val formattedTime = formatChatTimestamp(message.timestampMs)
                if (formattedTime.isNotEmpty()) {
                    withStyle(
                        SpanStyle(
                            color = NitroColors.TextMuted,
                            fontSize = (fontSizeSp - 2f).coerceAtLeast(10f).sp,
                            fontFeatureSettings = "tnum",
                        ),
                    ) {
                        append(formattedTime)
                        append(" ")
                    }
                }
            }

            if (message.isSystem) {
                withStyle(
                    SpanStyle(
                        color = NitroColors.TextSecondary,
                        fontSize = (fontSizeSp - 1f).coerceAtLeast(11f).sp,
                    ),
                ) {
                    for (seg in message.segments) {
                        if (seg is ChatSegmentUi.Text) append(seg.text)
                    }
                }
            } else {
                val roleBadge = message.badges.firstOrNull {
                    it == "broadcaster" || it == "moderator" || it == "vip"
                }
                if (roleBadge != null) {
                    val (label, bgColor, fgColor) = when (roleBadge) {
                        "broadcaster" -> Triple("HOST", Color(0xFF3F131E), Color(0xFFFCA5A5))
                        "moderator" -> Triple("MOD", Color(0xFF142E22), Color(0xFF6EE7B7))
                        else -> Triple("VIP", Color(0xFF3B1233), Color(0xFFF472D0))
                    }
                    val badgeKey = "badge-$roleBadge"
                    appendInlineContent(badgeKey, label)
                    append(" ")
                    inlineMap[badgeKey] = InlineTextContent(
                        placeholder = Placeholder(
                            width = (label.length * 8 + 10).sp,
                            height = (fontSizeSp + 2f).sp,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(3.dp))
                                .background(bgColor),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = fgColor,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 11.sp,
                            )
                        }
                    }
                }

                withStyle(SpanStyle(color = nameColor, fontWeight = FontWeight.Bold)) {
                    append(message.displayName)
                }
                withStyle(SpanStyle(color = NitroColors.TextPrimary)) {
                    append(if (message.isAction) " " else ": ")
                }

                message.segments.forEachIndexed { idx, seg ->
                    when (seg) {
                        is ChatSegmentUi.Text -> {
                            withStyle(
                                SpanStyle(
                                    color = if (message.isAction) nameColor else NitroColors.TextPrimary,
                                ),
                            ) {
                                append(seg.text)
                            }
                        }

                        is ChatSegmentUi.Emote -> {
                            val key = "e-$idx-${seg.code}"
                            val clampedRatio = seg.aspectRatio.coerceIn(0.75f, 3.5f)
                            val widthSp = emoteHeightSp * clampedRatio
                            val targetUrl = if (animateEmotes) {
                                seg.url
                            } else {
                                seg.staticUrl?.takeIf { it.isNotBlank() } ?: seg.url
                            }
                            appendInlineContent(key, "[${seg.code}]")
                            inlineMap[key] = InlineTextContent(
                                placeholder = Placeholder(
                                    width = widthSp.sp,
                                    height = emoteHeightSp.sp,
                                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                                ),
                            ) {
                                val imageModel: Any = if (animateEmotes) {
                                    targetUrl
                                } else {
                                    remember(context, targetUrl) {
                                        ImageRequest.Builder(context)
                                            .data(targetUrl)
                                            .decoderFactory(BitmapFactoryDecoder.Factory())
                                            .build()
                                    }
                                }
                                var loadFailed by remember(imageModel) { mutableStateOf(false) }
                                if (loadFailed) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = seg.code,
                                            color = NitroColors.TextSecondary,
                                            fontSize = (fontSizeSp - 2f).coerceAtLeast(10f).sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Clip,
                                        )
                                    }
                                } else {
                                    AsyncImage(
                                        model = imageModel,
                                        contentDescription = seg.code,
                                        contentScale = ContentScale.Fit,
                                        onError = { loadFailed = true },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        text to inlineMap
    }

    Text(
        text = annotated,
        inlineContent = inlineContent,
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = fontSizeSp.sp,
            lineHeight = lineHeightSp.sp,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatSettingsBottomSheet(
    settings: ChatSettings,
    onSelectFontSize: (ChatFontSizePreset) -> Unit,
    onToggleTimestamps: (Boolean) -> Unit,
    onToggleAnimateEmotes: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = NitroColors.Surface,
        contentColor = NitroColors.TextPrimary,
        scrimColor = NitroColors.CanvasBlack.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Chat Settings",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = NitroColors.TextPrimary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Text size",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = NitroColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChatFontSizePreset.entries.forEach { preset ->
                    val selected = preset == settings.fontSizePreset
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (selected) Color.White else NitroColors.ChipSurface)
                            .clickable { onSelectFontSize(preset) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = preset.label,
                            color = if (selected) NitroColors.Background else NitroColors.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
            Spacer(modifier = Modifier.height(6.dp))

            ChatSettingsToggleRow(
                title = "Show timestamps",
                subtitle = "Display local time (HH:mm) before messages",
                checked = settings.showTimestamps,
                onCheckedChange = onToggleTimestamps,
            )

            ChatSettingsToggleRow(
                title = "Animate emotes",
                subtitle = "Disable to render static emote frames",
                checked = settings.animateEmotes,
                onCheckedChange = onToggleAnimateEmotes,
            )
        }
    }
}

@Composable
private fun ChatSettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NitroColors.TextPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = NitroColors.TextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NitroColors.TwitchPurplePrimary,
                uncheckedThumbColor = NitroColors.TextSecondary,
                uncheckedTrackColor = NitroColors.ChipSurface,
                uncheckedBorderColor = NitroColors.HairlineStrong,
            ),
        )
    }
}

private val FALLBACK_NAME_COLORS = listOf(
    Color(0xFF93C5FD),
    Color(0xFFA7F3D0),
    Color(0xFFFDE68A),
    Color(0xFFFCA5A5),
    Color(0xFFC4B5FD),
    Color(0xFF67E8F9),
    Color(0xFFFDBA74),
)

private fun parseUserColor(hex: String?, fallbackSeed: String): Color {
    if (!hex.isNullOrBlank() && hex.startsWith("#") && hex.length == 7) {
        val parsed = runCatching { android.graphics.Color.parseColor(hex) }.getOrNull()
        if (parsed != null) {
            val r = android.graphics.Color.red(parsed)
            val g = android.graphics.Color.green(parsed)
            val b = android.graphics.Color.blue(parsed)
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            return if (luma < 95f) {
                Color(
                    red = ((r + 110).coerceAtMost(245)) / 255f,
                    green = ((g + 110).coerceAtMost(245)) / 255f,
                    blue = ((b + 110).coerceAtMost(245)) / 255f,
                )
            } else {
                Color(parsed)
            }
        }
    }
    val idx = (fallbackSeed.hashCode() and Int.MAX_VALUE) % FALLBACK_NAME_COLORS.size
    return FALLBACK_NAME_COLORS[idx]
}
