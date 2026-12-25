package com.twitchnitro.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.twitchnitro.app.player.FeedPreviewController
import com.twitchnitro.app.player.FeedPreviewState
import com.twitchnitro.app.player.ObserveFeedAutoplayPreview
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.ScrollEdge
import com.twitchnitro.app.ui.components.ScrollEdgeFadeOverlay
import com.twitchnitro.app.ui.components.VerifiedPartnerBadge
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.components.pressScale
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion

/**
 * Official Twitch Browse screen:
 * - Top full-width 40dp rounded-8dp `#34343A` search bar
 * - Tabs: `Categories` (default, 3-column 3:4 box-art grid with real drill-down) | `Live Channels`
 * - Consistent `TwitchStreamCard` style across Live Channels & Category detail.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    state: HomeUiState,
    previewController: FeedPreviewController? = null,
    previewState: FeedPreviewState = FeedPreviewState(),
    autoplayPreviewEnabled: Boolean = false,
    longPressPreviewEnabled: Boolean = false,
    bottomContentPadding: Dp = 96.dp,
    onFeedScrollDelta: (scrollDownDeltaPx: Float, isAtTop: Boolean) -> Unit = { _, _ -> },
    onSelectBrowseTab: (BrowseTab) -> Unit,
    onSelectBrowseLanguage: (BrowseLanguage) -> Unit,
    onRefreshCategories: () -> Unit,
    onOpenCategory: (String) -> Unit,
    onRefreshCategoryStreams: () -> Unit,
    onClearCategory: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRefreshLiveChannels: () -> Unit,
    onToggleFollow: (login: String, displayName: String, avatarUrl: String, isPartner: Boolean) -> Unit,
    onOpenChannel: (login: String, displayName: String, broadcasterId: String, title: String, viewerCount: Long, avatarUrl: String, isPartner: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val hasSearchQuery = state.searchQuery.isNotEmpty()
    val hasSelectedCategory = state.selectedBrowseCategory != null && !hasSearchQuery
    val isSignedOut = state.credentials == null
    val categoriesGridState = rememberLazyGridState()
    val categoryStreamsListState = rememberLazyListState()
    val browseLiveListState = rememberLazyListState()

    val latestOnFeedScroll by rememberUpdatedState(onFeedScrollDelta)
    val isBrowseAtTop by remember(
        hasSearchQuery,
        hasSelectedCategory,
        state.activeBrowseTab,
        categoriesGridState,
        categoryStreamsListState,
        browseLiveListState,
    ) {
        derivedStateOf {
            when {
                hasSearchQuery -> true
                hasSelectedCategory ->
                    categoryStreamsListState.firstVisibleItemIndex == 0 &&
                        categoryStreamsListState.firstVisibleItemScrollOffset == 0
                state.activeBrowseTab == BrowseTab.Categories ->
                    categoriesGridState.firstVisibleItemIndex == 0 &&
                        categoriesGridState.firstVisibleItemScrollOffset == 0
                else ->
                    browseLiveListState.firstVisibleItemIndex == 0 &&
                        browseLiveListState.firstVisibleItemScrollOffset == 0
            }
        }
    }
    LaunchedEffect(isBrowseAtTop) {
        if (isBrowseAtTop) {
            latestOnFeedScroll(0f, true)
        }
    }
    val latestIsAtTop by rememberUpdatedState(isBrowseAtTop)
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

    val isCategoryDetailFeed = hasSelectedCategory && state.categoryStreams.isNotEmpty()
    val isLiveChannelsFeed = !hasSearchQuery &&
        !hasSelectedCategory &&
        state.activeBrowseTab == BrowseTab.LiveChannels &&
        state.browseLiveChannels.isNotEmpty()

    ObserveFeedAutoplayPreview(
        listState = if (isCategoryDetailFeed) categoryStreamsListState else browseLiveListState,
        enabled = autoplayPreviewEnabled && (isCategoryDetailFeed || isLiveChannelsFeed),
        previewController = previewController,
        listKey = Triple(
            state.selectedBrowseCategory,
            state.activeBrowseTab,
            state.selectedBrowseLanguage,
        ),
    )

    // Priority order (innermost/last-composed runs first):
    // 1. Category drill-down -> closes category filter back to Categories grid
    // 2. Active search query -> clears search query back to Browse
    BackHandler(enabled = hasSelectedCategory) {
        onClearCategory()
    }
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
        // Full-width Browse Search Bar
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

        when {
            hasSearchQuery -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    BrowseSearchResultsBody(
                        state = state,
                        bottomContentPadding = bottomContentPadding,
                        onOpenChannel = onOpenChannel,
                    )
                }
            }

            hasSelectedCategory -> {
                val categoryName = state.selectedBrowseCategory.orEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClearCategory) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to categories",
                            tint = NitroColors.TextPrimary,
                        )
                    }
                    Text(
                        text = categoryName,
                        color = NitroColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClearCategory) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close category filter",
                            tint = NitroColors.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                BrowseLanguageFilterRow(
                    selected = state.selectedBrowseLanguage,
                    onSelect = onSelectBrowseLanguage,
                )
                HorizontalDivider(thickness = 0.5.dp, color = NitroColors.SurfaceElevated)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .nestedScroll(chromeScrollConnection),
                ) {
                    PullToRefreshBox(
                        isRefreshing = state.isRefreshingCategoryStreams,
                        onRefresh = onRefreshCategoryStreams,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        when {
                            state.isLoadingCategoryStreams && state.categoryStreams.isEmpty() -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        color = NitroColors.TwitchPurpleActive,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }

                            state.categoryStreams.isEmpty() -> {
                                BrowseEmptyState(
                                    message = state.categoryStreamsError ?: if (state.selectedBrowseLanguage != BrowseLanguage.All) {
                                        "No ${state.selectedBrowseLanguage.label} live channels in $categoryName."
                                    } else {
                                        "No live channels in $categoryName."
                                    },
                                    onRetry = onRefreshCategoryStreams,
                                )
                            }

                            else -> {
                                LazyColumn(
                                    state = categoryStreamsListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(top = 8.dp, bottom = bottomContentPadding),
                                ) {
                                    itemsIndexed(
                                        items = state.categoryStreams,
                                        key = { _, item -> item.login },
                                    ) { index, channel ->
                                        val isFollowedLocally = channel.login.lowercase() in state.localFavoriteLogins
                                        TwitchStreamCard(
                                            channel = channel,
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
                                        )
                                        if (index < state.categoryStreams.lastIndex) {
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

            else -> {
                // Left-aligned Browse Tabs with smooth spatial-spring sliding indicator
                TwitchBrowseTabsBar(
                    activeTab = state.activeBrowseTab,
                    onSelectTab = onSelectBrowseTab,
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .nestedScroll(chromeScrollConnection),
                ) {
                    when (state.activeBrowseTab) {
                        BrowseTab.Categories -> {
                            PullToRefreshBox(
                                isRefreshing = state.isRefreshingCategories,
                                onRefresh = onRefreshCategories,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                when {
                                    state.isLoadingCategories && state.categories.isEmpty() -> {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator(
                                                color = NitroColors.TwitchPurpleActive,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(26.dp),
                                            )
                                        }
                                    }

                                    state.categories.isEmpty() -> {
                                        BrowseEmptyState(
                                            message = state.categoriesError ?: "No categories available.",
                                            onRetry = onRefreshCategories,
                                        )
                                    }

                                    else -> {
                                        LazyVerticalGrid(
                                            columns = GridCells.Fixed(3),
                                            state = categoriesGridState,
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(
                                                start = 16.dp,
                                                end = 16.dp,
                                                top = 14.dp,
                                                bottom = bottomContentPadding,
                                            ),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(18.dp),
                                        ) {
                                            items(
                                                items = state.categories,
                                                key = { it.id.ifBlank { it.name } },
                                            ) { category ->
                                                TwitchCategoryGridCard(
                                                    category = category,
                                                    onClick = { onOpenCategory(category.name) },
                                                )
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

                        BrowseTab.LiveChannels -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                BrowseLanguageFilterRow(
                                    selected = state.selectedBrowseLanguage,
                                    onSelect = onSelectBrowseLanguage,
                                )
                                HorizontalDivider(thickness = 0.5.dp, color = NitroColors.SurfaceElevated)
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    PullToRefreshBox(
                                        isRefreshing = state.isRefreshingBrowseLive,
                                        onRefresh = onRefreshLiveChannels,
                                        modifier = Modifier.fillMaxSize(),
                                    ) {
                                        when {
                                            state.isLoadingBrowseLive && state.browseLiveChannels.isEmpty() -> {
                                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                    CircularProgressIndicator(
                                                        color = NitroColors.TwitchPurpleActive,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(26.dp),
                                                    )
                                                }
                                            }

                                            state.browseLiveChannels.isEmpty() -> {
                                                BrowseEmptyState(
                                                    message = state.browseLiveError ?: if (state.selectedBrowseLanguage != BrowseLanguage.All) {
                                                        "No ${state.selectedBrowseLanguage.label} live channels available."
                                                    } else {
                                                        "No live channels available."
                                                    },
                                                    onRetry = onRefreshLiveChannels,
                                                )
                                            }

                                            else -> {
                                                LazyColumn(
                                                    state = browseLiveListState,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentPadding = PaddingValues(top = 8.dp, bottom = bottomContentPadding),
                                                ) {
                                                    itemsIndexed(
                                                        items = state.browseLiveChannels,
                                                        key = { _, item -> item.login },
                                                    ) { index, channel ->
                                                        val isFollowedLocally = channel.login.lowercase() in state.localFavoriteLogins
                                                        TwitchStreamCard(
                                                            channel = channel,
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
                                                        )
                                                        if (index < state.browseLiveChannels.lastIndex) {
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
                    }
                }
            }
        }
    }
}

@Composable
private fun TwitchBrowseTabsBar(
    activeTab: BrowseTab,
    onSelectTab: (BrowseTab) -> Unit,
) {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val density = LocalDensity.current
    var catX by remember { mutableFloatStateOf(0f) }
    var catWidth by remember { mutableFloatStateOf(0f) }
    var liveX by remember { mutableFloatStateOf(0f) }
    var liveWidth by remember { mutableFloatStateOf(0f) }

    val targetX = if (activeTab == BrowseTab.Categories) catX else liveX
    val targetWidth = if (activeTab == BrowseTab.Categories) catWidth else liveWidth
    val animatedX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
        label = "browseTabIndicatorX",
    )
    val animatedWidth by animateFloatAsState(
        targetValue = targetWidth,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
        label = "browseTabIndicatorW",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            BrowseUnderlineTab(
                label = "Categories",
                selected = activeTab == BrowseTab.Categories,
                onClick = { onSelectTab(BrowseTab.Categories) },
                modifier = Modifier.onGloballyPositioned { coords ->
                    catX = coords.positionInParent().x
                    catWidth = coords.size.width.toFloat()
                },
            )
            BrowseUnderlineTab(
                label = "Live Channels",
                selected = activeTab == BrowseTab.LiveChannels,
                onClick = { onSelectTab(BrowseTab.LiveChannels) },
                modifier = Modifier.onGloballyPositioned { coords ->
                    liveX = coords.positionInParent().x
                    liveWidth = coords.size.width.toFloat()
                },
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(2.5.dp)) {
            if (animatedWidth > 0f) {
                Box(
                    modifier = Modifier
                        .width(with(density) { animatedWidth.toDp() })
                        .height(2.5.dp)
                        .graphicsLayer { translationX = animatedX }
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(NitroColors.TwitchPurpleUnderline),
                )
            }
        }
    }
}

@Composable
private fun BrowseUnderlineTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(IntrinsicSize.Max)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) NitroColors.TwitchPurpleActive else NitroColors.TextPrimary,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun TwitchCategoryGridCard(
    category: CategoryUi,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(6.dp))
                .background(NitroColors.Surface),
        ) {
            if (category.boxArtUrl.isNotBlank()) {
                AsyncImage(
                    model = category.boxArtUrl,
                    contentDescription = "${category.name} box art",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = category.name,
            color = NitroColors.TextPrimary,
            fontSize = 13.5.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            LiveDot(size = 6.dp)
            Text(
                text = "${formatViewerCount(category.viewersCount)} Viewers",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = NitroColors.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Normal,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (category.tags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(5.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                category.tags.take(2).forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(NitroColors.ChipSurface)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = tag,
                            color = NitroColors.TextSecondary,
                            fontSize = 10.5.sp,
                            lineHeight = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseLanguageFilterRow(
    selected: BrowseLanguage,
    onSelect: (BrowseLanguage) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items = BrowseLanguage.entries, key = { it.name }) { lang ->
            val isSelected = lang == selected
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .pressScale(interaction)
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) Color.White else NitroColors.ChipSurface)
                    .clickable(interactionSource = interaction, indication = null) {
                        onSelect(lang)
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = lang.label,
                    color = if (isSelected) NitroColors.Background else NitroColors.TextPrimary,
                    fontSize = 13.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun BrowseEmptyState(
    message: String,
    onRetry: () -> Unit,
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
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(
                containerColor = NitroColors.SurfaceElevated,
                contentColor = NitroColors.TextPrimary,
            ),
            shape = RoundedCornerShape(20.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Retry")
        }
    }
}

@Composable
private fun BrowseSearchResultsBody(
    state: HomeUiState,
    bottomContentPadding: Dp = 96.dp,
    onOpenChannel: (String, String, String, String, Long, String, Boolean) -> Unit,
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
                contentPadding = PaddingValues(bottom = maxOf(bottomContentPadding, 16.dp + imeBottom)),
            ) {
                items(
                    items = state.searchResults,
                    key = { it.login },
                ) { item ->
                    val resolvedAvatar = item.avatarUrl.ifBlank { item.thumbnailUrl }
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
                                    resolvedAvatar,
                                    item.isPartner,
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ChannelAvatar(
                            displayName = item.displayName,
                            avatarUrl = resolvedAvatar,
                            size = 40.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                if (item.isLive) {
                                    LiveDot(size = 6.dp)
                                }
                                Text(
                                    text = formatChannelDisplayName(item.displayName, item.login),
                                    color = NitroColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (item.isPartner) {
                                    VerifiedPartnerBadge(size = 14.dp)
                                }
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
