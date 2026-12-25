package com.lechixy.lyri.data.lyrics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsParserTest {
    private fun parse(json: String, durationMs: Long) =
        LyricsParser.parse(Json.parseToJsonElement(json).jsonObject, durationMs)

    private fun lyricsfile(yaml: String, durationMs: Long = 10_000) =
        LyricsParser.parse(buildJsonObject { put("lyricsfile", JsonPrimitive(yaml)) }, durationMs)

    @Test fun instrumentalFlagWins() =
        assertEquals(Lyrics.Instrumental, parse("""{"instrumental":true,"syncedLyrics":"[00:01.00]a"}""", 10_000))

    @Test fun lrcWithOffsetAndMultipleStamps() {
        val lines = LyricsParser.lrcLines("[offset:+500]\n[00:01.50][00:03.00]hey\n[00:02.5]yo\n[00:04.00]", 10_000)
        assertEquals(listOf(1000L to "hey", 2000L to "yo", 2500L to "hey"), lines.map { it.startMs to it.text })
        assertEquals(listOf(2000L, 2500L, 3500L), lines.map { it.endMs })
    }

    @Test fun twoDigitFractionIsPadded() =
        assertEquals(1500L, LyricsParser.lrcLines("[00:01.5]a", 9_000).single().startMs)

    @Test fun lyricsfileWordsKeptWhenTheyJoinToLineText() {
        val lyrics = lyricsfile(
            """
            lines:
              - text: Hello
                start_ms: 1000
                end_ms: 3000
                words:
                  - text: Hel
                    start_ms: 1000
                  - text: lo
                    start_ms: 1500
            """.trimIndent(),
        ) as Lyrics.Timed
        val words = lyrics.lines.single().words
        assertEquals(listOf(LyricWord("Hel", 1000, 1500), LyricWord("lo", 1500, 3000)), words)
    }

    @Test fun lyricsfileWordsDroppedWhenTheyDoNotJoin() {
        val lyrics = lyricsfile(
            """
            lines:
              - text: Hello
                start_ms: 1000
                end_ms: 3000
                words:
                  - text: Hi
                    start_ms: 1000
            """.trimIndent(),
        ) as Lyrics.Timed
        assertNull(lyrics.lines.single().words)
    }

    @Test fun lyricsfileWordsDroppedWhenOutsideLine() {
        val lyrics = lyricsfile(
            """
            lines:
              - text: Hello
                start_ms: 1000
                end_ms: 3000
                words:
                  - text: Hello
                    start_ms: 1000
                    end_ms: 3500
            """.trimIndent(),
        ) as Lyrics.Timed
        assertNull(lyrics.lines.single().words)
    }

    @Test fun invalidYamlFallsBackToSyncedLyrics() {
        val payload = buildJsonObject {
            put("lyricsfile", JsonPrimitive("lines: [unclosed"))
            put("syncedLyrics", JsonPrimitive("[00:01.00]fallback"))
        }
        val lyrics = LyricsParser.parse(payload, 10_000) as Lyrics.Timed
        assertEquals("fallback", lyrics.lines.single().text)
    }

    @Test fun plainLyricsUsedWhenNoTiming() =
        assertEquals(Lyrics.Plain("a\nb"), parse("""{"plainLyrics":"  a\nb  "}""", 0))

    @Test fun emptyPayloadIsMissing() = assertEquals(Lyrics.Missing, parse("{}", 0))

    @Test fun unknownDurationUsesMaxValueForLastLine() {
        val lines = LyricsParser.lrcLines("[00:01.00]a\n[00:02.00]b", Long.MAX_VALUE)
        assertEquals(Long.MAX_VALUE, lines.last().endMs)
    }

    @Test fun numericLookingTextStaysText() {
        // Shape of a real lrclib lyricsfile (Blinding Lights), with a line whose text looks like a number.
        val lyrics = lyricsfile(
            """
            version: "1.0"
            lines:
            - text: "22 "
              start_ms: 27395
              end_ms: 28960
              words:
              - text: "22 "
                start_ms: 27395
                end_ms: 28960
            - text: "true"
              start_ms: 30189
              end_ms: 32529
            """.trimIndent(),
            durationMs = 200_040,
        ) as Lyrics.Timed
        assertEquals(listOf("22 ", "true"), lyrics.lines.map { it.text })
        assertEquals("22 ", lyrics.lines.first().words?.single()?.text)
    }

    /** Stamps too large for a Long are skipped, as the site skips unsafe integers. */
    @Test fun oversizedStampsAreSkipped() {
        val lines = LyricsParser.lrcLines("[offset:99999999999999999999]\n[99999999999999999999:00.00]x\n[00:01.00]ok", 10_000)
        assertEquals(listOf("ok"), lines.map { it.text })
        assertEquals(1_000L, lines.single().startMs)
    }
}
