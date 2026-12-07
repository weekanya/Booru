package com.booru.app

import com.booru.app.data.TagBlacklistMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlacklistMatchingTest {

    private fun isBlacklisted(media: RemoteMedia, blacklist: List<String>): Boolean {
        return TagBlacklistMatcher.isBlacklisted(media, blacklist)
    }

    @Test
    fun testExactTagMatchingWithoutSubstringFalsePositives() {
        val mediaWithCatgirl = RemoteMedia(
            url = "https://example.com/1.jpg",
            preview = "https://example.com/p1.jpg",
            tags = "catgirl anime solo catch",
            score = 10,
            source = "Rule34",
            rating = "s"
        )

        val blacklist = listOf("cat")

        assertFalse("Blacklisting 'cat' must not match 'catgirl' or 'catch'", isBlacklisted(mediaWithCatgirl, blacklist))

        val mediaWithCat = RemoteMedia(
            url = "https://example.com/2.jpg",
            preview = "https://example.com/p2.jpg",
            tags = "animal cat solo",
            score = 10,
            source = "Rule34",
            rating = "s"
        )

        assertTrue("Blacklisting 'cat' must match exact 'cat'", isBlacklisted(mediaWithCat, blacklist))
    }

    @Test
    fun testNamespaceAndMetaTagMatching() {
        val mediaWithNamespace = RemoteMedia(
            url = "https://example.com/3.jpg",
            preview = "https://example.com/p3.jpg",
            tags = "character:hatsune_miku artist:bkub 1girl",
            score = 50,
            source = "Gelbooru",
            rating = "s"
        )

        assertTrue(isBlacklisted(mediaWithNamespace, listOf("hatsune_miku")))
        assertTrue(isBlacklisted(mediaWithNamespace, listOf("bkub")))

        assertTrue(isBlacklisted(mediaWithNamespace, listOf("character:hatsune_miku")))
        assertTrue(isBlacklisted(mediaWithNamespace, listOf("artist:bkub")))

        assertTrue(isBlacklisted(mediaWithNamespace, listOf("Hatsune_Miku")))
        assertTrue(isBlacklisted(mediaWithNamespace, listOf("CHARACTER:HATSUNE_MIKU")))

        assertFalse(isBlacklisted(mediaWithNamespace, listOf("hatsune")))
        assertFalse(isBlacklisted(mediaWithNamespace, listOf("character:miku")))
    }

    @Test
    fun testWildcardMatching() {
        val media = RemoteMedia(
            url = "https://example.com/4.jpg",
            preview = "https://example.com/p4.jpg",
            tags = "catgirl hard_vore magical_girl solo",
            score = 30,
            source = "Rule34",
            rating = "s"
        )

        assertTrue(isBlacklisted(media, listOf("*vore*")))

        assertTrue(isBlacklisted(media, listOf("cat*")))

        assertTrue(isBlacklisted(media, listOf("*girl")))

        assertFalse(isBlacklisted(media, listOf("dog*")))
        assertFalse(isBlacklisted(media, listOf("*boy")))

        assertFalse(isBlacklisted(media, listOf("cat")))
    }
}
