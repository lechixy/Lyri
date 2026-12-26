package com.lechixy.lyri.screens.nowplaying.tunnel

import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.lyrics.wordAccents
import com.lechixy.lyri.data.tunnel.TunnelUnit
import com.lechixy.lyri.data.tunnel.lineUnits
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineFlightTest {
    private fun unit(text: String, start: Long, end: Long, line: Int = 0, backing: Boolean = false, glued: Boolean = false) =
        TunnelUnit(text, emptyList(), wordAccents(emptyList()), null, backing, start, end, 0.0, 0.0, line = line, glued = glued)

    private fun at(units: List<TunnelUnit>, now: Long, width: Double = 1000.0, height: Double = 600.0, wide: Double = 200.0): List<Placement> {
        val flight = LineFlight(units)
        flight.frame(now, 0.0, 16.0, width, height, true) { UnitSize(wide, 60.0, width) }
        return flight.placements
    }

    private val two = listOf(unit("a", 1_000, 1_500), unit("b", 1_500, 2_000), unit("c", 2_000, 2_500), unit("d", 3_000, 4_000, line = 1))

    /** Words join one by one without moving those before them, and the whole line stays until the next one is sung. */
    @Test fun theLineIsCompletedWordByWord() {
        val times = listOf(1_300L, 1_800L, 2_300L, 2_900L)
        val shown = times.map { now -> at(two, now) }
        assertEquals(listOf("a", "a b", "a b c", "a b c"), shown.map { placed -> placed.joinToString(" ") { it.unit.text } })
        for (placed in shown) assertEquals(shown.last().first().x, placed.first().x, 1e-9)
        val whole = shown.last()
        assertTrue(whole.zipWithNext().all { (left, right) -> left.x + left.width / 2 < right.x - right.width / 2 })
        assertEquals(whole.first().x - whole.first().width / 2, 1000 - whole.last().x - whole.last().width / 2, 60.0)
        assertEquals(listOf("d"), at(two, 3_600).map { it.unit.text })
    }

    @Test fun nothingStaysInALongPause() {
        assertEquals(1, at(listOf(unit("a", 1_000, 2_000), unit("b", 20_000, 21_000, line = 1)), 3_000).size)
        assertTrue(at(listOf(unit("a", 1_000, 2_000), unit("b", 20_000, 21_000, line = 1)), 5_000).isEmpty())
        assertTrue(at(listOf(unit("a", 1_000, 2_000)), 3_000).isEmpty())
    }

    /** A long line breaks into rows that stay on the stage, however small it is. */
    @Test fun longLinesFitTheStage() {
        val units = List(40) { unit("w$it", 1_000L + it * 100, 1_100L + it * 100) }
        for ((width, height) in listOf(1000.0 to 600.0, 360.0 to 700.0, 700.0 to 260.0)) {
            val placed = at(units, 5_050, width, height)
            assertEquals(40, placed.size)
            for (word in placed) {
                assertTrue("$width x $height", word.x - word.width / 2 >= 0 && word.x + word.width / 2 <= width)
                assertTrue("$width x $height", word.y - word.height / 2 >= 0 && word.y + word.height / 2 <= height)
            }
        }
    }

    @Test fun aWordWiderThanTheStageIsMadeSmaller() {
        val word = at(listOf(unit("a", 1_000, 2_000)), 1_500, width = 300.0, wide = 900.0).single()
        assertTrue(word.x - word.width / 2 >= 0 && word.x + word.width / 2 <= 300)
    }

    /** Lines sung over each other share the stage; backing vocals stand under their line. */
    @Test fun voicesAtTheSameTimeDoNotCoverEachOther() {
        val sung = at(listOf(unit("a", 1_000, 4_000), unit("b", 1_200, 4_000, backing = true), unit("c", 2_000, 4_500, line = 1)), 3_000).associateBy { it.unit.text }
        assertEquals(3, sung.size)
        assertTrue(listOf("a", "b", "c").map { sung.getValue(it).y }.zipWithNext().all { (above, below) -> below - above > 40 })
    }

    @Test fun syllablesOfAWordHaveNoSpaceBetweenThem() {
        val (a, b) = at(listOf(unit("a", 1_000, 1_500), unit("b", 1_500, 2_000, glued = true)), 1_900)
        assertTrue(abs(a.x + a.width / 2 - (b.x - b.width / 2)) < 0.01)
    }

    /** Seeking back shows what belongs there. */
    @Test fun seekingBackWorks() {
        val flight = LineFlight(two)
        for (now in listOf(3_600L, 1_300L)) flight.frame(now, 0.0, 16.0, 1000.0, 600.0, false) { UnitSize(200.0, 60.0, 1000.0) }
        assertEquals(listOf("a"), flight.placements.map { it.unit.text })
    }

    private val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(File("src/main/assets/lyric-themes.json").readText())!!)

    @Test fun linesAreCutIntoWords() {
        val units = emphasis.lineUnits(listOf(LyricLine("Bir gün gelir - (gelir) sen", 0, 3_000), LyricLine("böyle", 3_000, 4_000)))
        assertEquals(listOf("Bir", "gün", "gelir", "sen", "böyle"), units.filter { !it.backing }.map { it.text })
        assertEquals(listOf("gelir"), units.filter { it.backing }.map { it.text })
        assertEquals(listOf(0, 1), units.map { it.line }.distinct())
        assertEquals(units.sortedBy { it.startMs }, units)
        assertTrue(units.none { it.glued })
    }

    @Test fun timedSyllablesStayOneWord() {
        val words = listOf(LyricWord("mer", 0, 300), LyricWord("haba ", 300, 600), LyricWord("sana", 600, 1_000))
        assertEquals(listOf("merhaba", "sana"), emphasis.lineUnits(listOf(LyricLine("merhaba sana", 0, 1_000, words))).map { it.text })
    }
}
