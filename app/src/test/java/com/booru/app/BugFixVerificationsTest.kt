package com.booru.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BugFixVerificationsTest {

    @Test
    fun testUniqueKeyPreventsIdCollisionAcrossSources() {
        val r34Post = RemoteMedia(
            id = "12345",
            url = "https://rule34.xxx/images/12345.jpg",
            preview = "https://rule34.xxx/p/12345.jpg",
            tags = "cat",
            score = 10,
            source = "Rule34",
            rating = "e"
        )
        val gelbooruPost = RemoteMedia(
            id = "12345",
            url = "https://gelbooru.com/images/12345.jpg",
            preview = "https://gelbooru.com/p/12345.jpg",
            tags = "cat",
            score = 20,
            source = "Gelbooru",
            rating = "s"
        )

        val key1 = "${r34Post.source}_${r34Post.id.ifBlank { r34Post.url }}"
        val key2 = "${gelbooruPost.source}_${gelbooruPost.id.ifBlank { gelbooruPost.url }}"

        assertFalse("Keys from different sources must never collide even if IDs are identical", key1 == key2)
        assertEquals("Rule34_12345", key1)
        assertEquals("Gelbooru_12345", key2)
    }

    @Test
    fun testTokenBasedTagFilteringAvoidsSubstringFalsePositives() {
        val media = RemoteMedia(
            id = "1",
            url = "https://example.com/1.jpg",
            preview = "https://example.com/p1.jpg",
            tags = "catgirl anime solo",
            score = 10,
            source = "Rule34",
            rating = "s"
        )

        val tokens = media.tagList
        assertTrue("Tokens contain catgirl", tokens.contains("catgirl"))
        assertFalse("Tokens do not contain standalone cat", tokens.contains("cat"))
    }

    @Test
    fun testAutocompleteExtractsOnlyLastToken() {
        val query1 = "1girl"
        val lastToken1 = query1.substringAfterLast(" ").trim()
        assertEquals("1girl", lastToken1)

        val query2 = "1girl blue_"
        val lastToken2 = query2.substringAfterLast(" ").trim()
        assertEquals("blue_", lastToken2)

        val query3 = "1girl  cat_ear "
        val lastToken3 = query3.trim().substringAfterLast(" ").trim()
        assertEquals("cat_ear", lastToken3)

        val prefix = if (query2.contains(" ")) query2.substringBeforeLast(" ") + " " else ""
        val completedQuery = (prefix + "blue_eyes").trim() + " "
        assertEquals("1girl blue_eyes ", completedQuery)
    }

    @Test
    fun testCustomBooruSourceProperties() {
        val source = com.booru.app.data.CustomBooruSource(
            id = "my_booru",
            name = "My Custom Booru",
            baseUrl = "https://custombooru.example.com",
            engine = com.booru.app.data.BooruEngine.MOEBOORU,
            enabled = true
        )

        assertEquals("my_booru", source.id)
        assertEquals("My Custom Booru", source.name)
        assertEquals("https://custombooru.example.com", source.baseUrl)
        assertEquals(com.booru.app.data.BooruEngine.MOEBOORU, source.engine)
        assertTrue(source.enabled)
        assertEquals("custom_my_booru", source.key)

        val sourceWithPrefix = com.booru.app.data.CustomBooruSource(
            id = "custom_test",
            name = "Test",
            baseUrl = "https://test.booru.org"
        )
        assertEquals("custom_test", sourceWithPrefix.key)
    }

    @Test
    fun testCustomSourceDisplayNameResolution() {
        val custom = listOf(
            com.booru.app.data.CustomBooruSource(
                id = "safebooru_alt",
                name = "Safebooru Alt",
                baseUrl = "https://alt.safebooru.org"
            )
        )

        assertEquals("Safebooru Alt", BooruRepository.getSourceDisplayName("custom_safebooru_alt", custom))
        assertEquals("Rule34", BooruRepository.getSourceDisplayName("rule34", custom))
        assertEquals("Gelbooru", BooruRepository.getSourceDisplayName("gelbooru", custom))
    }

    @Test
    fun testSanitizeBooruBaseUrl() {
        assertEquals("https://e621.net", com.booru.app.data.sanitizeBooruBaseUrl("https://e621.net/posts.json"))
        assertEquals("https://e621.net", com.booru.app.data.sanitizeBooruBaseUrl("https://e621.net/"))
        assertEquals("https://e621.net", com.booru.app.data.sanitizeBooruBaseUrl("https://e621.net/posts"))
        assertEquals("https://gelbooru.com", com.booru.app.data.sanitizeBooruBaseUrl("https://gelbooru.com/index.php"))
        assertEquals("https://yande.re", com.booru.app.data.sanitizeBooruBaseUrl("https://yande.re/post.json"))
    }

    @Test
    fun testE621JsonParsing() {
        val repo = BooruRepository()
        val sampleJson = """
            {
              "posts": [
                {
                  "id": 123456,
                  "created_at": "2026-09-05T18:26:08.582-04:00",
                  "file": {
                    "width": 1920,
                    "height": 1080,
                    "ext": "png",
                    "url": "https://static1.e621.net/data/12/34/123456.png"
                  },
                  "preview": {
                    "url": "https://static1.e621.net/data/preview/12/34/123456.jpg"
                  },
                  "sample": {
                    "has": true,
                    "url": "https://static1.e621.net/data/sample/12/34/123456.jpg"
                  },
                  "score": {
                    "up": 15,
                    "down": -2,
                    "total": 13
                  },
                  "tags": {
                    "general": ["furry", "canine", "solo"],
                    "artist": ["cool_artist"]
                  },
                  "rating": "s"
                }
              ]
            }
        """.trimIndent()

        val results = repo.parseResponse("e621", sampleJson, noAi = false, customBaseUrl = "https://e621.net")
        assertEquals(1, results.size)
        val item = results.first()
        assertEquals("123456", item.id)
        assertEquals("https://static1.e621.net/data/12/34/123456.png", item.url)
        assertEquals("https://static1.e621.net/data/preview/12/34/123456.jpg", item.preview)
        assertEquals("https://static1.e621.net/data/sample/12/34/123456.jpg", item.sample)
        assertEquals(13, item.score)
        assertEquals("safe", item.rating)
        assertTrue(item.tags.contains("furry"))
        assertTrue(item.tags.contains("cool_artist"))
    }

    @Test
    fun testFavoritesMediaTypeFiltering() {
        val imageMedia = RemoteMedia(id = "1", url = "https://example.com/1.jpg", preview = "", tags = "cat", score = 0, source = "Danbooru", rating = "s")
        val gifMedia = RemoteMedia(id = "2", url = "https://example.com/2.gif", preview = "", tags = "cat dancing", score = 0, source = "Danbooru", rating = "s")
        val videoMedia = RemoteMedia(id = "3", url = "https://example.com/3.mp4", preview = "", tags = "cat meow", score = 0, source = "Danbooru", rating = "s")

        val list = listOf(imageMedia, gifMedia, videoMedia)

        val images = list.filter { !it.isVideo && !it.isGif }
        val gifs = list.filter { it.isGif }
        val videos = list.filter { it.isVideo }

        assertEquals(1, images.size)
        assertEquals("1", images.first().id)

        assertEquals(1, gifs.size)
        assertEquals("2", gifs.first().id)

        assertEquals(1, videos.size)
        assertEquals("3", videos.first().id)
    }

    @Test
    fun testFavoritesMultiTokenSearchAndSorting() {
        val post1 = RemoteMedia(id = "10", url = "https://example.com/10.jpg", preview = "", tags = "blue sky airplane", score = 5, source = "Rule34", rating = "s")
        val post2 = RemoteMedia(id = "20", url = "https://example.com/20.jpg", preview = "", tags = "blue ocean water", score = 8, source = "Gelbooru", rating = "s")
        val post3 = RemoteMedia(id = "30", url = "https://example.com/30.jpg", preview = "", tags = "red fire flame", score = 2, source = "Danbooru", rating = "s")

        val list = listOf(post1, post2, post3)

        val tokens1 = "blue water".split("\\s+".toRegex())
        val search1 = list.filter { media ->
            tokens1.all { token ->
                media.tagList.any { it.contains(token, ignoreCase = true) } || media.source.contains(token, ignoreCase = true)
            }
        }
        assertEquals(1, search1.size)
        assertEquals("20", search1.first().id)

        val tokensSource = "danbooru fire".split("\\s+".toRegex())
        val searchSource = list.filter { media ->
            tokensSource.all { token ->
                media.tagList.any { it.contains(token, ignoreCase = true) } || media.source.contains(token, ignoreCase = true)
            }
        }
        assertEquals(1, searchSource.size)
        assertEquals("30", searchSource.first().id)

        val sortedBySource = list.sortedWith(
            compareBy<RemoteMedia> { it.source.lowercase() }.thenByDescending { it.id.toLongOrNull() ?: 0L }
        )
        assertEquals("Danbooru", sortedBySource[0].source)
        assertEquals("Gelbooru", sortedBySource[1].source)
        assertEquals("Rule34", sortedBySource[2].source)
    }

    @Test
    fun testBlendRecommendationFeedSingleTag() {
        val general = (1..70).map { id ->
            RemoteMedia(id = "gen_$id", url = "https://example.com/gen_$id.jpg", preview = "", tags = "general", score = 0, source = "Rule34", rating = "s")
        }
        val tag1 = (1..30).map { id ->
            RemoteMedia(id = "tag_$id", url = "https://example.com/tag_$id.jpg", preview = "", tags = "genshin_impact", score = 0, source = "Rule34", rating = "s")
        }
        val blended = GalleryViewModel.blendRecommendationFeed(general, listOf(tag1), 0.30f)
        assertEquals(100, blended.size)
        val recCount = blended.count { it.tags == "genshin_impact" }
        val genCount = blended.count { it.tags == "general" }
        assertEquals(30, recCount)
        assertEquals(70, genCount)
        val firstTen = blended.take(10)
        assertEquals(3, firstTen.count { it.tags == "genshin_impact" })
        assertEquals(7, firstTen.count { it.tags == "general" })
    }

    @Test
    fun testBlendRecommendationFeedMultipleTagsRoundRobin() {
        val general = (1..20).map { id ->
            RemoteMedia(id = "gen_$id", url = "https://example.com/gen_$id.jpg", preview = "", tags = "general", score = 0, source = "Rule34", rating = "s")
        }
        val tag1 = (1..10).map { id ->
            RemoteMedia(id = "cat_$id", url = "https://example.com/cat_$id.jpg", preview = "", tags = "cat", score = 0, source = "Rule34", rating = "s")
        }
        val tag2 = (1..10).map { id ->
            RemoteMedia(id = "dog_$id", url = "https://example.com/dog_$id.jpg", preview = "", tags = "dog", score = 0, source = "Rule34", rating = "s")
        }
        val blended = GalleryViewModel.blendRecommendationFeed(general, listOf(tag1, tag2), 0.40f)
        val recItems = blended.filter { it.tags == "cat" || it.tags == "dog" }
        assertTrue(recItems.isNotEmpty())
        assertEquals("cat", recItems[0].tags)
        assertEquals("dog", recItems[1].tags)
        assertEquals("cat", recItems[2].tags)
        assertEquals("dog", recItems[3].tags)
    }

    @Test
    fun testBlendRecommendationFeedDeduplication() {
        val sharedPost = RemoteMedia(id = "shared", url = "https://example.com/shared.jpg", preview = "", tags = "cat", score = 0, source = "Rule34", rating = "s")
        val general = listOf(sharedPost)
        val tag1 = listOf(sharedPost)
        val blended = GalleryViewModel.blendRecommendationFeed(general, listOf(tag1), 0.30f)
        assertEquals(1, blended.size)
        val existingKeys = setOf(sharedPost.mediaKey)
        val blendedWithExisting = GalleryViewModel.blendRecommendationFeed(general, listOf(tag1), 0.30f, existingKeys)
        assertTrue(blendedWithExisting.isEmpty())
    }

    @Test
    fun testRecommendationTagVideoFiltering() {
        val imagePost = RemoteMedia(id = "1", url = "https://example.com/1.jpg", preview = "", tags = "hatsune_miku", score = 10, source = "Rule34", rating = "s")
        val videoPost = RemoteMedia(id = "2", url = "https://example.com/2.mp4", preview = "", tags = "hatsune_miku", score = 10, source = "Realbooru", rating = "e")
        val tagList = listOf(imagePost, videoPost)

        val withoutVideoFilter = setOf<ContentType>()
        val sanitizedWithoutVideos = if (!withoutVideoFilter.contains(ContentType.VIDEOS)) {
            listOf(tagList).map { list -> list.filterNot { item -> item.isVideo } }
        } else {
            listOf(tagList)
        }
        assertEquals(1, sanitizedWithoutVideos[0].size)
        assertFalse(sanitizedWithoutVideos[0].any { it.isVideo })
        assertEquals("1", sanitizedWithoutVideos[0][0].id)

        val withVideoFilter = setOf(ContentType.VIDEOS)
        val sanitizedWithVideos = if (!withVideoFilter.contains(ContentType.VIDEOS)) {
            listOf(tagList).map { list -> list.filterNot { item -> item.isVideo } }
        } else {
            listOf(tagList)
        }
        assertEquals(2, sanitizedWithVideos[0].size)
        assertTrue(sanitizedWithVideos[0].any { it.isVideo })
    }

    @Test
    fun testGeneralFeedVideoSanitizationAndMultiTagRecommendations() {
        val genImage = RemoteMedia(id = "g1", url = "https://example.com/g1.jpg", preview = "", tags = "general", score = 0, source = "Rule34", rating = "s")
        val genVideo = RemoteMedia(id = "g2", url = "https://example.com/g2.mp4", preview = "", tags = "general", score = 0, source = "Rule34", rating = "s")
        val genList = listOf(genImage, genVideo)

        val selectedWithoutVideos = emptySet<ContentType>()
        val sanitizedGen = if (!selectedWithoutVideos.contains(ContentType.VIDEOS)) {
            genList.filterNot { item -> item.isVideo }
        } else {
            genList
        }
        assertEquals(1, sanitizedGen.size)
        assertFalse(sanitizedGen.any { it.isVideo })

        val tag1 = (1..5).map { RemoteMedia(id = "t1_$it", url = "https://example.com/t1_$it.jpg", preview = "", tags = "genshin", score = 10, source = "Rule34", rating = "s") }
        val tag2 = (1..5).map { RemoteMedia(id = "t2_$it", url = "https://example.com/t2_$it.jpg", preview = "", tags = "miku", score = 10, source = "Rule34", rating = "s") }
        val blended = GalleryViewModel.blendRecommendationFeed(sanitizedGen, listOf(tag1, tag2), 0.75f)
        val tag1Items = blended.filter { it.tags == "genshin" }
        val tag2Items = blended.filter { it.tags == "miku" }
        assertTrue(tag1Items.isNotEmpty())
        assertTrue(tag2Items.isNotEmpty())
        assertEquals(5, tag1Items.size)
        assertEquals(5, tag2Items.size)
        assertFalse(blended.any { it.isVideo })
    }

    @Test
    fun testEvenDistributionAcrossAllTagsWithRandomRemainder() {
        val general = (1..20).map { RemoteMedia(id = "gen_$it", url = "https://example.com/g$it.jpg", preview = "", tags = "general", score = 0, source = "Rule34", rating = "s") }
        val tag1 = (1..30).map { RemoteMedia(id = "t1_$it", url = "https://example.com/t1_$it.jpg", preview = "", tags = "tag1", score = 0, source = "Rule34", rating = "s") }
        val tag2 = (1..10).map { RemoteMedia(id = "t2_$it", url = "https://example.com/t2_$it.jpg", preview = "", tags = "tag2", score = 0, source = "Rule34", rating = "s") }
        val tag3 = (1..15).map { RemoteMedia(id = "t3_$it", url = "https://example.com/t3_$it.jpg", preview = "", tags = "tag3", score = 0, source = "Rule34", rating = "s") }

        val blended = GalleryViewModel.blendRecommendationFeed(
            generalPosts = general,
            tagPosts = listOf(tag1, tag2, tag3),
            ratio = 0.5f,
            maxPerTag = 2
        )

        val t1Count = blended.count { it.tags == "tag1" }
        val t2Count = blended.count { it.tags == "tag2" }
        val t3Count = blended.count { it.tags == "tag3" }
        val genCount = blended.count { it.tags == "general" }

        assertEquals(2, t1Count)
        assertEquals(2, t2Count)
        assertEquals(2, t3Count)
        assertEquals(6, genCount)
    }

    @Test
    fun crossSourceDuplicatesShareContentKey() {
        val md5 = "0123456789abcdef0123456789abcdef"
        val fromRule34 = RemoteMedia(id = "1", url = "https://api-cdn.rule34.xxx/images/1/$md5.jpg", preview = "", tags = "a", score = 0, source = "Rule34", sourceId = "rule34")
        val fromTbib = RemoteMedia(id = "9", url = "https://tbib.org/images/9/$md5.jpg?9", preview = "", tags = "a", score = 0, source = "TBIB", sourceId = "tbib")
        val other = RemoteMedia(id = "2", url = "https://example.com/plain.jpg", preview = "", tags = "a", score = 0, source = "Rule34", sourceId = "rule34")
        assertEquals(fromRule34.contentKey, fromTbib.contentKey)
        assertEquals(other.mediaKey, other.contentKey)

        val blended = GalleryViewModel.blendRecommendationFeed(listOf(fromRule34, other), listOf(listOf(fromTbib)), 0.5f)
        assertEquals(2, blended.size)
    }
}
