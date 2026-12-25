package com.lechixy.lyri.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricRowsTest {
    private fun line(start: Long, end: Long, words: List<LyricWord>? = null) = LyricLine("x", start, end, words)

    @Test fun gapInsertedBeforeLateFirstLine() =
        assertEquals(LyricRow.Gap(0, 2000), lyricRows(listOf(line(2000, 4000)), 4000).first())

    @Test fun noGapForShortPause() {
        val rows = lyricRows(listOf(line(0, 1000), line(1800, 3000)), 3000)
        assertEquals(2, rows.size)
        assertTrue(rows.all { it is LyricRow.Line })
    }

    @Test fun trailingGapUntilDuration() =
        assertEquals(LyricRow.Gap(5000, 9000), lyricRows(listOf(line(0, 5000)), 9000).last())

    @Test fun lineEndsAtLastWordWhenFarFromLineEnd() {
        val row = lyricRows(listOf(line(0, 5000, listOf(LyricWord("x", 0, 2000)))), 5000).first()
        assertEquals(2000L, row.endMs)
    }

    @Test fun displayEndBridgesShortGap() =
        assertEquals(1500L, lyricDisplayEnd(LyricRow.Line(line(0, 1000), 1000), LyricRow.Line(line(1500, 3000), 3000)))

    @Test fun findLyricLineIsBinarySearch() {
        assertEquals(-1, findLyricLine(listOf(100L, 200L), 50))
        assertEquals(1, findLyricLine(listOf(100L, 200L), 200))
    }

    @Test fun queryIncludesAlbumAndRoundedDuration() = assertEquals(
        mapOf("track_name" to "T", "artist_name" to "A", "album_name" to "B", "duration" to "185"),
        lyricsQuery(TrackInfo("T", "A", "B", 184_600)),
    )

    @Test fun queryOmitsUnknownDuration() = assertFalse("duration" in lyricsQuery(TrackInfo("T", "A", null, 0)))

    @Test fun queryOmitsDurationOverOneHour() =
        assertFalse("duration" in lyricsQuery(TrackInfo("T", "A", null, 3_601_000)))
}
