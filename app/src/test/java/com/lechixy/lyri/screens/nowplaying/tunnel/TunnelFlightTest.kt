package com.lechixy.lyri.screens.nowplaying.tunnel

import com.lechixy.lyri.data.lyrics.wordAccents
import com.lechixy.lyri.data.tunnel.TunnelUnit
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelFlightTest {
    private fun unit(text: String, start: Long, end: Long, x: Double = 0.0, backing: Boolean = false, partner: Int? = null) =
        TunnelUnit(text, emptyList(), wordAccents(emptyList()), null, backing, start, end, x, 0.0, partner = partner)

    private fun fly(flight: TunnelFlight, from: Long, to: Long, reduceMotion: Boolean = true): List<Placement> {
        var now = from
        while (now <= to) {
            flight.frame(now, now.toDouble(), 16.0, 1000.0, 600.0, reduceMotion) { UnitSize(200.0, 60.0, 1000.0) }
            now += 16
        }
        return flight.placements
    }

    /** The sung word is sharp and full size; the one waiting is smaller, fainter and drawn first (behind). */
    @Test fun sungWordStandsOut() {
        val placed = fly(TunnelFlight(listOf(unit("a", 1_000, 2_000), unit("b", 2_000, 3_000, x = 0.3))), 1_000, 1_100)
        assertEquals(listOf(1, 0), placed.map { it.index })
        val (waiting, sung) = placed
        assertEquals(0.0, sung.blur, 0.0)
        assertEquals(1.0, sung.alpha, 0.0)
        assertTrue(sung.scale >= 1.0)
        assertTrue(waiting.scale < 0.6 && waiting.alpha < 0.5 && waiting.blur > 1)
    }

    /** A finished word grows, blurs and fades out, then is gone. */
    @Test fun finishedWordFliesPast() {
        val flight = TunnelFlight(listOf(unit("a", 1_000, 2_000)))
        val leaving = fly(flight, 1_000, 2_150).single()
        assertTrue(leaving.scale > 1.1 && leaving.alpha < 0.8 && leaving.blur > 1)
        assertTrue(fly(flight, 2_200, 2_600).isEmpty())
    }

    /** A backing vocal is glued under its lead at the lead's depth, however long the lead is held. */
    @Test fun backingStaysUnderLead() {
        val units = listOf(unit("lead", 1_000, 4_000, x = 0.1), unit("(ooh)", 1_500, 4_000, x = 0.1, backing = true, partner = 0))
        val placed = fly(TunnelFlight(units), 1_000, 3_000).associateBy { it.index }
        val lead = placed.getValue(0)
        val backing = placed.getValue(1)
        assertEquals(lead.x, backing.x, 1e-6)
        assertEquals(lead.y + lead.height * 0.6 + backing.height / 2, backing.y, 1e-6)
    }

    /** Every frame of [index] while it can be seen, checked for sudden changes of place or size. */
    private fun assertGlides(units: List<TunnelUnit>, index: Int, from: Long, to: Long) {
        val flight = TunnelFlight(units)
        var last: Placement? = null
        var frames = 0
        for (now in from..to step 16) {
            val placed = fly(flight, now, now).find { it.index == index }
            val before = last
            if (placed != null && before != null) {
                assertTrue("moved ${before.x},${before.y} to ${placed.x},${placed.y} at $now", hypot(placed.x - before.x, placed.y - before.y) < 25)
                assertTrue("scaled ${before.scale} to ${placed.scale} at $now", placed.scale / before.scale in 0.93..1.08)
            }
            if (placed != null) frames++
            last = placed
        }
        assertTrue("seen in $frames frames", frames > 20)
    }

    /** An echo that goes on after its lead has flown past keeps its place under where the lead was. */
    @Test fun backingOutlivesItsLead() {
        val units = listOf(unit("run away", 1_000, 2_000, x = 0.1), unit("oh oh", 1_800, 5_000, x = 0.1, backing = true, partner = 0))
        assertGlides(units, 1, 0, 5_200)
        val flight = TunnelFlight(units)
        val beside = fly(flight, 1_000, 1_990).single { it.index == 1 }
        val alone = fly(flight, 2_000, 4_000).single()
        assertEquals(beside.scale, alone.scale, 0.005)
        assertEquals(0.8, alone.alpha, 1e-6)
    }

    /** An echo that only starts once its lead is over waits in the distance like any word: it does not come and go with the lead. */
    @Test fun lateBackingFliesByItself() {
        val units = listOf(unit("day", 1_000, 2_000, x = 0.1), unit("oh oh", 3_000, 5_000, x = 0.1, backing = true, partner = 0))
        assertGlides(units, 1, 0, 5_200)
        assertTrue(fly(TunnelFlight(units), 1_000, 2_100).single { it.index == 1 }.scale < 0.6)
    }

    /** One sung well before its lead is at the front by then, not small beside a word still far away. */
    @Test fun earlyBackingIsAtTheFront() {
        val units = listOf(unit("oh oh", 1_000, 4_000, x = 0.1, backing = true, partner = 1), unit("oh", 2_500, 3_000, x = 0.1))
        assertGlides(units, 0, 0, 4_200)
        assertEquals(1.0, fly(TunnelFlight(units), 1_000, 1_200).single { it.index == 0 }.scale, 1e-6)
    }

    /** Side by side under one lead, the first does not leave and let the other slide to the middle. */
    @Test fun backingsUnderOneLeadStayTogether() {
        val units = listOf(
            unit("lead", 1_000, 2_000), unit("ooh", 1_100, 2_300, x = -0.1, backing = true, partner = 0), unit("aah", 1_500, 4_000, x = 0.1, backing = true, partner = 0),
        )
        assertGlides(units, 1, 1_016, 4_200)
        assertGlides(units, 2, 1_016, 4_200)
    }

    /** A long echo stays however many quick words are sung over it. */
    @Test fun longBackingOutlastsQuickWords() {
        val quick = (1..12).map { unit("w$it", 1_000L + it * 300, 1_300L + it * 300) }
        val units = listOf(unit("lead", 1_000, 1_300), unit("ooh", 1_100, 6_000, backing = true, partner = 0)) + quick
        assertTrue(fly(TunnelFlight(units), 1_000, 4_800).any { it.index == 1 })
    }

    /** A waiting word right behind the sung one dims to a quarter of its brightness. */
    @Test fun coveredWordDims() {
        val alone = fly(TunnelFlight(listOf(unit("b", 1_300, 2_000))), 1_000, 1_100).single().alpha
        val behind = fly(TunnelFlight(listOf(unit("a", 1_000, 1_300), unit("b", 1_300, 2_000))), 1_000, 1_100).first().alpha
        assertEquals(alone * 0.25, behind, 0.01)
    }

    @Test fun longGapWarps() {
        val flight = TunnelFlight(listOf(unit("a", 10_000, 11_000)))
        fly(flight, 1_000, 4_000, reduceMotion = false)
        assertTrue(flight.warp > 0.95)
        val still = TunnelFlight(listOf(unit("a", 10_000, 11_000)))
        fly(still, 1_000, 4_000)
        assertEquals(0.0, still.warp, 0.0)
        assertEquals(0.0, still.tilt, 0.0)
    }

    /** The next song's flight goes on from the last camera, so the sky does not jump. */
    @Test fun nextSongKeepsTheCamera() {
        val first = TunnelFlight(listOf(unit("a", 1_000, 2_000, x = 0.4)))
        fly(first, 1_000, 1_900, reduceMotion = false)
        val next = TunnelFlight(listOf(unit("b", 9_000, 9_500)), first)
        assertEquals(first.viewX, next.viewX, 0.0)
        assertTrue(first.viewX > 100)
        next.frame(0, 1_900.0, 16.0, 1000.0, 600.0, false) { UnitSize(200.0, 60.0, 1000.0) }
        assertEquals(first.viewX, next.viewX, 40.0)
    }

    /** With the stage on the right of a wide window, stars still reach the window's far left and all its corners. */
    @Test fun starsFillTheWindowAroundTheStage() {
        val stars = StarTunnel()
        val flight = TunnelFlight(emptyList())
        val sky = SkyBounds(-600.0, -80.0, 900.0, 820.0)
        val heads = ArrayList<StarStreak>()
        repeat(200) { index ->
            flight.frame(0, index * 16.0, 16.0, 900.0, 740.0, false) { error("no words") }
            stars.frame(16.0, flight, 900.0, 740.0, sky, false)
            heads += stars.streaks
        }
        for (x in listOf(-600f..-300f, 600f..900f)) for (y in listOf(-80f..200f, 540f..820f)) {
            assertTrue("no stars at $x, $y", heads.count { it.headX in x && it.headY in y } > 200)
        }
    }

    /** Paused, also in a gap where the stars would warp, they hardly move but do not stand still. */
    @Test fun aPauseSlowsTheTunnelsStars() {
        val stars = StarTunnel()
        val flight = TunnelFlight(listOf(unit("a", 60_000, 61_000)))
        val sky = SkyBounds(0.0, 0.0, 900.0, 740.0)
        fun moved(paused: Boolean): Float {
            repeat(300) {
                flight.frame(1_000, 0.0, 16.0, 900.0, 740.0, false) { UnitSize(200.0, 60.0, 900.0) }
                stars.frame(16.0, flight, 900.0, 740.0, sky, false, paused)
            }
            return stars.streaks.map { kotlin.math.hypot(it.headX - it.tailX, it.headY - it.tailY) }.average().toFloat()
        }
        val playing = moved(false)
        val paused = moved(true)
        assertTrue("$paused of $playing", paused > 0 && paused < playing / 15)
    }

    @Test fun longWordsShrinkToFit() = assertEquals(0.41, UnitSize(2_000.0, 60.0, 1_000.0).fit, 1e-9)

    @Test fun probeJudgesOnce() {
        val slow = SpeedProbe()
        assertEquals(1, (1..400).count { slow.add(40.0) })
        val fast = SpeedProbe()
        assertFalse((1..400).any { fast.add(16.0) })
        val paused = SpeedProbe()
        assertFalse((1..400).any { paused.add(if (it % 5 == 0) 900.0 else 16.0) })
    }
}
