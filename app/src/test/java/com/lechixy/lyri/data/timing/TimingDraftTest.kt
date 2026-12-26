package com.lechixy.lyri.data.timing

import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.ownLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimingDraftTest {
    private val empty = TimingDraft.of("[Chorus]\n bir \n\niki\nüç")

    @Test fun tapsBecomeLyricsWithTimes() {
        assertEquals(listOf("bir", "iki", "üç"), empty.lines)
        val draft = empty.pause(500).line(1_234).line(3_000).pause(5_000).pause(5_500).line(61_000)
        assertTrue(draft.finished)
        assertEquals("[00:01.23]bir\n[00:03.00]iki\n[00:05.00]\n[01:01.00]üç", draft.toLrc())
        val lyrics = ownLyrics(draft.toLrc(), 70_000) as Lyrics.Timed
        assertEquals(listOf(Triple("bir", 1_230L, 3_000L), Triple("iki", 3_000L, 5_000L), Triple("üç", 61_000L, 70_000L)), lyrics.lines.map { Triple(it.text, it.startMs, it.endMs) })
        // There is no line left to begin.
        assertEquals(draft, draft.line(65_000))
    }

    @Test fun twoTapsNeverShareATime() {
        assertEquals(listOf(0L, 10L, 20L), empty.line(0).line(0).line(5).marks.map { it.atMs })
    }

    @Test fun undoGoesALittleBackButKeepsTheRest() {
        val draft = empty.line(1_000).line(2_000)
        assertEquals(1_000L, draft.undoPosition())
        assertEquals(1, draft.undo().next)
        assertEquals(7_000L, empty.line(1_000).line(10_000).undoPosition())
        assertEquals(0L, empty.line(1_000).undoPosition())
        assertEquals(empty, empty.undo())
    }

    @Test fun goingBackKeepsTheTimesUntilTheUserSaysSo() {
        val draft = empty.line(1_000).line(10_000)
        assertFalse(draft.isBehind(9_500))
        assertTrue(draft.isBehind(4_000))
        assertEquals(listOf(1_000L), draft.from(4_000).marks.map { it.atMs })
        assertEquals(1_000L, draft.startOf(0))
        assertEquals(null, draft.startOf(2))
        // A song that begins again does not touch finished work.
        assertFalse(draft.line(12_000).isBehind(0))
    }
}
