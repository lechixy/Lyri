package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.LyricWord
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverAuraTest {
    @Test fun everyWordStartsASwell() {
        val worded = LyricLine("a b", 1_000, 2_000, listOf(LyricWord("a ", 1_000, 1_400), LyricWord("b", 1_400, 2_000)))
        val rows = listOf(LyricRow.Line(worded, 2_000), LyricRow.Gap(2_000, 5_000), LyricRow.Line(LyricLine("c d", 5_000, 6_000), 6_000))
        assertArrayEquals(longArrayOf(1_000, 1_400, 5_000), wordStarts(rows))
    }

    @Test fun swellsWithAWordAndSettles() {
        val starts = longArrayOf(1_000, 1_300)
        assertEquals(0f, wordPulse(starts, 900), 0f)
        assertEquals(0f, wordPulse(longArrayOf(), 900), 0f)
        assertTrue(wordPulse(starts, 1_090) > 0.7f)
        assertTrue(wordPulse(starts, 1_290) < wordPulse(starts, 1_090))
        assertTrue(wordPulse(starts, 4_000) < 0.01f)
        // It never jumps, also not where one word takes over from another.
        for (now in 900L..3_000L) assertTrue("at $now", abs(wordPulse(starts, now + 1) - wordPulse(starts, now)) < 0.03f)
    }

    /** The light follows the cover's outline: on its sides, and rounded at its corners. */
    @Test fun lightRunsAroundTheCover() {
        assertEquals(1f, auraPoint(0f).x, 1e-3f)
        assertEquals(-1f, auraPoint(0.5f).x, 1e-3f)
        for (step in 0..100) auraPoint(step / 100f).let { assertTrue("$it", maxOf(abs(it.x), abs(it.y)) in 0.8f..1.001f) }
    }

    /** Whatever way an icon goes, one copy stands in the middle at rest and the other waits beside it. */
    @Test fun iconsTakeTurns() {
        assertEquals(0f to -1f, iconPlaces(0f))
        assertEquals(0f to -1f, iconPlaces(3f))
        // Going on, the old one leaves to the right and the new one comes from the left.
        assertEquals(0.25f to -0.75f, iconPlaces(1.25f))
        // Going back, it leaves to the left.
        assertEquals(0.75f to -0.25f, iconPlaces(-0.25f))
    }
}
