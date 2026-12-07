package com.booru.app

import com.booru.app.data.network.MediaFallbackInterceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFallbackTest {

    @Test
    fun imageCandidatesTryOtherExtensionsThenSample() {
        val list = MediaFallbackInterceptor.candidatesFor("https://realbooru.com/images/e2/05/abc.jpeg", allowThumbnail = false)
        assertEquals("https://realbooru.com/images/e2/05/abc.jpg", list[0])
        assertEquals("https://realbooru.com/images/e2/05/abc.png", list[1])
        assertTrue(list.contains("https://realbooru.com/samples/e2/05/sample_abc.jpg"))
        assertFalse(list.any { it.contains("/thumbnails/") })
        assertFalse(list.contains("https://realbooru.com/images/e2/05/abc.jpeg"))
    }

    @Test
    fun sampleCandidatesUpgradeToOriginal() {
        val list = MediaFallbackInterceptor.candidatesFor("https://realbooru.com/samples/e2/05/sample_abc.jpg?1", allowThumbnail = true)
        assertEquals("https://realbooru.com/images/e2/05/abc.jpeg?1", list.first())
        assertEquals("https://realbooru.com/thumbnails/e2/05/thumbnail_abc.jpg?1", list.last())
    }

    @Test
    fun videosAndForeignHostsAreSkipped() {
        assertTrue(MediaFallbackInterceptor.candidatesFor("https://realbooru.com/images/e2/05/abc.mp4", true).isEmpty())
        assertTrue(MediaFallbackInterceptor.candidatesFor("https://example.org/images/e2/05/abc.jpeg", true).isEmpty())
    }
}
