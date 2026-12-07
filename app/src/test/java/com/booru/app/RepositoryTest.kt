package com.booru.app

import com.booru.app.data.network.BooruHeaders
import com.booru.app.data.parser.RealbooruHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositoryTest {

    private val repo = BooruRepository()

    @Test
    fun safeModeUsesSourceSpecificRating() {
        assertEquals("cat rating:general", repo.buildTagQuery("cat", true, false, false, "gelbooru", SortOrder.NEWEST))
        assertEquals("cat rating:s order:id_desc", repo.buildTagQuery("cat", true, false, false, "konachan", SortOrder.NEWEST))
        assertTrue(repo.buildTagQuery("cat", false, true, false, "rule34", SortOrder.NEWEST).contains("-rating:safe"))
    }

    @Test
    fun noAiAddsExclusionsExceptStrictSources() {
        assertTrue(repo.buildTagQuery("", false, false, true, "rule34", SortOrder.NEWEST).contains("-ai_generated"))
        assertFalse(repo.buildTagQuery("", false, false, true, "gelbooru", SortOrder.NEWEST).contains("-ai_generated"))
    }

    @Test
    fun parsesDapiJson() {
        val body = """[{"id":5,"directory":"ab","image":"x.png","tags":"a b","score":3,"rating":"explicit","width":10,"height":20,"sample":0}]"""
        val items = repo.parseResponse("rule34", body, false)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("https://api-cdn.rule34.xxx/images/ab/x.png", item.url)
        assertEquals("https://api-cdn.rule34.xxx/thumbnails/ab/thumbnail_x.jpg", item.preview)
        assertEquals("rule34_5", item.mediaKey)
        assertTrue(item.isExplicit)
    }

    @Test
    fun parsesXmlPosts() {
        val body = """<?xml version="1.0"?><posts><post id="7" file_url="https://img.example/a.jpg" preview_url="https://img.example/p.jpg" tags="x y" rating="s"/></posts>"""
        val items = repo.parseResponse("tbib", body, false)
        assertEquals(1, items.size)
        assertEquals("https://img.example/a.jpg", items.first().url)
        assertTrue(items.first().isSafe)
    }

    @Test
    fun realbooruVideoSampleIsPoster() {
        val html = """<div class="thumb" data-type="video"><a href="index.php?page=post&amp;s=view&amp;id=9"><img src="//realbooru.com/thumbnails/aa/bb/thumbnail_abc.jpg" title="video tag"/></a></div>"""
        val item = RealbooruHtmlParser.parse(html, false).single()
        assertTrue(item.isVideo)
        assertEquals("https://realbooru.com/images/aa/bb/abc.jpg", item.sample)
        assertEquals("https://realbooru.com/images/aa/bb/abc.mp4", item.url)
    }

    @Test
    fun refererFollowsHost() {
        assertEquals("https://konachan.com/", BooruHeaders.refererFor("https://konachan.com/jpeg/a.jpg"))
        assertEquals("https://rule34.xxx/", BooruHeaders.refererFor("https://api-cdn.rule34.xxx/images/a.jpg"))
        assertEquals("https://static1.e621.net/", BooruHeaders.refererFor("https://static1.e621.net/data/a.jpg"))
        assertEquals("", BooruHeaders.refererFor("not a url"))
    }

    @Test
    fun blendKeepsAllUniqueItems() {
        fun m(id: String) = RemoteMedia(url = "https://e.com/$id.jpg", preview = "", tags = "", score = 0, source = "S", id = id, sourceId = "s")
        val general = (1..6).map { m("g$it") }
        val tagged = listOf((1..6).map { m("t$it") }, listOf(m("g1"), m("t7")))
        val blended = GalleryViewModel.blendRecommendationFeed(general, tagged, 0.5f)
        assertEquals(blended.size, blended.distinctBy { it.mediaKey }.size)
        assertTrue(blended.any { it.id == "t7" })
    }
}
