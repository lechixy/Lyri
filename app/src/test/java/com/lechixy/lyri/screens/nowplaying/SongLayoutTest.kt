package com.lechixy.lyri.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongLayoutTest {
    private fun places(shown: Float = 1f, tunnel: Float = 0f, listWidth: Float = 600f, gap: Float = 0f) = songPlaces(1_600f, 400f, listWidth, gap, shown, tunnel)

    /** Beside a list, the song and the lines stand in the middle together: as much room on the left as on the right. */
    @Test fun songAndListAreCentred() {
        assertEquals(SongPlaces(300f, 700f, 1_200f), places())
        assertEquals(1_600f - (700f + 600f), places().songLeft, 0f)
    }

    /** The gap stands between the song and the list, which stay in the middle; the tunnel has none. */
    @Test fun gapPartsSongAndList() {
        assertEquals(SongPlaces(280f, 720f, 1_160f), places(gap = 40f))
        assertEquals(places(tunnel = 1f), places(tunnel = 1f, gap = 40f))
        assertEquals(places(shown = 0f).stageLeft, places(shown = 0f, gap = 40f).stageLeft, 0f)
    }

    /** The tunnel keeps the song at the edge and takes the rest. */
    @Test fun tunnelTakesTheRoom() {
        assertEquals(SongPlaces(0f, 400f, 1_200f), places(tunnel = 1f))
        assertEquals(SongPlaces(-400f, 0f, 1_600f), places(shown = 0f, tunnel = 1f))
    }

    /** With the song hidden the lines alone are in the middle. */
    @Test fun listAloneIsCentred() = assertEquals(500f, places(shown = 0f).stageLeft, 0f)

    /** Lines too long for the page start right after the song. */
    @Test fun longLinesFillThePage() = assertEquals(SongPlaces(0f, 400f, 1_200f), places(listWidth = 5_000f))

    /** Nothing jumps on the way. */
    @Test fun movesInSmallSteps() {
        var last = places()
        for (step in 1..100) {
            val now = places(shown = 1 - step / 100f, tunnel = step / 100f)
            assertTrue(kotlin.math.abs(now.stageLeft - last.stageLeft) < 12 && kotlin.math.abs(now.stageWidth - last.stageWidth) < 12)
            last = now
        }
    }

    @Test fun dragEndsWhereItWasGoing() {
        assertTrue(showsAfterDrag(0.6f, 0f))
        assertFalse(showsAfterDrag(0.4f, 0f))
        assertFalse(showsAfterDrag(0.9f, -3f))
        assertTrue(showsAfterDrag(0.1f, 3f))
    }
}
