package com.twitchnitro.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.twitchnitro.app.player.PlayerPlaybackState
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.components.pressScale
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    playbackState: PlayerPlaybackState,
    playerEngine: VideoPlayerEngine,
    onSelectTab: (FeedTab) -> Unit,
    onRefresh: () -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenLogin: () -> Unit,
    onCloseLogin: () -> Unit,
    onClientIdChange: (String) -> Unit,
    onStartPkceSignIn: () -> Unit,
    onAuthorizeUrlLaunched: () -> Unit,
    onSignOut: () -> Unit,
    onExpandMiniPlayer: () -> Unit,
    onToggleMiniPlayPause: () -> Unit,
    onCloseMiniPlayer: () -> Unit,
    onOpenChannel: (login: String, displayName: String, broadcasterId: String, title: String, viewerCount: Long) -> Unit,
) {
    BackHandler(enabled = state.isSearchActive) {
        onToggleSearch(false)
    }

    val feedListState = rememberLazyListState()
    val isFeedScrolled by remember {
        derivedStateOf {
            feedListState.firstVisibleItemIndex > 0 || feedListState.firstVisibleItemScrollOffset > 0
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NitroColors.Background)
            .statusBarsPadding(),
    ) {
        HomeTopBar(
            state = state,
            onToggleSearch = onToggleSearch,
            onSearchQueryChange = onSearchQueryChange,
            onOpenLogin = onOpenLogin,
        )

        if (!state.isSearchActive) {
            FeedTabBar(
                activeTab = state.activeTab,
                onSelectTab = onSelectTab,
            )
        }

        HorizontalDivider(
            thickness = if (isFeedScrolled && !state.isSearchActive) 1.dp else 0.5.dp,
            color = if (isFeedScrolled && !state.isSearchActive) NitroColors.HairlineStrong else NitroColors.Hairline,
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.isSearchActive) {
                SearchResultsBody(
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
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = NitroColors.TextSecondary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        state.errorMessage != null && state.channels.isEmpty() -> {
                            EmptyStatusBlock(
                                message = state.errorMessage,
                                actionLabel = "Retry",
                                onAction = onRefresh,
                            )
                        }

                        state.activeTab == FeedTab.Following && state.credentials == null -> {
                            EmptyStatusBlock(
                                message = "Sign in to load your followed live channels.",
                                actionLabel = "Sign in with Twitch",
                                onAction = onOpenLogin,
                            )
                        }

                        state.channels.isEmpty() -> {
                            EmptyStatusBlock(
                                message = if (state.activeTab == FeedTab.Following) {
                                    "No followed channels live."
                                } else {
                                    "No live channels available."
                                },
                                actionLabel = "Refresh",
                                onAction = onRefresh,
                            )
                        }

                        else -> {
                            LazyColumn(
                                state = feedListState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 24.dp),
                            ) {
                                items(
                                    items = state.channels,
                                    key = { it.login },
                                ) { channel ->
                                    LiveChannelRow(
                                        channel = channel,
                                        onClick = {
                                            onOpenChannel(
                                                channel.login,
                                                channel.displayName,
                                                channel.broadcasterId,
                                                channel.title,
                                                channel.viewerCount,
                                            )
                                        },
                                    )
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = NitroColors.Hairline,
                                        modifier = Modifier.padding(start = 16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (playbackState.activeChannelLogin.isNotBlank()) {
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
            MiniPlayerBar(
                playbackState = playbackState,
                playerEngine = playerEngine,
                onExpand = onExpandMiniPlayer,
                onTogglePlayPause = onToggleMiniPlayPause,
                onClose = onCloseMiniPlayer,
            )
        } else {
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun MiniPlayerBar(
    playbackState: PlayerPlaybackState,
    playerEngine: VideoPlayerEngine,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NitroColors.Surface)
            .navigationBarsPadding()
            .clickable(onClick = onExpand)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(72.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(4.dp))
                .background(NitroColors.CanvasBlack),
            contentAlignment = Alignment.Center,
        ) {
            if (playbackState.isAudioOnly) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Audio only",
                    tint = NitroColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Media3VideoSurface(playerEngine = playerEngine, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                LiveDot(size = 5.dp)
                Text(
                    text = playbackState.activeChannelLogin,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (playbackState.activeTitle.isNotBlank()) {
                Text(
                    text = playbackState.activeTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = NitroColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onTogglePlayPause) {
            Icon(
                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                tint = NitroColors.TextPrimary,
            )
        }
        IconButton(onClick = onClose) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Stop stream",
                tint = NitroColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun HomeTopBar(
    state: HomeUiState,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenLogin: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.isSearchActive) {
            IconButton(onClick = { onToggleSearch(false) }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Exit search",
                    tint = NitroColors.TextPrimary,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                if (state.searchQuery.isEmpty()) {
                    Text(
                        text = "Search channels",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NitroColors.TextMuted,
                    )
                }
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = NitroColors.TextPrimary,
                    ),
                    cursorBrush = SolidColor(NitroColors.TextPrimary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (state.searchQuery.isNotEmpty()) {
                IconButton(onClick = { onSearchQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = NitroColors.TextSecondary,
                    )
                }
            }
        } else {
            Text(
                text = "Twitch NITRO",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onToggleSearch(true) }) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search channels",
                    tint = NitroColors.TextPrimary,
                )
            }
            IconButton(onClick = onOpenLogin) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = if (state.credentials != null) "Account" else "Sign in",
                    tint = if (state.credentials != null) NitroColors.TextPrimary else NitroColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun FeedTabBar(
    activeTab: FeedTab,
    onSelectTab: (FeedTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FeedTabChip(
            label = "Following",
            selected = activeTab == FeedTab.Following,
            onClick = { onSelectTab(FeedTab.Following) },
        )
        FeedTabChip(
            label = "Top live",
            selected = activeTab == FeedTab.TopLive,
            onClick = { onSelectTab(FeedTab.TopLive) },
        )
    }
}

@Composable
private fun FeedTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .pressScale(interaction)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) NitroColors.SurfaceElevated else NitroColors.Background)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) NitroColors.TextPrimary else NitroColors.TextMuted,
        )
    }
}

@Composable
private fun LiveChannelRow(
    channel: LiveChannelUi,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = NitroSpacing.lg, end = 20.dp, top = NitroSpacing.md, bottom = NitroSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(128.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(6.dp))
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
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .background(NitroColors.HudScrim, RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LiveDot(size = 5.dp)
                Text(
                    text = formatViewerCount(channel.viewerCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = NitroColors.TextPrimary,
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = channel.title.ifBlank { "Live stream" },
                style = MaterialTheme.typography.bodySmall,
                color = NitroColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = channel.gameName.ifBlank { "Uncategorized" },
                style = MaterialTheme.typography.labelMedium,
                color = NitroColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchResultsBody(
    state: HomeUiState,
    onOpenChannel: (String, String, String, String, Long) -> Unit,
) {
    when {
        state.isSearching -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = NitroColors.TextSecondary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        state.searchError != null -> {
            EmptyStatusBlock(message = state.searchError, actionLabel = null, onAction = {})
        }

        state.searchQuery.trim().length < 2 -> {
            EmptyStatusBlock(
                message = "Type at least 2 characters to search Twitch channels.",
                actionLabel = null,
                onAction = {},
            )
        }

        state.searchResults.isEmpty() -> {
            EmptyStatusBlock(
                message = "No matching channels.",
                actionLabel = null,
                onAction = {},
            )
        }

        else -> {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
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
                                )
                            }
                            .padding(start = 16.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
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
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (item.isLive && item.viewerCount > 0L) {
                                    Text(
                                        text = formatViewerCount(item.viewerCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NitroColors.TextSecondary,
                                    )
                                }
                            }
                            if (item.title.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NitroColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (item.gameName.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.gameName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NitroColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!item.isLive) {
                            Text(
                                text = "Offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = NitroColors.TextMuted,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = NitroColors.Hairline,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyStatusBlock(
    message: String,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = NitroColors.TextSecondary,
        )
        if (actionLabel != null) {
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(onClick = onAction) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = NitroColors.TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(actionLabel, color = NitroColors.TextPrimary)
            }
        }
    }
}
