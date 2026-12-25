package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.lyrics.lyricParticleSpeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarMotionTest {
    @Test fun speedEasesTowardTheWords() {
        val motion = StarMotion(1)
        motion.step(0.016, 1.95, null)
        assertTrue(motion.speed > 1 && motion.speed < 1.2)
        repeat(200) { motion.step(0.016, 1.95, null) }
        assertEquals(1.95, motion.speed, 1e-3)
    }

    /** After a stall the stars must not jump. */
    @Test fun longFramesAreCut() {
        val motion = StarMotion(1)
        motion.step(10.0, 1.0, null)
        assertEquals(0.05, motion.elapsed, 1e-9)
    }

    @Test fun quickWordsAreFasterThanSlowOnes() {
        fun speed(wordMs: Long): Double {
            val words = List(3) { LyricWord("w ", it * wordMs, (it + 1) * wordMs) }
            return lyricParticleSpeed(LyricRow.Line(LyricLine("w w w", 0, 3 * wordMs, words), 3 * wordMs), wordMs - 1, null)
        }
        assertTrue(speed(200) > speed(900))
    }

    /** Paused, the stars slow down to almost nothing within two seconds, but go on. */
    @Test fun aPauseSlowsTheStarsWithoutStoppingThem() {
        val motion = StarMotion(1)
        repeat(60) { motion.step(0.016, 1.0, null) }
        motion.step(0.016, PAUSED_STARS, null)
        assertTrue("it glides", motion.speed > 0.9)
        repeat(125) { motion.step(0.016, PAUSED_STARS, null) }
        assertTrue("${motion.speed}", motion.speed in 0.05..0.1)
        val before = motion.elapsed
        repeat(60) { motion.step(0.016, PAUSED_STARS, null) }
        assertTrue(motion.elapsed > before)
    }

    @Test fun gapsAreCalm() = assertEquals(0.66, lyricParticleSpeed(LyricRow.Gap(0, 5_000), 100, null), 0.0)

    @Test fun tunnelNeedsAnAbleDevice() {
        fun default(motion: Boolean = true, saver: Boolean = false, cores: Int = 8, memory: Long = 8_000_000_000, slow: Boolean = false) =
            tunnelByDefault(motion, saver, cores, memory, slow)
        assertTrue(default())
        assertTrue("a 4 GB device reports less than 4 GB", default(memory = 3_800_000_000))
        assertFalse(default(motion = false))
        assertFalse(default(saver = true))
        assertFalse(default(cores = 4))
        assertFalse(default(memory = 2_900_000_000))
        assertFalse(default(slow = true))
    }
}
