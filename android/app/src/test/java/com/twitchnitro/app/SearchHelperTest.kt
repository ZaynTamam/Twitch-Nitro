package com.twitchnitro.app

import com.twitchnitro.app.data.MAX_RECENT_SEARCHES
import com.twitchnitro.app.data.RESERVED_DIRECT_JUMP_PATHS
import com.twitchnitro.app.data.SearchSessionCache
import com.twitchnitro.app.data.SearchSuggestionSeqGuard
import com.twitchnitro.app.data.addRecentSearchQuery
import com.twitchnitro.app.data.decodeRecentSearches
import com.twitchnitro.app.data.encodeRecentSearches
import com.twitchnitro.app.data.normalizeDirectJumpLogin
import com.twitchnitro.app.data.removeRecentSearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchHelperTest {

    @Test
    fun normalizeDirectJumpLoginValidatesFormatPrefixLengthAndAll22ReservedPaths() {
        // Valid inputs
        assertEquals("shroud", normalizeDirectJumpLogin("shroud"))
        assertEquals("shroud", normalizeDirectJumpLogin("  SHROUD  "))
        assertEquals("shroud", normalizeDirectJumpLogin("@shroud"))
        assertEquals("fps_shaka", normalizeDirectJumpLogin("  @FPS_Shaka "))
        assertEquals("h", normalizeDirectJumpLogin("H"))
        assertEquals("a".repeat(25), normalizeDirectJumpLogin("A".repeat(25)))

        // Invalid formats, symbols, whitespace, length > 25
        assertNull(normalizeDirectJumpLogin(null))
        assertNull(normalizeDirectJumpLogin(""))
        assertNull(normalizeDirectJumpLogin("   "))
        assertNull(normalizeDirectJumpLogin("@"))
        assertNull(normalizeDirectJumpLogin("@@shroud"))
        assertNull(normalizeDirectJumpLogin("shroud live"))
        assertNull(normalizeDirectJumpLogin("shroud-tv"))
        assertNull(normalizeDirectJumpLogin("shroud.tv"))
        assertNull(normalizeDirectJumpLogin("shroud/videos"))
        assertNull(normalizeDirectJumpLogin("shroud!"))
        assertNull(normalizeDirectJumpLogin("a".repeat(26)))

        // All 22 reserved Twitch system paths rejected (plain, uppercase, and with @)
        assertEquals(22, RESERVED_DIRECT_JUMP_PATHS.size)
        for (reserved in RESERVED_DIRECT_JUMP_PATHS) {
            assertNull("Expected reserved '$reserved' to be rejected", normalizeDirectJumpLogin(reserved))
            assertNull("Expected uppercase '${reserved.uppercase()}' to be rejected", normalizeDirectJumpLogin(reserved.uppercase()))
            assertNull("Expected '@$reserved' to be rejected", normalizeDirectJumpLogin("@$reserved"))
        }
    }

    @Test
    fun recentSearchesDeduplicateCaseInsensitivelyMoveToFrontEnforceCapAndRoundTrip() {
        var list = emptyList<String>()
        list = addRecentSearchQuery(list, "   ")
        assertTrue(list.isEmpty())

        for (i in 1..10) {
            list = addRecentSearchQuery(list, "query$i")
        }
        assertEquals(MAX_RECENT_SEARCHES, list.size)
        assertEquals(
            listOf("query10", "query9", "query8", "query7", "query6", "query5", "query4", "query3"),
            list,
        )

        // Case-insensitive duplicate moves to front with new casing without growing size
        list = addRecentSearchQuery(list, "  QUERY5  ")
        assertEquals(MAX_RECENT_SEARCHES, list.size)
        assertEquals("QUERY5", list.first())
        assertEquals(1, list.count { it.equals("query5", ignoreCase = true) })

        // Remove entry case-insensitively
        list = removeRecentSearchQuery(list, "query9")
        assertEquals(7, list.size)
        assertFalse(list.any { it.equals("query9", ignoreCase = true) })

        // Round-trip encode/decode preserves order & dedups
        val encoded = encodeRecentSearches(list)
        assertEquals(list, decodeRecentSearches(encoded))
    }

    @Test
    fun suggestionSeqGuardRejectsStaleOutOfOrderResponses() {
        val guard = SearchSuggestionSeqGuard()
        val s1 = guard.next()
        assertTrue(guard.isCurrent(s1))

        val s2 = guard.next()
        assertFalse(guard.isCurrent(s1))
        assertTrue(guard.isCurrent(s2))

        val s3 = guard.next()
        assertFalse(guard.isCurrent(s1))
        assertFalse(guard.isCurrent(s2))
        assertTrue(guard.isCurrent(s3))
    }

    @Test
    fun searchSessionCacheNormalizesKeysAndEvictsLeastRecentlyUsed() {
        val cache = SearchSessionCache<String>(maxEntries = 3)
        cache.put("  SH ", "sh-result")
        cache.put("h", "h-result")
        cache.put("dota", "dota-result")

        // Case/whitespace normalized lookup refreshes LRU order for "sh"
        assertEquals("sh-result", cache.get("sh"))

        // Adding 4th item evicts "h" (eldest), keeping "sh", "dota", "valorant"
        cache.put("valorant", "val-result")
        assertEquals(3, cache.size())
        assertNull(cache.get("h"))
        assertEquals("sh-result", cache.get("SH"))
        assertEquals("dota-result", cache.get("dota"))
        assertEquals("val-result", cache.get("valorant"))
    }
}
