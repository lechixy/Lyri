package com.lechixy.lyri.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordTakeTest {
    @Test fun aTakeHasAMomentBeforeAndAfterTheWords() = assertEquals(9_000L..15_900L, Take(10_000, 15_000).inSong(0, 200_000))

    /** The words may be moved against the song; the player is asked for the song's own time. */
    @Test fun aTakeFollowsMovedLyrics() = assertEquals(9_700L..16_600L, Take(10_000, 15_000).inSong(700, 200_000))

    /** The cover needs longer before the first word, and the user may move both ends. */
    @Test fun aTakeCanBeLonger() = assertEquals(7_000L..17_900L, Take(10_000, 15_000).inSong(0, 200_000, 3_000, 2_900))

    /** It neither starts before the song nor runs into the next one. */
    @Test fun aTakeStaysInTheSong() {
        assertEquals(0L..19_750L, Take(400, 19_900).inSong(0, 20_000))
        assertEquals("a length that is not known", 0L..20_800L, Take(400, 19_900).inSong(0, 0))
    }

    /** The tunnel is sung in the middle from side to side, and a little under the middle of its picture's height. */
    @Test fun theTunnelStandsInTheMiddle() {
        for (shape in RecordShape.entries) {
            val (left, top, right, bottom) = shape.tunnelMargins
            assertEquals("$shape", left, right, 0f)
            assertEquals("$shape", 0.535f, (top + 1 - bottom) / 2, 0.02f)
        }
    }
}
