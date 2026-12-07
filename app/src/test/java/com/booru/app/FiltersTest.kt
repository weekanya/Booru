package com.booru.app

import com.booru.app.data.AiFilter
import com.booru.app.data.TagBlacklistMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FiltersTest {

    private fun media(tags: String) = RemoteMedia(url = "https://example.com/a.jpg", preview = "", tags = tags, score = 0, source = "Test", id = "1")

    @Test
    fun aiTagsAreDetected() {
        assertTrue(AiFilter.isAiGeneratedPost("1girl ai_generated solo"))
        assertTrue(AiFilter.isAiGeneratedPost("stable_diffusion_xl"))
        assertTrue(AiFilter.isAiGeneratedPost("synthetic"))
    }

    @Test
    fun syntheticCompoundsAreNotAi() {
        assertFalse(AiFilter.isAiGeneratedPost("synthetic_hair 1girl"))
        assertFalse(AiFilter.isAiGeneratedPost("1girl solo"))
    }

    @Test
    fun blacklistMatchesExactPrefixSuffixAndMiddleWildcards() {
        val item = media("artist:foo long_hair blue_eyes")
        assertTrue(TagBlacklistMatcher.isBlacklisted(item, listOf("foo")))
        assertTrue(TagBlacklistMatcher.isBlacklisted(item, listOf("long_*")))
        assertTrue(TagBlacklistMatcher.isBlacklisted(item, listOf("*_eyes")))
        assertTrue(TagBlacklistMatcher.isBlacklisted(item, listOf("b*e_e*s")))
        assertFalse(TagBlacklistMatcher.isBlacklisted(item, listOf("short_*")))
        assertFalse(TagBlacklistMatcher.isBlacklisted(item, emptyList()))
    }

    @Test
    fun contentKeyUsesMd5WhenPresent() {
        val md5 = "0123456789abcdef0123456789abcdef"
        val a = RemoteMedia(url = "https://a.com/images/$md5.jpg", preview = "", tags = "", score = 0, source = "A", id = "1", sourceId = "a")
        val b = RemoteMedia(url = "https://b.com/data/$md5.jpg", preview = "", tags = "", score = 0, source = "B", id = "2", sourceId = "b")
        assertEquals(a.contentKey, b.contentKey)
        assertEquals("a_1", a.mediaKey)
    }
}
