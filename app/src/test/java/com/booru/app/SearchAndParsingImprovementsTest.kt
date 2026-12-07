package com.booru.app

import com.booru.app.data.BooruEngine
import com.booru.app.data.CustomBooruSource
import com.booru.app.data.TagBlacklistMatcher
import com.booru.app.data.db.FavoriteEntity
import com.booru.app.ui.formatCompactCount
import com.booru.app.ui.tokenRangeAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAndParsingImprovementsTest {

    private val repo = BooruRepository()

    @Test
    fun wildcardInsideBlacklistPatternMatches() {
        assertTrue(TagBlacklistMatcher.matchesTag("big*breasts", "big_breasts"))
        assertTrue(TagBlacklistMatcher.matchesTag("futa*male", "futa_on_male"))
        assertTrue(TagBlacklistMatcher.matchesTag("*on*male", "futa_on_male"))
        assertFalse(TagBlacklistMatcher.matchesTag("big*breasts", "small_breasts"))
        assertTrue(TagBlacklistMatcher.matchesTag("cat*", "catgirl"))
        assertTrue(TagBlacklistMatcher.matchesTag("*girl", "catgirl"))
        assertTrue(TagBlacklistMatcher.matchesTag("*tgi*", "catgirl"))
        assertFalse(TagBlacklistMatcher.matchesTag("*", "anything"))
    }

    @Test
    fun danbooruCustomSourceRespectsTwoTagLimit() {
        val dan = CustomBooruSource(id = "d1", name = "Dan", baseUrl = "https://dan.example.org", engine = BooruEngine.DANBOORU)
        val query = repo.buildTagQuery("hatsune_miku", false, false, true, dan.key, SortOrder.NEWEST, listOf(dan))
        assertEquals(2, query.split(" ").size)
        assertTrue(query.startsWith("hatsune_miku"))

        val safeQuery = repo.buildTagQuery("cat", true, false, true, dan.key, SortOrder.SCORE, listOf(dan))
        assertEquals("cat rating:g", safeQuery)

        val e621 = CustomBooruSource(id = "e1", name = "E", baseUrl = "https://e621.net", engine = BooruEngine.DANBOORU)
        val e621Query = repo.buildTagQuery("wolf", false, false, true, e621.key, SortOrder.NEWEST, listOf(e621))
        assertTrue(e621Query.split(" ").size > 2)
    }

    @Test
    fun danbooruSensitiveRatingIsNotSafe() {
        val dan = CustomBooruSource(id = "d2", name = "Dan2", baseUrl = "https://dan.example.org", engine = BooruEngine.DANBOORU)
        val json = """[{"id":5,"file_url":"https://cdn.example.org/a.jpg","rating":"s","tag_string":"a b"}]"""
        val items = repo.parseResponse(dan.id, json, false, dan.cleanBaseUrl, listOf(dan))
        assertEquals(1, items.size)
        assertEquals(Rating.QUESTIONABLE, items.first().ratingType)
    }

    @Test
    fun dapiXmlAttributeResponseIsParsed() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?><posts count="2" offset="0"><post id="11" file_url="https://img.example.org/images/1/a.png" preview_url="https://img.example.org/thumbnails/1/thumbnail_a.jpg" tags=" cat dog " rating="s" score="7" width="800" height="600"/><post id="12" file_url="https://img.example.org/images/1/b.jpg" tags="x &amp; y" rating="e" score="1"/></posts>"""
        val items = repo.parseResponse("rule34", xml, false)
        assertEquals(2, items.size)
        assertEquals("11", items[0].id)
        assertEquals(7, items[0].score)
        assertEquals(800, items[0].width)
        assertTrue(items[1].tags.contains("&"))
    }

    @Test
    fun dapiXmlElementResponseIsParsed() {
        val xml = """<posts count="1"><post><id>99</id><file_url>https://img.example.org/images/2/c.jpg</file_url><tags>solo</tags><rating>general</rating></post></posts>"""
        val items = repo.parseResponse("gelbooru", xml, false)
        assertEquals(1, items.size)
        assertEquals("99", items.first().id)
        assertTrue(items.first().isSafe)
    }

    @Test
    fun nullStringsInJsonAreTreatedAsMissing() {
        val json = """[{"id":1,"file_url":null,"sample_url":"null","preview_url":"null","directory":"cd","image":"y.png"}]"""
        val item = repo.parseResponse("safebooru", json, false).first()
        assertEquals("https://safebooru.org/images/cd/y.png", item.url)
        assertFalse(item.preview.contains("null"))
    }

    @Test
    fun favoriteEntityRestoresSourceIdFromKey() {
        val media = RemoteMedia(
            url = "https://files.yande.re/a.jpg",
            preview = "",
            tags = "a",
            score = 0,
            source = "Yande.re",
            id = "42",
            sourceId = "yande"
        )
        val restored = FavoriteEntity.fromRemoteMedia(media).toRemoteMedia()
        assertEquals(media.mediaKey, restored.mediaKey)
        assertEquals("https://yande.re/post/show/42", restored.postWebUrl)
    }

    @Test
    fun gridImageNeverPicksVideoFiles() {
        val video = RemoteMedia(
            url = "https://cdn.example.org/v.mp4",
            preview = "https://cdn.example.org/p.jpg",
            sample = "https://cdn.example.org/v.mp4",
            tags = "",
            score = 0,
            source = "Rule34"
        )
        assertEquals("https://cdn.example.org/p.jpg", video.gridImageUrl(true))
        assertEquals("https://cdn.example.org/p.jpg", video.gridImageUrl(false))
    }

    @Test
    fun tokenRangeFindsWordUnderCursor() {
        val text = "cat -dog bird"
        assertEquals(4..8, tokenRangeAt(text, 6))
        assertEquals(0..3, tokenRangeAt(text, 0))
        assertEquals(9..13, tokenRangeAt(text, text.length))
        assertEquals(13..13, tokenRangeAt("cat -dog bird ", 14).let { it.first - 1..it.last - 1 })
    }

    @Test
    fun compactCountFormatting() {
        assertEquals("999", formatCompactCount(999))
        assertEquals("1.5k", formatCompactCount(1500))
        assertEquals("2k", formatCompactCount(2000))
        assertEquals("25k", formatCompactCount(25_400))
        assertEquals("1.2M", formatCompactCount(1_200_000))
    }

    @Test
    fun blendKeepsGeneralPostsWhenTagsEmpty() {
        val general = (1..5).map { RemoteMedia(url = "u$it", preview = "", tags = "", score = 0, source = "Rule34", id = "$it", sourceId = "rule34") }
        val blended = GalleryViewModel.blendRecommendationFeed(general, listOf(emptyList()), 0.5f)
        assertEquals(5, blended.size)
    }
}
