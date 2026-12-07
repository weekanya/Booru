package com.booru.app

import com.booru.app.data.TagClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagNormalizeTest {

    @Test
    fun keepsQualifierParentheses() {
        assertEquals("kasane_teto_(utau)", TagClassifier.normalizeTag("Kasane_Teto_(UTAU)"))
        assertEquals("kasane_teto_(utau)", TagClassifier.normalizeTag("kasane_teto_(utau"))
        assertEquals("2d_(artwork)", TagClassifier.normalizeTag("2d_(artwork),"))
        assertEquals("solo", TagClassifier.normalizeTag("(solo)"))
        assertEquals("solo", TagClassifier.normalizeTag("solo)"))
    }

    @Test
    fun unescapesHtmlEntities() {
        assertEquals(">_<", TagClassifier.normalizeTag("&gt;_&lt;"))
        assertEquals(">_<", TagClassifier.normalizeTag("&gt;_&lt"))
        assertTrue(TagClassifier.isRecommendationCandidate("kasane_teto_(utau)"))
    }
}
