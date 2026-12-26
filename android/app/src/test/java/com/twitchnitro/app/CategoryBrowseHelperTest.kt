package com.twitchnitro.app

import com.twitchnitro.app.data.DirectorySortUi
import com.twitchnitro.app.data.FollowedCategory
import com.twitchnitro.app.data.decodeFollowedCategories
import com.twitchnitro.app.data.encodeFollowedCategories
import com.twitchnitro.app.data.formatStreamLanguageLabel
import com.twitchnitro.app.data.hasActiveDirectoryFilter
import com.twitchnitro.app.data.isCategoryFollowed
import com.twitchnitro.app.data.normalizeFilterTag
import com.twitchnitro.app.data.toggleLocalCategoryFollowList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryBrowseHelperTest {

    @Test
    fun formatStreamLanguageLabelMapsKnownCodesAndFallsBackCleanly() {
        assertEquals("English", formatStreamLanguageLabel("en"))
        assertEquals("Bahasa Indonesia", formatStreamLanguageLabel("ID"))
        assertEquals("日本語", formatStreamLanguageLabel(" ja "))
        assertEquals("한국어", formatStreamLanguageLabel("ko"))
        assertEquals("Español", formatStreamLanguageLabel("ES"))
        assertEquals("Français", formatStreamLanguageLabel("fr"))
        assertEquals("Deutsch", formatStreamLanguageLabel("de"))
        assertEquals("Português", formatStreamLanguageLabel("pt"))
        assertEquals("Русский", formatStreamLanguageLabel("ru"))
        assertEquals("中文", formatStreamLanguageLabel("zh"))
        assertEquals("ไทย", formatStreamLanguageLabel("th"))
        assertEquals("PL", formatStreamLanguageLabel("pl"))
        assertNull(formatStreamLanguageLabel(""))
        assertNull(formatStreamLanguageLabel("   "))
        assertNull(formatStreamLanguageLabel(null))
    }

    @Test
    fun normalizeFilterTagStripsHashCollapsesSpacesAndCapsLength() {
        assertEquals("VTuber", normalizeFilterTag("  #VTuber  "))
        assertEquals("FPS", normalizeFilterTag("###FPS"))
        assertEquals("No Backseating", normalizeFilterTag("#No   Backseating"))
        assertEquals(25, normalizeFilterTag("abcdefghijklmnopqrstuvwxyz012345")?.length)
        assertNull(normalizeFilterTag(""))
        assertNull(normalizeFilterTag("   ###   "))
        assertNull(normalizeFilterTag(null))
    }

    @Test
    fun hasActiveDirectoryFilterDetectsSortLanguageAndTag() {
        assertFalse(hasActiveDirectoryFilter(DirectorySortUi.Recommended, null, null))
        assertFalse(hasActiveDirectoryFilter(DirectorySortUi.Recommended, "  ", "###"))
        assertTrue(hasActiveDirectoryFilter(DirectorySortUi.ViewersDesc, null, null))
        assertTrue(hasActiveDirectoryFilter(DirectorySortUi.ViewersAsc, null, null))
        assertTrue(hasActiveDirectoryFilter(DirectorySortUi.RecentlyStarted, null, null))
        assertTrue(hasActiveDirectoryFilter(DirectorySortUi.Recommended, "JA", null))
        assertTrue(hasActiveDirectoryFilter(DirectorySortUi.Recommended, null, "#FPS"))
    }

    @Test
    fun localCategoryFollowToggleDeduplicatesAndRoundTripsSerialization() {
        val gta = FollowedCategory(
            id = "32982",
            name = "Grand Theft Auto V",
            displayName = "Grand Theft Auto V",
            boxArtUrl = "https://cdn.example/gta.jpg",
        )
        val valo = FollowedCategory(
            id = "516575",
            name = "VALORANT",
            displayName = "VALORANT",
            boxArtUrl = "https://cdn.example/valo.jpg",
        )

        val (afterGta, addedGta) = toggleLocalCategoryFollowList(emptyList(), gta)
        assertTrue(addedGta)
        assertEquals(listOf(gta), afterGta)
        assertTrue(isCategoryFollowed(afterGta, "grand theft auto v"))
        assertTrue(isCategoryFollowed(afterGta, "32982"))

        val (afterValo, addedValo) = toggleLocalCategoryFollowList(afterGta, valo)
        assertTrue(addedValo)
        assertEquals(listOf(valo, gta), afterValo)

        // Case-insensitive toggle removes existing entry
        val (afterRemove, stillFollowing) = toggleLocalCategoryFollowList(
            afterValo,
            FollowedCategory(name = "grand theft auto v"),
        )
        assertFalse(stillFollowing)
        assertEquals(listOf(valo), afterRemove)
        assertFalse(isCategoryFollowed(afterRemove, "Grand Theft Auto V"))

        // Round-trip encode/decode preserves entries and deduplicates
        val encoded = encodeFollowedCategories(listOf(valo, gta, FollowedCategory(name = "valorant")))
        val decoded = decodeFollowedCategories(encoded)
        assertEquals(listOf(valo, gta), decoded)
    }
}
