package com.lechixy.lyri.data.lyrics

import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnLyricsTest {
    @Test fun lrcIsTimedAndTheUsersOwn() {
        val lyrics = ownLyrics("\uFEFF[ar:Someone]\n[00:01.00]One\n[00:03.50]Two", 10_000) as Lyrics.Timed
        assertEquals(listOf(LyricLine("One", 1_000, 3_500), LyricLine("Two", 3_500, 10_000)), lyrics.lines)
        assertTrue(lyrics.origin.own)
    }

    @Test fun timesInsideALineTimeItsWords() {
        val lyrics = ownLyrics("[00:01.00]<00:01.00>So <00:01.40>far <00:02.00>\n[00:03.00]Next", 10_000) as Lyrics.Timed
        assertEquals("So far", lyrics.lines[0].text)
        assertEquals(listOf(LyricWord("So ", 1_000, 1_400), LyricWord("far", 1_400, 2_000)), lyrics.lines[0].words)
        assertNull(lyrics.lines[1].words)
    }

    @Test fun timesInTheWrongOrderCostOnlyTheWords() {
        val line = (ownLyrics("[00:05.00]<00:09.00>So <00:01.00>far", 10_000) as Lyrics.Timed).lines.single()
        assertEquals("So far", line.text)
        assertNull(line.words)
    }

    @Test fun textWithoutTimesIsPlain() {
        assertEquals("First\n\nSecond", (ownLyrics("[ti:Song]\nFirst  \n\nSecond\n", 0) as Lyrics.Plain).text)
    }

    @Test fun nothingToReadIsNull() {
        for (text in listOf("", " \n ", "[ar:Someone]", "[00:01.00]", "[00:01.00]<00:01.00>")) assertNull(text, ownLyrics(text, 10_000))
    }

    @Test fun oldTurkishFilesAreRead() {
        val text = "Yağmur, ışık, şarkı"
        for (charset in listOf(Charsets.UTF_8, Charset.forName("windows-1254"), Charsets.UTF_16)) assertEquals(text, decodeLyrics(text.toByteArray(charset)))
    }

    @Test fun otherWordsHaveAnotherId() {
        assertNotEquals(ownLyricsId("a"), ownLyricsId("b"))
        assertTrue(ownLyricsId("a") < Int.MIN_VALUE)
    }
}
