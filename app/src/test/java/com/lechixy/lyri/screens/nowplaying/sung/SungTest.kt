package com.lechixy.lyri.screens.nowplaying.sung

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SungMotionTest {
    private val held = LyricWord("love", 1_000, 3_000)

    @Test fun wordsRiseAndStayUp() {
        assertEquals(0f, wordRise(held, 500), 0f)
        assertEquals(0.75f, wordRise(held, 2_000), 1e-4f)
        assertEquals(1f, wordRise(held, 9_000), 0f)
        assertEquals("a short word still takes 1.1 s", 0.75f, wordRise(LyricWord("a", 0, 100), 550), 1e-4f)
    }

    @Test fun onlyHeldWordsSwellAndGlow() {
        assertEquals(0.1f, letterSwell(held, 0, 4, 2_500), 1e-4f)
        assertEquals(0f, letterSwell(LyricWord("a", 0, 900), 0, 1, 450), 0f)
        assertEquals(0f, letterSwell(held, 0, 4, 9_000), 1e-4f)
        assertEquals(0.33f, letterGlow(held, 2_500), 1e-3f)
        assertEquals(0f, letterGlow(LyricWord("a", 0, 600), 300), 0f)
        assertEquals(0f, letterGlow(held, 9_000), 1e-4f)
    }

    @Test fun laterLettersSwellLater() = assertTrue(letterSwell(held, 0, 4, 1_400) > letterSwell(held, 3, 4, 1_400))

    @Test fun previewRisesHoldsAndFades() {
        assertEquals(listOf(0f, 1f, 1f, 0f), listOf(0f, 0.27f, 0.63f, 1f).map(::previewLevel))
    }

    @Test fun mirageSlidesThereAndBack() {
        listOf(0f to 0f, 0.35f to 1f, 0.55f to 0.28f, 0.72f to 1f, 1f to 0f).forEach { (t, shift) -> assertEquals(shift, mirageShift(t), 1e-3f) }
    }

}

class SungModelTest {
    private val line = LyricLine("my love, baby", 0, 5_000, listOf(LyricWord("my ", 0, 300), LyricWord("love, ", 300, 2_300), LyricWord("baby", 2_300, 2_600)))
    private val cue = Cue(3, 13, "boom", 300, 2_600, automatic = true, particles = true)

    private fun SungModel.texts() = parts.map { text.substring(it.start, it.end) }

    @Test fun partsCoverTheTextInOrder() {
        val model = SungModel(line, listOf(cue), listOf(3..6, 9..12))
        assertEquals("my love, baby", model.texts().joinToString(""))
        assertEquals(listOf(-1, 0), model.parts.map { it.cue }.distinct())
        assertEquals(listOf("love", "baby"), model.effects.map { model.text.substring(it.start, it.end) })
        assertEquals(setOf(-1, 0, 1), model.parts.map { it.effect }.toSet())
    }

    /** A held word is drawn letter by letter, its trailing space apart. */
    @Test fun heldWordsAreSplitIntoLetters() {
        val love = SungModel(line).parts.single { it.letters != null }
        assertEquals(5, love.letters!!.size)
        assertNull(love.letters.first().scatter)
    }

    /** Scripts whose letters join up move as one piece. */
    @Test fun arabicStaysWhole() {
        val model = SungModel(LyricLine("حبيبي", 0, 3_000, listOf(LyricWord("حبيبي", 0, 3_000))))
        assertEquals(1, model.parts.single().letters!!.size)
    }

    @Test fun wordsWithMovingLettersAlwaysHaveShards() {
        val styles = mapOf("boom" to ThemeStyle(listOf("#ff0000"), emptyList(), direction = 1, letters = "explode"))
        val plain = SungModel(LyricLine("my love, baby", 0, 5_000), listOf(cue), listOf(3..6), styles)
        assertFalse(plain.timed)
        assertNotNull(plain.parts.single { it.effect == 0 }.letters!!.first().scatter)
        val timed = SungModel(line, listOf(cue), listOf(3..6, 9..12), styles)
        assertTrue(timed.parts.filter { it.effect == 1 }.all { it.letters != null })
    }

    /** Words that do not spell the line are not matched against highlights found in it. */
    @Test fun mismatchedWordsFallBackToTheLine() {
        val odd = line.copy(text = "My love, baby!")
        assertFalse(SungModel(odd, listOf(cue)).timed)
        assertEquals("My love, baby!", SungModel(odd, listOf(cue)).text)
        assertTrue(SungModel(odd).timed)
    }
}
