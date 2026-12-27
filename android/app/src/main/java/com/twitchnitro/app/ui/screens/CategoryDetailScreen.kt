package com.twitchnitro.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.twitchnitro.app.data.DIRECTORY_LANGUAGE_OPTIONS
import com.twitchnitro.app.data.DirectorySortUi
import com.twitchnitro.app.data.formatStreamLanguageLabel
import com.twitchnitro.app.data.hasActiveDirectoryFilter
import com.twitchnitro.app.data.normalizeFilterTag
import com.twitchnitro.app.player.FeedPreviewController
import com.twitchnitro.app.player.FeedPreviewState
import com.twitchnitro.app.player.FeedPreviewTextureSurface
import com.twitchnitro.app.player.ObserveFeedAutoplayPreview
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.ScrollEdge
import com.twitchnitro.app.ui.components.ScrollEdgeFadeOverlay
import com.twitchnitro.app.ui.components.rememberLiveThumbnailRequest
import com.twitchnitro.app.ui.components.VerifiedPartnerBadge
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.components.pressScale
import com.twitchnitro.app.ui.components.rememberNitroShimmerBrush
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

private val DirectoryMenuBgDark = Color(0xFF1A1A1E)
private val DirectoryMenuBgAmoled = Color(0xFF141418)
private val DirectoryMenuDivider = Color(0xFF2F2F35)
private val DirectorySubtitleColor = Color(0xFFC8C8D0)

/**
 * Full Category Detail Screen (Phase E3):
 * - Top bar (`<` back, local Follow heart toggle with haptic)
 * - Category header (3:4 box art, title, Viewers · Followers, scrollable tag pills)
 * - Sticky 3-tab bar (`Home` | `Videos` | `Clips`) with sliding underline & Sort/Filter sliders icon
 * - `Home`: `Recent Clips` horizontal 16:9 carousel + `Live Channels` filtered vertical feed
 * - `Videos`: Past Broadcasts feeding directly into E1B in-app VOD Player
 * - `Clips`: 4 period chips (`24h`/`7d`/`30d`/`All`) feeding directly into E1B in-app Clip Player
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryDetailScreen(
    state: CategoryDetailUiState,
    isFollowingCategory: Boolean,
    localFavoriteLogins: Set<String>,
    canToggleLocalChannelFollow: Boolean,
    previewController: FeedPreviewController? = null,
    previewState: FeedPreviewState = FeedPreviewState(),
    autoplayPreviewEnabled: Boolean = false,
    longPressPreviewEnabled: Boolean = false,
    bottomContentPadding: Dp = 96.dp,
    onFeedScrollDelta: (scrollDownDeltaPx: Float, isAtTop: Boolean) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onToggleFollowCategory: () -> Unit,
    onSelectTab: (CategoryDetailTab) -> Unit,
    onSelectSortOrder: (DirectorySortUi) -> Unit,
    onApplyFilters: (languageCode: String?, tag: String?) -> Unit,
    onClearLanguageFilter: () -> Unit,
    onClearTagFilter: () -> Unit,
    onResetFilters: () -> Unit,
    onSelectClipPeriod: (ClipPeriodFilter) -> Unit,
    onRefresh: () -> Unit,
    onRetryDetail: () -> Unit,
    onRetryStreams: () -> Unit,
    onRetryVideos: () -> Unit,
    onRetryClips: () -> Unit,
    onToggleFollowChannel: (login: String, displayName: String, avatarUrl: String, isPartner: Boolean) -> Unit,
    onOpenLiveChannel: (login: String, displayName: String, broadcasterId: String, title: String, viewerCount: Long, avatarUrl: String, isPartner: Boolean) -> Unit,
    onOpenChannelProfile: (login: String) -> Unit,
    onOpenVod: (CategoryVideoUi) -> Unit,
    onOpenClip: (CategoryClipUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val listState = rememberLazyListState()
    var showFilterSheet by remember { mutableStateOf(false) }

    val latestOnFeedScroll by rememberUpdatedState(onFeedScrollDelta)
    val isAtTop by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }
    LaunchedEffect(isAtTop) {
        if (isAtTop) {
            latestOnFeedScroll(0f, true)
        }
    }
    val latestIsAtTop by rememberUpdatedState(isAtTop)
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

    val isTabBarStuck by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex >= 2 }
    }
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val stickyTopInset by animateDpAsState(
        targetValue = if (isTabBarStuck) statusBarTopDp else 0.dp,
        animationSpec = NitroMotion.fastEffectsSpec(reduceMotion),
        label = "categoryStickyTopInset",
    )

    ObserveFeedAutoplayPreview(
        listState = listState,
        enabled = autoplayPreviewEnabled &&
            state.activeTab == CategoryDetailTab.Home &&
            state.liveChannels.isNotEmpty(),
        previewController = previewController,
        listKey = Triple(
            state.categoryName,
            state.sortOrder,
            state.selectedLanguage to state.selectedTag,
        ),
    )

    val hasActiveFilter = hasActiveDirectoryFilter(
        sort = state.sortOrder,
        languageCode = state.selectedLanguage,
        tag = state.selectedTag,
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NitroColors.Background)
            .nestedScroll(chromeScrollConnection),
    ) {
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding),
            ) {
                // Item 0: Seamless top bar (< Back, Follow Heart)
                item(key = "__category_top_bar__") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Back",
                                tint = NitroColors.TextPrimary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleFollowCategory()
                            },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                imageVector = if (isFollowingCategory) {
                                    Icons.Rounded.Favorite
                                } else {
                                    Icons.Outlined.FavoriteBorder
                                },
                                contentDescription = if (isFollowingCategory) {
                                    "Unfollow category"
                                } else {
                                    "Follow category"
                                },
                                tint = if (isFollowingCategory) {
                                    NitroColors.TwitchPurplePrimary
                                } else {
                                    NitroColors.TextPrimary
                                },
                                modifier = Modifier.size(23.dp),
                            )
                        }
                    }
                }

                // Item 1: Category Header (Box Art + Title + Stats + Tag Pills)
                item(key = "__category_header__") {
                    CategoryDetailHeaderBlock(
                        categoryName = state.categoryName,
                        detail = state.detail,
                        isLoading = state.isLoadingDetail,
                        errorMessage = state.detailError,
                        onRetry = onRetryDetail,
                    )
                }

                // Item 2: Sticky 3-Tab Bar (Home | Videos | Clips) + Sort/Filter sliders icon
                stickyHeader(key = "__category_sticky_tabs__") {
                    CategoryStickyTabsBar(
                        activeTab = state.activeTab,
                        sortOrder = state.sortOrder,
                        selectedLanguage = state.selectedLanguage,
                        selectedTag = state.selectedTag,
                        topInsetPadding = stickyTopInset.coerceAtLeast(0.dp),
                        onSelectTab = onSelectTab,
                        onSelectSortOrder = onSelectSortOrder,
                        onOpenFilters = { showFilterSheet = true },
                    )
                }

                when (state.activeTab) {
                    CategoryDetailTab.Home -> {
                        if (hasActiveFilter) {
                            item(key = "__category_active_filters__") {
                                ActiveDirectoryFilterStrip(
                                    sortOrder = state.sortOrder,
                                    selectedLanguage = state.selectedLanguage,
                                    selectedTag = state.selectedTag,
                                    onClearSort = { onSelectSortOrder(DirectorySortUi.Recommended) },
                                    onClearLanguage = onClearLanguageFilter,
                                    onClearTag = onClearTagFilter,
                                )
                            }
                        }

                        if (state.recentClips.isNotEmpty()) {
                            item(key = "__category_recent_clips_section__") {
                                CategoryRecentClipsShelf(
                                    clips = state.recentClips,
                                    onOpenClip = onOpenClip,
                                )
                            }
                        }

                        item(key = "__category_live_header__") {
                            Text(
                                text = "Live Channels",
                                color = NitroColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 18.dp,
                                    bottom = 10.dp,
                                ),
                            )
                        }

                        when {
                            state.isLoadingStreams && state.liveChannels.isEmpty() -> {
                                item(key = "__category_streams_skeleton__") {
                                    CategoryInlineStreamSkeleton()
                                }
                            }

                            state.liveChannels.isEmpty() -> {
                                item(key = "__category_streams_empty__") {
                                    CategorySectionMessage(
                                        message = state.streamsError ?: if (hasActiveFilter) {
                                            "No live channels match your current filters."
                                        } else {
                                            "No live channels in ${state.detail?.displayName ?: state.categoryName}."
                                        },
                                        actionLabel = if (hasActiveFilter && state.streamsError == null) {
                                            "Reset filters"
                                        } else {
                                            "Retry"
                                        },
                                        onAction = if (hasActiveFilter && state.streamsError == null) {
                                            onResetFilters
                                        } else {
                                            onRetryStreams
                                        },
                                    )
                                }
                            }

                            else -> {
                                itemsIndexed(
                                    items = state.liveChannels,
                                    key = { _, channel -> channel.login },
                                ) { index, channel ->
                                    val isChannelFollowed = channel.login.lowercase() in localFavoriteLogins
                                    BrowseDirectoryStreamCard(
                                        channel = channel,
                                        thumbnailRefreshToken = state.thumbnailRefreshToken,
                                        showCategoryPill = false,
                                        previewController = previewController,
                                        previewState = previewState,
                                        longPressPeekEnabled = longPressPreviewEnabled,
                                        isFollowing = isChannelFollowed,
                                        onToggleFollow = if (canToggleLocalChannelFollow) {
                                            {
                                                onToggleFollowChannel(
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
                                            onOpenLiveChannel(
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
                                    if (index < state.liveChannels.lastIndex) {
                                        TwitchStreamCardSeparator()
                                    }
                                }
                            }
                        }
                    }

                    CategoryDetailTab.Videos -> {
                        when {
                            state.isLoadingVideos && state.videos.isEmpty() -> {
                                item(key = "__category_videos_skeleton__") {
                                    CategoryMediaListSkeleton()
                                }
                            }

                            state.videos.isEmpty() -> {
                                item(key = "__category_videos_empty__") {
                                    CategorySectionMessage(
                                        message = state.videosError ?: "No recent videos found.",
                                        actionLabel = if (state.videosError != null) "Retry" else null,
                                        onAction = if (state.videosError != null) onRetryVideos else null,
                                    )
                                }
                            }

                            else -> {
                                items(
                                    items = state.videos,
                                    key = { "cat_vid_${it.id}" },
                                ) { video ->
                                    CategoryVideoRowCard(
                                        video = video,
                                        onClick = { onOpenVod(video) },
                                    )
                                }
                            }
                        }
                    }

                    CategoryDetailTab.Clips -> {
                        item(key = "__category_clip_periods__") {
                            CategoryClipPeriodRow(
                                activePeriod = state.activeClipPeriod,
                                onSelectPeriod = onSelectClipPeriod,
                            )
                        }

                        when {
                            state.isLoadingClips && state.clips.isEmpty() -> {
                                item(key = "__category_clips_skeleton__") {
                                    CategoryMediaListSkeleton()
                                }
                            }

                            state.clips.isEmpty() -> {
                                val offerAllTime = state.clipsError == null &&
                                    state.activeClipPeriod == ClipPeriodFilter.LastMonth
                                item(key = "__category_clips_empty__") {
                                    CategorySectionMessage(
                                        message = state.clipsError
                                            ?: "No clips found for ${state.activeClipPeriod.label}.",
                                        actionLabel = when {
                                            state.clipsError != null -> "Retry"
                                            offerAllTime -> "Show all-time clips"
                                            else -> null
                                        },
                                        onAction = when {
                                            state.clipsError != null -> onRetryClips
                                            offerAllTime -> ({ onSelectClipPeriod(ClipPeriodFilter.AllTime) })
                                            else -> null
                                        },
                                    )
                                }
                            }

                            else -> {
                                items(
                                    items = state.clips,
                                    key = { "cat_clip_${it.slug}" },
                                ) { clip ->
                                    CategoryClipRowCard(
                                        clip = clip,
                                        onClick = { onOpenClip(clip) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        ScrollEdgeFadeOverlay(
            edge = ScrollEdge.Bottom,
            height = 104.dp,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    if (showFilterSheet) {
        DirectoryFilterBottomSheet(
            selectedLanguage = state.selectedLanguage,
            selectedTag = state.selectedTag,
            onDismiss = { showFilterSheet = false },
            onApply = { lang, tag ->
                showFilterSheet = false
                onApplyFilters(lang, tag)
            },
            onReset = {
                showFilterSheet = false
                onResetFilters()
            },
        )
    }
}

@Composable
private fun CategoryDetailHeaderBlock(
    categoryName: String,
    detail: CategoryDetailUi?,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
) {
    if (isLoading && detail == null) {
        val shimmer = rememberNitroShimmerBrush()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .width(76.dp)
                    .height(102.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(shimmer),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmer),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmer),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .height(24.dp)
                                .clip(CircleShape)
                                .background(shimmer),
                        )
                    }
                }
            }
        }
        return
    }

    val title = detail?.displayName?.ifBlank { categoryName } ?: categoryName
    val statsLine = remember(detail?.viewerCount, detail?.followerCount) {
        if (detail == null) {
            ""
        } else {
            val viewers = "${formatViewerCount(detail.viewerCount)} Viewers"
            val followers = detail.followerCount?.takeIf { it > 0L }?.let {
                "${formatFollowerCount(it)} Followers"
            }
            if (followers != null) "$viewers · $followers" else viewers
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .width(76.dp)
                    .height(102.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(NitroColors.Surface),
            ) {
                val artUrl = detail?.boxArtUrl.orEmpty()
                if (artUrl.isNotBlank()) {
                    AsyncImage(
                        model = artUrl,
                        contentDescription = "$title box art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = NitroColors.TextPrimary,
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (statsLine.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = statsLine,
                        color = DirectorySubtitleColor,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = errorMessage,
                            color = NitroColors.TextSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = "Retry",
                            color = NitroColors.TwitchPurpleActive,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(onClick = onRetry),
                        )
                    }
                }
                val tags = detail?.tags.orEmpty().take(6)
                if (tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(9.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(items = tags, key = { it.lowercase() }) { tag ->
                            Box(
                                modifier = Modifier
                                    .height(25.dp)
                                    .clip(CircleShape)
                                    .background(NitroColors.ChipSurface)
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tag,
                                    color = NitroColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryStickyTabsBar(
    activeTab: CategoryDetailTab,
    sortOrder: DirectorySortUi,
    selectedLanguage: String?,
    selectedTag: String?,
    topInsetPadding: Dp,
    onSelectTab: (CategoryDetailTab) -> Unit,
    onSelectSortOrder: (DirectorySortUi) -> Unit,
    onOpenFilters: () -> Unit,
) {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val density = LocalDensity.current
    var homeX by remember { mutableFloatStateOf(0f) }
    var homeW by remember { mutableFloatStateOf(0f) }
    var videosX by remember { mutableFloatStateOf(0f) }
    var videosW by remember { mutableFloatStateOf(0f) }
    var clipsX by remember { mutableFloatStateOf(0f) }
    var clipsW by remember { mutableFloatStateOf(0f) }

    val targetX = when (activeTab) {
        CategoryDetailTab.Home -> homeX
        CategoryDetailTab.Videos -> videosX
        CategoryDetailTab.Clips -> clipsX
    }
    val targetW = when (activeTab) {
        CategoryDetailTab.Home -> homeW
        CategoryDetailTab.Videos -> videosW
        CategoryDetailTab.Clips -> clipsW
    }
    val animatedX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
        label = "categoryTabIndicatorX",
    )
    val animatedW by animateFloatAsState(
        targetValue = targetW,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
        label = "categoryTabIndicatorW",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NitroColors.Background)
            .padding(top = topInsetPadding.coerceAtLeast(0.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    CategoryTabLabel(
                        label = CategoryDetailTab.Home.label,
                        selected = activeTab == CategoryDetailTab.Home,
                        onClick = { onSelectTab(CategoryDetailTab.Home) },
                        modifier = Modifier.onGloballyPositioned { c ->
                            homeX = c.positionInParent().x
                            homeW = c.size.width.toFloat()
                        },
                    )
                    CategoryTabLabel(
                        label = CategoryDetailTab.Videos.label,
                        selected = activeTab == CategoryDetailTab.Videos,
                        onClick = { onSelectTab(CategoryDetailTab.Videos) },
                        modifier = Modifier.onGloballyPositioned { c ->
                            videosX = c.positionInParent().x
                            videosW = c.size.width.toFloat()
                        },
                    )
                    CategoryTabLabel(
                        label = CategoryDetailTab.Clips.label,
                        selected = activeTab == CategoryDetailTab.Clips,
                        onClick = { onSelectTab(CategoryDetailTab.Clips) },
                        modifier = Modifier.onGloballyPositioned { c ->
                            clipsX = c.positionInParent().x
                            clipsW = c.size.width.toFloat()
                        },
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                ) {
                    if (animatedW > 0f) {
                        Box(
                            modifier = Modifier
                                .width(with(density) { animatedW.toDp() })
                                .height(2.5.dp)
                                .graphicsLayer { translationX = animatedX }
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(NitroColors.TwitchPurpleActive),
                        )
                    }
                }
            }
            if (activeTab == CategoryDetailTab.Home) {
                DirectorySortFilterButton(
                    sortOrder = sortOrder,
                    selectedLanguage = selectedLanguage,
                    selectedTag = selectedTag,
                    onSelectSortOrder = onSelectSortOrder,
                    onOpenFilters = onOpenFilters,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.Hairline)
    }
}

@Composable
private fun CategoryTabLabel(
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
            fontSize = 16.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun CategoryRecentClipsShelf(
    clips: List<CategoryClipUi>,
    onOpenClip: (CategoryClipUi) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Recent Clips",
            color = NitroColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = clips,
                key = { "recent_clip_${it.slug}" },
            ) { clip ->
                val interaction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .width(214.dp)
                        .pressScale(interaction)
                        .clickable(interactionSource = interaction, indication = null) {
                            onOpenClip(clip)
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(NitroColors.Surface),
                    ) {
                        if (clip.thumbnailUrl.isNotBlank()) {
                            AsyncImage(
                                model = clip.thumbnailUrl,
                                contentDescription = clip.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xA6000000))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "Clip",
                                color = NitroColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        if (clip.durationSeconds > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xBF000000))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = formatMediaDuration(clip.durationSeconds.toLong()),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = clip.title.ifBlank { "Untitled Clip" },
                        color = NitroColors.TextPrimary,
                        fontSize = 13.5.sp,
                        lineHeight = 17.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = clip.channelDisplayName.ifBlank { clip.channelLogin },
                        color = DirectorySubtitleColor,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryClipPeriodRow(
    activePeriod: ClipPeriodFilter,
    onSelectPeriod: (ClipPeriodFilter) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items = ClipPeriodFilter.entries, key = { it.name }) { period ->
            val selected = period == activePeriod
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .pressScale(interaction)
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else NitroColors.ChipSurface)
                    .clickable(interactionSource = interaction, indication = null) {
                        onSelectPeriod(period)
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = period.label,
                    color = if (selected) NitroColors.Background else NitroColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CategoryVideoRowCard(
    video: CategoryVideoUi,
    onClick: () -> Unit,
) {
    val isProcessingThumb = remember(video.thumbnailUrl) {
        video.thumbnailUrl.isBlank() || video.thumbnailUrl.contains("404_processing", ignoreCase = true)
    }
    val metaLine = remember(video.viewCount, video.createdAt) {
        val views = "${formatViewerCount(video.viewCount)} views"
        val rel = formatRelativeDate(video.createdAt)
        if (rel.isNotEmpty()) "$views · $rel" else views
    }
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(148.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(6.dp))
                .background(NitroColors.SurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (isProcessingThumb) {
                Icon(
                    imageVector = Icons.Outlined.Videocam,
                    contentDescription = null,
                    tint = NitroColors.TextMuted,
                    modifier = Modifier.size(26.dp),
                )
            } else {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (video.lengthSeconds > 0L) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xC8000000))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = formatMediaDuration(video.lengthSeconds),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title.ifBlank { "Past Broadcast" },
                color = NitroColors.TextPrimary,
                fontSize = 14.sp,
                lineHeight = 18.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = video.channelDisplayName.ifBlank { video.channelLogin },
                    color = DirectorySubtitleColor,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (video.channelIsPartner) {
                    VerifiedPartnerBadge(size = 13.dp)
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metaLine,
                color = NitroColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CategoryClipRowCard(
    clip: CategoryClipUi,
    onClick: () -> Unit,
) {
    val metaLine = remember(clip.viewCount, clip.createdAt) {
        val views = "${formatViewerCount(clip.viewCount)} views"
        val rel = formatRelativeDate(clip.createdAt)
        if (rel.isNotEmpty()) "$views · $rel" else views
    }
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(148.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(6.dp))
                .background(NitroColors.SurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (clip.thumbnailUrl.isNotBlank()) {
                AsyncImage(
                    model = clip.thumbnailUrl,
                    contentDescription = clip.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (clip.durationSeconds > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xC8000000))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = formatMediaDuration(clip.durationSeconds.toLong()),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = clip.title.ifBlank { "Untitled Clip" },
                color = NitroColors.TextPrimary,
                fontSize = 14.sp,
                lineHeight = 18.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = clip.channelDisplayName.ifBlank { clip.channelLogin },
                    color = DirectorySubtitleColor,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (clip.channelIsPartner) {
                    VerifiedPartnerBadge(size = 13.dp)
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metaLine,
                color = NitroColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!clip.curatorName.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Clipped by ${clip.curatorName}",
                    color = NitroColors.TextMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CategoryInlineStreamSkeleton() {
    val shimmer = rememberNitroShimmerBrush()
    Column(modifier = Modifier.fillMaxWidth()) {
        repeat(2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.52f)
                    .background(shimmer),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(shimmer),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun CategoryMediaListSkeleton() {
    val shimmer = rememberNitroShimmerBrush()
    Column(modifier = Modifier.fillMaxWidth()) {
        repeat(5) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .width(148.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(shimmer),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.5f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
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
private fun CategorySectionMessage(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            color = NitroColors.TextSecondary,
            fontSize = 14.sp,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onAction,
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
                Text(actionLabel)
            }
        }
    }
}

// --- Shared Phase E3 Directory Controls & Polished Stream Card ---

@Composable
internal fun DirectorySortFilterButton(
    sortOrder: DirectorySortUi,
    selectedLanguage: String?,
    selectedTag: String?,
    onSelectSortOrder: (DirectorySortUi) -> Unit,
    onOpenFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val hasActiveFilter = hasActiveDirectoryFilter(sortOrder, selectedLanguage, selectedTag)
    val menuBg = if (NitroColors.isAmoled) DirectoryMenuBgAmoled else DirectoryMenuBgDark

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = "Sort and filter",
                    tint = NitroColors.TextPrimary,
                    modifier = Modifier.size(22.dp),
                )
                if (hasActiveFilter) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-3).dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(NitroColors.TwitchPurplePrimary),
                    )
                }
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = menuBg,
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 8.dp,
            modifier = Modifier.widthIn(min = 292.dp, max = 330.dp),
        ) {
            val sortEntries = listOf(
                DirectorySortUi.ViewersDesc to Icons.Rounded.South,
                DirectorySortUi.ViewersAsc to Icons.Rounded.North,
                DirectorySortUi.RecentlyStarted to Icons.Outlined.Schedule,
                DirectorySortUi.Recommended to Icons.Outlined.AutoAwesome,
            )
            sortEntries.forEach { (option, icon) ->
                val isSelected = option == sortOrder
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            color = NitroColors.TextPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = DirectorySubtitleColor,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = NitroColors.TextPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelectSortOrder(option)
                    },
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                )
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = DirectoryMenuDivider,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = "Filters",
                        color = NitroColors.TextPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Tag,
                        contentDescription = null,
                        tint = DirectorySubtitleColor,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    expanded = false
                    onOpenFilters()
                },
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DirectoryFilterBottomSheet(
    selectedLanguage: String?,
    selectedTag: String?,
    onDismiss: () -> Unit,
    onApply: (languageCode: String?, tag: String?) -> Unit,
    onReset: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
    )
    LaunchedEffect(sheetState) {
        sheetState.expand()
    }
    var draftLanguage by remember(selectedLanguage) { mutableStateOf(selectedLanguage) }
    val tagFieldState = rememberTextFieldState(initialText = selectedTag.orEmpty())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NitroColors.Surface,
        contentColor = NitroColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(
                text = "Filters",
                color = NitroColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Language",
                color = DirectorySubtitleColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                DIRECTORY_LANGUAGE_OPTIONS.forEach { option ->
                    val isSelected = draftLanguage == option.code
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .pressScale(interaction)
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) Color.White else NitroColors.ChipSurface)
                            .clickable(interactionSource = interaction, indication = null) {
                                draftLanguage = option.code
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = option.label,
                            color = if (isSelected) NitroColors.Background else NitroColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Tag (optional)",
                color = DirectorySubtitleColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(NitroColors.InputSurface)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tag,
                    contentDescription = null,
                    tint = NitroColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (tagFieldState.text.isEmpty()) {
                        Text(
                            text = "e.g. VTuber, FPS",
                            color = NitroColors.TextMuted,
                            fontSize = 14.5.sp,
                        )
                    }
                    BasicTextField(
                        state = tagFieldState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = NitroColors.TextPrimary,
                            fontSize = 14.5.sp,
                        ),
                        cursorBrush = SolidColor(NitroColors.TwitchPurpleActive),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (tagFieldState.text.isNotEmpty()) {
                    IconButton(
                        onClick = { tagFieldState.setTextAndPlaceCursorAtEnd("") },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear tag",
                            tint = NitroColors.TextSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = NitroColors.TextPrimary,
                    ),
                ) {
                    Text("Reset", fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = {
                        onApply(
                            draftLanguage,
                            normalizeFilterTag(tagFieldState.text.toString()),
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NitroColors.TwitchPurplePrimary,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Apply", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun ActiveDirectoryFilterStrip(
    sortOrder: DirectorySortUi,
    selectedLanguage: String?,
    selectedTag: String?,
    onClearSort: () -> Unit,
    onClearLanguage: () -> Unit,
    onClearTag: () -> Unit,
) {
    val languageLabel = remember(selectedLanguage) {
        formatStreamLanguageLabel(selectedLanguage)
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (sortOrder != DirectorySortUi.Recommended) {
            item(key = "chip_sort") {
                RemovableFilterChip(
                    label = sortOrder.label,
                    onRemove = onClearSort,
                )
            }
        }
        if (languageLabel != null) {
            item(key = "chip_lang") {
                RemovableFilterChip(
                    label = languageLabel,
                    onRemove = onClearLanguage,
                )
            }
        }
        if (!selectedTag.isNullOrBlank()) {
            item(key = "chip_tag") {
                RemovableFilterChip(
                    label = "#$selectedTag",
                    onRemove = onClearTag,
                )
            }
        }
    }
}

@Composable
private fun RemovableFilterChip(
    label: String,
    onRemove: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .pressScale(interaction)
            .height(30.dp)
            .clip(CircleShape)
            .background(NitroColors.ChipSurface)
            .clickable(interactionSource = interaction, indication = null, onClick = onRemove)
            .padding(start = 11.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = label,
            color = NitroColors.TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Remove $label filter",
            tint = NitroColors.TextSecondary,
            modifier = Modifier.size(14.dp),
        )
    }
}

/**
 * Browse & Category Detail stream card with full FeedPreview support, language pill,
 * and 3-dot vertical overflow menu (`Open channel`, `Follow`/`Unfollow`, `Share channel`, `Copy link`).
 * Keeps `HomeScreen.kt`'s `TwitchStreamCard` untouched.
 */
@Composable
internal fun BrowseDirectoryStreamCard(
    channel: LiveChannelUi,
    thumbnailRefreshToken: Long = 0L,
    showCategoryPill: Boolean = true,
    previewController: FeedPreviewController? = null,
    previewState: FeedPreviewState = FeedPreviewState(),
    longPressPeekEnabled: Boolean = false,
    isFollowing: Boolean = false,
    onToggleFollow: (() -> Unit)? = null,
    onClick: () -> Unit,
    onOpenChannelProfile: () -> Unit,
) {
    val context = LocalContext.current
    var showOverflowMenu by remember { mutableStateOf(false) }
    val languageLabel = remember(channel.language) { formatStreamLanguageLabel(channel.language) }
    val isPreviewTarget = previewController != null &&
        previewState.activeLogin.equals(channel.login, ignoreCase = true)
    val isPreviewRendering = isPreviewTarget && previewState.isRenderingFirstFrame
    val previewAlpha by animateFloatAsState(
        targetValue = if (isPreviewRendering) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "browsePreviewCrossfade",
    )
    val menuBg = if (NitroColors.isAmoled) DirectoryMenuBgAmoled else DirectoryMenuBgDark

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
                        imageVector = Icons.AutoMirrored.Outlined.VolumeOff,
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
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenChannelProfile),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChannelAvatar(
                        displayName = channel.displayName,
                        avatarUrl = channel.avatarUrl,
                        size = 34.dp,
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

                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More options for ${channel.displayName}",
                            tint = NitroColors.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        containerColor = menuBg,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open channel", color = NitroColors.TextPrimary, fontSize = 14.5.sp) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Person,
                                    contentDescription = null,
                                    tint = DirectorySubtitleColor,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                onOpenChannelProfile()
                            },
                        )
                        if (onToggleFollow != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isFollowing) "Unfollow" else "Follow",
                                        color = NitroColors.TextPrimary,
                                        fontSize = 14.5.sp,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isFollowing) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = null,
                                        tint = if (isFollowing) NitroColors.TwitchPurplePrimary else DirectorySubtitleColor,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleFollow()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Share channel", color = NitroColors.TextPrimary, fontSize = 14.5.sp) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = null,
                                    tint = DirectorySubtitleColor,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                val url = "https://www.twitch.tv/${channel.login}"
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, channel.displayName)
                                    putExtra(Intent.EXTRA_TEXT, url)
                                }
                                try {
                                    context.startActivity(Intent.createChooser(sendIntent, "Share channel"))
                                } catch (_: Throwable) {
                                    // No activity available to share.
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Copy link", color = NitroColors.TextPrimary, fontSize = 14.5.sp) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = null,
                                    tint = DirectorySubtitleColor,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                val url = "https://www.twitch.tv/${channel.login}"
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Twitch channel", url))
                                Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                }
            }

            if (channel.title.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = channel.title,
                    color = NitroColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }

            val showCat = showCategoryPill && channel.gameName.isNotBlank()
            if (showCat || languageLabel != null) {
                Spacer(modifier = Modifier.height(7.dp))
                Row(
                    modifier = Modifier.padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showCat) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(NitroColors.ChipSurface)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FilterNone,
                                contentDescription = null,
                                tint = NitroColors.TextPrimary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = channel.gameName,
                                color = NitroColors.TextPrimary,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (languageLabel != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(NitroColors.ChipSurface)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = languageLabel,
                                color = NitroColors.TextPrimary,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
