package com.lechixy.lyri.screens.nowplaying

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverTest {
    /** The arm reaches exactly the groove of the song's place, and wanders inwards as the song goes on. */
    @Test fun theNeedleStandsWhereTheSongIs() {
        var last = Float.MAX_VALUE
        for (step in 0..20) {
            val reach = needleReach(step / 20f)
            assertTrue(reach < last)
            last = reach
            val needle = needleAt(reach)
            assertEquals(reach, (needle - Offset(0.5f, 0.5f)).getDistance(), 1e-4f)
            // It comes from the upper right and plays on the right of the label.
            assertTrue("$needle", needle.x > 0.5f && needle.y in 0.3f..0.75f)
        }
        assertEquals(needleReach(1f), needleReach(3f), 0f)
    }

    @Test fun theRecordTakesAMomentToTurnAndToStop() {
        val clock = RecordClock()
        var now = 1_000L
        fun run(ms: Int, playing: Boolean): Float {
            val before = clock.angle
            repeat(ms / 16) { now += 16; clock.advance(now, playing) }
            return ((clock.angle - before) % 360 + 360) % 360
        }
        assertEquals(0f, run(500, playing = false), 0f)
        val first = run(320, playing = true)
        run(3_000, playing = true)
        val turning = run(320, playing = true)
        assertTrue("$first then $turning", first > 0 && first < turning * 0.6f)
        assertTrue(run(320, playing = false) > 0)
        run(6_000, playing = false)
        assertEquals(0f, run(320, playing = false), 0.1f)
        assertTrue(clock.angle in -180f..180f)
    }

    @Test fun theLightGoesAroundARecordInACircle() {
        for (step in 0..40) assertEquals(1f, auraPoint(step / 40f, round = 1f).getDistance(), 1e-3f)
    }
}
