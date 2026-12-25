package com.twitchnitro.app

import com.twitchnitro.app.data.AppSettings
import com.twitchnitro.app.data.DefaultQualityPref
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.data.PendingPkceState
import com.twitchnitro.app.data.SavedFavoriteChannel
import com.twitchnitro.app.data.StartTab
import com.twitchnitro.app.data.decodeLocalFollows
import com.twitchnitro.app.data.decodePendingPkce
import com.twitchnitro.app.data.encodeLocalFollows
import com.twitchnitro.app.data.encodePendingPkce
import com.twitchnitro.app.data.toggleLocalFollowList
import com.twitchnitro.app.player.PlayerPlaybackState
import com.twitchnitro.app.player.QualityOption
import com.twitchnitro.app.player.SleepTimerController
import com.twitchnitro.app.player.VideoAspectRatioMode
import com.twitchnitro.app.player.formatSleepTimerBadgeMinutes
import com.twitchnitro.app.player.formatSleepTimerCountdown
import com.twitchnitro.app.player.selectDefaultQuality
import com.twitchnitro.app.ui.components.formatChannelDisplayName
import com.twitchnitro.app.ui.components.formatChatTimestamp
import com.twitchnitro.app.ui.components.formatViewerCount
import com.twitchnitro.app.ui.screens.ChatMergeOp
import com.twitchnitro.app.ui.screens.ChatMessageUi
import com.twitchnitro.app.ui.screens.ChatRoomStateUi
import com.twitchnitro.app.ui.screens.ChatSegmentUi
import com.twitchnitro.app.ui.screens.LiveChannelUi
import com.twitchnitro.app.ui.screens.canAttachToEngine
import com.twitchnitro.app.ui.screens.deriveHomeCategoryChips
import com.twitchnitro.app.ui.screens.formatLiveUptime
import com.twitchnitro.app.ui.screens.formatQualityLabel
import com.twitchnitro.app.ui.screens.formatRoomStateSummary
import com.twitchnitro.app.ui.screens.mergeChatBuffer
import com.twitchnitro.app.ui.screens.parseStartedAtEpochMs
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
