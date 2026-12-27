package com.twitchnitro.app

import com.twitchnitro.app.ui.components.appendLiveThumbnailCacheBuster
import com.twitchnitro.app.ui.components.buildLiveThumbnailVersionTag
import com.twitchnitro.app.ui.components.computeLiveThumbnailTimeBucket
import com.twitchnitro.app.ui.components.isLiveStreamThumbnailUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveThumbnailHelperTest {

    @Test
    fun detectsOnlyLivePreviewUrls() {
        assertTrue(
            isLiveStreamThumbnailUrl(
                "https://static-cdn.jtvnw.net/previews-ttv/live_user_rtainjapan-640x360.jpg",
            ),
        )
        assertTrue(
            isLiveStreamThumbnailUrl(
                "https://static-cdn.jtvnw.net/PREVIEWS-TTV/LIVE_USER_test-640x360.jpg",
            ),
        )
        assertFalse(
            isLiveStreamThumbnailUrl(
                "https://static-cdn.jtvnw.net/cf_vods/d123/thumb/thumb0-640x360.jpg",
            ),
        )
        assertFalse(
            isLiveStreamThumbnailUrl(
                "https://static-cdn.jtvnw.net/jtv_user_pictures/abc-profile_image-300x300.png",
            ),
        )
        assertFalse(isLiveStreamThumbnailUrl(""))
        assertFalse(isLiveStreamThumbnailUrl(null))
    }

    @Test
    fun timeBucketQuantizesToTwoMinuteWindows() {
        val t0 = 1_798_378_320_000L // divisible by 120s
        val t1 = t0 + 119_999L
        val t2 = t0 + 120_000L

        assertEquals(
            computeLiveThumbnailTimeBucket(t0),
            computeLiveThumbnailTimeBucket(t1),
        )
        assertEquals(
            computeLiveThumbnailTimeBucket(t0) + 1L,
            computeLiveThumbnailTimeBucket(t2),
        )
    }

    @Test
    fun versionTagCombinesBucketAndRefreshToken() {
        assertEquals("14986486_0", buildLiveThumbnailVersionTag(14_986_486L, 0L))
        assertEquals("14986486_3", buildLiveThumbnailVersionTag(14_986_486L, 3L))
    }

    @Test
    fun cacheBusterAppendsReplacesAndLeavesNonLiveUntouched() {
        val liveUrl = "https://static-cdn.jtvnw.net/previews-ttv/live_user_rtainjapan-640x360.jpg"
        assertEquals(
            "$liveUrl?nitro_cb=100_1",
            appendLiveThumbnailCacheBuster(liveUrl, "100_1"),
        )
        assertEquals(
            "$liveUrl?foo=1&nitro_cb=100_2",
            appendLiveThumbnailCacheBuster("$liveUrl?foo=1&nitro_cb=100_1", "100_2"),
        )
        assertEquals(
            "$liveUrl?nitro_cb=100_3#frag",
            appendLiveThumbnailCacheBuster("$liveUrl#frag", "100_3"),
        )

        val vodUrl = "https://static-cdn.jtvnw.net/cf_vods/d123/thumb/thumb0-640x360.jpg"
        assertEquals(vodUrl, appendLiveThumbnailCacheBuster(vodUrl, "100_1"))
    }
}
