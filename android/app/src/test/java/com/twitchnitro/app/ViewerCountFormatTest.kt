package com.twitchnitro.app

import androidx.compose.ui.graphics.Color
import com.twitchnitro.app.data.AppSettings
import com.twitchnitro.app.data.BACKUP_SCHEMA_VERSION
import com.twitchnitro.app.data.ChatFontSizePreset
import com.twitchnitro.app.data.ChatSettings
import com.twitchnitro.app.data.DefaultQualityPref
import com.twitchnitro.app.data.LivePreviewMode
import com.twitchnitro.app.data.MAX_BACKUP_IMPORT_BYTES
import com.twitchnitro.app.data.MAX_BACKUP_JSON_DEPTH
import com.twitchnitro.app.data.NitroBackupPayload
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.PendingPkceState
import com.twitchnitro.app.data.SavedFavoriteChannel
import com.twitchnitro.app.data.StartTab
import com.twitchnitro.app.data.decodeBackupJson
import com.twitchnitro.app.data.decodeLocalFollows
import com.twitchnitro.app.data.decodePendingPkce
import com.twitchnitro.app.data.encodeBackupJson
import com.twitchnitro.app.data.encodeLocalFollows
import com.twitchnitro.app.data.encodePendingPkce
import com.twitchnitro.app.data.formatBackupFilename
import com.twitchnitro.app.data.formatByteSize
import com.twitchnitro.app.data.mergeLocalFollows
import com.twitchnitro.app.data.parseTwitchChannelLogin
import com.twitchnitro.app.data.readBoundedUtf8
import com.twitchnitro.app.data.redactSensitiveCrashData
import com.twitchnitro.app.data.retryOnTransientNetwork
import com.twitchnitro.app.data.shouldTriggerAutoReconnect
import com.twitchnitro.app.data.toUserFriendlyMessage
import com.twitchnitro.app.data.toggleLocalFollowList
import com.twitchnitro.app.player.PlaybackContentKind
import com.twitchnitro.app.player.PlayerPlaybackState
import com.twitchnitro.app.player.QualityOption
import com.twitchnitro.app.player.SleepTimerController
import com.twitchnitro.app.player.VideoAspectRatioMode
import com.twitchnitro.app.player.ViewportCardBounds
import com.twitchnitro.app.player.clampPlaybackSpeed
import com.twitchnitro.app.player.clampSeekPositionMs
import com.twitchnitro.app.player.computeSkipSeekTargetMs
import com.twitchnitro.app.player.formatPlaybackSpeedLabel
import com.twitchnitro.app.player.formatSleepTimerBadgeMinutes
import com.twitchnitro.app.player.formatSleepTimerCountdown
import com.twitchnitro.app.player.resolvePlaybackSpeedForContentKind
import com.twitchnitro.app.player.selectDefaultQuality
import com.twitchnitro.app.player.selectDominantVisibleCardKey
import com.twitchnitro.app.player.shouldAllowAutoplayPreview
import com.twitchnitro.app.player.shouldAllowLongPressPreview
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatChatTimestamp
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.screens.ChannelScheduleSegmentUi
import com.twitchnitro.app.ui.screens.ChatMergeOp
import com.twitchnitro.app.ui.screens.ChatMessageUi
import com.twitchnitro.app.ui.screens.ChatRoomStateUi
import com.twitchnitro.app.ui.screens.ChatSegmentUi
import com.twitchnitro.app.ui.screens.ClipPeriodFilter
import com.twitchnitro.app.ui.screens.LiveChannelUi
import com.twitchnitro.app.ui.screens.canAttachToEngine
import com.twitchnitro.app.ui.screens.deriveHomeCategoryChips
import com.twitchnitro.app.ui.screens.filterUpcomingScheduleSegments
import com.twitchnitro.app.ui.screens.formatFollowerCount
import com.twitchnitro.app.ui.screens.formatLastLiveDate
import com.twitchnitro.app.ui.screens.formatLiveUptime
import com.twitchnitro.app.ui.screens.formatMediaDuration
import com.twitchnitro.app.ui.screens.formatNextStreamHeadline
import com.twitchnitro.app.ui.screens.formatQualityLabel
import com.twitchnitro.app.ui.screens.formatRelativeDate
import com.twitchnitro.app.ui.screens.formatRoomStateSummary
import com.twitchnitro.app.ui.screens.formatScheduleDayHeader
import com.twitchnitro.app.ui.screens.formatScheduleTimeRange
import com.twitchnitro.app.ui.screens.isSafeExternalHttpsUrl
import com.twitchnitro.app.ui.screens.mergeChatBuffer
import com.twitchnitro.app.ui.screens.parsePrimaryColorHex
import com.twitchnitro.app.ui.screens.parseStartedAtEpochMs
import com.twitchnitro.app.ui.theme.FloatingBarScrollState
import com.twitchnitro.app.ui.theme.bottomBarTranslationFraction
import com.twitchnitro.app.ui.theme.miniPlayerControlsAlpha
import com.twitchnitro.app.ui.theme.miniPlayerDropOffsetPx
import com.twitchnitro.app.ui.theme.playerBodyAlpha
import com.twitchnitro.app.ui.theme.playerCornerRadiusDp
import com.twitchnitro.app.ui.theme.reduceFloatingBarScroll
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import uniffi.twitch_ffi.FfiClipPeriod
import uniffi.twitch_ffi.FfiException

class ViewerCountFormatTest {
    private fun msg(id: String, text: String = id, isEmote: Boolean = false): ChatMessageUi =
        ChatMessageUi(
            id = id,
            displayName = "user",
            colorHex = null,
            badges = emptyList(),
            segments = if (isEmote) {
                listOf(ChatSegmentUi.Emote(text, "https://example.invalid/$text.webp", false))
            } else {
                listOf(ChatSegmentUi.Text(text))
            },
            isAction = false,
            isSystem = false,
        )

    @Test
    fun formatsSmallAndLargeViewerCounts() {
        assertEquals("0", formatViewerCount(0))
        assertEquals("420", formatViewerCount(420))
        assertEquals("1,250", formatViewerCount(1_250))
        assertEquals("14.5K", formatViewerCount(14_500))
        assertEquals("1.2M", formatViewerCount(1_200_000))
    }

    @Test
    fun formatsStreamQualityLabelsForUi() {
        assertEquals("Audio only", formatQualityLabel("audio_only", true))
        assertEquals("Audio only", formatQualityLabel("audio_only", false))
        assertEquals("1080p60 (Source)", formatQualityLabel("1080p60 (source)", false))
        assertEquals("720p60", formatQualityLabel("720p60", false))
    }

    @Test
    fun mergeChatBufferDeduplicatesRefreshAndMessagesInOrder() {
        val initial = listOf(msg("1", "hi"), msg("2", "KEKW"), msg("3", "late"))
        val merged = mergeChatBuffer(
            current = initial,
            ops = listOf(
                ChatMergeOp.Refresh(
                    listOf(
                        msg("1", "hi"),
                        msg("2", "KEKW", isEmote = true),
                    ),
                ),
                ChatMergeOp.Append(msg("2", "KEKW")),
                ChatMergeOp.Append(msg("4", "next")),
            ),
            maxMessages = 400,
        )

        assertEquals(listOf("1", "2", "3", "4"), merged.map { it.id })
        assertEquals(1, merged[1].segments.count { it is ChatSegmentUi.Emote })
    }

    @Test
    fun mergeChatBufferEnforcesMaxCapacityAndEvictsOldest() {
        val initial = listOf(msg("1"), msg("2"), msg("3"))
        val merged = mergeChatBuffer(
            current = initial,
            ops = listOf(
                ChatMergeOp.Append(msg("4")),
                ChatMergeOp.Append(msg("5")),
            ),
            maxMessages = 3,
        )

        assertEquals(listOf("3", "4", "5"), merged.map { it.id })
    }

    @Test
    fun mergeChatBufferPreservesPreReconnectHistoryOnRefresh() {
        val prePip = listOf(msg("1", "before1"), msg("2", "before2"))
        val merged = mergeChatBuffer(
            current = prePip,
            ops = listOf(
                ChatMergeOp.Append(msg("3", "KEKW")),
                ChatMergeOp.Refresh(listOf(msg("3", "KEKW", isEmote = true))),
            ),
            maxMessages = 400,
        )

        assertEquals(listOf("1", "2", "3"), merged.map { it.id })
        assertEquals(1, merged[2].segments.count { it is ChatSegmentUi.Emote })
    }

    @Test
    fun canAttachToEngineHandlesActivePausedStoppedAndErrorStates() {
        val qualities = listOf(QualityOption("auto", "Auto", "https://example.invalid/m.m3u8"))
        val playing = PlayerPlaybackState(
            hasActiveMedia = true,
            isPlaying = true,
            activeChannelLogin = "caedrel",
            availableQualities = qualities,
        )
        assertTrue(canAttachToEngine(playing, "Caedrel"))

        val paused = playing.copy(isPlaying = false, isBuffering = false)
        assertTrue(canAttachToEngine(paused, "caedrel"))

        val stopped = playing.copy(hasActiveMedia = false, activeChannelLogin = "", availableQualities = emptyList())
        assertFalse(canAttachToEngine(stopped, "caedrel"))

        val errored = playing.copy(errorMessage = "Network error")
        assertFalse(canAttachToEngine(errored, "caedrel"))

        assertFalse(canAttachToEngine(playing, "other_channel"))
    }

    @Test
    fun pendingPkceEncodingRoundTripsSpecialCharsAndRejectsCorruptData() {
        val original = PendingPkceState(
            clientId = "cid:123:abc",
            codeVerifier = "verifier_with_colons:and/slashes=123",
            state = "st:ate-999",
            redirectUri = "twitchnitro://auth/callback",
        )
        val encoded = encodePendingPkce(original)
        assertEquals(original, decodePendingPkce(encoded))
        assertNull(decodePendingPkce(""))
        assertNull(decodePendingPkce("5:short"))
        assertNull(decodePendingPkce("999:truncated"))
        assertNull(decodePendingPkce(encoded + "extra"))
    }

    @Test
    fun pushPlayerRoutePreventsDoubleTapStacking() {
        val stack = mutableListOf<NitroRoute>(NitroRoute.Home)
        val routeA = NitroRoute.Player("alpha", "Alpha", "1", "Stream A", 100L)
        val routeB = NitroRoute.Player("beta", "Beta", "2", "Stream B", 200L)

        assertTrue(pushPlayerRoute(stack, routeA))
        assertFalse(pushPlayerRoute(stack, routeA))
        assertFalse(pushPlayerRoute(stack, routeB))
        assertEquals(listOf(NitroRoute.Home, routeA), stack)
    }

    @Test
    fun deriveHomeCategoryChipsOrdersByFrequencyThenViewers() {
        val sample = listOf(
            LiveChannelUi("1", "a", "A", "t", "IRL", 1_000, "", ""),
            LiveChannelUi("2", "b", "B", "t", "Just Chatting", 20_000, "", ""),
            LiveChannelUi("3", "c", "C", "t", "Just Chatting", 5_000, "", ""),
            LiveChannelUi("4", "d", "D", "t", "IRL", 40_000, "", ""),
            LiveChannelUi("5", "e", "E", "t", "Dota 2", 50_000, "", ""),
            LiveChannelUi("6", "f", "F", "t", "   ", 99_000, "", ""),
        )
        assertEquals(listOf("IRL", "Just Chatting", "Dota 2"), deriveHomeCategoryChips(sample))
    }

    @Test
    fun resolveEffectiveClientIdPrefersCustomThenDefault() {
        assertEquals(
            "custom-id",
            NitroRepository.resolveEffectiveClientId("  custom-id  ", "default-id"),
        )
        assertEquals(
            "default-id",
            NitroRepository.resolveEffectiveClientId("   ", "  default-id  "),
        )
        assertEquals(
            "",
            NitroRepository.resolveEffectiveClientId("", ""),
        )
    }

    @Test
    fun formatChannelDisplayNameHandlesCaseVsLocalizedScripts() {
        assertEquals("Caedrel", formatChannelDisplayName("Caedrel", "caedrel"))
        assertEquals("OREWASON", formatChannelDisplayName("OREWASON", "orewason"))
        assertEquals(
            "しんじさん (shinjifromjapanxd)",
            formatChannelDisplayName("しんじさん", "shinjifromjapanxd"),
        )
        assertEquals("fallback_login", formatChannelDisplayName("", "fallback_login"))
    }

    @Test
    fun localFollowsEncodeDecodeAndToggleDeduplicateByLowercaseLogin() {
        val jp = SavedFavoriteChannel(
            login = "ShinjiFromJapanXD",
            displayName = "しんじさん",
            avatarUrl = "https://example.invalid/a:1;2.png",
            isPartner = true,
        )
        val (afterAdd, addedFlag) = toggleLocalFollowList(emptyList(), jp)
        assertTrue(addedFlag)
        assertEquals(1, afterAdd.size)
        assertEquals("shinjifromjapanxd", afterAdd[0].login)

        val encoded = encodeLocalFollows(afterAdd + jp.copy(login = "shinjifromjapanxd"))
        val decoded = decodeLocalFollows(encoded)
        assertEquals(1, decoded.size)
        assertEquals("しんじさん", decoded[0].displayName)
        assertEquals("https://example.invalid/a:1;2.png", decoded[0].avatarUrl)
        assertTrue(decoded[0].isPartner)

        val (afterRemove, removedFlag) = toggleLocalFollowList(decoded, jp)
        assertFalse(removedFlag)
        assertTrue(afterRemove.isEmpty())
    }

    @Test
    fun formatRoomStateSummaryHidesWhenInactiveAndFormatsActiveModes() {
        assertNull(formatRoomStateSummary(ChatRoomStateUi()))
        assertEquals(
            "Slow 30s · Followers-only · Sub-only · Emote-only",
            formatRoomStateSummary(
                ChatRoomStateUi(
                    slowModeSecs = 30,
                    followersOnlyMins = 0,
                    subsOnly = true,
                    emoteOnly = true,
                ),
            ),
        )
        assertEquals(
            "Followers-only (10m)",
            formatRoomStateSummary(ChatRoomStateUi(followersOnlyMins = 10)),
        )
    }

    @Test
    fun formatChatTimestampFormatsHoursAndMinutes() {
        assertEquals("", formatChatTimestamp(0L, ZoneOffset.UTC))
        // 2026-12-25T07:05:00Z
        assertEquals("07:05", formatChatTimestamp(1_798_182_300_000L, ZoneOffset.UTC))
    }

    @Test
    fun parseStartedAtAndFormatLiveUptimeHandlesValidShortLongNegativeAndNull() {
        assertNull(parseStartedAtEpochMs(null))
        assertNull(parseStartedAtEpochMs(""))
        assertNull(parseStartedAtEpochMs("not-a-timestamp"))
        assertNull(formatLiveUptime(null, 1_000_000L))

        val startMs = parseStartedAtEpochMs("2026-12-25T03:00:00Z")
        assertEquals(1_798_167_600_000L, startMs)

        // Negative elapsed (clock skew / future timestamp) -> hidden (null)
        assertNull(formatLiveUptime(startMs, startMs!! - 5_000L))

        // Under 1 hour -> MM:SS
        assertEquals("08:09", formatLiveUptime(startMs, startMs + (8 * 60 + 9) * 1_000L))

        // 1 hour or more -> HH:MM:SS
        assertEquals(
            "02:14:08",
            formatLiveUptime(startMs, startMs + (2 * 3_600 + 14 * 60 + 8) * 1_000L),
        )
    }

    @Test
    fun sleepTimerControllerSetsCancelsAndTriggersOnDeadlineDeterministically() {
        var fakeNow = 10_000L
        var scheduledAction: (() -> Unit)? = null
        var scheduledDelayMs = -1L
        var expiredCount = 0

        val controller = SleepTimerController(
            nowElapsedMs = { fakeNow },
            scheduleDelay = { delayMs, action ->
                scheduledDelayMs = delayMs
                scheduledAction = action
                {
                    if (scheduledAction === action) {
                        scheduledAction = null
                    }
                }
            },
            onExpired = { expiredCount += 1 },
        )

        // Set 15 min preset
        controller.setMinutes(15)
        assertEquals(900_000L, scheduledDelayMs)
        assertEquals(910_000L, controller.deadlineElapsedMs.value)
        assertEquals(15, controller.selectedPresetMinutes.value)
        assertEquals(900_000L, controller.remainingMs())
        assertEquals("15:00", formatSleepTimerCountdown(900_000L))
        assertEquals("15m", formatSleepTimerBadgeMinutes(900_000L))

        // Manual stop/cancel prevents expiration and resets state
        controller.cancel()
        assertNull(controller.deadlineElapsedMs.value)
        assertNull(controller.selectedPresetMinutes.value)
        assertNull(scheduledAction)
        assertEquals(0, expiredCount)

        // Set 30 min preset and advance to expiration
        fakeNow = 50_000L
        controller.setMinutes(30)
        assertEquals(1_850_000L, controller.deadlineElapsedMs.value)
        fakeNow = 1_850_000L
        scheduledAction?.invoke()
        assertEquals(1, expiredCount)
        assertNull(controller.deadlineElapsedMs.value)
        assertNull(controller.selectedPresetMinutes.value)
    }

    @Test
    fun appSettingsHasExpectedDefaults() {
        val defaults = AppSettings()
        assertFalse(defaults.amoledBlack)
        assertEquals(StartTab.HOME_LIVE, defaults.startTab)
        assertEquals(DefaultQualityPref.AUTO, defaults.defaultWifiQuality)
        assertEquals(DefaultQualityPref.AUTO, defaults.defaultCellularQuality)
        assertEquals(LivePreviewMode.WIFI_ONLY, defaults.livePreviewMode)
    }

    @Test
    fun livePreviewEligibilityHandlesModesNetworkAndMiniPlayer() {
        // OFF never allows autoplay or long-press
        assertFalse(shouldAllowAutoplayPreview(LivePreviewMode.OFF, isOnWifi = true, isMiniPlayerActive = false))
        assertFalse(shouldAllowLongPressPreview(LivePreviewMode.OFF, isMiniPlayerActive = false))

        // LONG_PRESS_ONLY blocks autoplay, allows long-press when MiniPlayer is inactive
        assertFalse(shouldAllowAutoplayPreview(LivePreviewMode.LONG_PRESS_ONLY, isOnWifi = true, isMiniPlayerActive = false))
        assertTrue(shouldAllowLongPressPreview(LivePreviewMode.LONG_PRESS_ONLY, isMiniPlayerActive = false))
        assertFalse(shouldAllowLongPressPreview(LivePreviewMode.LONG_PRESS_ONLY, isMiniPlayerActive = true))

        // WIFI_ONLY allows autoplay on Wi-Fi only, blocks on cellular or when MiniPlayer is active
        assertTrue(shouldAllowAutoplayPreview(LivePreviewMode.WIFI_ONLY, isOnWifi = true, isMiniPlayerActive = false))
        assertFalse(shouldAllowAutoplayPreview(LivePreviewMode.WIFI_ONLY, isOnWifi = false, isMiniPlayerActive = false))
        assertFalse(shouldAllowAutoplayPreview(LivePreviewMode.WIFI_ONLY, isOnWifi = true, isMiniPlayerActive = true))
        assertTrue(shouldAllowLongPressPreview(LivePreviewMode.WIFI_ONLY, isMiniPlayerActive = false))

        // ALWAYS allows autoplay on Wi-Fi & cellular, still blocked when MiniPlayer is active or feed hidden
        assertTrue(shouldAllowAutoplayPreview(LivePreviewMode.ALWAYS, isOnWifi = true, isMiniPlayerActive = false))
        assertTrue(shouldAllowAutoplayPreview(LivePreviewMode.ALWAYS, isOnWifi = false, isMiniPlayerActive = false))
        assertFalse(shouldAllowAutoplayPreview(LivePreviewMode.ALWAYS, isOnWifi = true, isMiniPlayerActive = true))
        assertFalse(shouldAllowAutoplayPreview(LivePreviewMode.ALWAYS, isOnWifi = true, isMiniPlayerActive = false, isFeedVisible = false))
    }

    @Test
    fun selectDominantVisibleCardKeyPicksHighestRatioAboveThresholdOrNull() {
        val viewportStart = 0
        val viewportEnd = 1000

        // Card A is 40% visible (top -600..400), Card B is 90% visible (top 400..1100, height 700 -> 600/700 = 0.857)
        val mixed = listOf(
            ViewportCardBounds("a", topPx = -600, heightPx = 1000),
            ViewportCardBounds("b", topPx = 400, heightPx = 700),
        )
        assertEquals("b", selectDominantVisibleCardKey(mixed, viewportStart, viewportEnd))

        // Two qualifying cards: picks highest ratio (c = 1.0 over b = 0.75)
        val twoValid = listOf(
            ViewportCardBounds("b", topPx = -100, heightPx = 400), // 300/400 = 0.75
            ViewportCardBounds("c", topPx = 300, heightPx = 400),  // 400/400 = 1.00
        )
        assertEquals("c", selectDominantVisibleCardKey(twoValid, viewportStart, viewportEnd))

        // All below 0.65 threshold -> returns null
        val allPartial = listOf(
            ViewportCardBounds("a", topPx = -400, heightPx = 1000), // 0.60
            ViewportCardBounds("b", topPx = 600, heightPx = 1000),  // 0.40
        )
        assertNull(selectDominantVisibleCardKey(allPartial, viewportStart, viewportEnd))

        // Empty list -> null
        assertNull(selectDominantVisibleCardKey(emptyList(), viewportStart, viewportEnd))
    }

    @Test
    fun retryOnTransientNetworkSucceedsOnSecondRetryWithExpectedBackoff() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        val result = retryOnTransientNetwork(
            isOnline = { true },
            delayFn = { delays.add(it) },
        ) {
            attempts += 1
            if (attempts < 3) {
                throw FfiException.Network("error sending request for url (https://gql.twitch.tv/gql)")
            }
            "ok"
        }

        assertEquals("ok", result)
        assertEquals(3, attempts)
        assertEquals(listOf(400L, 900L), delays)
    }

    @Test
    fun retryOnTransientNetworkFailsAfterThreeAttemptsOnPersistentNetworkError() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        try {
            retryOnTransientNetwork(
                isOnline = { true },
                delayFn = { delays.add(it) },
            ) {
                attempts += 1
                throw FfiException.Network("dns timeout")
            }
            fail("Expected FfiException.Network to be rethrown")
        } catch (_: FfiException.Network) {
            // Expected
        }

        assertEquals(3, attempts)
        assertEquals(listOf(400L, 900L), delays)
    }

    @Test
    fun retryOnTransientNetworkDoesNotRetryHttpStatusChannelOfflineOrCancellation() = runBlocking {
        val nonRetryable: List<Throwable> = listOf(
            FfiException.HttpStatus(503u, "service unavailable"),
            FfiException.ChannelOffline("offline"),
            CancellationException("cancelled"),
        )
        for (error in nonRetryable) {
            var attempts = 0
            val delays = mutableListOf<Long>()
            try {
                retryOnTransientNetwork(
                    isOnline = { true },
                    delayFn = { delays.add(it) },
                ) {
                    attempts += 1
                    throw error
                }
                fail("Expected exception to be rethrown: $error")
            } catch (thrown: Throwable) {
                assertEquals(error::class.java, thrown::class.java)
            }
            assertEquals("Should attempt once for ${error::class.java.simpleName}", 1, attempts)
            assertTrue("Should not delay for ${error::class.java.simpleName}", delays.isEmpty())
        }
    }

    @Test
    fun retryOnTransientNetworkFastFailsWhenOffline() = runBlocking {
        var attempts = 0
        val delays = mutableListOf<Long>()
        try {
            retryOnTransientNetwork(
                isOnline = { false },
                delayFn = { delays.add(it) },
            ) {
                attempts += 1
                throw FfiException.Network("network unreachable")
            }
            fail("Expected FfiException.Network on offline fast-fail")
        } catch (_: FfiException.Network) {
            // Expected
        }

        assertEquals(1, attempts)
        assertTrue(delays.isEmpty())
    }

    @Test
    fun errorMapperFormatsUserFriendlyMessagesWithoutLeakingRawFfiDetails() {
        val netMsg = FfiException.Network("error sending request for url (https://gql.twitch.tv/gql)")
            .toUserFriendlyMessage()
        assertEquals("Couldn't reach Twitch. Check your connection and try again.", netMsg)
        assertFalse(netMsg.contains("msg="))
        assertFalse(netMsg.contains("https://"))

        assertEquals(
            "Twitch is temporarily unavailable (HTTP 503).",
            FfiException.HttpStatus(503u, "bad gateway").toUserFriendlyMessage(),
        )
        assertEquals(
            "Too many requests. Please wait a moment.",
            FfiException.HttpStatus(429u, "rate limited").toUserFriendlyMessage(),
        )
        assertEquals(
            "This channel is offline.",
            FfiException.ChannelOffline("chan").toUserFriendlyMessage(),
        )

        val fallbackMsg = IllegalStateException("msg=internal error https://gql.twitch.tv/gql")
            .toUserFriendlyMessage()
        assertEquals("Something went wrong. Please try again.", fallbackMsg)
        assertFalse(fallbackMsg.contains("msg="))
        assertFalse(fallbackMsg.contains("https://"))
    }

    @Test
    fun nitroMotionCurvesClampProgressAndInterpolateExpectedEndpoints() {
        // Corner radius: 0dp at Expanded (1f), 10dp at Collapsed (0f), strictly clamped outside 0..1
        assertEquals(0f, playerCornerRadiusDp(1f), 0.001f)
        assertEquals(0f, playerCornerRadiusDp(1.5f), 0.001f)
        assertEquals(10f, playerCornerRadiusDp(0f), 0.001f)
        assertEquals(10f, playerCornerRadiusDp(-0.5f), 0.001f)
        assertEquals(5f, playerCornerRadiusDp(0.5f), 0.001f)

        // Player body alpha: 1f at 1f, 0f at <= 0.72f, smooth mid-value between 0.72f..1f
        assertEquals(1f, playerBodyAlpha(1f), 0.001f)
        assertEquals(1f, playerBodyAlpha(2f), 0.001f)
        assertEquals(0f, playerBodyAlpha(0.72f), 0.001f)
        assertEquals(0f, playerBodyAlpha(0f), 0.001f)
        assertEquals(0f, playerBodyAlpha(-1f), 0.001f)
        assertEquals(0.5f, playerBodyAlpha(0.86f), 0.001f)

        // MiniPlayer controls alpha: 0f at >= 0.35f, 1f at 0f, smooth mid-value between 0f..0.35f
        assertEquals(0f, miniPlayerControlsAlpha(1f), 0.001f)
        assertEquals(0f, miniPlayerControlsAlpha(0.35f), 0.001f)
        assertEquals(1f, miniPlayerControlsAlpha(0f), 0.001f)
        assertEquals(1f, miniPlayerControlsAlpha(-0.4f), 0.001f)
        assertEquals(0.5f, miniPlayerControlsAlpha(0.175f), 0.001f)

        // Bottom bar translation fraction: 0f at Collapsed (0f), 1f at Expanded (1f), clamped outside 0..1
        assertEquals(0f, bottomBarTranslationFraction(0f), 0.001f)
        assertEquals(0f, bottomBarTranslationFraction(-0.5f), 0.001f)
        assertEquals(1f, bottomBarTranslationFraction(1f), 0.001f)
        assertEquals(1f, bottomBarTranslationFraction(1.5f), 0.001f)
        assertTrue(bottomBarTranslationFraction(0.25f) in 0.01f..0.99f)
    }

    @Test
    fun floatingBarScrollReducerAppliesThresholdsDirectionFlipAndTopReset() {
        var state = FloatingBarScrollState(isVisible = true, accumulatedDeltaPx = 0f)

        // Small downward scroll below threshold keeps pill visible
        state = reduceFloatingBarScroll(state, scrollDownDeltaPx = 20f, hideThresholdPx = 48f, showThresholdPx = 16f)
        assertTrue(state.isVisible)
        assertEquals(20f, state.accumulatedDeltaPx, 0.001f)

        // Direction flip resets accumulation instead of adding to old downward delta
        state = reduceFloatingBarScroll(state, scrollDownDeltaPx = -5f, hideThresholdPx = 48f, showThresholdPx = 16f)
        assertTrue(state.isVisible)
        assertEquals(-5f, state.accumulatedDeltaPx, 0.001f)

        // Accumulate downward past hideThresholdPx -> hides
        state = reduceFloatingBarScroll(state, scrollDownDeltaPx = 30f, hideThresholdPx = 48f, showThresholdPx = 16f)
        assertTrue(state.isVisible)
        state = reduceFloatingBarScroll(state, scrollDownDeltaPx = 20f, hideThresholdPx = 48f, showThresholdPx = 16f)
        assertFalse(state.isVisible)
        assertEquals(0f, state.accumulatedDeltaPx, 0.001f)

        // Small upward scroll below showThresholdPx keeps hidden, next upward reveals
        state = reduceFloatingBarScroll(state, scrollDownDeltaPx = -10f, hideThresholdPx = 48f, showThresholdPx = 16f)
        assertFalse(state.isVisible)
        state = reduceFloatingBarScroll(state, scrollDownDeltaPx = -8f, hideThresholdPx = 48f, showThresholdPx = 16f)
        assertTrue(state.isVisible)

        // Reaching top immediately restores visibility
        val hidden = FloatingBarScrollState(isVisible = false, accumulatedDeltaPx = 12f)
        val atTop = reduceFloatingBarScroll(hidden, scrollDownDeltaPx = 0f, hideThresholdPx = 48f, showThresholdPx = 16f, isAtTop = true)
        assertTrue(atTop.isVisible)
        assertEquals(0f, atTop.accumulatedDeltaPx, 0.001f)
    }

    @Test
    fun miniPlayerDropOffsetScalesWithChromeHideAndClearsWhenExpanded() {
        // Visible pill -> 0 drop
        assertEquals(0f, miniPlayerDropOffsetPx(0f, 0f, 180f, 24f), 0.001f)

        // Collapsed + hidden pill -> full pill + gap drop
        assertEquals(204f, miniPlayerDropOffsetPx(0f, 1f, 180f, 24f), 0.001f)

        // Expanded player -> always 0 drop even if pill was hidden
        assertEquals(0f, miniPlayerDropOffsetPx(1f, 1f, 180f, 24f), 0.001f)

        // Mid-transition -> linear interpolation, strictly clamped outside 0..1
        assertEquals(102f, miniPlayerDropOffsetPx(0.5f, 1f, 180f, 24f), 0.001f)
        assertEquals(204f, miniPlayerDropOffsetPx(-0.5f, 1.5f, 180f, 24f), 0.001f)
        assertEquals(0f, miniPlayerDropOffsetPx(1.5f, 1f, 180f, 24f), 0.001f)
    }

    @Test
    fun videoAspectRatioModeCyclesFitFillStretchFit() {
        assertEquals(VideoAspectRatioMode.Fill, VideoAspectRatioMode.Fit.next())
        assertEquals(VideoAspectRatioMode.Stretch, VideoAspectRatioMode.Fill.next())
        assertEquals(VideoAspectRatioMode.Fit, VideoAspectRatioMode.Stretch.next())
    }

    @Test
    fun selectDefaultQualityCoversAutoAudioExactFallbackAndAllAboveTarget() {
        val options = listOf(
            QualityOption(PlayerPlaybackState.AUTO_QUALITY_ID, "Auto", "https://example.invalid/master.m3u8"),
            QualityOption("v-0", "1080p60 (Source)", "https://example.invalid/1080.m3u8", height = 1080),
            QualityOption("v-1", "720p60", "https://example.invalid/720p60.m3u8", height = 720),
            QualityOption("v-2", "720p30", "https://example.invalid/720p30.m3u8", height = 720),
            QualityOption("v-3", "480p", "https://example.invalid/480.m3u8", height = 480),
            QualityOption("v-4", "Audio only", "https://example.invalid/audio.m3u8", isAudioOnly = true, height = 0),
        )

        // Empty list returns null
        assertNull(selectDefaultQuality(emptyList(), DefaultQualityPref.P720))

        // AUTO selects Auto
        assertEquals("auto", selectDefaultQuality(options, DefaultQualityPref.AUTO)?.id)

        // AUDIO_ONLY selects Audio only
        assertEquals("v-4", selectDefaultQuality(options, DefaultQualityPref.AUDIO_ONLY)?.id)

        // Exact match prefers first matching variant (720p60 over 720p30)
        assertEquals("v-1", selectDefaultQuality(options, DefaultQualityPref.P720)?.id)
        assertEquals("v-0", selectDefaultQuality(options, DefaultQualityPref.P1080)?.id)

        // Fallback <= target when exact height is absent (e.g. target 720p when only 1080p & 480p exist)
        val no720 = options.filterNot { it.height == 720 }
        assertEquals("v-3", selectDefaultQuality(no720, DefaultQualityPref.P720)?.id)

        // Fallback when ALL video qualities are above target (target 360p -> picks lowest video 480p, not audio)
        assertEquals("v-3", selectDefaultQuality(options, DefaultQualityPref.P360)?.id)

        // Fallback to Auto when no video qualities exist
        val audioAndAuto = listOf(options.first(), options.last())
        assertEquals("auto", selectDefaultQuality(audioAndAuto, DefaultQualityPref.P720)?.id)
    }

    @Test
    fun backupJsonRoundTripsIgnoresUnknownKeysRejectsCorruptAndExcludesTokens() {
        val original = NitroBackupPayload(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            exportedAtEpochMs = 1_798_200_000_000L,
            appVersion = "1.0.0-rc3",
            localFollows = listOf(
                SavedFavoriteChannel(
                    login = "Caedrel",
                    displayName = "Caedrel",
                    avatarUrl = "https://static-cdn.jtvnw.net/avatar.png",
                    isPartner = true,
                ),
                SavedFavoriteChannel(
                    login = "shinjifromjapanxd",
                    displayName = "しんじさん",
                    avatarUrl = "",
                    isPartner = false,
                ),
            ),
            appSettings = AppSettings(
                amoledBlack = true,
                startTab = StartTab.HOME_FOLLOWING,
                defaultWifiQuality = DefaultQualityPref.P1080,
                defaultCellularQuality = DefaultQualityPref.P480,
                livePreviewMode = LivePreviewMode.LONG_PRESS_ONLY,
            ),
            chatSettings = ChatSettings(
                fontSizePreset = ChatFontSizePreset.Large,
                showTimestamps = true,
                animateEmotes = false,
            ),
        )

        val encoded = encodeBackupJson(original)
        // Strictly 0 OAuth / credential fields in backup output
        assertFalse(encoded.contains("accessToken", ignoreCase = true))
        assertFalse(encoded.contains("refreshToken", ignoreCase = true))
        assertFalse(encoded.contains("clientId", ignoreCase = true))
        assertFalse(encoded.contains("codeVerifier", ignoreCase = true))
        assertFalse(encoded.contains("Bearer", ignoreCase = true))

        val decoded = decodeBackupJson(encoded).getOrThrow()
        assertEquals(BACKUP_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(original.exportedAtEpochMs, decoded.exportedAtEpochMs)
        assertEquals(original.appVersion, decoded.appVersion)
        assertEquals(original.appSettings, decoded.appSettings)
        assertEquals(original.chatSettings, decoded.chatSettings)
        assertEquals(2, decoded.localFollows.size)
        assertEquals("caedrel", decoded.localFollows[0].login)
        assertEquals("しんじさん", decoded.localFollows[1].displayName)

        // Forward-compatible with unknown C3 keys (watchHistory, blocklist, extra nested fields)
        val forwardCompatJson = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMs": 1798200000000,
              "appVersion": "1.1.0",
              "watchHistory": [{"login": "shroud", "watchedAt": 12345}],
              "blocklist": ["spammer"],
              "appSettings": {
                "amoledBlack": false,
                "startTab": "BROWSE",
                "futureToggle": true
              },
              "chatSettings": {
                "fontSizePreset": "Small",
                "futureChatFlag": 42
              },
              "localFollows": [
                {"login": "Shroud", "displayName": "shroud", "isPartner": true, "extraField": "ok"}
              ]
            }
        """.trimIndent()
        val parsedForward = decodeBackupJson(forwardCompatJson).getOrThrow()
        assertEquals(StartTab.BROWSE, parsedForward.appSettings.startTab)
        assertEquals(ChatFontSizePreset.Small, parsedForward.chatSettings.fontSizePreset)
        assertEquals(listOf("shroud"), parsedForward.localFollows.map { it.login })

        // Rejects corrupt JSON, wrong root type, and unsupported schemaVersion
        assertTrue(decodeBackupJson("").isFailure)
        assertTrue(decodeBackupJson("{not-json").isFailure)
        assertTrue(decodeBackupJson("[1, 2, 3]").isFailure)
        assertTrue(decodeBackupJson("""{"schemaVersion": 2}""").isFailure)
        assertTrue(decodeBackupJson("""{"schemaVersion": 0}""").isFailure)
        assertTrue(decodeBackupJson("""{"appSettings": {}}""").isFailure)
        assertTrue(decodeBackupJson("""{"schemaVersion": 1, "localFollows": "bad"}""").isFailure)

        // Backup filename format
        assertEquals(
            "twitch-nitro-backup-20261225.json",
            formatBackupFilename(1_798_182_300_000L, ZoneOffset.UTC),
        )
    }

    @Test
    fun mergeLocalFollowsDeduplicatesCaseInsensitivelyAndPreservesExisting() {
        val existing = listOf(
            SavedFavoriteChannel("caedrel", "Caedrel", "https://a.invalid/1.png", true),
            SavedFavoriteChannel("shroud", "shroud", "", true),
        )
        val incoming = listOf(
            SavedFavoriteChannel("CAEDREL", "CaedrelDup", "", false),
            SavedFavoriteChannel("xQc", "xQc", "https://a.invalid/x.png", true),
            SavedFavoriteChannel("xqc", "xQcDup", "", false),
        )
        val (merged, addedCount) = mergeLocalFollows(existing, incoming)
        assertEquals(1, addedCount)
        assertEquals(listOf("caedrel", "shroud", "xqc"), merged.map { it.login })
        assertEquals("https://a.invalid/1.png", merged[0].avatarUrl)
    }

    @Test
    fun crashLogRedactionMasksAllSensitiveTokensAndHeaders() {
        val raw = """
            java.lang.RuntimeException: Request failed
            Authorization: Bearer secret_bearer_tok_123
            Client-ID: my_client_id_456
            PASS oauth:secret_irc_token_789
            https://example.invalid/cb?code=auth_code_abc&access_token=at_111&refresh_token=rt_222&client_id=cid_333&code_verifier=pkce_444
            at com.twitchnitro.app.MainActivity.onCreate(MainActivity.kt:42)
        """.trimIndent()

        val redacted = redactSensitiveCrashData(raw)
        assertFalse(redacted.contains("secret_bearer_tok_123"))
        assertFalse(redacted.contains("my_client_id_456"))
        assertFalse(redacted.contains("secret_irc_token_789"))
        assertFalse(redacted.contains("auth_code_abc"))
        assertFalse(redacted.contains("at_111"))
        assertFalse(redacted.contains("rt_222"))
        assertFalse(redacted.contains("cid_333"))
        assertFalse(redacted.contains("pkce_444"))
        assertTrue(redacted.contains("[REDACTED]"))
        assertTrue(redacted.contains("MainActivity.onCreate(MainActivity.kt:42)"))
    }

    @Test
    fun deepLinkParserAcceptsValidChannelUrlsAndRejectsReservedSubpathsAndOtherHosts() {
        // Accepted channel URLs
        assertEquals("shroud", parseTwitchChannelLogin("https://twitch.tv/shroud"))
        assertEquals("shroud", parseTwitchChannelLogin("https://www.twitch.tv/Shroud/"))
        assertEquals("xqc", parseTwitchChannelLogin("https://m.twitch.tv/xqc?foo=1&bar=2#chat"))
        assertEquals("test_user_99", parseTwitchChannelLogin("http://twitch.tv/Test_User_99"))

        // Rejected reserved paths
        val reserved = listOf(
            "directory", "videos", "clips", "downloads", "jobs", "turbo",
            "wallet", "settings", "subscriptions", "inventory", "drops",
            "login", "signup", "search", "p", "prime", "moderator", "u",
            "popout", "store", "friends", "messages",
        )
        for (path in reserved) {
            assertNull("Should reject reserved path /$path", parseTwitchChannelLogin("https://twitch.tv/$path"))
            assertNull("Should reject reserved path /$path/", parseTwitchChannelLogin("https://www.twitch.tv/$path/"))
        }

        // Rejected subpaths, invalid hosts, schemes, and invalid logins
        assertNull(parseTwitchChannelLogin("https://twitch.tv/"))
        assertNull(parseTwitchChannelLogin("https://twitch.tv/p/about"))
        assertNull(parseTwitchChannelLogin("https://twitch.tv/shroud/clip/abc123"))
        assertNull(parseTwitchChannelLogin("https://twitch.tv/shroud/videos"))
        assertNull(parseTwitchChannelLogin("https://twitch.tv/shroud/about"))
        assertNull(parseTwitchChannelLogin("https://twitch.tv/shroud/schedule"))
        assertNull(parseTwitchChannelLogin("https://evil-twitch.tv/shroud"))
        assertNull(parseTwitchChannelLogin("https://google.com/shroud"))
        assertNull(parseTwitchChannelLogin("twitchnitro://twitch.tv/shroud"))
        assertNull(parseTwitchChannelLogin("https://twitch.tv/bad-hyphen"))
        assertNull(parseTwitchChannelLogin("https://twitch.tv/${"a".repeat(26)}"))
        assertNull(parseTwitchChannelLogin(null))
        assertNull(parseTwitchChannelLogin(""))
    }

    @Test
    fun formatByteSizeAndAutoReconnectTransitionBehaveAsExpected() {
        assertEquals("0 B", formatByteSize(-10L))
        assertEquals("0 B", formatByteSize(0L))
        assertEquals("512 B", formatByteSize(512L))
        assertEquals("1.5 KB", formatByteSize(1_536L))
        assertEquals("12.5 MB", formatByteSize(13_107_200L))
        assertEquals("1.50 GB", formatByteSize(1_610_612_736L))

        assertTrue(shouldTriggerAutoReconnect(wasOnline = false, isNowOnline = true))
        assertFalse(shouldTriggerAutoReconnect(wasOnline = true, isNowOnline = true))
        assertFalse(shouldTriggerAutoReconnect(wasOnline = true, isNowOnline = false))
        assertFalse(shouldTriggerAutoReconnect(wasOnline = false, isNowOnline = false))
    }

    @Test
    fun backupImportEnforcesMaxSizeAndJsonNestingDepthWithoutStackOverflow() {
        // Streaming size guard rejects > 1 MB inputs before full allocation
        val oversized = ByteArray(MAX_BACKUP_IMPORT_BYTES + 128) { 'a'.code.toByte() }
        try {
            readBoundedUtf8(ByteArrayInputStream(oversized), MAX_BACKUP_IMPORT_BYTES)
            fail("Expected oversized backup stream to throw IllegalArgumentException")
        } catch (err: IllegalArgumentException) {
            assertTrue(err.message.orEmpty().contains("1 MB"))
        }

        // Exact 1 MB boundary is allowed through readBoundedUtf8
        val exactLimit = ByteArray(MAX_BACKUP_IMPORT_BYTES) { ' '.code.toByte() }
        assertEquals(MAX_BACKUP_IMPORT_BYTES, readBoundedUtf8(ByteArrayInputStream(exactLimit)).length)

        // Deeply nested JSON (> MAX_BACKUP_JSON_DEPTH = 32) fails gracefully without StackOverflowError
        val deepDepth = MAX_BACKUP_JSON_DEPTH + 10
        val deeplyNested = """{"schemaVersion":1,"extra":""" + "[".repeat(deepDepth) + "]".repeat(deepDepth) + "}"
        val deepResult = decodeBackupJson(deeplyNested)
        assertTrue(deepResult.isFailure)
        assertTrue(deepResult.exceptionOrNull()?.message.orEmpty().contains("depth", ignoreCase = true))

        // Nesting safely within limit (<= 32) still parses cleanly
        val safeDepth = 8
        val safeNested = """{"schemaVersion":1,"extra":""" + "[".repeat(safeDepth) + "]".repeat(safeDepth) + "}"
        assertTrue(decodeBackupJson(safeNested).isSuccess)
    }

    @Test
    fun channelFormattersHandleDurationFollowersPrimaryColorAndSafeHttpsLinks() {
        // Duration formatting
        assertEquals("0:00", formatMediaDuration(-5L))
        assertEquals("0:00", formatMediaDuration(0L))
        assertEquals("0:45", formatMediaDuration(45L))
        assertEquals("10:05", formatMediaDuration(605L))
        assertEquals("3:47:46", formatMediaDuration(13_666L))

        // Follower count formatting
        assertEquals("0", formatFollowerCount(-1L))
        assertEquals("420", formatFollowerCount(420L))
        assertEquals("1.5K", formatFollowerCount(1_500L))
        assertEquals("179.2K", formatFollowerCount(179_200L))
        assertEquals("1.2M", formatFollowerCount(1_200_000L))
        assertEquals("11.3M", formatFollowerCount(11_279_161L))

        // Primary color hex parsing with safe fallback
        val fallback = Color(0xFF9146FF)
        assertEquals(Color(0xFFFF38DB), parsePrimaryColorHex("FF38DB", fallback))
        assertEquals(Color(0xFF9146FF), parsePrimaryColorHex("#9146ff", fallback))
        assertEquals(fallback, parsePrimaryColorHex(null, fallback))
        assertEquals(fallback, parsePrimaryColorHex("", fallback))
        assertEquals(fallback, parsePrimaryColorHex("#FFF", fallback))
        assertEquals(fallback, parsePrimaryColorHex("ZZZZZZ", fallback))

        // Strict https:// guard for external panel & media links
        assertTrue(isSafeExternalHttpsUrl("https://www.twitch.tv/videos/12345"))
        assertTrue(isSafeExternalHttpsUrl("https://ironmouse.com/merch"))
        assertFalse(isSafeExternalHttpsUrl("http://insecure.example.com"))
        assertFalse(isSafeExternalHttpsUrl("javascript:alert(1)"))
        assertFalse(isSafeExternalHttpsUrl("file:///etc/passwd"))
        assertFalse(isSafeExternalHttpsUrl("intent://foo"))
        assertFalse(isSafeExternalHttpsUrl("https://"))
        assertFalse(isSafeExternalHttpsUrl(""))
        assertFalse(isSafeExternalHttpsUrl(null))

        // Schedule & relative date helpers
        val nowMs = 1_798_200_000_000L // 2026-12-25T12:00:00Z
        assertEquals("2h ago", formatRelativeDate("2026-12-25T10:00:00Z", nowMs))
        assertEquals("Yesterday", formatRelativeDate("2026-12-24T08:00:00Z", nowMs))
        assertEquals("3 days ago", formatRelativeDate("2026-12-22T08:00:00Z", nowMs))
        assertEquals("", formatRelativeDate("invalid-ts", nowMs))

        val today = LocalDate.of(2026, 12, 25)
        assertEquals("Today", formatScheduleDayHeader("2026-12-25T18:00:00Z", ZoneOffset.UTC, today))
        assertEquals("Tomorrow", formatScheduleDayHeader("2026-12-26T02:00:00Z", ZoneOffset.UTC, today))
        assertEquals("Sunday, Dec 27", formatScheduleDayHeader("2026-12-27T02:00:00Z", ZoneOffset.UTC, today))
        assertEquals("02:00 - 10:00", formatScheduleTimeRange("2026-12-26T02:00:00Z", "2026-12-26T10:00:00Z", ZoneOffset.UTC))
        assertEquals("02:00", formatScheduleTimeRange("2026-12-26T02:00:00Z", null, ZoneOffset.UTC))
        assertEquals(
            "shroud's next stream is on Dec 26 at 02:00.",
            formatNextStreamHeadline("shroud", "2026-12-26T02:00:00Z", ZoneOffset.UTC),
        )
        assertEquals("Last live Dec 19", formatLastLiveDate("2026-12-19T18:00:00Z", ZoneOffset.UTC))
        assertNull(formatLastLiveDate("", ZoneOffset.UTC))

        // Past schedule segments must be filtered out while active/upcoming segments stay sorted
        val mixedSchedule = listOf(
            ChannelScheduleSegmentUi(
                id = "past-1",
                title = "Past Stream",
                startTime = "2026-12-21T02:00:00Z",
                endTime = "2026-12-21T10:00:00Z",
                categoryName = null,
                isCancelled = false,
            ),
            ChannelScheduleSegmentUi(
                id = "future-2",
                title = "Sunday Stream",
                startTime = "2026-12-27T02:00:00Z",
                endTime = "2026-12-27T10:00:00Z",
                categoryName = "Valorant",
                isCancelled = false,
            ),
            ChannelScheduleSegmentUi(
                id = "future-1",
                title = "Tomorrow Stream",
                startTime = "2026-12-26T02:00:00Z",
                endTime = "2026-12-26T10:00:00Z",
                categoryName = null,
                isCancelled = false,
            ),
        )
        val upcoming = filterUpcomingScheduleSegments(mixedSchedule, nowMs)
        assertEquals(listOf("future-1", "future-2"), upcoming.map { it.id })
    }

    @Test
    fun vodClipSeekClampSpeedResetClipPeriodAndSubscriberOnlyErrorWorkSafely() = runBlocking {
        // 1. Seek & ±10s skip clamping at 0 and durationMs boundaries
        assertEquals(0L, clampSeekPositionMs(-5_000L, 60_000L))
        assertEquals(60_000L, clampSeekPositionMs(95_000L, 60_000L))
        assertEquals(12_000L, clampSeekPositionMs(12_000L, 60_000L))
        assertEquals(0L, computeSkipSeekTargetMs(4_000L, -10_000L, 60_000L))
        assertEquals(60_000L, computeSkipSeekTargetMs(55_000L, 10_000L, 60_000L))
        assertEquals(30_000L, computeSkipSeekTargetMs(20_000L, 10_000L, 60_000L))

        // 2. Playback speed clamping & automatic reset to 1.0f when entering Live mode
        assertEquals(0.5f, clampPlaybackSpeed(0.1f))
        assertEquals(2.0f, clampPlaybackSpeed(4.0f))
        assertEquals(1.0f, clampPlaybackSpeed(Float.NaN))
        assertEquals(1.5f, resolvePlaybackSpeedForContentKind(PlaybackContentKind.Vod, 1.5f))
        assertEquals(1.25f, resolvePlaybackSpeedForContentKind(PlaybackContentKind.Clip, 1.25f))
        assertEquals(1.0f, resolvePlaybackSpeedForContentKind(PlaybackContentKind.Live, 1.75f))
        assertEquals("1x", formatPlaybackSpeedLabel(1.0f))
        assertEquals("1.5x", formatPlaybackSpeedLabel(1.5f))
        assertEquals("2x", formatPlaybackSpeedLabel(2.0f))

        // 3. ClipPeriodFilter -> FfiClipPeriod mapping
        assertEquals(FfiClipPeriod.LAST_DAY, ClipPeriodFilter.LastDay.ffiPeriod)
        assertEquals(FfiClipPeriod.LAST_WEEK, ClipPeriodFilter.LastWeek.ffiPeriod)
        assertEquals(FfiClipPeriod.LAST_MONTH, ClipPeriodFilter.LastMonth.ffiPeriod)
        assertEquals(FfiClipPeriod.ALL_TIME, ClipPeriodFilter.AllTime.ffiPeriod)

        // 4. ErrorMapper maps SubscriberOnly cleanly (no URL/msg= leak) & never retries it
        val subErr = FfiException.SubscriberOnly("msg=https://usher.ttvnw.net/vod/12345 SUB_ONLY")
        val friendly = subErr.toUserFriendlyMessage()
        assertEquals("This video is for subscribers only.", friendly)
        assertFalse(friendly.contains("http"))
        assertFalse(friendly.contains("msg="))

        var attempts = 0
        try {
            retryOnTransientNetwork(isOnline = { true }, delayFn = {}) {
                attempts += 1
                throw subErr
            }
            fail("Expected SubscriberOnly to propagate without retry")
        } catch (_: FfiException.SubscriberOnly) {
            assertEquals(1, attempts)
        }

        // 5. canAttachToEngine separates Live vs Vod vs Clip cleanly
        val sampleQuality = listOf(QualityOption("auto", "Auto", "https://example.com/p.m3u8"))
        val vodState = PlayerPlaybackState(
            contentKind = PlaybackContentKind.Vod,
            activeMediaId = "2962393040",
            hasActiveMedia = true,
            activeChannelLogin = "shroud",
            availableQualities = sampleQuality,
        )
        assertTrue(canAttachToEngine(vodState, "shroud", PlaybackContentKind.Vod, "2962393040"))
        assertFalse(canAttachToEngine(vodState, "shroud", PlaybackContentKind.Live, ""))
        assertFalse(canAttachToEngine(vodState, "shroud", PlaybackContentKind.Vod, "9999999"))
    }
}
