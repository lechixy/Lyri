package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.VocalLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongMoodTest {
    private fun rows(vararg themes: String?) = themes.mapIndexed { index, theme ->
        val line = LyricLine("words", index * 1_000L, index * 1_000L + 900)
        LyricRow.Line(line, line.endMs, VocalLayer(line, listOfNotNull(theme?.let { Cue(0, 1, it, line.startMs, line.endMs, automatic = true, particles = true) })))
    }

    @Test fun `the theme that keeps coming back sets the mood`() {
        assertEquals(Mood.Rain, songMood(rows("rain", null, "drizzle", "love", "rain", "fire")))
        assertEquals(Mood.Sparks, songMood(rows("fire", "fire", "spark", "snow")))
        assertEquals(Mood.Snow, songMood(rows("snow", "winter", "cold")))
    }

    @Test fun `a word in passing, a tie or a long song with few of them has none`() {
        assertEquals(null, songMood(emptyList()))
        assertEquals(null, songMood(rows("rain", "rain", null, null)))
        assertEquals(null, songMood(rows("rain", "rain", "rain", "fire", "fire", "fire")))
        assertEquals(null, songMood(rows("rain", "rain", "rain", *arrayOfNulls(60))))
    }

    @Test fun `particles go around within their way`() {
        for (index in 0 until 40) for (flow in listOf(0.0, 333.0, 91_234.5)) {
            val (way, _) = wayOf(index, flow, 1_500.0)
            assertTrue(way in 0f..1f)
            assertTrue(scattered(index) in 0f..1f)
        }
        val (_, first) = wayOf(3, 0.0, 1_000.0)
        assertEquals(first + 5, wayOf(3, 5_000.0, 1_000.0).second)
    }

    @Test fun `the stage wanders slowly and stays near`() {
        for (second in 0..3_600) {
            val now = stageWander(second * 1_000L)
            assertTrue(now.x in -1f..1f && now.y in -1f..1f)
            assertTrue((stageWander(second * 1_000L + 1_000) - now).getDistance() < 0.03f)
        }
        assertTrue((stageWander(0) - stageWander(105_000)).getDistance() > 0.5f)
    }
}
