package com.booru.app

import com.booru.app.data.AiFilter
import com.booru.app.data.BooruEngine
import com.booru.app.data.CustomBooruSource
import com.booru.app.data.UpdateChecker
import com.booru.app.data.isBuiltInSourceName
import com.booru.app.data.isHttpsBooruUrl
import com.booru.app.data.parser.RealbooruHtmlParser
import okhttp3.Credentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class ComprehensiveAuditTests {

    @Test
    fun testRatingEnumParsingConservative() {
        assertEquals(Rating.SAFE, Rating.fromString("s"))
        assertEquals(Rating.SAFE, Rating.fromString("safe"))
        assertEquals(Rating.SAFE, Rating.fromString("g"))
        assertEquals(Rating.SAFE, Rating.fromString("general"))

        assertEquals(Rating.QUESTIONABLE, Rating.fromString("q"))
        assertEquals(Rating.QUESTIONABLE, Rating.fromString("questionable"))
        assertEquals(Rating.QUESTIONABLE, Rating.fromString("sensitive"))

        assertEquals(Rating.EXPLICIT, Rating.fromString("e"))
        assertEquals(Rating.EXPLICIT, Rating.fromString("explicit"))

        assertEquals(Rating.UNKNOWN, Rating.fromString(""))
        assertEquals(Rating.UNKNOWN, Rating.fromString(null))
        assertEquals(Rating.UNKNOWN, Rating.fromString("unknown"))
        assertEquals(Rating.UNKNOWN, Rating.fromString("unrated"))
        assertEquals(Rating.UNKNOWN, Rating.fromString("random_value"))
        assertNotEquals(Rating.SAFE, Rating.fromString("unknown"))
        assertNotEquals(Rating.SAFE, Rating.fromString(null))
    }

    @Test
    fun testRemoteMediaRatingProperties() {
        val safeMedia = RemoteMedia(url = "https://example.com/1.jpg", preview = "", tags = "", score = 0, source = "Gelbooru", rating = "s", id = "1")
        val explicitMedia = RemoteMedia(url = "https://example.com/2.jpg", preview = "", tags = "", score = 0, source = "Gelbooru", rating = "e", id = "2")
        val unknownMedia = RemoteMedia(url = "https://example.com/3.jpg", preview = "", tags = "", score = 0, source = "Gelbooru", rating = "u", id = "3")

        assertTrue(safeMedia.isSafe)
        assertFalse(safeMedia.isExplicit)
        assertFalse(safeMedia.isUnknownRating)

        assertTrue(explicitMedia.isExplicit)
        assertFalse(explicitMedia.isSafe)

        assertTrue(unknownMedia.isUnknownRating)
        assertFalse(unknownMedia.isSafe)
        assertFalse(unknownMedia.isExplicit)
    }

    @Test
    fun testComprehensiveAiDetectionAndNormalization() {
        val positiveTags = listOf(
            "ai_generated",
            "AI_GENERATED",
            "Ai_Generated",
            "ai-generated",
            "novelai",
            "NOVELAI",
            "NovelAi",
            "stable_diffusion",
            "STABLE_DIFFUSION",
            "midjourney",
            "MIDJOURNEY",
            "dall-e",
            "DALL-E",
            "dall_e",
            "synthetic",
            "SYNTHETIC",
            "created_by_ai",
            "CREATED_BY_AI",
            "ai_art",
            "AI_ART",
            "ai_upscale",
            "AI_UPSCALE",
            "deepfake",
            "DEEPFAKE",
            "ai:scenery",
            "scenery:ai",
            "synthetic:character",
            "synthetic_media",
            "created_by_ai_artist",
            "sub_ai_art_tag"
        )

        for (tag in positiveTags) {
            assertTrue("Expected positive AI detection for tag: $tag", BooruRepository.isAiGeneratedPost("solo 1girl $tag high_res"))
            assertTrue("Expected positive AI detection for exact tag: $tag", AiFilter.isAiTag(tag))
        }
    }

    @Test
    fun testAiFilterFalsePositiveGuards() {
        val falsePositiveTags = listOf(
            "maid",
            "maid_costume",
            "rain",
            "heavy_rain",
            "train",
            "bullet_train",
            "chair",
            "wooden_chair",
            "praiseworthy",
            "afraid",
            "waist",
            "slim_waist",
            "mountain",
            "mountain_range",
            "daily",
            "daily_life",
            "portrait",
            "photosynthesis",
            "photosynthetic",
            "strait",
            "painless",
            "braid",
            "grain",
            "drain",
            "captain",
            "sailor",
            "solo",
            "female",
            "blue_eyes"
        )

        for (tag in falsePositiveTags) {
            assertFalse("Expected false for non-AI word: $tag", BooruRepository.isAiGeneratedPost("1girl $tag masterpiece"))
            assertFalse("Expected false for non-AI exact tag: $tag", AiFilter.isAiTag(tag))
        }
    }

    @Test
    fun testBuildTagQuerySortOrderNewestAccurateParameters() {
        val repo = BooruRepository()
        val gelQuery = repo.buildTagQuery("cat", false, false, false, "gelbooru", SortOrder.NEWEST)
        assertTrue("Gelbooru must use sort:id:desc for newest", gelQuery.contains("sort:id:desc"))

        val r34Query = repo.buildTagQuery("dog", false, false, false, "rule34", SortOrder.NEWEST)
        assertTrue("Rule34 must use sort:id:desc for newest", r34Query.contains("sort:id:desc"))

        val safeQuery = repo.buildTagQuery("", false, false, false, "safebooru", SortOrder.NEWEST)
        assertTrue("Safebooru must use sort:id:desc for newest", safeQuery.contains("sort:id:desc"))

        val realQuery = repo.buildTagQuery("", false, false, false, "realbooru", SortOrder.NEWEST)
        assertTrue("Realbooru must use sort:id:desc for newest", realQuery.contains("sort:id:desc"))

        val yandeQuery = repo.buildTagQuery("landscape", false, false, false, "yande", SortOrder.NEWEST)
        assertTrue("Yande must use order:id_desc for newest", yandeQuery.contains("order:id_desc"))

        val konaQuery = repo.buildTagQuery("sky", false, false, false, "konachan", SortOrder.NEWEST)
        assertTrue("Konachan must use order:id_desc for newest", konaQuery.contains("order:id_desc"))

        val customDan = CustomBooruSource(id = "c1", name = "DanCustom", baseUrl = "https://dan.org", engine = BooruEngine.DANBOORU)
        val customMoe = CustomBooruSource(id = "c2", name = "MoeCustom", baseUrl = "https://moe.org", engine = BooruEngine.MOEBOORU)
        val customGel = CustomBooruSource(id = "c3", name = "GelCustom", baseUrl = "https://gel.org", engine = BooruEngine.GELBOORU)
        val customs = listOf(customDan, customMoe, customGel)

        val danQuery = repo.buildTagQuery("hat", false, false, false, customDan.key, SortOrder.NEWEST, customs)
        assertTrue("Danbooru engine must use order:id_desc", danQuery.contains("order:id_desc"))

        val moeQuery = repo.buildTagQuery("hat", false, false, false, customMoe.key, SortOrder.NEWEST, customs)
        assertTrue("Moebooru engine must use order:id_desc", moeQuery.contains("order:id_desc"))

        val gelCustomQuery = repo.buildTagQuery("hat", false, false, false, customGel.key, SortOrder.NEWEST, customs)
        assertTrue("Gelbooru engine must use sort:id:desc", gelCustomQuery.contains("sort:id:desc"))

        val explicitSortQuery = repo.buildTagQuery("order:score cat", false, false, false, "yande", SortOrder.NEWEST)
        assertFalse("Explicit sort tag must not be duplicated with order:id_desc", explicitSortQuery.contains("order:id_desc"))
        assertTrue(explicitSortQuery.contains("order:score"))
    }

    @Test
    fun testDownloadSizePreCheckAndStreamLimits() {
        val maxBytes = 1000L

        fun runSimulatedDownload(contentLength: Long, actualStreamBytes: ByteArray): Boolean {
            if (contentLength > maxBytes) {
                throw IOException("Content-Length $contentLength exceeds limit of $maxBytes")
            }
            val input = ByteArrayInputStream(actualStreamBytes)
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(256)
            var bytesRead: Int
            var total = 0L
            while (input.read(buffer).also { bytesRead = it } != -1) {
                total += bytesRead
                if (total > maxBytes) {
                    throw IOException("Exceeded maximum allowed download size of $maxBytes")
                }
                output.write(buffer, 0, bytesRead)
            }
            return true
        }

        assertTrue(runSimulatedDownload(500L, ByteArray(500)))

        assertTrue(runSimulatedDownload(1000L, ByteArray(1000)))

        try {
            runSimulatedDownload(1001L, ByteArray(10))
            fail("Expected exception for Content-Length > limit")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("exceeds limit"))
        }

        assertTrue(runSimulatedDownload(-1L, ByteArray(800)))

        try {
            runSimulatedDownload(-1L, ByteArray(1200))
            fail("Expected exception when stream exceeds limit without Content-Length")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("Exceeded maximum allowed download size"))
        }

        try {
            runSimulatedDownload(100L, ByteArray(1200))
            fail("Expected exception when actual bytes > declared Content-Length and limit")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("Exceeded maximum allowed download size"))
        }
    }

    @Test
    fun testUpdaterReleaseSelectionAndVersioning() {
        val candidates1 = listOf(
            "debug.apk" to "https://github.com/weekanya/Booru/releases/download/v5.0/debug.apk",
            "release.apk" to "https://github.com/weekanya/Booru/releases/download/v5.0/release.apk",
            "arm64.apk" to "https://github.com/weekanya/Booru/releases/download/v5.0/arm64.apk",
            "old.apk" to "https://github.com/weekanya/Booru/releases/download/v5.0/old.apk"
        )
        val selected1 = UpdateChecker.selectReleaseApk(candidates1)
        assertEquals("https://github.com/weekanya/Booru/releases/download/v5.0/release.apk", selected1)

        val candidates2 = listOf(
            "app-debug.apk" to "https://example.com/app-debug.apk",
            "app-release.apk" to "https://example.com/app-release.apk"
        )
        val selected2 = UpdateChecker.selectReleaseApk(candidates2)
        assertEquals("https://example.com/app-release.apk", selected2)

        val debugOnly = listOf("app-debug.apk" to "https://example.com/debug.apk")
        assertNull(UpdateChecker.selectReleaseApk(debugOnly))
        assertNull(UpdateChecker.selectReleaseApk(emptyList()))

        val ambiguousApks = listOf(
            "app-arm64.apk" to "https://example.com/app-arm64.apk",
            "app-x86_64.apk" to "https://example.com/app-x86_64.apk"
        )
        assertNull(UpdateChecker.selectReleaseApk(ambiguousApks))

        val multipleReleaseApks = listOf(
            "app-arm64-release.apk" to "https://example.com/app-arm64-release.apk",
            "app-x86_64-release.apk" to "https://example.com/app-x86_64-release.apk"
        )
        assertNull(UpdateChecker.selectReleaseApk(multipleReleaseApks))

        val singleApk = listOf("custom-build.apk" to "https://example.com/custom-build.apk")
        assertEquals("https://example.com/custom-build.apk", UpdateChecker.selectReleaseApk(singleApk))

        assertTrue(UpdateChecker.isNewerVersion("5.1.0", "5.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("5.0.0", "5.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("4.9.9", "5.0.0"))
    }

    @Test
    fun testCustomSourceRoutingByKeyAndId() {
        val src1 = CustomBooruSource(id = "src_id_1", name = "Shared Name", baseUrl = "https://site1.org", engine = BooruEngine.DANBOORU)
        val src2 = CustomBooruSource(id = "src_id_2", name = "Shared Name", baseUrl = "https://site2.org", engine = BooruEngine.MOEBOORU)
        val sources = listOf(src1, src2)

        val match1 = sources.find { it.id == src1.id }
        val match2 = sources.find { it.id == src2.id }

        assertEquals("https://site1.org", match1?.baseUrl)
        assertEquals("https://site2.org", match2?.baseUrl)
        assertNotEquals(match1?.baseUrl, match2?.baseUrl)

        val renamedSrc1 = src1.copy(name = "Renamed Source")
        assertEquals(src1.id, renamedSrc1.id)

        val repo = BooruRepository()
        assertEquals("Renamed Source", BooruRepository.getSourceDisplayName(renamedSrc1.id, listOf(renamedSrc1, src2)))
        assertEquals("Shared Name", BooruRepository.getSourceDisplayName(src2.id, listOf(renamedSrc1, src2)))
    }

    @Test
    fun testRealbooruParserEdgeCasesAndUnknownFallback() {
        val emptyHtml = ""
        assertTrue(RealbooruHtmlParser.parse(emptyHtml, false).isEmpty())

        val malformedHtml = "<div><span class='thumb'>broken"
        assertTrue(RealbooruHtmlParser.parse(malformedHtml, false).isEmpty())

        val missingAttributesHtml = """
            <span class="thumb">
                <a href="index.php?page=post&s=view&id=">
                    <img src="" title="">
                </a>
            </span>
        """.trimIndent()
        assertTrue(RealbooruHtmlParser.parse(missingAttributesHtml, false).isEmpty())

        val unratedHtml = """
            <span class="thumb" id="p99">
                <a href="index.php?page=post&s=view&id=99">
                    <img src="//realbooru.com/thumbnails/11/22/thumbnail_1122.jpg" title="art">
                </a>
            </span>
        """.trimIndent()
        val parsed = RealbooruHtmlParser.parse(unratedHtml, false)
        assertEquals(1, parsed.size)
        assertEquals("u", parsed[0].rating)
        assertTrue(parsed[0].isUnknownRating)
        assertFalse(parsed[0].isSafe)
        assertFalse(parsed[0].isExplicit)

        val videoHtml = """
            <span class="thumb" id="p100" data-type="video" data-rating="e">
                <a href="index.php?page=post&s=view&id=100">
                    <img src="//realbooru.com/thumbnails/33/44/thumbnail_3344.jpg" title="clip">
                </a>
            </span>
        """.trimIndent()
        val parsedVideo = RealbooruHtmlParser.parse(videoHtml, false)
        assertEquals(1, parsedVideo.size)
        assertTrue(parsedVideo[0].isVideo)
        assertEquals("e", parsedVideo[0].rating)
        assertTrue(parsedVideo[0].url.endsWith(".mp4"))
        assertTrue(parsedVideo[0].sample.endsWith(".jpg"))
    }

    @Test
    fun testCompositeIdentityMediaKey() {
        val gelbooruPost = RemoteMedia(url = "https://example.com/post1.jpg", preview = "", tags = "", score = 0, source = "Gelbooru", rating = "s", id = "42")
        val rule34Post = RemoteMedia(url = "https://example.com/post2.jpg", preview = "", tags = "", score = 0, source = "Rule34", rating = "s", id = "42")
        val noIdPost = RemoteMedia(url = "https://example.com/direct.jpg", preview = "", tags = "", score = 0, source = "Custom", rating = "s", id = "")

        assertEquals("gelbooru_42", gelbooruPost.mediaKey)
        assertEquals("rule34_42", rule34Post.mediaKey)
        assertNotEquals(gelbooruPost.mediaKey, rule34Post.mediaKey)
        assertEquals("https://example.com/direct.jpg", noIdPost.mediaKey)
    }

    @Test
    fun testRealbooruHtmlParserRobustness() {
        val html = """
            <html>
            <body>
                <span class="thumb" id="p1" data-score="50" data-rating="s" data-type="video">
                    <a href="index.php?page=post&s=view&id=101">
                        <img src="//realbooru.com/thumbnails/ab/cd/thumbnail_abcd.jpg" title="cat animated">
                    </a>
                </span>
                <span class="thumb" id="p2" data-score="20">
                    <a href="index.php?page=post&s=view&id=102">
                        <img src="/thumbnails/ef/gh/thumbnail_efgh.jpg" title="dog rating:safe">
                    </a>
                </span>
                <span class="thumb" id="p3" data-score="10">
                    <a href="index.php?page=post&s=view&id=103">
                        <img src="thumbnails/ij/kl/thumbnail_ijkl.jpg" title="rabbit">
                    </a>
                </span>
            </body>
            </html>
        """.trimIndent()

        val parsed = RealbooruHtmlParser.parse(html, noAi = false)
        assertEquals(3, parsed.size)

        val videoPost = parsed[0]
        assertEquals("101", videoPost.id)
        assertTrue(videoPost.isVideo)
        assertEquals("s", videoPost.rating)
        assertTrue(videoPost.isSafe)
        assertEquals("https://realbooru.com/thumbnails/ab/cd/thumbnail_abcd.jpg", videoPost.preview)
        assertEquals("https://realbooru.com/images/ab/cd/abcd.mp4", videoPost.url)

        val safeTagPost = parsed[1]
        assertEquals("102", safeTagPost.id)
        assertEquals("s", safeTagPost.rating)
        assertTrue(safeTagPost.isSafe)

        val unratedPost = parsed[2]
        assertEquals("103", unratedPost.id)
        assertEquals("u", unratedPost.rating)
        assertTrue(unratedPost.isUnknownRating)
        assertNotEquals("e", unratedPost.rating)
        assertNotEquals("s", unratedPost.rating)
    }

    @Test
    fun testHttpsBooruUrlValidation() {
        assertTrue(isHttpsBooruUrl("https://danbooru.donmai.us"))
        assertTrue(isHttpsBooruUrl("https://e621.net/posts.json"))
        assertTrue(isHttpsBooruUrl("https://my-booru.org/"))

        assertFalse(isHttpsBooruUrl("http://insecure-booru.com"))
        assertFalse(isHttpsBooruUrl("ftp://files.org"))
        assertFalse(isHttpsBooruUrl("https://"))
        assertFalse(isHttpsBooruUrl("https://localhost"))
        assertFalse(isHttpsBooruUrl("not a url"))
    }

    @Test
    fun testBuiltInNameCollisionDetection() {
        assertTrue(isBuiltInSourceName("Rule34"))
        assertTrue(isBuiltInSourceName("rule34"))
        assertTrue(isBuiltInSourceName("Gelbooru"))
        assertTrue(isBuiltInSourceName("Safebooru"))
        assertTrue(isBuiltInSourceName("Realbooru"))
        assertTrue(isBuiltInSourceName("All sources"))
        assertTrue(isBuiltInSourceName("Recommendations"))

        assertFalse(isBuiltInSourceName("MyCustomBooru"))
        assertFalse(isBuiltInSourceName("AnimeWorld"))
        assertFalse(isBuiltInSourceName("DanbooruClone"))
    }

    @Test
    fun testDanbooruBasicAuthHeader() {
        val header = Credentials.basic("test_user", "api_key_secret_123")
        assertTrue(header.startsWith("Basic "))
        val base64Part = header.removePrefix("Basic ").trim()
        val decoded = String(java.util.Base64.getDecoder().decode(base64Part))
        assertEquals("test_user:api_key_secret_123", decoded)
    }

    @Test
    fun testSemVerComparison() {
        assertTrue(UpdateChecker.isNewerVersion("v5.1", "5.0"))
        assertTrue(UpdateChecker.isNewerVersion("5.0.1", "5.0.0"))
        assertTrue(UpdateChecker.isNewerVersion("6.0", "5.9.9"))

        assertFalse(UpdateChecker.isNewerVersion("5.0", "5.0"))
        assertFalse(UpdateChecker.isNewerVersion("4.9", "5.0"))
        assertFalse(UpdateChecker.isNewerVersion("5.0-alpha", "5.0"))
    }

    @Test
    fun testSearchHistoryOrderingAndCap() {
        val existing = mutableListOf("tag1", "tag2", "tag3")
        val newQuery = "tag2"
        existing.removeAll { it.equals(newQuery, ignoreCase = true) }
        val updated = mutableListOf(newQuery)
        updated.addAll(existing.take(19))

        assertEquals("tag2", updated[0])
        assertEquals("tag1", updated[1])
        assertEquals("tag3", updated[2])
        assertEquals(3, updated.size)

        val largeList = (1..30).map { "tag$it" }.toMutableList()
        val queryX = "fresh_tag"
        largeList.removeAll { it.equals(queryX, ignoreCase = true) }
        val capped = mutableListOf(queryX)
        capped.addAll(largeList.take(19))

        assertEquals(20, capped.size)
        assertEquals("fresh_tag", capped.first())
    }

    @Test
    fun testContentTypeTagInjectionAndGifDetection() {
        val repo = BooruRepository()

        val gifQuery = repo.buildTagQuery("solo", false, false, false, "rule34", SortOrder.NEWEST, emptyList(), setOf<ContentType>(ContentType.GIFS))
        assertTrue(gifQuery.contains("animated"))

        val videoQuery = repo.buildTagQuery("solo", false, false, false, "gelbooru", SortOrder.NEWEST, emptyList(), setOf<ContentType>(ContentType.VIDEOS))
        assertTrue(videoQuery.contains("video"))

        val photoQuery = repo.buildTagQuery("solo", false, false, false, "rule34", SortOrder.NEWEST, emptyList(), setOf<ContentType>(ContentType.PHOTOS))
        assertTrue(photoQuery.contains("-video"))
        assertTrue(photoQuery.contains("-animated"))

        val safeGifQuery = repo.buildTagQuery("solo", false, false, false, "safebooru", SortOrder.NEWEST, emptyList(), setOf<ContentType>(ContentType.GIFS))
        assertTrue(safeGifQuery.contains("animated"))

        val mediaGifUrl = RemoteMedia(url = "https://site.org/art.gif", preview = "https://site.org/preview.jpg", sample = "https://site.org/sample.jpg", tags = "cat solo", score = 10, source = "safebooru")
        assertTrue(mediaGifUrl.isGif)
        assertFalse(mediaGifUrl.isVideo)

        val mediaGifPreview = RemoteMedia(url = "https://site.org/art.jpg", preview = "https://site.org/preview.gif", sample = "https://site.org/sample.jpg", tags = "cat solo", score = 10, source = "safebooru")
        assertTrue(mediaGifPreview.isGif)

        val mediaGifTag = RemoteMedia(url = "https://site.org/art.jpg", preview = "https://site.org/preview.jpg", sample = "https://site.org/sample.jpg", tags = "cat solo animated_gif", score = 10, source = "safebooru")
        assertTrue(mediaGifTag.isGif)

        val mediaVideo = RemoteMedia(url = "https://site.org/art.mp4", preview = "https://site.org/preview.jpg", sample = "https://site.org/sample.jpg", tags = "cat solo", score = 10, source = "safebooru")
        assertTrue(mediaVideo.isVideo)
        assertFalse(mediaVideo.isGif)
    }

    @Test
    fun testComicModeLongScreenshotRatioThreshold() {
        fun isComicRatio(width: Int, height: Int, detectedFallback: Float = 1f): Boolean {
            val ratio = if (width > 0 && height > 0) height.toFloat() / width.toFloat() else detectedFallback
            return ratio >= 3.0f
        }

        assertFalse(isComicRatio(1000, 1000))
        assertFalse(isComicRatio(1200, 1600))
        assertFalse(isComicRatio(1000, 1500))
        assertFalse(isComicRatio(1080, 1920))
        assertFalse(isComicRatio(1080, 2400))
        assertFalse(isComicRatio(1000, 2500))
        assertFalse(isComicRatio(1000, 2900))

        assertTrue(isComicRatio(1000, 3000))
        assertTrue(isComicRatio(1080, 4320))
        assertTrue(isComicRatio(800, 6000))

        assertFalse(isComicRatio(0, 0, 1.5f))
        assertFalse(isComicRatio(0, 0, 2.2f))
        assertTrue(isComicRatio(0, 0, 3.0f))
        assertTrue(isComicRatio(0, 0, 4.5f))
    }
}
