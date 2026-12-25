package com.lechixy.lyri.data.emphasis

import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class HighlightsGoldenTest {
    private val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!)

    @Test fun highlightsMatchGolden() {
        val mismatches = Mismatches("highlights")
        Golden.section("highlights").forEach { row ->
            val text = row[0].str()
            val expected = row[2].jsonArray.map { h ->
                val f = h.jsonArray
                Highlight(f[0].jsonPrimitive.int, f[1].jsonPrimitive.int, f[2].str(), f[3].jsonPrimitive.int, f[4].jsonPrimitive.int, f[5].jsonPrimitive.int)
            }
            val result = emphasis.matches(text)
            mismatches.check(text, row[1].jsonPrimitive.int to expected, result.count to result.highlights)
        }
        mismatches.assertNone()
    }

    /** Emoji are two UTF-16 units each; the highlight must still cover exactly the word. */
    @Test fun emojiLineKeepsIndices() {
        val text = "🔥 aşkım 🔥"
        val highlight = emphasis.plain(text).single()
        assertEquals("aşkım", text.substring(highlight.start, highlight.end))
        assertEquals("love", highlight.theme)
    }
}
