package com.lechixy.lyri.screens.nowplaying.motion

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.ThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HighlightDirectorTest {
    private val love = Cue(0, 4, "love", 1_000, 2_000, automatic = true, particles = true)
    private val and = Cue(5, 8, "connector", 1_000, 1_500, automatic = true, particles = false)
    private val styles = mapOf(
        "love" to ThemeStyle(listOf("#ff0000"), listOf("♥"), direction = -1),
        "connector" to ThemeStyle(listOf("#ff0000"), emptyList(), direction = 1, motion = "connector"),
    )

    private fun HighlightDirector.at(cue: Cue, position: Long, now: Long, allowed: Boolean = true, suspended: Boolean = false) =
        frame(0, listOf(cue), styles, 5_000, null, position, now, allowed, suspended).lastOrNull()

    @Test fun burstRunsFromItsStart() {
        val director = HighlightDirector()
        assertNull(director.at(love, 900, 0))
        val start = director.at(love, 1_010, 100)!!
        assertEquals(0f, start.elapsedMs, 0f)
        assertEquals(740f, start.durationMs, 0f)
        assertEquals(200f, director.at(love, 1_210, 300)!!.elapsedMs, 0f)
    }

    @Test fun noBurstWithoutMotionOrDuringAReplay() {
        assertNull(HighlightDirector().at(love, 1_010, 100, allowed = false))
        assertNull(HighlightDirector().at(love, 1_010, 100, suspended = true))
    }

    /** The song moving on to the next word must not cut the effect of the last one. */
    @Test fun burstsPlayOutUnderTheNextWord() {
        val fire = Cue(5, 9, "love", 1_400, 3_000, automatic = true, particles = true)
        val short = love.copy(endMs = 1_400)
        val director = HighlightDirector()
        fun at(position: Long, now: Long) = director.frame(0, listOf(short, fire), styles, 5_000, null, position, now, allowed = true, suspended = false)
        assertEquals(listOf(0), at(1_000, 0).map { it.cue })
        assertEquals(listOf(0 to 450f, 1 to 0f), at(1_450, 450).map { it.cue to it.elapsedMs })
        assertEquals(listOf(1), at(2_600, 1_600).map { it.cue })
    }

    /** Nor may the next line: its row keeps drawing what is still running there. */
    @Test fun burstsPlayOutOnALineThatIsOver() {
        val director = HighlightDirector()
        director.at(love, 1_000, 0)
        director.clear()
        assertEquals(500f, director.running(0, 500).single().elapsedMs, 0f)
        assertEquals(emptyList<Int>(), director.running(1, 500).map { it.cue })
        assertEquals(740 + BURST_TAIL_MS - 500, director.remainingMs(0, 500))
        assertEquals(emptyList<Int>(), director.running(0, 740 + BURST_TAIL_MS).map { it.cue })
        assertEquals(0L, director.remainingMs(0, 2_000))
    }

    @Test fun aReplayEndsWhatIsRunning() {
        val director = HighlightDirector()
        director.at(love, 1_000, 0)
        assertNull(director.at(love, 1_100, 100, suspended = true))
        assertEquals(0, director.running(0, 100).size)
    }

    /** By the time a burst is dropped every symbol has faded and every letter is back, whatever the motion. */
    @Test fun nothingIsLeftWhenABurstIsDropped() {
        val sheet = ownSheet()
        for (duration in listOf(620f, 740f)) {
            val end = duration + BURST_TAIL_MS
            for (name in sheet.names) sheet.motion(name).let { motion ->
                fun shown(animation: SymbolAnimation?, base: Float) = animation?.opacityAt(animation.progress(end, duration), base) ?: base
                val box = shown(motion.box.animation, motion.box.opacity)
                for (symbol in listOfNotNull(motion.before, motion.after)) assertEquals(name, 0f, box * shown(symbol.animation, symbol.opacity), 0.02f)
            }
            for (name in sheet.letterNames) for (index in 0..7) {
                val motion = sheet.letters(name)!!
                assertEquals(name, false, LetterFlight(motion, scatter(3, index, 8)).pose(end, duration, motion.extra, LetterPose()))
            }
        }
    }

    /** A connecting word draws its trail even when it has no particles and comes up late. */
    @Test fun connectorAlwaysDrawsItsTrail() {
        val trail = HighlightDirector().at(and, 1_200, 100)
        assertNotNull(trail)
        assertEquals(300 * 0.48f * 1.9f, trail!!.durationMs, 1e-3f)
        assertNull(HighlightDirector().at(and, 1_200, 100, allowed = false))
    }
}
