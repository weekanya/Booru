package com.booru.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterQueryTest {
    private val repo = BooruRepository()

    private fun tokens(query: String) = query.split(' ').filter { it.isNotBlank() }

    @Test
    fun popularUsesNewestWithScoreThreshold() {
        val r34 = tokens(repo.buildTagQuery("", false, false, false, "rule34", SortOrder.SCORE, popular = true))
        assertTrue(r34.contains("score:>=50"))
        assertTrue(r34.contains("sort:id:desc"))
        assertFalse(r34.contains("sort:score:desc"))
        val yande = tokens(repo.buildTagQuery("", false, false, false, "yande", SortOrder.SCORE, popular = true))
        assertTrue(yande.contains("score:>=50"))
        assertTrue(yande.contains("order:id_desc"))
        val safe = tokens(repo.buildTagQuery("", false, false, false, "safebooru", SortOrder.SCORE, popular = true))
        assertTrue(safe.contains("score:>=20"))
    }

    @Test
    fun scoreWithoutPopularIsAllTimeTop() {
        val q = tokens(repo.buildTagQuery("cat", false, false, false, "rule34", SortOrder.SCORE))
        assertTrue(q.contains("sort:score:desc"))
        assertFalse(q.any { it.startsWith("score:") })
    }

    @Test
    fun realbooruAndSafebooruSupportScoreAndRandom() {
        assertTrue(tokens(repo.buildTagQuery("", false, false, false, "realbooru", SortOrder.SCORE)).contains("sort:score:desc"))
        assertTrue(tokens(repo.buildTagQuery("", false, false, false, "realbooru", SortOrder.RANDOM)).contains("sort:random"))
        assertTrue(tokens(repo.buildTagQuery("", false, false, false, "safebooru", SortOrder.RANDOM)).contains("sort:random"))
    }

    @Test
    fun realbooruIgnoresRatingTags() {
        val q = repo.buildTagQuery("", true, false, false, "realbooru", SortOrder.NEWEST)
        assertFalse(q.contains("rating"))
    }

    @Test
    fun userSortAnywhereInQueryWins() {
        val q = tokens(repo.buildTagQuery("cat order:score", false, false, false, "yande", SortOrder.RANDOM))
        assertTrue(q.contains("order:score"))
        assertFalse(q.contains("order:random"))
    }

    @Test
    fun safebooruGetsAiExclusionsButGelbooruDoesNot() {
        assertTrue(repo.buildTagQuery("", false, false, true, "safebooru", SortOrder.NEWEST).contains("-ai_generated"))
        assertFalse(repo.buildTagQuery("", false, false, true, "gelbooru", SortOrder.NEWEST).contains("-ai_generated"))
    }

    @Test
    fun blacklistGoesIntoQueryOnlyForSupportedSources() {
        val blacklist = listOf("gore", "artist:someone", "scat*", "Guro")
        val r34 = tokens(repo.buildTagQuery("cat", false, false, false, "rule34", SortOrder.NEWEST, excludeTags = blacklist))
        assertTrue(r34.contains("-gore"))
        assertTrue(r34.contains("-guro"))
        assertFalse(r34.any { it.contains("artist:") || it.contains('*') })
        val gel = tokens(repo.buildTagQuery("cat", false, false, false, "gelbooru", SortOrder.NEWEST, excludeTags = blacklist))
        assertFalse(gel.contains("-gore"))
    }

    @Test
    fun blacklistSkipsExplicitlySearchedTag() {
        val q = tokens(repo.buildTagQuery("gore", false, false, false, "rule34", SortOrder.NEWEST, excludeTags = listOf("gore")))
        assertFalse(q.contains("-gore"))
    }

    @Test
    fun konachanNeverExceedsEightTags() {
        repo.excludeFurry = true
        try {
            val blacklist = (1..10).map { "tag$it" }
            val q = tokens(repo.buildTagQuery("a b c", true, false, true, "konachan", SortOrder.SCORE, excludeTags = blacklist))
            assertTrue(q.size <= 8)
            assertTrue(q.containsAll(listOf("a", "b", "c", "rating:s", "order:score")))
        } finally {
            repo.excludeFurry = false
        }
    }

    @Test
    fun yandeKeepsAllFilters() {
        val blacklist = (1..3).map { "tag$it" }
        val q = tokens(repo.buildTagQuery("a b c", true, false, true, "yande", SortOrder.SCORE, excludeTags = blacklist))
        assertTrue(q.containsAll(listOf("-ai_generated", "-tag1", "-tag3")))
        assertEquals(1, q.count { it == "order:score" })
    }
}
