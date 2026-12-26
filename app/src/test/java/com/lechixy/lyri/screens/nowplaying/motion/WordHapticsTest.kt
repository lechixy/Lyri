package com.lechixy.lyri.screens.nowplaying.motion

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.VocalLayer
import com.lechixy.lyri.screens.nowplaying.Mood
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordHapticsTest {
    private fun cue(theme: String, start: Long, end: Long, particles: Boolean = true) = Cue(0, 1, theme, start, end, automatic = true, particles = particles)
    private fun row(start: Long, vararg cues: Cue) = LyricLine("words", start, start + 3_000).let { LyricRow.Line(it, it.endMs, VocalLayer(it, cues.toList())) }

    private fun WordHapticTrigger.at(rows: List<LyricRow>, position: Long, now: Long = position) = next(rows, rows.map { it.startMs }, position, now)

    @Test fun `every named theme exists and has one feel`() {
        val known = ThemeCatalog.parseOrNull(File("src/main/assets/lyric-themes.json").readText())!!.themes.map { it.id }.toSet()
        val named = feelThemes.values.flatten()
        assertEquals(emptyList<String>(), named.filter { it !in known })
        assertEquals(named.size, named.toSet().size)
        assertEquals(emptyList<String>(), Mood.entries.flatMap { it.themes }.filter { it !in known })
    }

    @Test fun `patterns are short and within the motor's range`() {
        for (feel in WordFeel.entries) {
            assertEquals(feel.timings.size, feel.strengths.size)
            assertTrue(feel.name, feel.timings.all { it > 0 } && feel.timings.sum() <= 800)
            assertTrue(feel.name, feel.strengths.all { it in 0..255 } && feel.strengths.any { it > 0 })
        }
    }

    @Test fun `a word is felt once, as it begins`() {
        val rows = listOf(row(0, cue("love", 500, 1_200)))
        val trigger = WordHapticTrigger()
        assertEquals(null, trigger.at(rows, 400))
        assertEquals(WordFeel.Heartbeat, trigger.at(rows, 510))
        assertEquals(null, trigger.at(rows, 530))
        assertEquals(null, trigger.at(rows, 1_300))
        // Played again after a seek back.
        assertEquals(WordFeel.Heartbeat, trigger.at(rows, 505, now = 9_000))
    }

    @Test fun `a word reached in its middle, right after another, or without effects is not felt`() {
        val rows = listOf(row(0, cue("fire", 500, 1_200), cue("thunder", 1_200, 2_000), cue("rain", 2_100, 2_600, particles = false)))
        assertEquals(null, WordHapticTrigger().at(rows, 900))
        val trigger = WordHapticTrigger()
        assertEquals(WordFeel.Crackle, trigger.at(rows, 500, now = 100))
        assertEquals(null, trigger.at(rows, 1_200, now = 400))
        assertEquals(null, trigger.at(rows, 2_100, now = 5_000))
    }
}
