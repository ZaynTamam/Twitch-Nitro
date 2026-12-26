package com.twitchnitro.app

import com.twitchnitro.app.data.AdAudioMode
import com.twitchnitro.app.player.TwitchAdBreak
import com.twitchnitro.app.player.TwitchHlsAdParser
import com.twitchnitro.app.ui.components.formatAdBreakBadgeLabel
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwitchHlsAdParserTest {

    @Test
    fun parsesTwitchStitchedAdDateRangeAndZeroIndexedPodPosition() {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:2
            #EXT-X-PROGRAM-DATE-TIME:2026-12-26T12:00:00.000Z
            #EXT-X-DATERANGE:ID="stitched-ad-1700000",CLASS="twitch-stitched-ad",START-DATE="2026-12-26T12:00:00.000Z",DURATION=15.0,X-TV-TWITCH-AD-POD-POSITION="0",X-TV-TWITCH-AD-POD-LENGTH="3",X-TV-TWITCH-AD-ROLL-TYPE="PREROLL"
            #EXTINF:2.000,live
            https://edge.example/seg0.ts
        """.trimIndent()

        val ads = TwitchHlsAdParser.parseAdBreaks(playlist)
        assertEquals(1, ads.size)
        val ad = ads.first()
        assertEquals("stitched-ad-1700000", ad.id)
        assertEquals(Instant.parse("2026-12-26T12:00:00.000Z").toEpochMilli(), ad.startEpochMs)
        assertEquals(15.0, ad.durationSec, 0.001)
        assertEquals(1, ad.podPosition) // 0-indexed -> 1-based
        assertEquals(3, ad.podLength)
        assertEquals("PREROLL", ad.rollType)
        assertTrue(TwitchHlsAdParser.hasActiveAd(playlist))
    }

    @Test
    fun parsesScte35OutAndHandlesMissingPodAttributes() {
        val playlist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:2
            #EXT-X-PROGRAM-DATE-TIME:2026-12-26T12:05:00.000Z
            #EXT-X-DATERANGE:ID="scte-ad-1",START-DATE="2026-12-26T12:05:00.000Z",PLANNED-DURATION=30.0,SCTE35-OUT=0xFC302500000000000000FFF01405000000017FEFFE2E
            #EXTINF:2.000,live
            https://edge.example/seg1.ts
        """.trimIndent()

        val ads = TwitchHlsAdParser.parseAdBreaks(playlist)
        assertEquals(1, ads.size)
        val ad = ads.first()
        assertEquals("scte-ad-1", ad.id)
        assertEquals(30.0, ad.durationSec, 0.001)
        assertNull(ad.podPosition)
        assertNull(ad.podLength)
        assertNull(ad.rollType)
        assertTrue(TwitchHlsAdParser.hasActiveAd(playlist))
    }

    @Test
    fun ignoresNonAdDateRangeAndLooseAmazonTitleStrings() {
        val playlist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:2
            #EXT-X-PROGRAM-DATE-TIME:2026-12-26T12:10:00.000Z
            #EXT-X-DATERANGE:ID="trigger-1",CLASS="twitch-trigger",START-DATE="2026-12-26T12:10:00.000Z",DURATION=10.0,TITLE="Amazon|Prime Gaming Drop"
            #EXTINF:2.000,Amazon|live
            https://edge.example/seg2.ts
        """.trimIndent()

        val ads = TwitchHlsAdParser.parseAdBreaks(playlist)
        assertTrue(ads.isEmpty())
        assertFalse(TwitchHlsAdParser.hasActiveAd(playlist))
    }

    @Test
    fun ignoresStaleAdInSlidingWindowWhenLiveEdgeHasPassed() {
        val playlist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:2
            #EXT-X-DATERANGE:ID="old-ad",CLASS="twitch-stitched-ad",START-DATE="2026-12-26T12:00:00.000Z",DURATION=15.0,X-TV-TWITCH-AD-POD-POSITION="2",X-TV-TWITCH-AD-POD-LENGTH="3"
            #EXT-X-PROGRAM-DATE-TIME:2026-12-26T12:00:16.000Z
            #EXTINF:2.000,live
            https://edge.example/seg10.ts
            #EXT-X-PROGRAM-DATE-TIME:2026-12-26T12:00:18.000Z
            #EXTINF:2.000,live
            https://edge.example/seg11.ts
        """.trimIndent()

        val ads = TwitchHlsAdParser.parseAdBreaks(playlist)
        assertEquals(1, ads.size)
        assertEquals(3, ads.first().podPosition)
        assertFalse(TwitchHlsAdParser.hasActiveAd(playlist))
    }

    @Test
    fun prunesExpiredAdsOlderThanRetentionWindow() {
        val t0 = Instant.parse("2026-12-26T12:00:00.000Z").toEpochMilli()
        val oldAd = TwitchAdBreak(id = "old", startEpochMs = t0, durationSec = 15.0)
        val recentAd = TwitchAdBreak(id = "recent", startEpochMs = t0 + 300_000L, durationSec = 15.0)
        val now = t0 + 350_000L // oldAd ended at t0+15s; 350s - 15s = 335s > 300s retention

        val pruned = TwitchHlsAdParser.pruneExpiredAds(
            ads = listOf(oldAd, recentAd),
            nowEpochMs = now,
            retentionMs = 300_000L,
        )
        assertEquals(listOf("recent"), pruned.map { it.id })
    }

    @Test
    fun computesRemainingTimeAndProgressClamped() {
        val start = 1_000_000L
        val ad = TwitchAdBreak(id = "ad-1", startEpochMs = start, durationSec = 20.0)
        assertTrue(ad.isActiveAt(start))
        assertTrue(ad.isActiveAt(start + 19_999L))
        assertFalse(ad.isActiveAt(start + 20_000L))
        assertEquals(15_000L, ad.remainingMsAt(start + 5_000L))
        assertEquals(0.25f, ad.progressAt(start + 5_000L), 0.001f)
        assertEquals(0L, ad.remainingMsAt(start + 25_000L))
        assertEquals(1.0f, ad.progressAt(start + 25_000L), 0.001f)
    }

    @Test
    fun adAudioModeCyclesAndMapsVolumes() {
        assertEquals(AdAudioMode.DUCKED, AdAudioMode.fromStored(null))
        assertEquals(0.15f, AdAudioMode.DUCKED.volumeFloat, 0.001f)
        assertEquals(0.0f, AdAudioMode.MUTED.volumeFloat, 0.001f)
        assertEquals(1.0f, AdAudioMode.FULL.volumeFloat, 0.001f)
        assertEquals(AdAudioMode.MUTED, AdAudioMode.DUCKED.next())
        assertEquals(AdAudioMode.FULL, AdAudioMode.MUTED.next())
        assertEquals(AdAudioMode.DUCKED, AdAudioMode.FULL.next())
    }

    @Test
    fun formatsAdBadgeLabelsCleanlyForSingleAndMultiAdPods() {
        val multiPod = TwitchAdBreak(
            id = "ad-pod-1",
            startEpochMs = 1_000L,
            durationSec = 30.0,
            podPosition = 1,
            podLength = 3,
        )
        assertEquals("Ad 1/3 · 15s", formatAdBreakBadgeLabel(multiPod, 14_200L))
        assertEquals("Ad · 15s", formatAdBreakBadgeLabel(multiPod, 14_200L, compact = true))

        val singlePod = TwitchAdBreak(
            id = "ad-pod-single",
            startEpochMs = 1_000L,
            durationSec = 15.0,
            podPosition = 1,
            podLength = 1,
        )
        assertEquals("Ad · 15s", formatAdBreakBadgeLabel(singlePod, 14_200L))

        val withoutPod = TwitchAdBreak(
            id = "ad-nopod",
            startEpochMs = 1_000L,
            durationSec = 15.0,
        )
        assertEquals("Ad · 8s", formatAdBreakBadgeLabel(withoutPod, 7_500L))
        assertEquals("Ad", formatAdBreakBadgeLabel(withoutPod, 0L))
    }
}
