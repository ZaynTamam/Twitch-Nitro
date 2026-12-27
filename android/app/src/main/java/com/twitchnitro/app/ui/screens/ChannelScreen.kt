package com.twitchnitro.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.twitchnitro.app.ui.components.ChannelAvatar
import com.twitchnitro.app.ui.components.rememberLiveThumbnailRequest
import com.twitchnitro.app.ui.components.LiveDot
import com.twitchnitro.app.ui.components.ScrollEdge
import com.twitchnitro.app.ui.components.ScrollEdgeFadeOverlay
import com.twitchnitro.app.ui.components.VerifiedPartnerBadge
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.components.pressScale
import com.twitchnitro.app.ui.components.rememberNitroShimmerBrush
import com.twitchnitro.app.ui.theme.NitroColors
import com.twitchnitro.app.ui.theme.NitroMotion
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChannelScreen(
    state: ChannelUiState,
    isFollowing: Boolean,
    canToggleLocalFollow: Boolean,
    bottomContentPadding: Dp = 96.dp,
    onFeedScrollDelta: (scrollDownDeltaPx: Float, isAtTop: Boolean) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onSelectTab: (ChannelTab) -> Unit,
    onSelectClipPeriod: (ClipPeriodFilter) -> Unit = {},
    onRefresh: () -> Unit,
    onRetryProfile: () -> Unit,
    onRetryVideos: () -> Unit,
    onRetryClips: () -> Unit,
    onRetrySchedule: () -> Unit,
    onToggleFollow: (login: String, displayName: String, avatarUrl: String, isPartner: Boolean) -> Unit,
    onOpenLiveStream: (LiveChannelUi) -> Unit,
    onOpenVod: (ChannelProfileUi, ChannelVideoUi) -> Unit = { _, _ -> },
    onOpenClip: (ChannelProfileUi, ChannelClipUi) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val listState = rememberLazyListState()
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // Dismiss any active keyboard (e.g., when navigating from Browse Search into a channel).
    LaunchedEffect(state.login) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    var showOverflowSheet by remember { mutableStateOf(false) }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(feedbackBanner) {
        if (feedbackBanner != null) {
            delay(2_200L)
            feedbackBanner = null
        }
    }

    val latestOnFeedScroll by rememberUpdatedState(onFeedScrollDelta)
    val isAtTop by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }
    val isTabsPinned by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex >= 1 }
    }
    val pinnedTabsTopPad by animateDpAsState(
        targetValue = if (isTabsPinned) statusBarTopDp else 0.dp,
        animationSpec = NitroMotion.fastEffectsSpec(reduceMotion),
        label = "channelStickyTabsTopPad",
    )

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

    val shareChannel: () -> Unit = {
        val login = state.profile?.login ?: state.login
        val url = "https://www.twitch.tv/$login"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Share channel"))
        } catch (_: Throwable) {
            feedbackBanner = "No app available to share."
        }
    }

    val copyChannelLink: () -> Unit = {
        val login = state.profile?.login ?: state.login
        val url = "https://www.twitch.tv/$login"
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Twitch Channel", url))
        feedbackBanner = "Channel link copied."
    }

    val openExternalHttpsUrl: (String?) -> Unit = { rawUrl ->
        if (isSafeExternalHttpsUrl(rawUrl)) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl))
            try {
                context.startActivity(intent)
            } catch (_: Throwable) {
                feedbackBanner = "Could not open browser."
            }
        }
    }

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
            when {
                state.isLoadingProfile && state.profile == null -> {
                    ChannelProfileSkeleton(
                        onBack = onBack,
                        bottomContentPadding = bottomContentPadding,
                    )
                }

                state.profileError != null && state.profile == null -> {
                    ChannelErrorFullScreen(
                        login = state.login,
                        message = state.profileError,
                        onBack = onBack,
                        onRetry = onRetryProfile,
                    )
                }

                else -> {
                    val profile = state.profile ?: return@PullToRefreshBox
                    val lastLiveLabel = remember(profile.isLive, state.recentVideos) {
                        if (!profile.isLive) {
                            formatLastLiveDate(state.recentVideos.firstOrNull()?.createdAt)
                        } else {
                            null
                        }
                    }
                    val upcomingSegments = remember(state.schedule) {
                        filterUpcomingScheduleSegments(state.schedule)
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                    ) {
                        item(key = "__channel_header__") {
                            ChannelProfileHeader(
                                profile = profile,
                                statusBarTopDp = statusBarTopDp,
                                lastLiveLabel = lastLiveLabel,
                                isFollowing = isFollowing,
                                canToggleLocalFollow = canToggleLocalFollow,
                                onBack = onBack,
                                onOpenOverflow = { showOverflowSheet = true },
                                onShare = shareChannel,
                                onToggleFollow = {
                                    onToggleFollow(
                                        profile.login,
                                        profile.displayName,
                                        profile.avatarUrl,
                                        profile.isPartner,
                                    )
                                },
                            )
                        }

                        stickyHeader(key = "__channel_tabs__") {
                            ChannelStickyTabsBar(
                                activeTab = state.activeTab,
                                topStatusBarPad = pinnedTabsTopPad,
                                onSelectTab = onSelectTab,
                            )
                        }

                        when (state.activeTab) {
                            ChannelTab.Home -> {
                                val liveStream = profile.liveStream
                                if (profile.isLive && liveStream != null) {
                                    item(key = "__home_live_section__") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 16.dp),
                                        ) {
                                            Text(
                                                text = "LIVE NOW",
                                                color = NitroColors.TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.5.sp,
                                                modifier = Modifier.padding(horizontal = 16.dp),
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                            ChannelLiveHeroCard(
                                                stream = liveStream,
                                                thumbnailRefreshToken = state.thumbnailRefreshToken,
                                                onClick = { onOpenLiveStream(liveStream) },
                                            )
                                        }
                                    }
                                }

                                if (state.isLoadingRecentVideos && state.recentVideos.isEmpty()) {
                                    item(key = "__home_recent_loading__") {
                                        ChannelHorizontalVideoSkeletonRow()
                                    }
                                } else if (state.recentVideos.isNotEmpty()) {
                                    item(key = "__home_recent_broadcasts__") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 20.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "RECENT BROADCASTS",
                                                    color = NitroColors.TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = 0.5.sp,
                                                )
                                                Text(
                                                    text = "VIEW ALL",
                                                    color = NitroColors.TwitchPurpleActive,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier
                                                        .clickable { onSelectTab(ChannelTab.Videos) }
                                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            ChannelRecentBroadcastsRow(
                                                videos = state.recentVideos,
                                                liveFallbackThumbnailUrl = profile.liveStream?.thumbnailUrl,
                                                thumbnailRefreshToken = state.thumbnailRefreshToken,
                                                onVideoClick = { video ->
                                                    onOpenVod(profile, video)
                                                },
                                            )
                                        }
                                    }
                                } else if (!profile.isLive) {
                                    item(key = "__home_empty__") {
                                        ChannelTabEmptyState(
                                            message = "This channel is offline with no recent broadcasts.",
                                        )
                                    }
                                }
                            }

                            ChannelTab.About -> {
                                if (profile.panels.isNotEmpty()) {
                                    item(key = "__about_top_spacer__") {
                                        Spacer(modifier = Modifier.height(10.dp))
                                    }
                                    items(
                                        items = profile.panels.withIndex().toList(),
                                        key = { (idx, _) -> "panel-$idx" },
                                    ) { (_, panel) ->
                                        ChannelPanelCard(
                                            panel = panel,
                                            onOpenLink = openExternalHttpsUrl,
                                        )
                                    }
                                } else if (profile.description.isNotBlank()) {
                                    item(key = "__about_bio__") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(NitroColors.Surface)
                                                .padding(14.dp),
                                        ) {
                                            Text(
                                                text = "About ${profile.displayName}",
                                                color = NitroColors.TextPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = profile.description,
                                                color = NitroColors.TextSecondary,
                                                fontSize = 14.sp,
                                                lineHeight = 20.sp,
                                            )
                                        }
                                    }
                                } else {
                                    item(key = "__about_empty__") {
                                        ChannelTabEmptyState(
                                            message = "No channel description or panels available.",
                                        )
                                    }
                                }
                            }

                            ChannelTab.Videos -> {
                                when {
                                    state.isLoadingVideos && state.videos.isEmpty() -> {
                                        item(key = "__videos_loading__") {
                                            ChannelVerticalMediaSkeletonList()
                                        }
                                    }

                                    state.videosError != null && state.videos.isEmpty() -> {
                                        item(key = "__videos_error__") {
                                            ChannelTabErrorState(
                                                message = state.videosError,
                                                onRetry = onRetryVideos,
                                            )
                                        }
                                    }

                                    state.videos.isEmpty() -> {
                                        item(key = "__videos_empty__") {
                                            ChannelTabEmptyState(
                                                message = "No past broadcasts available.",
                                            )
                                        }
                                    }

                                    else -> {
                                        item(key = "__videos_header__") {
                                            Text(
                                                text = "PAST BROADCASTS",
                                                color = NitroColors.TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.5.sp,
                                                modifier = Modifier.padding(
                                                    start = 16.dp,
                                                    end = 16.dp,
                                                    top = 16.dp,
                                                    bottom = 8.dp,
                                                ),
                                            )
                                        }
                                        items(
                                            items = state.videos.withIndex().toList(),
                                            key = { (_, video) -> "vid-${video.id}" },
                                        ) { (idx, video) ->
                                            ChannelVideoListCard(
                                                video = video,
                                                fallbackThumbnailUrl = if (idx == 0) {
                                                    profile.liveStream?.thumbnailUrl
                                                } else {
                                                    null
                                                },
                                                thumbnailRefreshToken = state.thumbnailRefreshToken,
                                                onClick = {
                                                    onOpenVod(profile, video)
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            ChannelTab.Clips -> {
                                item(key = "__clips_period_filter__") {
                                    ChannelClipPeriodFilterRow(
                                        activePeriod = state.activeClipPeriod,
                                        onSelectPeriod = onSelectClipPeriod,
                                    )
                                }
                                when {
                                    state.isLoadingClips && state.clips.isEmpty() -> {
                                        item(key = "__clips_loading__") {
                                            ChannelVerticalMediaSkeletonList()
                                        }
                                    }

                                    state.clipsError != null && state.clips.isEmpty() -> {
                                        item(key = "__clips_error__") {
                                            ChannelTabErrorState(
                                                message = state.clipsError,
                                                onRetry = onRetryClips,
                                            )
                                        }
                                    }

                                    state.clips.isEmpty() -> {
                                        item(key = "__clips_empty__") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 32.dp, vertical = 40.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                Text(
                                                    text = if (state.activeClipPeriod == ClipPeriodFilter.AllTime) {
                                                        "No clips available for this channel."
                                                    } else {
                                                        "No clips found for this period."
                                                    },
                                                    color = NitroColors.TextSecondary,
                                                    fontSize = 14.sp,
                                                )
                                                if (state.activeClipPeriod != ClipPeriodFilter.AllTime) {
                                                    val allTimeInteraction = remember { MutableInteractionSource() }
                                                    Box(
                                                        modifier = Modifier
                                                            .pressScale(allTimeInteraction)
                                                            .clip(CircleShape)
                                                            .background(NitroColors.TwitchPurplePrimary)
                                                            .clickable(
                                                                interactionSource = allTimeInteraction,
                                                                indication = null,
                                                                onClick = { onSelectClipPeriod(ClipPeriodFilter.AllTime) },
                                                            )
                                                            .padding(horizontal = 16.dp, vertical = 9.dp),
                                                    ) {
                                                        Text(
                                                            text = "Show all-time clips",
                                                            color = Color.White,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    else -> {
                                        item(key = "__clips_header__") {
                                            Text(
                                                text = state.activeClipPeriod.headerLabel,
                                                color = NitroColors.TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.5.sp,
                                                modifier = Modifier.padding(
                                                    start = 16.dp,
                                                    end = 16.dp,
                                                    top = 6.dp,
                                                    bottom = 8.dp,
                                                ),
                                            )
                                        }
                                        items(
                                            items = state.clips,
                                            key = { "clip-${it.slug}" },
                                        ) { clip ->
                                            ChannelClipListCard(
                                                clip = clip,
                                                onClick = {
                                                    onOpenClip(profile, clip)
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            ChannelTab.Schedule -> {
                                when {
                                    state.isLoadingSchedule && state.schedule.isEmpty() -> {
                                        item(key = "__schedule_loading__") {
                                            ChannelScheduleSkeletonList()
                                        }
                                    }

                                    state.scheduleError != null && state.schedule.isEmpty() -> {
                                        item(key = "__schedule_error__") {
                                            ChannelTabErrorState(
                                                message = state.scheduleError,
                                                onRetry = onRetrySchedule,
                                            )
                                        }
                                    }

                                    upcomingSegments.isEmpty() -> {
                                        item(key = "__schedule_empty__") {
                                            ChannelTabEmptyState(
                                                message = "No upcoming streams scheduled.",
                                            )
                                        }
                                    }

                                    else -> {
                                        val nextActive = upcomingSegments.firstOrNull { !it.isCancelled }
                                        val headline = nextActive?.let {
                                            formatNextStreamHeadline(profile.displayName, it.startTime)
                                        }
                                        if (headline != null) {
                                            item(key = "__schedule_headline__") {
                                                Text(
                                                    text = headline,
                                                    color = NitroColors.TextPrimary,
                                                    fontSize = 21.sp,
                                                    lineHeight = 27.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(
                                                        start = 16.dp,
                                                        end = 16.dp,
                                                        top = 18.dp,
                                                        bottom = 8.dp,
                                                    ),
                                                )
                                            }
                                        }
                                        val grouped = upcomingSegments.groupBy { seg ->
                                            formatScheduleDayHeader(seg.startTime).ifEmpty { "Upcoming" }
                                        }
                                        grouped.forEach { (dayLabel, segs) ->
                                            item(key = "sched-day-$dayLabel") {
                                                Text(
                                                    text = dayLabel,
                                                    color = NitroColors.TextPrimary,
                                                    fontSize = 17.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(
                                                        start = 16.dp,
                                                        end = 16.dp,
                                                        top = 14.dp,
                                                        bottom = 8.dp,
                                                    ),
                                                )
                                            }
                                            items(
                                                items = segs,
                                                key = { "sched-${it.id}-${it.startTime}" },
                                            ) { seg ->
                                                ChannelScheduleSegmentCard(segment = seg)
                                            }
                                        }
                                    }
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

        if (feedbackBanner != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 56.dp)
                    .clip(CircleShape)
                    .background(NitroColors.SurfaceElevated)
                    .border(0.5.dp, NitroColors.HairlineStrong, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = feedbackBanner.orEmpty(),
                    color = NitroColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    if (showOverflowSheet) {
        val displayTitle = state.profile?.let {
            formatChannelDisplayName(it.displayName, it.login)
        } ?: state.login
        ModalBottomSheet(
            onDismissRequest = { showOverflowSheet = false },
            containerColor = NitroColors.Surface,
            contentColor = NitroColors.TextPrimary,
            scrimColor = NitroColors.CanvasBlack.copy(alpha = 0.72f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Text(
                    text = displayTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NitroColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
                ChannelOverflowActionRow(
                    icon = Icons.Outlined.Share,
                    label = "Share channel",
                    onClick = {
                        showOverflowSheet = false
                        shareChannel()
                    },
                )
                ChannelOverflowActionRow(
                    icon = Icons.Outlined.ContentCopy,
                    label = "Copy link",
                    onClick = {
                        showOverflowSheet = false
                        copyChannelLink()
                    },
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = NitroColors.Hairline,
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showOverflowSheet = false }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Cancel",
                        color = NitroColors.TwitchPurpleActive,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelProfileHeader(
    profile: ChannelProfileUi,
    statusBarTopDp: Dp,
    lastLiveLabel: String?,
    isFollowing: Boolean,
    canToggleLocalFollow: Boolean,
    onBack: () -> Unit,
    onOpenOverflow: () -> Unit,
    onShare: () -> Unit,
    onToggleFollow: () -> Unit,
) {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val haptic = LocalHapticFeedback.current
    val accentColor = remember(profile.primaryColorHex) {
        parsePrimaryColorHex(profile.primaryColorHex, NitroColors.TwitchPurplePrimary)
    }
    var bioExpanded by remember(profile.login) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Banner + overlapping avatar container
        Box(modifier = Modifier.fillMaxWidth()) {
            // Full-bleed top banner extending seamlessly behind status bar (zero color seam)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp + statusBarTopDp)
                    .background(
                        Brush.verticalGradient(
                            0.0f to NitroColors.Background,
                            0.35f to accentColor.copy(alpha = 0.28f),
                            1.0f to NitroColors.Background,
                        ),
                    ),
            ) {
                if (!profile.bannerUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = profile.bannerUrl,
                        contentDescription = "${profile.displayName} banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0x99000000),
                                    0.38f to Color.Transparent,
                                    0.72f to Color.Transparent,
                                    1.0f to NitroColors.Background.copy(alpha = 0.88f),
                                ),
                            ),
                    )
                }
            }

            // Top-left Back & Top-right Overflow 3-dot buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0x66000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onOpenOverflow,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0x66000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "Channel options",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Avatar (overlapping banner bottom by ~18dp) + Name & Status right of avatar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 92.dp, start = 16.dp, end = 16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                val ringModifier = if (profile.isLive) {
                    Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(NitroColors.Background)
                        .border(2.5.dp, NitroColors.LiveRed, CircleShape)
                        .padding(4.dp)
                } else {
                    Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(NitroColors.Background)
                        .padding(3.dp)
                }
                Box(
                    modifier = ringModifier,
                    contentAlignment = Alignment.Center,
                ) {
                    ChannelAvatar(
                        displayName = profile.displayName,
                        avatarUrl = profile.avatarUrl,
                        size = 76.dp,
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = formatChannelDisplayName(profile.displayName, profile.login),
                            color = NitroColors.TextPrimary,
                            fontSize = 21.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (profile.isPartner) {
                            VerifiedPartnerBadge(size = 18.dp)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val live = profile.liveStream
                    if (profile.isLive && live != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(NitroColors.LiveRed)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.4.sp,
                                )
                            }
                            Text(
                                text = "${live.gameName} with ${formatViewerCount(live.viewerCount)} viewers",
                                color = NitroColors.TextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Text(
                            text = lastLiveLabel ?: "Offline",
                            color = NitroColors.TextSecondary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // Bio, follower count, and action buttons (no Subscribe)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            if (profile.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = profile.description,
                    color = NitroColors.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    maxLines = if (bioExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(NitroMotion.fastSpatialSpec(reduceMotion))
                        .clickable { bioExpanded = !bioExpanded },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = NitroColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                        ),
                    ) {
                        append(formatFollowerCount(profile.followerCount))
                    }
                    withStyle(
                        SpanStyle(
                            color = NitroColors.TextSecondary,
                            fontWeight = FontWeight.Normal,
                        ),
                    ) {
                        append(" followers")
                    }
                },
                fontSize = 14.sp,
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canToggleLocalFollow) {
                    val followInteraction = remember { MutableInteractionSource() }
                    val bgColor = if (isFollowing) NitroColors.ChipSurface else NitroColors.TwitchPurplePrimary
                    val textColor = if (isFollowing) NitroColors.TextPrimary else Color.White
                    val borderMod = if (isFollowing) {
                        Modifier.border(0.75.dp, NitroColors.HairlineStrong, CircleShape)
                    } else {
                        Modifier
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .pressScale(followInteraction)
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(bgColor)
                            .then(borderMod)
                            .clickable(
                                interactionSource = followInteraction,
                                indication = null,
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleFollow()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (isFollowing) {
                                    Icons.Rounded.Favorite
                                } else {
                                    Icons.Rounded.FavoriteBorder
                                },
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                text = if (isFollowing) "Following" else "Follow",
                                color = textColor,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                val shareInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .pressScale(shareInteraction)
                        .height(42.dp)
                        .then(if (canToggleLocalFollow) Modifier.width(46.dp) else Modifier.weight(1f))
                        .clip(CircleShape)
                        .background(NitroColors.ChipSurface)
                        .border(0.75.dp, NitroColors.HairlineStrong, CircleShape)
                        .clickable(
                            interactionSource = shareInteraction,
                            indication = null,
                            onClick = onShare,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = "Share channel",
                            tint = NitroColors.TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                        if (!canToggleLocalFollow) {
                            Text(
                                text = "Share channel",
                                color = NitroColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ChannelStickyTabsBar(
    activeTab: ChannelTab,
    topStatusBarPad: Dp,
    onSelectTab: (ChannelTab) -> Unit,
) {
    val reduceMotion = NitroMotion.rememberReduceMotionEnabled()
    val density = LocalDensity.current
    val tabPositions = remember { mutableStateMapOf<ChannelTab, Pair<Float, Float>>() }
    val activeMetrics = tabPositions[activeTab]
    val targetX = activeMetrics?.first ?: 0f
    val targetWidth = activeMetrics?.second ?: 0f

    val animatedX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
        label = "channelTabIndicatorX",
    )
    val animatedWidth by animateFloatAsState(
        targetValue = targetWidth,
        animationSpec = NitroMotion.fastSpatialSpec(reduceMotion),
        label = "channelTabIndicatorW",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NitroColors.Background)
            .padding(top = topStatusBarPad.coerceAtLeast(0.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                ChannelTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .onGloballyPositioned { coords ->
                                tabPositions[tab] =
                                    coords.positionInParent().x to coords.size.width.toFloat()
                            }
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectTab(tab) },
                            )
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) NitroColors.TwitchPurpleActive else NitroColors.TextPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(2.5.dp)) {
                if (animatedWidth > 0f) {
                    Box(
                        modifier = Modifier
                            .width(with(density) { animatedWidth.toDp() })
                            .height(2.5.dp)
                            .graphicsLayer { translationX = animatedX }
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(NitroColors.TwitchPurpleActive),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = NitroColors.SurfaceElevated)
    }
}

@Composable
private fun ChannelLiveHeroCard(
    stream: LiveChannelUi,
    thumbnailRefreshToken: Long = 0L,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(NitroColors.Surface),
        ) {
            if (stream.thumbnailUrl.isNotBlank()) {
                val thumbnailModel = rememberLiveThumbnailRequest(
                    url = stream.thumbnailUrl,
                    refreshToken = thumbnailRefreshToken,
                )
                AsyncImage(
                    model = thumbnailModel,
                    contentDescription = "${stream.displayName} live preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(NitroColors.LiveRed)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "LIVE",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(NitroColors.PillScrim)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "${formatViewerCount(stream.viewerCount)} viewers",
                    color = NitroColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        if (stream.title.isNotBlank()) {
            Text(
                text = stream.title,
                color = NitroColors.TextPrimary,
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
        if (stream.gameName.isNotBlank()) {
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
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stream.gameName,
                    color = NitroColors.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ChannelRecentBroadcastsRow(
    videos: List<ChannelVideoUi>,
    liveFallbackThumbnailUrl: String? = null,
    thumbnailRefreshToken: Long = 0L,
    onVideoClick: (ChannelVideoUi) -> Unit,
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val cardWidth = (screenWidthDp * 0.78f).coerceIn(250f, 340f).dp

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items = videos.withIndex().toList(), key = { (_, v) -> "recent-${v.id}" }) { (idx, video) ->
            val interaction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .width(cardWidth)
                    .pressScale(interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onVideoClick(video) },
                    ),
            ) {
                ChannelMediaThumbnail(
                    thumbnailUrl = video.thumbnailUrl,
                    fallbackThumbnailUrl = if (idx == 0) liveFallbackThumbnailUrl else null,
                    thumbnailRefreshToken = thumbnailRefreshToken,
                    durationLabel = formatMediaDuration(video.lengthSeconds),
                    viewsLabel = "${formatViewerCount(video.viewCount)} views",
                    dateLabel = formatRelativeDate(video.createdAt),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = video.title.ifBlank { "Past Broadcast" },
                    color = NitroColors.TextPrimary,
                    fontSize = 14.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!video.gameName.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = video.gameName,
                        color = NitroColors.TextSecondary,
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
private fun ChannelVideoListCard(
    video: ChannelVideoUi,
    fallbackThumbnailUrl: String? = null,
    thumbnailRefreshToken: Long = 0L,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        ChannelMediaThumbnail(
            thumbnailUrl = video.thumbnailUrl,
            fallbackThumbnailUrl = fallbackThumbnailUrl,
            thumbnailRefreshToken = thumbnailRefreshToken,
            durationLabel = formatMediaDuration(video.lengthSeconds),
            viewsLabel = "${formatViewerCount(video.viewCount)} views",
            dateLabel = formatRelativeDate(video.createdAt),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = video.title.ifBlank { "Past Broadcast" },
            color = NitroColors.TextPrimary,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!video.gameName.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = video.gameName,
                color = NitroColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChannelClipPeriodFilterRow(
    activePeriod: ClipPeriodFilter,
    onSelectPeriod: (ClipPeriodFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ClipPeriodFilter.entries.forEach { period ->
            val selected = period == activePeriod
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .pressScale(interaction)
                    .clip(CircleShape)
                    .background(
                        if (selected) NitroColors.TwitchPurplePrimary else NitroColors.ChipSurface,
                    )
                    .then(
                        if (!selected) {
                            Modifier.border(0.5.dp, NitroColors.HairlineStrong, CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onSelectPeriod(period) },
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = period.label,
                    color = if (selected) Color.White else NitroColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ChannelClipListCard(
    clip: ChannelClipUi,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        ChannelMediaThumbnail(
            thumbnailUrl = clip.thumbnailUrl,
            durationLabel = formatMediaDuration(clip.durationSeconds.toLong()),
            viewsLabel = "${formatViewerCount(clip.viewCount)} views",
            dateLabel = formatRelativeDate(clip.createdAt),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = clip.title.ifBlank { "Clip" },
            color = NitroColors.TextPrimary,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val metaParts = buildList {
            if (!clip.gameName.isNullOrBlank()) add(clip.gameName)
            if (!clip.curatorName.isNullOrBlank()) add("Clipped by ${clip.curatorName}")
        }
        if (metaParts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = metaParts.joinToString(" · "),
                color = NitroColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChannelMediaThumbnail(
    thumbnailUrl: String,
    durationLabel: String,
    viewsLabel: String,
    dateLabel: String,
    fallbackThumbnailUrl: String? = null,
    thumbnailRefreshToken: Long = 0L,
) {
    val isProcessingPlaceholder = thumbnailUrl.isBlank() ||
        thumbnailUrl.contains("404_processing", ignoreCase = true)
    val effectiveUrl = if (isProcessingPlaceholder && !fallbackThumbnailUrl.isNullOrBlank()) {
        fallbackThumbnailUrl
    } else if (isProcessingPlaceholder) {
        ""
    } else {
        thumbnailUrl
    }
    var imageFailed by remember(effectiveUrl) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(8.dp))
            .background(
                Brush.verticalGradient(
                    0.0f to NitroColors.SurfaceElevated,
                    1.0f to NitroColors.Surface,
                ),
            ),
    ) {
        if (effectiveUrl.isNotBlank() && !imageFailed) {
            val thumbnailModel = rememberLiveThumbnailRequest(
                url = effectiveUrl,
                refreshToken = thumbnailRefreshToken,
            )
            AsyncImage(
                model = thumbnailModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                onSuccess = { imageFailed = false },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Videocam,
                    contentDescription = null,
                    tint = NitroColors.TextMuted,
                    modifier = Modifier.size(30.dp),
                )
                Text(
                    text = "Preview unavailable",
                    color = NitroColors.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // Top-left dark translucent duration pill (matching official Twitch)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(NitroColors.BadgeScrim)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = durationLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }

        // Bottom-left views pill
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(NitroColors.BadgeScrim)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = viewsLabel,
                color = NitroColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        // Bottom-right relative date pill
        if (dateLabel.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(NitroColors.BadgeScrim)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = dateLabel,
                    color = NitroColors.TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun ChannelPanelCard(
    panel: ChannelPanelUi,
    onOpenLink: (String?) -> Unit,
) {
    val hasSafeLink = isSafeExternalHttpsUrl(panel.linkUrl)
    val hasTextBody = panel.title.isNotBlank() || panel.description.isNotBlank()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NitroColors.Surface)
            .border(0.5.dp, NitroColors.Hairline, RoundedCornerShape(10.dp))
            .then(if (hasSafeLink) Modifier.clickable { onOpenLink(panel.linkUrl) } else Modifier),
    ) {
        if (!panel.imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = panel.imageUrl,
                contentDescription = panel.title.ifBlank { "Channel panel" },
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (hasTextBody || (hasSafeLink && panel.imageUrl.isNullOrBlank())) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (panel.title.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = panel.title,
                            color = NitroColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (hasSafeLink) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open link",
                                tint = NitroColors.TwitchPurpleActive,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                if (panel.description.isNotBlank()) {
                    if (panel.title.isNotBlank()) Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = panel.description,
                        color = NitroColors.TextSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    )
                }
                if (hasSafeLink && panel.title.isBlank() && panel.imageUrl.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = NitroColors.TwitchPurpleActive,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Open link",
                            color = NitroColors.TwitchPurpleActive,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelScheduleSegmentCard(segment: ChannelScheduleSegmentUi) {
    val timeRange = remember(segment.startTime, segment.endTime) {
        formatScheduleTimeRange(segment.startTime, segment.endTime)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NitroColors.Surface)
            .border(0.5.dp, NitroColors.Hairline, RoundedCornerShape(10.dp))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(NitroColors.ChipSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarToday,
                contentDescription = null,
                tint = if (segment.isCancelled) NitroColors.ErrorText else NitroColors.TwitchPurpleActive,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (timeRange.isNotBlank()) {
                    Text(
                        text = timeRange,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = NitroColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
                if (segment.isCancelled) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(NitroColors.ErrorText.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Cancelled",
                            color = NitroColors.ErrorText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = segment.title.ifBlank { "Scheduled Stream" },
                color = NitroColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!segment.categoryName.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = segment.categoryName,
                    color = NitroColors.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ChannelOverflowActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = NitroColors.TextPrimary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            color = NitroColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ChannelTabEmptyState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            color = NitroColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun ChannelTabErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            color = NitroColors.TextSecondary,
            fontSize = 14.sp,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(
                containerColor = NitroColors.SurfaceElevated,
                contentColor = NitroColors.TextPrimary,
            ),
            shape = CircleShape,
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Retry", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ChannelErrorFullScreen(
    login: String,
    message: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = NitroColors.TextPrimary,
                )
            }
            Text(
                text = login,
                color = NitroColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            ChannelTabErrorState(message = message, onRetry = onRetry)
        }
    }
}

@Composable
private fun ChannelProfileSkeleton(
    onBack: () -> Unit,
    bottomContentPadding: Dp,
) {
    val shimmer = rememberNitroShimmerBrush()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = bottomContentPadding),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(112.dp)
                    .background(shimmer),
            )
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 10.dp, top = 6.dp)
                    .size(44.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 92.dp, start = 16.dp, end = 16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(NitroColors.Background)
                        .padding(3.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(shimmer),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.padding(bottom = 8.dp)) {
                    Box(
                        modifier = Modifier
                            .width(150.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(110.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmer),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmer),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(shimmer),
            )
            Spacer(modifier = Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(shimmer),
            )
        }
    }
}

@Composable
private fun ChannelHorizontalVideoSkeletonRow() {
    val shimmer = rememberNitroShimmerBrush()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(2) {
            Column(modifier = Modifier.width(240.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(shimmer),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmer),
                )
            }
        }
    }
}

@Composable
private fun ChannelVerticalMediaSkeletonList() {
    val shimmer = rememberNitroShimmerBrush()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        repeat(3) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(shimmer),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(15.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmer),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmer),
                )
            }
        }
    }
}

@Composable
private fun ChannelScheduleSkeletonList() {
    val shimmer = rememberNitroShimmerBrush()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.7f)
                .height(22.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(shimmer),
        )
        Spacer(modifier = Modifier.height(6.dp))
        repeat(3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(shimmer),
            )
        }
    }
}
