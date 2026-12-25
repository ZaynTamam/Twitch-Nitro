package com.twitchnitro.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.History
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.twitchnitro.app.data.normalizeDirectJumpLogin
import com.twitchnitro.app.player.FeedPreviewController
import com.twitchnitro.app.player.FeedPreviewState
import com.twitchnitro.app.player.ObserveFeedAutoplayPreview
import com.twitchnitro.app.ui.components.CategoryGridSkeleton
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.ScrollEdge
import com.twitchnitro.app.ui.components.ScrollEdgeFadeOverlay
import com.twitchnitro.app.ui.components.StreamFeedSkeletonList
import com.twitchnitro.app.ui.components.VerifiedPartnerBadge
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.components.pressScale
import com.twitchnitro.app.ui.components.rememberNitroShimmerBrush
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
    onEnterSearchMode: () -> Unit = {},
    onExitSearchMode: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit = {},
    onRecordRecentSearch: (String) -> Unit = {},
    onRemoveRecentSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    onRefreshLiveChannels: () -> Unit,
    onToggleFollow: (login: String, displayName: String, avatarUrl: String, isPartner: Boolean) -> Unit,
    onOpenChannel: (login: String, displayName: String, broadcasterId: String, title: String, viewerCount: Long, avatarUrl: String, isPartner: Boolean) -> Unit,
    onOpenChannelProfile: (login: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    var isSearchFieldFocused by remember { mutableStateOf(false) }
    val latestIsSearchFieldFocused by rememberUpdatedState(isSearchFieldFocused)
    val searchTextFieldState = rememberTextFieldState(initialText = state.searchQuery)
    val latestSearchQuery by rememberUpdatedState(state.searchQuery)
    val latestOnSearchQueryChange by rememberUpdatedState(onSearchQueryChange)
    val isSearchActive = state.isSearchActive
    val hasSearchQuery = state.searchQuery.isNotEmpty()
    val hasSelectedCategory = state.selectedBrowseCategory != null && !isSearchActive
    val isSignedOut = state.credentials == null
    val categoriesGridState = rememberLazyGridState()
    val categoryStreamsListState = rememberLazyListState()
    val browseLiveListState = rememberLazyListState()

    val dismissKeyboard: () -> Unit = remember(keyboardController, focusManager) {
        {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(state.searchQuery) {
        if (searchTextFieldState.text.toString() != state.searchQuery) {
            searchTextFieldState.setTextAndPlaceCursorAtEnd(state.searchQuery)
        }
    }

    LaunchedEffect(searchTextFieldState) {
        snapshotFlow { searchTextFieldState.text.toString() }.collect { typed ->
            if (typed != latestSearchQuery) {
                latestOnSearchQueryChange(typed)
            }
        }
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Focus node not yet attached.
            }
            keyboardController?.show()
        }
    }

    val latestOnFeedScroll by rememberUpdatedState(onFeedScrollDelta)
    val isBrowseAtTop by remember(
        isSearchActive,
        hasSelectedCategory,
        state.activeBrowseTab,
        categoriesGridState,
        categoryStreamsListState,
        browseLiveListState,
    ) {
        derivedStateOf {
            when {
                isSearchActive -> true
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

    val keyboardDismissScrollConnection = remember(dismissKeyboard) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput &&
                    kotlin.math.abs(available.y) > 4f &&
                    latestIsSearchFieldFocused
                ) {
                    dismissKeyboard()
                }
                return Offset.Zero
            }
        }
    }

    val isCategoryDetailFeed = hasSelectedCategory && state.categoryStreams.isNotEmpty()
    val isLiveChannelsFeed = !isSearchActive &&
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
    // 2. Active search mode -> closes search cleanly back to Browse
    BackHandler(enabled = hasSelectedCategory) {
        onClearCategory()
    }
    BackHandler(enabled = isSearchActive) {
        dismissKeyboard()
        onExitSearchMode()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NitroColors.Background)
            .statusBarsPadding(),
    ) {
        val searchBarFill = if (NitroColors.isAmoled) Color(0xFF2C2C33) else NitroColors.SearchSurface
        if (isSearchActive) {
            // Active Dedicated Search Header: Chevron (<) + Auto-focused Search field + Inverted Clear (X)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        dismissKeyboard()
                        onExitSearchMode()
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Exit search",
                        tint = NitroColors.TextPrimary,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(modifier = Modifier.width(2.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(searchBarFill)
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "Search",
                                color = NitroColors.TextSecondary,
                                fontSize = 16.sp,
                            )
                        }
                        BasicTextField(
                            state = searchTextFieldState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = NitroColors.TextPrimary,
                                fontSize = 16.sp,
                            ),
                            cursorBrush = SolidColor(NitroColors.TwitchPurpleActive),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onKeyboardAction = {
                                dismissKeyboard()
                                onSubmitSearch(searchTextFieldState.text.toString())
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                                .onFocusChanged { isSearchFieldFocused = it.isFocused },
                        )
                    }
                    if (hasSearchQuery) {
                        IconButton(
                            onClick = {
                                searchTextFieldState.setTextAndPlaceCursorAtEnd("")
                                onSearchQueryChange("")
                                try {
                                    searchFocusRequester.requestFocus()
                                } catch (_: IllegalStateException) {
                                    // Focus node not yet attached.
                                }
                                keyboardController?.show()
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFB4B4C0)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = Color(0xFF18181B),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Inactive Browse Search Bar: tap anywhere to enter dedicated Search mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(searchBarFill)
                    .clickable(onClick = onEnterSearchMode)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search channels",
                    tint = NitroColors.TextPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Search",
                    color = NitroColors.TextSecondary,
                    fontSize = 15.5.sp,
                )
            }
        }

        when {
            isSearchActive -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .nestedScroll(keyboardDismissScrollConnection),
                ) {
                    when (state.searchMode) {
                        SearchMode.Idle -> {
                            BrowseSearchIdleBody(
                                recentSearches = state.recentSearches,
                                bottomPadding = 16.dp,
                                onSelectRecent = { query ->
                                    dismissKeyboard()
                                    onSubmitSearch(query)
                                },
                                onRemoveRecent = onRemoveRecentSearch,
                                onClearRecent = onClearRecentSearches,
                            )
                        }

                        SearchMode.Suggesting -> {
                            BrowseSearchSuggestingBody(
                                state = state,
                                bottomPadding = 16.dp,
                                onSubmitTextQuery = { textQuery ->
                                    dismissKeyboard()
                                    onSubmitSearch(textQuery)
                                },
                                onDirectJumpChannel = { login ->
                                    dismissKeyboard()
                                    onRecordRecentSearch(login)
                                    onExitSearchMode()
                                    onOpenChannelProfile(login)
                                },
                                onRetrySuggestions = {
                                    onSearchQueryChange(state.searchQuery)
                                },
                                onOpenLiveChannel = { item ->
                                    val login = item.login.orEmpty().ifBlank { item.title.lowercase() }
                                    dismissKeyboard()
                                    onRecordRecentSearch(login)
                                    onExitSearchMode()
                                    onOpenChannel(
                                        login,
                                        item.title,
                                        item.id,
                                        item.streamTitle.orEmpty(),
                                        item.viewerCount ?: 0L,
                                        item.imageUrl,
                                        item.isPartner,
                                    )
                                },
                                onOpenCategoryItem = { item ->
                                    dismissKeyboard()
                                    onRecordRecentSearch(item.title)
                                    onExitSearchMode()
                                    onOpenCategory(item.title)
                                },
                                onOpenOfflineChannel = { item ->
                                    val login = item.login.orEmpty().ifBlank { item.title.lowercase() }
                                    dismissKeyboard()
                                    onRecordRecentSearch(login)
                                    onExitSearchMode()
                                    onOpenChannelProfile(login)
                                },
                            )
                        }

                        SearchMode.Submitted -> {
                            BrowseSearchResultsBody(
                                state = state,
                                bottomPadding = 16.dp,
                                onRetry = { onSubmitSearch(state.searchQuery) },
                                onDirectJumpChannel = { login ->
                                    dismissKeyboard()
                                    onRecordRecentSearch(login)
                                    onExitSearchMode()
                                    onOpenChannelProfile(login)
                                },
                                onOpenChannel = { login, displayName, broadcasterId, title, viewerCount, avatarUrl, isPartner ->
                                    dismissKeyboard()
                                    onOpenChannel(
                                        login,
                                        displayName,
                                        broadcasterId,
                                        title,
                                        viewerCount,
                                        avatarUrl,
                                        isPartner,
                                    )
                                },
                                onOpenChannelProfile = { login ->
                                    dismissKeyboard()
                                    onOpenChannelProfile(login)
                                },
                            )
                        }
                    }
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
                                StreamFeedSkeletonList(bottomContentPadding = bottomContentPadding)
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
                                            onOpenChannelProfile = { onOpenChannelProfile(channel.login) },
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
                                        CategoryGridSkeleton(bottomContentPadding = bottomContentPadding)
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
                                                StreamFeedSkeletonList(bottomContentPadding = bottomContentPadding)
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
                                                            onOpenChannelProfile = { onOpenChannelProfile(channel.login) },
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

/**
 * Official Twitch substring highlighting: matched query substring renders Normal weight,
 * while unmatched surrounding/trailing characters render Bold weight for instant scanability.
 */
internal fun buildHighlightedSuggestionText(
    text: String,
    query: String,
): AnnotatedString {
    val cleanQuery = query.trim()
    if (cleanQuery.isEmpty()) {
        return buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text) }
        }
    }
    val matchIdx = text.indexOf(cleanQuery, ignoreCase = true)
    if (matchIdx < 0) {
        return buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text) }
        }
    }
    val matchEnd = (matchIdx + cleanQuery.length).coerceAtMost(text.length)
    return buildAnnotatedString {
        if (matchIdx > 0) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(text.substring(0, matchIdx))
            }
        }
        withStyle(SpanStyle(fontWeight = FontWeight.Normal)) {
            append(text.substring(matchIdx, matchEnd))
        }
        if (matchEnd < text.length) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(text.substring(matchEnd))
            }
        }
    }
}

@Composable
private fun BrowseSearchIdleBody(
    recentSearches: List<String>,
    bottomPadding: Dp,
    onSelectRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
) {
    if (recentSearches.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = NitroColors.TextMuted,
                modifier = Modifier.size(30.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Search channels and categories",
                color = NitroColors.TextSecondary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
    ) {
        item(key = "recent_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recent",
                    color = NitroColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onClearRecent)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Clear",
                        color = NitroColors.TwitchPurpleActive,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        items(
            items = recentSearches,
            key = { "recent_${it.lowercase()}" },
        ) { query ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onSelectRecent(query) }
                    .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = NitroColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = query,
                    color = NitroColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onRemoveRecent(query) },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove recent search",
                        tint = NitroColors.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowseSearchSuggestingBody(
    state: HomeUiState,
    bottomPadding: Dp,
    onSubmitTextQuery: (String) -> Unit,
    onDirectJumpChannel: (String) -> Unit,
    onRetrySuggestions: () -> Unit,
    onOpenLiveChannel: (SearchSuggestionItemUi) -> Unit,
    onOpenCategoryItem: (SearchSuggestionItemUi) -> Unit,
    onOpenOfflineChannel: (SearchSuggestionItemUi) -> Unit,
) {
    val trimmedQuery = state.searchQuery.trim()
    val directJumpLogin = remember(state.searchQuery) { normalizeDirectJumpLogin(state.searchQuery) }
    val textRows = remember(trimmedQuery, state.searchTextSuggestions) {
        buildList {
            if (trimmedQuery.isNotEmpty()) {
                add(trimmedQuery)
            }
            val seen = mutableSetOf(trimmedQuery.lowercase())
            for (suggestion in state.searchTextSuggestions) {
                val clean = suggestion.trim()
                if (clean.isNotEmpty() && seen.add(clean.lowercase())) {
                    add(clean)
                    if (size >= 3) break
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
    ) {
        // 1. Text query suggestions (magnifying glass aligned with entity column)
        items(
            items = textRows,
            key = { "text_${it.lowercase()}" },
        ) { textSuggestion ->
            val highlighted = remember(textSuggestion, trimmedQuery) {
                buildHighlightedSuggestionText(textSuggestion, trimmedQuery)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable { onSubmitTextQuery(textSuggestion) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.width(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = NitroColors.TextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = highlighted,
                    color = NitroColors.TextPrimary,
                    fontSize = 15.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 2. Direct jump row ("Go to <login>") — flush-left, preserved even on network error
        if (directJumpLogin != null) {
            item(key = "direct_jump_$directJumpLogin") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable { onDirectJumpChannel(directJumpLogin) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Go to $directJumpLogin",
                        color = NitroColors.TextPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 3. Delayed shimmer rows (only when >150ms & no items shown yet)
        if (state.showSuggestionsShimmer && state.searchSuggestionItems.isEmpty()) {
            item(key = "suggestions_shimmer") {
                SearchSuggestionShimmerList()
            }
        }

        // 4. Inline friendly network error (never hides Go to <login>)
        if (state.suggestionError != null && state.searchSuggestionItems.isEmpty()) {
            item(key = "suggestions_error") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = state.suggestionError,
                        color = NitroColors.TextSecondary,
                        fontSize = 13.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onRetrySuggestions)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Retry",
                            color = NitroColors.TwitchPurpleActive,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // 5. Mixed autocomplete items (zero dividers, ~56dp pitch)
        itemsIndexed(
            items = state.searchSuggestionItems,
            key = { index, item ->
                "item_${item.kind.name}_${item.id.ifBlank { item.login ?: item.title }}_$index"
            },
        ) { _, item ->
            when (item.kind) {
                SearchSuggestionKindUi.LiveChannel -> {
                    LiveChannelSuggestionRow(
                        item = item,
                        query = trimmedQuery,
                        onClick = { onOpenLiveChannel(item) },
                    )
                }

                SearchSuggestionKindUi.Category -> {
                    CategorySuggestionRow(
                        item = item,
                        query = trimmedQuery,
                        onClick = { onOpenCategoryItem(item) },
                    )
                }

                SearchSuggestionKindUi.OfflineChannel -> {
                    OfflineChannelSuggestionRow(
                        item = item,
                        query = trimmedQuery,
                        onClick = { onOpenOfflineChannel(item) },
                    )
                }
            }
        }
    }
}

private val SearchSuggestionSubtitleColor = Color(0xFFC4C4CE)

@Composable
private fun LiveChannelSuggestionRow(
    item: SearchSuggestionItemUi,
    query: String,
    onClick: () -> Unit,
) {
    val highlightedTitle = remember(item.title, query) {
        buildHighlightedSuggestionText(item.title, query)
    }
    val subtitleText = remember(item.subtitle, item.streamTitle) {
        listOfNotNull(
            item.subtitle?.takeIf { it.isNotBlank() },
            item.streamTitle?.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "Live" }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .border(width = 1.5.dp, color = NitroColors.LiveRed, shape = CircleShape)
                .padding(2.5.dp),
            contentAlignment = Alignment.Center,
        ) {
            ChannelAvatar(
                displayName = item.title,
                avatarUrl = item.imageUrl,
                size = 35.dp,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = highlightedTitle,
                    color = NitroColors.TextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.isPartner) {
                    VerifiedPartnerBadge(size = 14.dp)
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitleText,
                color = SearchSuggestionSubtitleColor,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            LiveDot(size = 7.dp)
            val viewers = item.viewerCount ?: 0L
            if (viewers > 0L) {
                Text(
                    text = formatViewerCount(viewers),
                    color = NitroColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CategorySuggestionRow(
    item: SearchSuggestionItemUi,
    query: String,
    onClick: () -> Unit,
) {
    val highlightedTitle = remember(item.title, query) {
        buildHighlightedSuggestionText(item.title, query)
    }
    val subtitleText = remember(item.viewerCount) {
        val viewers = item.viewerCount
        if (viewers != null && viewers > 0L) {
            "Category · ${formatViewerCount(viewers)} Viewers"
        } else {
            "Category"
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.width(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(45.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(NitroColors.Surface),
            ) {
                if (item.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.imageUrl,
                        contentDescription = "${item.title} box art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = highlightedTitle,
                color = NitroColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitleText,
                color = SearchSuggestionSubtitleColor,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OfflineChannelSuggestionRow(
    item: SearchSuggestionItemUi,
    query: String,
    onClick: () -> Unit,
) {
    val highlightedTitle = remember(item.title, query) {
        buildHighlightedSuggestionText(item.title, query)
    }
    val subtitleText = remember(item.followerCount) {
        val followers = item.followerCount
        if (followers != null && followers > 0L) {
            "Channel · ${formatViewerCount(followers)} Followers"
        } else {
            "Channel"
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelAvatar(
            displayName = item.title,
            avatarUrl = item.imageUrl,
            size = 40.dp,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = highlightedTitle,
                    color = NitroColors.TextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.isPartner) {
                    VerifiedPartnerBadge(size = 14.dp)
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitleText,
                color = SearchSuggestionSubtitleColor,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchSuggestionShimmerList() {
    val shimmer = rememberNitroShimmerBrush()
    Column(modifier = Modifier.fillMaxWidth()) {
        repeat(4) { index ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(shimmer),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (index % 2 == 0) 0.45f else 0.36f)
                            .height(13.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (index % 2 == 0) 0.68f else 0.54f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowseSearchResultsBody(
    state: HomeUiState,
    bottomPadding: Dp = 24.dp,
    onRetry: () -> Unit = {},
    onDirectJumpChannel: (String) -> Unit = {},
    onOpenChannel: (String, String, String, String, Long, String, Boolean) -> Unit,
    onOpenChannelProfile: (String) -> Unit = {},
) {
    val directJumpLogin = remember(state.searchQuery) { normalizeDirectJumpLogin(state.searchQuery) }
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
            BrowseEmptyState(
                message = state.searchError,
                onRetry = onRetry,
            )
        }

        state.searchResults.isEmpty() -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "No matching channels for \"${state.searchQuery.trim()}\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NitroColors.TextSecondary,
                )
                if (directJumpLogin != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { onDirectJumpChannel(directJumpLogin) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NitroColors.SurfaceElevated,
                            contentColor = NitroColors.TextPrimary,
                        ),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Text("Go to $directJumpLogin")
                    }
                }
            }
        }

        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
            ) {
                itemsIndexed(
                    items = state.searchResults,
                    key = { index, item -> "res_${item.login.lowercase()}_$index" },
                ) { _, item ->
                    val resolvedAvatar = item.avatarUrl.ifBlank { item.thumbnailUrl }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (item.isLive) {
                                    onOpenChannel(
                                        item.login,
                                        item.displayName,
                                        item.broadcasterId,
                                        item.title,
                                        item.viewerCount,
                                        resolvedAvatar,
                                        item.isPartner,
                                    )
                                } else {
                                    onOpenChannelProfile(item.login)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = if (item.isLive) {
                                Modifier
                                    .size(40.dp)
                                    .border(width = 1.5.dp, color = NitroColors.LiveRed, shape = CircleShape)
                                    .padding(2.5.dp)
                                    .clickable { onOpenChannelProfile(item.login) }
                            } else {
                                Modifier
                                    .size(40.dp)
                                    .clickable { onOpenChannelProfile(item.login) }
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            ChannelAvatar(
                                displayName = item.displayName,
                                avatarUrl = resolvedAvatar,
                                size = if (item.isLive) 35.dp else 40.dp,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = formatChannelDisplayName(item.displayName, item.login),
                                    color = NitroColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .clickable { onOpenChannelProfile(item.login) },
                                )
                                if (item.isPartner) {
                                    VerifiedPartnerBadge(size = 14.dp)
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
                        if (item.isLive) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                LiveDot(size = 7.dp)
                                if (item.viewerCount > 0L) {
                                    Text(
                                        text = formatViewerCount(item.viewerCount),
                                        color = NitroColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        } else {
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
