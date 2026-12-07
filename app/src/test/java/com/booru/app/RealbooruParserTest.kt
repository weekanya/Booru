package com.booru.app

import com.booru.app.data.parser.RealbooruHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealbooruParserTest {

    @Test
    fun testJsoupParsingOfRealbooruHtml() {
        val sampleHtml = """
            <html>
            <body>
            <div class="content">
                <span class="thumb" id="p12345" data-score="42">
                    <a id="p12345" href="index.php?page=post&s=view&id=12345">
                        <img src="https://realbooru.com/thumbnails/aa/bb/thumbnail_aabb123.jpg" title="girl swimsuit high_heels" alt="girl swimsuit high_heels">
                    </a>
                </span>
                <span class="thumb" id="p67890" data-score="15">
                    <a id="p67890" href="index.php?page=post&s=view&id=67890">
                        <img src="https://realbooru.com/thumbnails/cc/dd/thumbnail_ccdd456.jpg" title="ai_generated novelai landscape" alt="ai_generated novelai landscape">
                    </a>
                </span>
            </div>
            </body>
            </html>
        """.trimIndent()

        val allResults = RealbooruHtmlParser.parse(sampleHtml, noAi = false)
        assertEquals(2, allResults.size)
        assertEquals("12345", allResults[0].id)
        assertEquals("https://realbooru.com/images/aa/bb/aabb123.jpeg", allResults[0].url)
        assertEquals("https://realbooru.com/thumbnails/aa/bb/thumbnail_aabb123.jpg", allResults[0].preview)
        assertEquals("girl swimsuit high_heels", allResults[0].tags)
        assertEquals(42, allResults[0].score)

        val noAiResults = RealbooruHtmlParser.parse(sampleHtml, noAi = true)
        assertEquals(1, noAiResults.size)
        assertEquals("12345", noAiResults[0].id)
    }
}
