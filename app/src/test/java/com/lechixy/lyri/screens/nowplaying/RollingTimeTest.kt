package com.lechixy.lyri.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingTimeTest {
    /** A digit only ever comes closer to its place, and there it looks as if it had never moved. */
    @Test fun aDigitSettlesWithoutGoingBack() {
        val way = List(101) { DigitPose(it / 100f) }
        for ((before, after) in way.zipWithNext()) {
            assertTrue(after.away <= before.away && after.alpha >= before.alpha && after.scale >= before.scale && after.blur <= before.blur)
        }
        for (rest in listOf(way.last(), DigitPose(1.02f))) assertEquals(listOf(0f, 1f, 1f, 0f), listOf(rest.away, rest.alpha, rest.scale, rest.blur))
        assertEquals(0f, way.first().alpha, 0f)
    }
}
