package com.twitchnitro.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.theme.NitroColors

/**
 * Official Twitch Browse screen parity (real working features only):
 * - Top full-width 40dp rounded-8dp `#34343A` search bar
 * - Left-aligned purple active `Live Channels` tab with `#772CE8` underline
 * - Full-width 16:9 Live Channel cards (`LIVE` crimson top-left rect, `<count> Viewers` bottom-left)
 * - Live search results list when user enters a query (>=2 chars).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    state: HomeUiState,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenChannel: (login: String, displayName: String, broadcasterId: String, title: String, viewerCount: Long, avatarUrl: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val hasSearchQuery = state.searchQuery.isNotEmpty()

    BackHandler(enabled = hasSearchQuery) {
        focusManager.clearFocus()
        onSearchQueryChange("")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NitroColors.Background)
            .statusBarsPadding(),
    ) {
        // Official Twitch Browse Search Bar: 16dp H margin, 40dp height, 8dp radius, #34343A fill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(NitroColors.SearchSurface)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search channels",
                tint = NitroColors.TextPrimary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (state.searchQuery.isEmpty()) {
                    Text(
                        text = "Search",
                        color = NitroColors.TextSecondary,
                        fontSize = 15.sp,
                    )
                }
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = NitroColors.TextPrimary,
                        fontSize = 15.sp,
                    ),
                    cursorBrush = SolidColor(NitroColors.TwitchPurpleActive),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (hasSearchQuery) {
                IconButton(
                    onClick = {
                        onSearchQueryChange("")
                        focusManager.clearFocus()
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = NitroColors.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (!hasSearchQuery) {
            // Left-aligned Browse Tab Bar ("Live Channels" active with Twitch purple text & underline, no full divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(
                    modifier = Modifier.width(IntrinsicSize.Max),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Live Channels",
                        color = NitroColors.TwitchPurpleActive,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(NitroColors.TwitchPurpleUnderline),
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (hasSearchQuery) {
                BrowseSearchResultsBody(
                    state = state,
                    onOpenChannel = onOpenChannel,
                )
            } else {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        state.isLoading && state.channels.isEmpty() -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    color = NitroColors.TwitchPurpleActive,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }

                        state.channels.isEmpty() -> {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = state.errorMessage ?: "No live channels available.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = NitroColors.TextSecondary,
                                )
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp),
                            ) {
                                items(
                                    items = state.channels,
                                    key = { it.login },
                                ) { channel ->
                                    TwitchBrowseLiveChannelCard(
                                        channel = channel,
                                        onClick = {
                                            onOpenChannel(
                                                channel.login,
                                                channel.displayName,
                                                channel.broadcasterId,
                                                channel.title,
                                                channel.viewerCount,
                                                channel.avatarUrl,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Official Twitch Browse -> Live Channels card anatomy (`04_browse_live_channels.png`):
 * - Edge-to-edge 16:9 thumbnail (`0dp` padding, `0dp` radius)
 * - Top-left solid crimson `#D93427` `"LIVE"` badge (`4dp` radius, bold all-caps)
 * - Bottom-left dark scrim `"<count> Viewers"` badge (`4dp` radius)
 * - Below thumbnail: 38dp avatar + vertical stack (Bold channel name, 1-line title, plain category text).
 */
@Composable
private fun TwitchBrowseLiveChannelCard(
    channel: LiveChannelUi,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(bottom = 18.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(NitroColors.Surface),
        ) {
            if (channel.thumbnailUrl.isNotBlank()) {
                AsyncImage(
                    model = channel.thumbnailUrl,
                    contentDescription = "${channel.displayName} stream preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Top-left solid crimson "LIVE" badge
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 8.dp, start = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(NitroColors.LiveBadgeCrimson)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "LIVE",
                    color = Color.White,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp,
                )
            }

            // Bottom-left dark scrim "<count> Viewers" badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(NitroColors.BadgeScrim)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${formatViewerCount(channel.viewerCount)} Viewers",
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            ChannelAvatar(
                displayName = channel.displayName,
                avatarUrl = channel.avatarUrl,
                size = 38.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.displayName,
                    color = NitroColors.TextPrimary,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (channel.title.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = channel.title,
                        color = NitroColors.TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (channel.gameName.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = channel.gameName,
                        color = Color(0xFFD4D4DC),
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowseSearchResultsBody(
    state: HomeUiState,
    onOpenChannel: (String, String, String, String, Long, String) -> Unit,
) {
    when {
        state.isSearching -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = NitroColors.TwitchPurpleActive,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        state.searchError != null -> {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = state.searchError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NitroColors.TextSecondary,
                )
            }
        }

        state.searchQuery.trim().length < 2 -> {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "Type at least 2 characters to search Twitch channels.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NitroColors.TextSecondary,
                )
            }
        }

        state.searchResults.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "No matching channels.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NitroColors.TextSecondary,
                )
            }
        }

        else -> {
            val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp + imeBottom),
            ) {
                items(
                    items = state.searchResults,
                    key = { it.login },
                ) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onOpenChannel(
                                    item.login,
                                    item.displayName,
                                    item.broadcasterId,
                                    item.title,
                                    item.viewerCount,
                                    item.thumbnailUrl,
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ChannelAvatar(
                            displayName = item.displayName,
                            avatarUrl = item.thumbnailUrl,
                            size = 40.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (item.isLive) {
                                    LiveDot(size = 6.dp)
                                }
                                Text(
                                    text = item.displayName,
                                    color = NitroColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (item.isLive && item.viewerCount > 0L) {
                                    Text(
                                        text = "${formatViewerCount(item.viewerCount)} viewers",
                                        color = NitroColors.TextSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            if (item.title.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.title,
                                    color = NitroColors.TextSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (item.gameName.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.gameName,
                                    color = NitroColors.TextMuted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!item.isLive) {
                            Text(
                                text = "Offline",
                                color = NitroColors.TextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = NitroColors.Hairline,
                        modifier = Modifier.padding(start = 68.dp),
                    )
                }
            }
        }
    }
}
