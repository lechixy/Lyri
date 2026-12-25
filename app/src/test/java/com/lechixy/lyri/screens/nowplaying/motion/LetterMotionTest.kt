package com.lechixy.lyri.screens.nowplaying.motion

import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.resource
import com.lechixy.lyri.screens.nowplaying.sung.PREVIEW_EXTRA_MS
import com.lechixy.lyri.screens.nowplaying.sung.PREVIEW_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LetterMotionTest {
    private val sheet = ownSheet()
    private val pose = LetterPose()

    @Test fun everyThemesLettersExist() {
        val named = ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!.themes.mapNotNull { it.style.letters }.toSet()
        assertEquals(emptySet<String>(), named - sheet.letterNames)
        assertTrue(named.size >= 20)
    }

    /** Letters leave from their place and come back to it, and never fly off the line for good. */
    @Test fun everyMotionStartsAndEndsAtRest() {
        for (name in sheet.letterNames) for (index in 0..5) {
            val motion = sheet.letters(name)!!
            val flight = LetterFlight(motion, scatter(1_000, index, 6))
            assertFalse(name, flight.pose(-1f, 740f, motion.extra, pose))
            assertFalse(name, flight.pose(740f + motion.extra + 400f, 740f, motion.extra, pose))
            var moved = false
            for (ms in 0..1_600 step 5) if (flight.pose(ms.toFloat(), 740f, motion.extra, pose)) {
                assertTrue("$name at $ms", listOf(pose.x, pose.y, pose.turn, pose.skew, pose.scaleX, pose.scaleY).all { it.isFinite() })
                assertTrue("$name at $ms", kotlin.math.abs(pose.x) < 2 && kotlin.math.abs(pose.y) < 2 && pose.scaleY > 0 && pose.scaleY < 1.7)
                moved = moved || pose.x != 0f || pose.y != 0f || pose.turn != 0f || pose.scaleY != 1f || pose.alpha < 1f
            }
            assertTrue(name, moved)
            val delay = motion.delay.of(scatter(1_000, index, 6))
            flight.pose(delay + (740f * motion.share + motion.extra) * 0.99999f, 740f, motion.extra, pose)
            // A stepped motion holds its last frame until the end; the others are back by then.
            if (motion.eases.none { it == null }) assertEquals(name, 0f, pose.y, 0.01f)
        }
    }

    /** The word's own glow leaves as a motion starts and is back as it ends, so it never comes on in one frame. */
    @Test fun theWordsGlowComesBackWithItsLetters() {
        for (name in sheet.letterNames) {
            val motion = sheet.letters(name)!!
            if (motion.eases.any { it == null }) continue
            val letter = scatter(1_000, 2, 6)
            val flight = LetterFlight(motion, letter)
            fun restAt(share: Float): Float {
                assertTrue(flight.pose(motion.delay.of(letter) + share * (740f * motion.share + motion.extra), 740f, motion.extra, pose))
                return pose.rest
            }
            assertEquals(name, 1f, restAt(0.0001f), 0.02f)
            assertEquals(name, 0f, restAt(motion.keys[1].at), 0.02f)
            assertEquals(name, 1f, restAt(0.9999f), 0.02f)
        }
    }

    /** A tapped word's replay is short, so even its last letter must be back before it ends. */
    @Test fun lettersAreBackWhenAReplayEnds() {
        for (name in sheet.letterNames) for (index in 0..5) {
            assertFalse(name, LetterFlight(sheet.letters(name)!!, scatter(1_000, index, 6)).pose(PREVIEW_MS.toFloat(), PREVIEW_MS.toFloat(), PREVIEW_EXTRA_MS, pose))
        }
    }

    @Test fun explodingLettersReachTheirOwnPlace() {
        val motion = sheet.letters("explode")!!
        val letter = scatter(1_000, 0, 4)
        assertTrue(LetterFlight(motion, letter).pose(letter.chance * 40 + 1_000f * 0.42f, 740f, 260f, pose))
        assertEquals(letter.x, pose.x, 0.01f)
        assertEquals(letter.y, pose.y, 0.01f)
        assertEquals(letter.spin, pose.turn, 1f)
        assertEquals(1.18f, pose.scaleX, 0.01f)
        assertEquals(0.55f, pose.alpha, 0.01f)
        assertEquals(1f, pose.glow, 0.01f)
    }

    @Test fun lettersKnowTheirPlace() {
        val letters = (0..2).map { scatter(7, it, 3) }
        assertEquals(listOf(-1f, 0f, 1f), letters.map { it.out })
        assertEquals(listOf(-1f, 0f, 1f), letters.map { it.step })
        assertEquals(listOf(1f, 0f, 1f), letters.map { it.edge })
        assertEquals(listOf(0f, 0.5f, 1f), letters.map { it.along })
        assertEquals(listOf(1f, -1f, 1f), letters.map { it.side })
        assertEquals("a word of one letter", 0f, scatter(7, 0, 1).run { out + step + edge + along }, 0f)
    }
}
