package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveRowTest {
    private fun line(start: Long, end: Long) = LyricRow.Line(LyricLine("x", start, end), end)

    @Test fun activeRowBeforeFirstLineIsMinusOne() = assertEquals(-1, activeRowIndex(listOf(line(1000, 2000)), 500))

    @Test fun activeRowFollowsPosition() =
        assertEquals(2, activeRowIndex(listOf(LyricRow.Gap(0, 2000), line(2000, 4000), line(4000, 6000)), 4500))

    @Test fun activeRowStaysThroughBridgedGap() =
        assertEquals(0, activeRowIndex(listOf(line(0, 1000), line(1500, 3000)), 1200))

    @Test fun activeRowEndsAfterLastLine() =
        assertEquals(-1, activeRowIndex(listOf(line(0, 1000)), 5000))
}
