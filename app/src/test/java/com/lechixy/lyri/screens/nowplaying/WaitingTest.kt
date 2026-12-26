package com.lechixy.lyri.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is shown while there are no words: the dots of a gap, the skeleton and the strings. */
class WaitingTest {
    @Test fun theDotsBreatheSwellAndRunTogether() {
        for (duration in listOf(900L, 2_000L, 5_000L, 23_000L)) {
            val start = gapPose(0, duration)
            assertEquals(1f, start.scale, 1e-3f)
            assertEquals(1f, start.alpha, 0f)
            val poses = (0..duration step 8).map { gapPose(it, duration) }
            assertTrue("$duration", poses.maxOf { it.scale } in 1.2f..1.27f)
            // Never a jump from one frame to the next.
            for ((a, b) in poses.zipWithNext()) assertTrue("$duration: ${a.scale} to ${b.scale}", kotlin.math.abs(a.scale - b.scale) < 0.08f)
            assertEquals(1f, gapPose(duration, duration).gather, 1e-3f)
            assertEquals(0f, gapPose(duration, duration).alpha, 1e-3f)
        }
    }

    @Test fun theSkeletonStandsWhereTheLyricsAre() {
        val start = skeletonRows(900f, 100f, intoSong = false)
        assertEquals(0, start.first().distance)
        assertEquals(297f, start.first().middle, 1e-2f)
        assertEquals(897f, start.last().middle, 1e-2f)
        val later = skeletonRows(900f, 100f, intoSong = true)
        assertEquals(-2, later.first().distance)
        assertEquals(start.size + 2, later.size)
        assertTrue(skeletonRows(0f, 100f, false).isEmpty())
    }

    @Test fun theSecondsKeepTheirPlaceAsATimeGrows() {
        assertEquals(listOf(3 to '9', 2 to ':', 1 to '5', 0 to '9'), digitPlaces("9:59"))
        assertEquals(4 to '1', digitPlaces("10:00").first())
        assertEquals(0 to '0', digitPlaces("10:00").last())
    }

    @Test fun aFingerPlaysTheStringsItCrosses() {
        assertEquals(listOf(0, 1), crossedStrings(0f, 0.35f))
        assertEquals(listOf(3, 4), crossedStrings(1f, 0.65f))
        assertEquals(emptyList<Int>(), crossedStrings(0.12f, 0.12f))
        for (pluck in ownPlucks(123_456)) assertTrue(pluck.string in 0..4 && pluck.at in 0.1f..0.9f && pluck.atMs <= 123_456)
    }
}
