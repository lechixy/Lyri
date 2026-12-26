package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.VocalLayer
import com.lechixy.lyri.screens.nowplaying.motion.ownSheet
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardDesignTest {
    private fun cue(start: Int, end: Int, theme: String, particles: Boolean = true) = Cue(start, end, theme, 0, 0, automatic = true, particles)
    private val voice = CardVoice(VocalLayer(LyricLine("Kalbim ateş gibi, bur'da yanar", 0, 1_000), listOf(cue(0, 6, "love"), cue(7, 11, "fire", particles = false))), backing = false, 0)

    @Test fun everyWordCanBeChosen() {
        assertEquals(listOf("Kalbim", "ateş", "gibi", "bur'da", "yanar"), voice.words.map { it.text })
        assertEquals(listOf(true, true, false, false, false), voice.words.map { it.themed })
    }

    @Test fun aWordFollowsTheCardUntilItHasALookOfItsOwn() {
        val (love, fire, plain) = voice.words
        val design = CardDesign()
        assertEquals(WordLook.Effect, design.of(love).look)
        assertEquals("a theme of colours only", WordLook.Color, design.of(fire).look)
        assertEquals(WordLook.Plain, design.of(plain).look)
        assertEquals(WordLook.Color, design.copy(look = WordLook.Color).of(love).look)
        val own = design.copy(look = WordLook.Plain, words = mapOf(love.id to WordStyle(WordLook.Effect, 0.3f), plain.id to WordStyle(WordLook.Color)))
        assertEquals(WordStyle(WordLook.Effect, 0.3f), own.of(love))
        assertEquals(setOf(plain.id), litWords(listOf(voice), own))
    }

    /** At the moment a word stands still by itself, its letters can be read and its symbols are there to see. */
    @Test fun theBestMomentShowsWordAndSymbols() {
        val sheet = ownSheet()
        val themes = ThemeCatalog.parseOrNull(File("src/main/assets/lyric-themes.json").readText())!!.themes.filter { it.particles }
        assertTrue(themes.size > 20)
        for (theme in themes) {
            val at = bestMoment(sheet, theme.style, "seviyorum")
            assertTrue("${theme.id}: $at", at in 0.1f..0.95f)
            val motion = sheet.motion(theme.style.motion)
            val seen = listOfNotNull(motion.before, motion.after).maxOf { shape -> shape.animation?.let { it.opacityAt(it.progress(at * CARD_BURST_MS, CARD_BURST_MS), shape.opacity) } ?: shape.opacity }
            assertTrue("${theme.id} shows $seen of its symbols at $at", seen > 0.25f)
        }
    }
}
