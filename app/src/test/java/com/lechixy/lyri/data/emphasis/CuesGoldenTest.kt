package com.lechixy.lyri.data.emphasis

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CuesGoldenTest {
    private val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!)

    @Test fun cuesMatchGolden() {
        val mismatches = Mismatches("cues")
        Golden.objects("cues").forEach { entry ->
            val line = entry.getValue("line").jsonObject
            val endMs = line.getValue("endMs").let { if (it is JsonNull) Long.MAX_VALUE else it.jsonPrimitive.long }
            val words = line["words"]?.jsonArray?.map { w ->
                val o = w.jsonObject
                LyricWord(o.getValue("text").str(), o.getValue("startMs").jsonPrimitive.long, o.getValue("endMs").jsonPrimitive.long)
            }
            val input = LyricLine(line.getValue("text").str(), line.getValue("startMs").jsonPrimitive.long, endMs, words)
            val expected = entry.getValue("cues").jsonArray.map { c ->
                val f = c.jsonArray
                Cue(f[0].jsonPrimitive.int, f[1].jsonPrimitive.int, f[2].str(), f[3].jsonPrimitive.long, f[4].jsonPrimitive.long, f[5].jsonPrimitive.boolean, f[6].jsonPrimitive.boolean)
            }
            mismatches.check(input, expected, emphasis.prepare(input))
        }
        mismatches.assertNone()
    }

    private fun cue(startMs: Long, endMs: Long, automatic: Boolean = true) = Cue(0, 1, "love", startMs, endMs, automatic, true)

    /** Only automatic cues light up, and only while time remains before the row or the next line. */
    @Test fun activeCueSkipsManual() {
        val cues = listOf(cue(1_000, 2_000, automatic = false), cue(1_500, 3_000))
        assertEquals(cues[1], activeCue(cues, 1_600, rowEndMs = 5_000, nextStartMs = null))
        assertNull(activeCue(cues, 1_200, rowEndMs = 5_000, nextStartMs = null))
        assertNull(activeCue(cues, 2_500, rowEndMs = 2_400, nextStartMs = null))
        assertNull(activeCue(cues, 2_500, rowEndMs = 5_000, nextStartMs = 2_500))
    }

    /** An LRC line has no word timing: cues share the line's time by word count, like the site's fallbackTime. */
    @Test fun lrcLineUsesFallbackTime() {
        val cues = emphasis.prepare(LyricLine("my love is here", 10_000, 14_000))
        val love = cues.single { it.theme == "love" }
        assertEquals(10_000L + 4_000L * 0 / 4, love.startMs)
        assertEquals(10_000L + 4_000L * 2 / 4, love.endMs)
    }
}
