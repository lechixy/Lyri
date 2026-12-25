package com.lechixy.lyri.screens.library

import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.emphasis.normalize
import com.lechixy.lyri.data.emphasis.resource
import com.lechixy.lyri.data.library.BuiltinWord
import com.lechixy.lyri.data.library.Customization
import com.lechixy.lyri.data.library.ThemeChange
import com.lechixy.lyri.data.library.UserKeyword
import com.lechixy.lyri.data.library.UserTheme
import com.lechixy.lyri.data.library.WordKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryIndexTest {
    private val index = LibraryIndex(ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!)
    private val style = ThemeStyle(listOf("#ffffff", "#ff0000"), listOf("*", "+"), 1)

    @Test fun showsWhatTheUserChanged() {
        val off = BuiltinWord("love", WordKind.Phrase, "seviyorum")
        val themes = index.themes(
            Customization(
                listOf(UserTheme("user-1", "Benim", style)), mapOf("kiss" to ThemeChange(disabled = true)),
                listOf(UserKeyword("love", "Çiçeğim"), UserKeyword("user-1", "deniz")), setOf(off),
            ),
        ).associateBy { it.id }
        assertEquals("user-1", themes.keys.first())
        assertTrue(themes.getValue("user-1").own)
        assertEquals("deniz", themes.getValue("user-1").sample(true))
        val love = themes.getValue("love")
        assertTrue(love.changed && love.enabled)
        assertEquals(love.words.size, love.wordCount) // one word off, one added
        assertTrue(love.matches(normalize("ciceg")))
        assertFalse(themes.getValue("kiss").enabled)
        assertFalse(themes.getValue("fire").changed)
    }

    /** Only the words in use count, and a theme found by its name alone has none that match. */
    @Test fun countsTheWordsThatMatch() {
        val off = BuiltinWord("love", WordKind.Phrase, "loving")
        val themes = index.themes(Customization(keywords = listOf(UserKeyword("love", "Lovely")), disabledWords = setOf(off))).associateBy { it.id }
        val love = themes.getValue("love")
        val all = index.themes(Customization()).first { it.id == "love" }
        val expected = all.words.count { "lov" in normalize(it.text) }
        assertTrue(expected > 3)
        assertEquals(expected, all.matchingWords("lov"))
        assertEquals("one off, one added", expected, love.matchingWords("lov"))
        assertEquals(0, love.matchingWords("lovingg"))
        assertEquals(love.wordCount, love.matchingWords(""))
        val here = themes.getValue("comeHere")
        assertTrue(here.matches("come here"))
        assertEquals(here.words.count { "come here" in normalize(it.text) }, here.matchingWords("come here"))
    }

    /** What the user missed in English, each beside its Turkish word. */
    @Test fun knowsBothLanguages() {
        val emphasis = com.lechixy.lyri.data.emphasis.LyricEmphasis(ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!)
        fun theme(word: String) = emphasis.plain(word).firstOrNull { it.start == 0 && it.end == word.length }?.theme
        val pairs = listOf(
            "swimming" to "yüzüyorum", "swim" to "yüzmek", "ignore" to "görmezden gel", "ignoring" to "umursamıyorsun", "pop" to "patla", "popping" to "patladı",
            "luckily" to "neyse ki", "pedal" to "pedal çevir", "pedaling" to "bisiklet", "tide" to "gelgit", "again" to "yine", "once again" to "tekrar",
            "pull" to "çek", "pulling" to "çekiyorsun", "pullin'" to "çekti",
        )
        for ((english, turkish) in pairs) {
            assertTrue(english, theme(english) != null)
            assertEquals("$english / $turkish", theme(turkish), theme(english))
        }
        for (word in "burning hurting holding hitting knowing going breaking resting trusting healing hugging whispering".split(" ")) assertTrue(word, theme(word) != null)
    }

    @Test fun namesAndSamplesRead() {
        val here = index.themes(Customization()).first { it.id == "comeHere" }
        assertEquals("Come here", here.name)
        assertEquals("gel" to "come to me", here.sample(true) to here.sample(false))
    }

    @Test fun previewSingsEveryWord() {
        val row = previewRow("come to me", "comeHere", true)
        assertEquals("come to me", row.line.words!!.joinToString("") { it.text })
        assertEquals(listOf(0..3, 5..6, 8..9), row.lead!!.effects)
        assertEquals(row.cues.single().endMs, row.line.words!!.last().endMs)
    }
}
