package com.booru.app

import com.booru.app.data.TagCategory
import com.booru.app.data.TagClassifier
import org.junit.Assert.assertEquals
import org.junit.Test

class TagClassifierTest {

    @Test
    fun testTagClassification() {
        val artist = TagClassifier.classify("artist:bkub")
        assertEquals(TagCategory.ARTIST, artist.category)
        assertEquals("bkub", artist.displayTag)

        val char = TagClassifier.classify("character:hatsune_miku")
        assertEquals(TagCategory.CHARACTER, char.category)
        assertEquals("hatsune miku", char.displayTag)

        val copyright = TagClassifier.classify("series:touhou_project")
        assertEquals(TagCategory.COPYRIGHT, copyright.category)
        assertEquals("touhou project", copyright.displayTag)

        val metaPrefix = TagClassifier.classify("meta:highres")
        assertEquals(TagCategory.META, metaPrefix.category)
        assertEquals("highres", metaPrefix.displayTag)

        val knownMeta = TagClassifier.classify("highres")
        assertEquals(TagCategory.META, knownMeta.category)
        assertEquals("highres", knownMeta.displayTag)

        val general = TagClassifier.classify("1girl")
        assertEquals(TagCategory.GENERAL, general.category)
        assertEquals("1girl", general.displayTag)
    }
}
