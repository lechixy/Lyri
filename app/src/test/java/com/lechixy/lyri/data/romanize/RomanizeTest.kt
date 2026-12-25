package com.lechixy.lyri.data.romanize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanizeTest {
    private val reader = JapaneseReader()
    private fun romaji(line: String) = Romaji.of(reader.words(line)).trim()

    @Test fun theWholeSongDecidesItsScript() {
        assertEquals(WritingSystem.Japanese, writingSystemOf(listOf("世界中世界中", "君のそば")))
        assertEquals(WritingSystem.Chinese, writingSystemOf(listOf("你好 baby baby baby")))
        assertEquals(WritingSystem.Korean, writingSystemOf(listOf("안녕하세요")))
        assertEquals(WritingSystem.Cyrillic, writingSystemOf(listOf("Привет")))
        assertEquals(WritingSystem.Greek, writingSystemOf(listOf("Γειά")))
        assertEquals(WritingSystem.Arabic, writingSystemOf(listOf("مرحبا")))
        assertEquals(WritingSystem.Other, writingSystemOf(listOf("שלום")))
        assertNull(writingSystemOf(listOf("Işığın gölgesi, déjà vu", "1 2 3 ♪")))
    }

    @Test fun kanaReadAsHepburn() {
        for ((kana, sound) in listOf(
            "しゃしん" to "shashin", "ちょっと" to "chotto", "マッチ" to "matchi", "こんや" to "kon'ya", "コーヒー" to "koohii", "ファイト" to "faito",
            "パーティー" to "paatii", "じゅう" to "juu", "ヴァイオリン" to "vaiorin", "きっ" to "ki", "ん" to "n",
        )) assertEquals(sound, Romaji.ofKana(kana))
    }

    @Test fun japaneseLinesRead() {
        assertEquals("konnichiwa sekai", romaji("こんにちは世界"))
        assertEquals("kimi no soba ni iru yo", romaji("君のそばにいるよ"))
        assertEquals("watashi wa gakkou e iku", romaji("私は学校へ行く"))
        assertEquals("hitori de futari de", romaji("一人で二人で"))
        assertEquals("juunin", romaji("十人").replace(" ", ""))
        assertEquals("te o tsunaide", romaji("手をつないで"))
        assertTrue(romaji("夜に咲いた花").startsWith("yoru ni saita"))
    }

    /** Some sheets hold the radicals that look the same as the kanji: U+2F47 for 日. */
    @Test fun lookAlikesOfKanjiRead() {
        val romanizer = Romanizer({ _, text -> text }, reader::words)
        assertEquals("futari dake no sora", romanizer.line("\u2F06\u2F08だけの空", WritingSystem.Japanese))
        assertEquals(WritingSystem.Chinese, writingSystemOf(listOf("\u2F47")))
    }

    @Test fun cyrillicReadsByItsSounds() {
        assertEquals("Privet, mir!", Cyrillic.latin("Привет, мир!"))
        assertEquals("Lyublyu tebya, YULYA", Cyrillic.latin("Люблю тебя, ЮЛЯ"))
        assertEquals("borshch", Cyrillic.latin("борщ"))
    }

    @Test fun latinLinesOfASongNeedNone() {
        assertFalse(hasForeignLetters("Şarkı söyle, oh-oh 123 ー"))
        val romanizer = Romanizer({ _, text -> text }, reader::words)
        assertNull(romanizer.line("I love you", WritingSystem.Japanese))
        assertEquals("Privet", romanizer.line("Привет", WritingSystem.Cyrillic))
    }
}
