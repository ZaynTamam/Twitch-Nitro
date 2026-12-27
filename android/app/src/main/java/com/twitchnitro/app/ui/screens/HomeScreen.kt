package com.twitchnitro.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.twitchnitro.app.data.SavedFavoriteChannel
import com.twitchnitro.app.player.FeedPreviewController
import com.twitchnitro.app.player.FeedPreviewState
import com.twitchnitro.app.player.FeedPreviewTextureSurface
import com.twitchnitro.app.player.ObserveFeedAutoplayPreview
import com.twitchnitro.app.player.PlayerPlaybackState
import com.twitchnitro.app.player.VideoPlayerEngine
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.components.FollowToggleButton
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.ScrollEdge
import com.twitchnitro.app.ui.components.ScrollEdgeFadeOverlay
import com.twitchnitro.app.ui.components.rememberLiveThumbnailRequest
import com.twitchnitro.app.ui.components.StreamFeedSkeletonList
import com.twitchnitro.app.ui.components.VerifiedPartnerBadge
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.components.pressScale
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    previewController: FeedPreviewController? = null,
    previewState: FeedPreviewState = FeedPreviewState(),
    autoplayPreviewEnabled: Boolean = false,
    longPressPreviewEnabled: Boolean = false,
    bottomContentPadding: Dp = 96.dp,
    onFeedScrollDelta: (scrollDownDeltaPx: Float, isAtTop: Boolean) -> Unit = { _, _ -> },
    onSelectTab: (FeedTab) -> Unit,
    onSelectHomeCategory: (String?) -> Unit,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
    onToggleFollow: (login: String, displayName: String, avatarUrl: String, isPartner: Boolean) -> Unit,
    onOpenChannel: (login: String, displayName: String, broadcasterId: String, title: String, viewerCount: Long, avatarUrl: String, isPartner: Boolean) -> Unit,
    onOpenChannelProfile: (login: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val followingListState = rememberLazyListState()
    val topLiveListState = rememberLazyListState()
    val feedListState = if (state.activeTab == FeedTab.Following) followingListState else topLiveListState
    val isSignedOut = state.credentials == null
    val isLocalFollowingTab = state.activeTab == FeedTab.Following && isSignedOut
    val categoryChips = remember(state.channels) { deriveHomeCategoryChips(state.channels) }
    val filteredChannels = remember(state.channels, state.selectedHomeCategory) {
        val selected = state.selectedHomeCategory
        if (selected == null) {
            state.channels
        } else {
            state.channels.filter { it.gameName == selected }
        }
    }

    val latestOnFeedScroll by rememberUpdatedState(onFeedScrollDelta)
    val isFeedAtTop by remember(feedListState) {
        derivedStateOf {
            feedListState.firstVisibleItemIndex == 0 && feedListState.firstVisibleItemScrollOffset == 0
        }
    }
    LaunchedEffect(isFeedAtTop) {
        if (isFeedAtTop) {
            latestOnFeedScroll(0f, true)
        }
    }
    val latestIsAtTop by rememberUpdatedState(isFeedAtTop)
    val chromeScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput && consumed.y != 0f) {
                    latestOnFeedScroll(-consumed.y, latestIsAtTop)
                }
                return Offset.Zero
            }
        }
    }

    ObserveFeedAutoplayPreview(
        listState = feedListState,
        enabled = autoplayPreviewEnabled && filteredChannels.isNotEmpty(),
        previewController = previewController,
        listKey = state.activeTab to state.selectedHomeCategory,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NitroColors.Background)
            .statusBarsPadding(),
    ) {
        TwitchHomeTabsBar(
            activeTab = state.activeTab,
            onSelectTab = onSelectTab,
        )

        if (categoryChips.size > 1) {
            HomeCategoryFilterChipsRow(
                categories = categoryChips,
                selectedCategory = state.selectedHomeCategory,
                onSelectCategory = onSelectHomeCategory,
            )
        } else {
            Spacer(modifier = Modifier.height(4.dp))
        }

        if (isLocalFollowingTab && state.localFavorites.isNotEmpty()) {
            LocalFollowingStatusHeader(savedCount = state.localFavorites.size)
        }

        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.SurfaceElevated)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(chromeScrollConnection),
        ) {
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    state.isLoading && state.channels.isEmpty() -> {
                        StreamFeedSkeletonList(bottomContentPadding = bottomContentPadding)
                    }

                    state.errorMessage != null && state.channels.isEmpty() -> {
                        HomeEmptyStatusBlock(
                            message = state.errorMessage,
                            actionLabel = "Retry",
                            isPrimaryAction = false,
                            onAction = onRefresh,
                        )
                    }

                    isLocalFollowingTab && state.localFavorites.isEmpty() -> {
                        LocalFollowingEmptyBlock(onOpenLogin = onOpenLogin)
                    }

                    isLocalFollowingTab && filteredChannels.isEmpty() -> {
                        LocalFollowingAllOfflineList(
                            favorites = state.localFavorites,
                            bottomContentPadding = bottomContentPadding,
                            onUnfollow = { fav ->
                                onToggleFollow(fav.login, fav.displayName, fav.avatarUrl, fav.isPartner)
                            },
                            onOpenFavorite = { fav ->
                                onOpenChannelProfile(fav.login)
                            },
                        )
                    }

                    filteredChannels.isEmpty() -> {
                        HomeEmptyStatusBlock(
                            message = if (state.activeTab == FeedTab.Following) {
                                "No followed channels live."
                            } else {
                                "No live channels available."
                            },
                            actionLabel = "Refresh",
                            isPrimaryAction = false,
                            onAction = onRefresh,
                        )
                    }

                    else -> {
                        LazyColumn(
                            state = feedListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 8.dp, bottom = bottomContentPadding),
                        ) {
                            itemsIndexed(
                                items = filteredChannels,
                                key = { _, item -> item.login },
                            ) { index, channel ->
                                val isFollowedLocally = channel.login.lowercase() in state.localFavoriteLogins
                                TwitchStreamCard(
                                    channel = channel,
                                    thumbnailRefreshToken = state.thumbnailRefreshToken,
                                    previewController = previewController,
                                    previewState = previewState,
                                    longPressPeekEnabled = longPressPreviewEnabled,
                                    isFollowing = isFollowedLocally,
                                    onToggleFollow = if (isSignedOut) {
                                        {
                                            onToggleFollow(
                                                channel.login,
                                                channel.displayName,
                                                channel.avatarUrl,
                                                channel.isPartner,
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        onOpenChannel(
                                            channel.login,
                                            channel.displayName,
                                            channel.broadcasterId,
                                            channel.title,
                                            channel.viewerCount,
                                            channel.avatarUrl,
                                            channel.isPartner,
                                        )
                                    },
                                    onOpenChannelProfile = { onOpenChannelProfile(channel.login) },
                                )
                                if (index < filteredChannels.lastIndex) {
                                    TwitchStreamCardSeparator()
                                }
                            }
                        }
                    }
                }
            }
            ScrollEdgeFadeOverlay(
                edge = ScrollEdge.Top,
                height = 16.dp,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            ScrollEdgeFadeOverlay(
                edge = ScrollEdge.Bottom,
                height = 104.dp,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * Derives unique category filter chips from loaded streams, sorted by frequency descending,
 * then aggregate viewer count descending, capped to keep the chip bar scannable.
 */
internal fun deriveHomeCategoryChips(channels: List<LiveChannelUi>): List<String> {
    if (channels.isEmpty()) return emptyList()
    data class Acc(var count: Int = 0, var totalViewers: Long = 0L)
    val stats = LinkedHashMap<String, Acc>()
    for (ch in channels) {
        val name = ch.gameName.trim()
        if (name.isEmpty()) continue
        val acc = stats.getOrPut(name) { Acc() }
        acc.count += 1
        acc.totalViewers += ch.viewerCount
    }
    return stats.entries
        .sortedWith(
            compareByDescending<Map.Entry<String, Acc>> { it.value.count }
                .thenByDescending { it.value.totalViewers }
                .thenBy { it.key },
        )
        .take(12)
        .map { it.key }
}

@Composable
private fun HomeCategoryFilterChipsRow(
    categories: List<String>,
    selectedCategory: String?,
    onSelectCategory: (String?) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "__all__") {
            CategoryFilterPill(
                label = "All",
                selected = selectedCategory == null,
                onClick = { onSelectCategory(null) },
            )
        }
        items(items = categories, key = { it }) { category ->
            CategoryFilterPill(
                label = category,
                selected = selectedCategory == category,
                onClick = {
                    onSelectCategory(if (selectedCategory == category) null else category)
                },
            )
        }
    }
}

@Composable
private fun CategoryFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .pressScale(interaction)
            .height(32.dp)
            .clip(CircleShape)
            .background(if (selected) Color.White else NitroColors.ChipSurface)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) NitroColors.Background else NitroColors.TextPrimary,
            fontSize = 13.5.sp,
            lineHeight = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun TwitchHomeTabsBar(
    activeTab: FeedTab,
    onSelectTab: (FeedTab) -> Unit,
) {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val density = LocalDensity.current
    var followingX by remember { mutableFloatStateOf(0f) }
    var followingWidth by remember { mutableFloatStateOf(0f) }
    var liveX by remember { mutableFloatStateOf(0f) }
    var liveWidth by remember { mutableFloatStateOf(0f) }

    val targetX = if (activeTab == FeedTab.Following) followingX else liveX
    val targetWidth = if (activeTab == FeedTab.Following) followingWidth else liveWidth
    val animatedX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
        label = "homeTabIndicatorX",
    )
    val animatedWidth by animateFloatAsState(
        targetValue = targetWidth,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
        label = "homeTabIndicatorW",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NitroColors.Background)
            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            HomeUnderlineTab(
                label = "Following",
                selected = activeTab == FeedTab.Following,
                onClick = { onSelectTab(FeedTab.Following) },
                modifier = Modifier.onGloballyPositioned { coords ->
                    followingX = coords.positionInParent().x
                    followingWidth = coords.size.width.toFloat()
                },
            )
            HomeUnderlineTab(
                label = "Live",
                selected = activeTab == FeedTab.TopLive,
                onClick = { onSelectTab(FeedTab.TopLive) },
                modifier = Modifier.onGloballyPositioned { coords ->
                    liveX = coords.positionInParent().x
                    liveWidth = coords.size.width.toFloat()
                },
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            if (animatedWidth > 0f) {
                Box(
                    modifier = Modifier
                        .width(with(density) { animatedWidth.toDp() })
                        .height(2.dp)
                        .graphicsLayer { translationX = animatedX }
                        .clip(RoundedCornerShape(1.dp))
                        .background(NitroColors.TextPrimary),
                )
            }
        }
    }
}

@Composable
private fun HomeUnderlineTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(IntrinsicSize.Max)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 19.sp,
            lineHeight = 24.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = NitroColors.TextPrimary,
        )
    }
}

/**
 * Unified Twitch-modern stream card shared across Home, Browse -> Live Channels,
 * and Browse -> Category detail for consistent badges and rhythm:
 * - Full-width edge-to-edge 1.52:1 (~16:10.5) preview thumbnail (`ContentScale.Crop`)
 * - Top-right frosted `● Live` pill + bottom-left frosted `<count> viewers` pill
 * - 32dp avatar + bold channel name, crisp 1-line title, and `#242429` category chip.
 */
@Composable
internal fun TwitchStreamCard(
    channel: LiveChannelUi,
    thumbnailRefreshToken: Long = 0L,
    previewController: FeedPreviewController? = null,
    previewState: FeedPreviewState = FeedPreviewState(),
    longPressPeekEnabled: Boolean = false,
    isFollowing: Boolean = false,
    onToggleFollow: (() -> Unit)? = null,
    onClick: () -> Unit,
    onOpenChannelProfile: (() -> Unit)? = null,
) {
    val isPreviewTarget = previewController != null &&
        previewState.activeLogin.equals(channel.login, ignoreCase = true)
    val isPreviewRendering = isPreviewTarget && previewState.isRenderingFirstFrame
    val previewAlpha by animateFloatAsState(
        targetValue = if (isPreviewRendering) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "previewCrossfade",
    )

    val cardInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(cardInteraction)
            .clickable(interactionSource = cardInteraction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.52f)
                .clipToBounds()
                .background(NitroColors.Surface)
                .pointerInput(channel.login, previewController, longPressPeekEnabled) {
                    if (previewController == null || !longPressPeekEnabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val touchSlop = viewConfiguration.touchSlop
                        var cancelledBeforeLongPress = false
                        val completedBeforeTimeout = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val primary = event.changes.firstOrNull { it.id == down.id }
                                if (primary == null || !primary.pressed) {
                                    cancelledBeforeLongPress = true
                                    return@withTimeoutOrNull true
                                }
                                if (
                                    abs(primary.position.x - down.position.x) > touchSlop ||
                                    abs(primary.position.y - down.position.y) > touchSlop
                                ) {
                                    cancelledBeforeLongPress = true
                                    return@withTimeoutOrNull true
                                }
                            }
                        }
                        if (completedBeforeTimeout == null && !cancelledBeforeLongPress) {
                            previewController.startPreview(channel.login, isLongPress = true)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val primary = event.changes.firstOrNull { it.id == down.id }
                                    if (primary == null || !primary.pressed) {
                                        primary?.consume()
                                        break
                                    }
                                    if (
                                        abs(primary.position.x - down.position.x) > touchSlop * 2.5f ||
                                        abs(primary.position.y - down.position.y) > touchSlop * 2.5f
                                    ) {
                                        break
                                    }
                                }
                            } finally {
                                previewController.stopLongPress(channel.login)
                            }
                        }
                    }
                },
        ) {
            if (channel.thumbnailUrl.isNotBlank()) {
                val thumbnailModel = rememberLiveThumbnailRequest(
                    url = channel.thumbnailUrl,
                    refreshToken = thumbnailRefreshToken,
                )
                AsyncImage(
                    model = thumbnailModel,
                    contentDescription = "${channel.displayName} stream preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (isPreviewTarget) {
                FeedPreviewTextureSurface(
                    previewController = previewController,
                    playerGeneration = previewState.playerGeneration,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = previewAlpha },
                )
            }

            // Top-right frosted "Live" pill
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(NitroColors.PillScrim)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                LiveDot(size = 6.dp)
                Text(
                    text = "Live",
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            // Bottom-left frosted "<count> viewers" pill
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(NitroColors.PillScrim)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "${formatViewerCount(channel.viewerCount)} viewers",
                    color = NitroColors.TextPrimary,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            // Subtle bottom-right muted icon pill while inline preview video is actively rendering
            if (isPreviewRendering) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VolumeOff,
                        contentDescription = "Preview muted",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (onOpenChannelProfile != null) {
                                Modifier.clickable(onClick = onOpenChannelProfile)
                            } else {
                                Modifier
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChannelAvatar(
                        displayName = channel.displayName,
                        avatarUrl = channel.avatarUrl,
                        size = 32.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = formatChannelDisplayName(channel.displayName, channel.login),
                            color = NitroColors.TextPrimary,
                            fontSize = 15.5.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (channel.isPartner) {
                            VerifiedPartnerBadge(size = 15.dp)
                        }
                    }
                }
                if (onToggleFollow != null) {
                    Spacer(modifier = Modifier.width(10.dp))
                    FollowToggleButton(
                        isFollowing = isFollowing,
                        onClick = onToggleFollow,
                    )
                }
            }

            if (channel.title.isNotBlank()) {
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = channel.title,
                    color = NitroColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (channel.gameName.isNotBlank()) {
                Spacer(modifier = Modifier.height(7.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(NitroColors.ChipSurface)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FilterNone,
                        contentDescription = null,
                        tint = NitroColors.TextPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = channel.gameName,
                        color = NitroColors.TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TwitchStreamCardSeparator() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(64.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(NitroColors.HairlineStrong),
        )
    }
}

/**
 * Compact docked MiniPlayerBar positioned cleanly directly above NitroBottomNavBar.
 * Bottom navigation bar owns navigationBarsPadding() so there is zero double inset or overlap.
 */
@Composable
fun MiniPlayerBar(
    playbackState: PlayerPlaybackState,
    playerEngine: VideoPlayerEngine,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(NitroColors.Surface)
                .clickable(onClick = onExpand)
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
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
                        text = playbackState.activeDisplayName.ifBlank { playbackState.activeChannelLogin },
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (playbackState.activeTitle.isNotBlank()) {
                    Text(
                        text = playbackState.activeTitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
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
        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
    }
}

@Composable
private fun LocalFollowingStatusHeader(savedCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Saved on this device",
            color = NitroColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "$savedCount followed",
            color = NitroColors.TextMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun LocalFollowingEmptyBlock(onOpenLogin: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "No saved channels yet",
            color = NitroColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Tap Follow on any stream to track who is live on this device without signing in.",
            style = MaterialTheme.typography.bodySmall,
            color = NitroColors.TextSecondary,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onOpenLogin,
            colors = ButtonDefaults.buttonColors(
                containerColor = NitroColors.ChipSurface,
                contentColor = NitroColors.TextPrimary,
            ),
            shape = CircleShape,
        ) {
            Text("Sign in with Twitch", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LocalFollowingAllOfflineList(
    favorites: List<SavedFavoriteChannel>,
    bottomContentPadding: Dp = 96.dp,
    onUnfollow: (SavedFavoriteChannel) -> Unit,
    onOpenFavorite: (SavedFavoriteChannel) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding),
    ) {
        item(key = "__local_offline_header__") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = "None of your saved channels are live",
                    color = NitroColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Pull to refresh or manage your saved channels below.",
                    color = NitroColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
        }
        items(items = favorites, key = { it.login }) { fav ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenFavorite(fav) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ChannelAvatar(
                    displayName = fav.displayName,
                    avatarUrl = fav.avatarUrl,
                    size = 38.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = formatChannelDisplayName(fav.displayName, fav.login),
                            color = NitroColors.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (fav.isPartner) {
                            VerifiedPartnerBadge(size = 14.dp)
                        }
                    }
                    Text(
                        text = "Offline",
                        color = NitroColors.TextMuted,
                        fontSize = 12.sp,
                    )
                }
                FollowToggleButton(
                    isFollowing = true,
                    onClick = { onUnfollow(fav) },
                )
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = NitroColors.Hairline,
                modifier = Modifier.padding(start = 66.dp),
            )
        }
    }
}

@Composable
private fun HomeEmptyStatusBlock(
    message: String,
    actionLabel: String?,
    isPrimaryAction: Boolean,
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
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPrimaryAction) NitroColors.TwitchPurplePrimary else NitroColors.SurfaceElevated,
                    contentColor = Color.White,
                ),
                shape = CircleShape,
            ) {
                if (!isPrimaryAction) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
