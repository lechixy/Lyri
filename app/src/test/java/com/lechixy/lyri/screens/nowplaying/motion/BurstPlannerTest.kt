package com.lechixy.lyri.screens.nowplaying.motion

import com.lechixy.lyri.data.emphasis.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class BurstPlannerTest {
    private fun cue(startMs: Long = 1_000, particles: Boolean = true) = Cue(0, 4, "love", startMs, startMs + 2_000, true, particles)

    @Test fun changingEmphasisEndsBurst() {
        val planner = BurstPlanner()
        val first = planner.update(row = 2, cue = 0, value = cue(), elapsedMs = 1_000, remainingMs = 2_000, nowMs = 10_000, allowed = true)
        assertNotNull(first)
        assertSame(first, planner.update(2, 0, cue(), 1_300, 1_700, 10_300, true))
        assertNull(planner.update(2, -1, null, 1_400, 0, 10_400, true))
        // Coming back to the same cue after it was hidden is a new emphasis: no burst from the old one.
        assertEquals(null, planner.update(2, 0, cue(), 1_500, 1_500, 10_500, true))
    }

    @Test fun spacingAndMinimumLength() {
        val planner = BurstPlanner()
        assertNull(planner.update(1, 0, cue(), 1_000, 299, 0, true))
        assertNull(planner.update(1, 1, cue(), 1_140, 2_000, 100, true)) // 140 ms late
        assertNotNull(planner.update(2, 0, cue(), 1_000, 2_000, 1_000, true))
        assertNull(planner.update(2, 1, cue(), 1_000, 2_000, 1_359, true))
        assertNotNull(planner.update(3, 0, cue(), 1_000, 2_000, 1_360, true))
        assertNotNull(planner.update(4, 0, cue(), 1_000, 2_000, 500, true)) // the clock went back
    }

    @Test fun durationRule() {
        assertEquals(740L, BurstPlanner().update(0, 0, cue(), 1_000, 2_000, 0, true)!!.durationMs)
        assertEquals(658L, BurstPlanner().update(0, 0, cue(), 1_000, 700, 0, true)!!.durationMs)
        // A short word does not hurry its effect; it plays on over the next words.
        assertEquals(620L, BurstPlanner().update(0, 0, cue(), 1_000, 400, 0, true)!!.durationMs)
    }

    @Test fun notAllowedOrNoParticles() {
        assertNull(BurstPlanner().update(0, 0, cue(), 1_000, 2_000, 0, allowed = false))
        assertNull(BurstPlanner().update(0, 0, cue(particles = false), 1_000, 2_000, 0, allowed = true))
    }
}
