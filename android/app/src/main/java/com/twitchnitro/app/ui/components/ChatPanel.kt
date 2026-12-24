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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.twitchnitro.app.ui.screens.ChatMessageUi
import com.twitchnitro.app.ui.screens.ChatSegmentUi
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import kotlinx.coroutines.launch
import uniffi.twitch_ffi.FfiChatConnectionState

@Composable
fun ChatPanel(
    messages: List<ChatMessageUi>,
    connectionState: FfiChatConnectionState,
    canSend: Boolean,
    composerText: String,
    chatError: String?,
    onComposerTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isAutoScrollEnabled by remember { mutableStateOf(true) }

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
                    ChatMessageRow(message = msg)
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
                color = NitroColors.LiveRed,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)

        if (canSend) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.Background)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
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
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NitroColors.Background)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
            }
        }
    }
}

@Composable
private fun ChatMessageRow(message: ChatMessageUi) {
    val nameColor = remember(message.colorHex, message.displayName) {
        parseUserColor(message.colorHex, message.displayName)
    }

    val (annotated, inlineContent) = remember(message.id, message.segments) {
        val inlineMap = HashMap<String, InlineTextContent>()
        val text = buildAnnotatedString {
            if (message.isSystem) {
                withStyle(SpanStyle(color = NitroColors.TextSecondary, fontSize = 13.sp)) {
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
                            height = 16.sp,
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
                            appendInlineContent(key, "[${seg.code}]")
                            inlineMap[key] = InlineTextContent(
                                placeholder = Placeholder(
                                    width = 22.sp,
                                    height = 22.sp,
                                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                                ),
                            ) {
                                AsyncImage(
                                    model = seg.url,
                                    contentDescription = seg.code,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(20.dp),
                                )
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
            fontSize = 14.sp,
            lineHeight = 20.sp,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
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
