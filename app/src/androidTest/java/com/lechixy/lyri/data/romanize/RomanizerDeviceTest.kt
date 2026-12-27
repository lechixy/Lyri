package com.lechixy.lyri.data.romanize

import android.icu.text.Transliterator
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lechixy.lyri.data.lyrics.TtmlParser
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The parts that lean on Android's own ICU and XML reader. */
@RunWith(AndroidJUnit4::class)
class RomanizerDeviceTest {
    private val reader = JapaneseReader()
    private val transforms = HashMap<String, Transliterator>()
    private val romanizer = Romanizer({ id, text -> transforms.getOrPut(id) { Transliterator.getInstance(id) }.transliterate(text) }, reader::words)

    @Test fun everyScriptReadsInLatinLetters() {
        val lines = listOf(
            Triple("你好，世界", WritingSystem.Chinese, "nǐ hǎo, shì jiè"),
            Triple("我爱你baby", WritingSystem.Chinese, "wǒ ài nǐ baby"),
            Triple("안녕하세요", WritingSystem.Korean, "annyeonghaseyo"),
            Triple("Привет, мир!", WritingSystem.Cyrillic, "Privet, mir!"),
            Triple("Γειά σου", WritingSystem.Greek, "Geia sou"),
            Triple("مَرْحَبًا", WritingSystem.Arabic, "marhaban"),
            Triple("こんにちは、世界！", WritingSystem.Japanese, "konnichiwa, sekai!"),
            Triple("君のそばにいるよ", WritingSystem.Japanese, "kimi no soba ni iru yo"),
        )
        assertEquals(lines.map { it.third }, lines.map { (text, system, _) -> romanizer.line(text, system)?.text })
        for (text in listOf("حبيبي", "שָׁלוֹם", "สวัสดี", "नमस्ते")) {
            val latin = romanizer.line(text, writingSystemOf(listOf(text))!!)!!.text
            android.util.Log.i("Romanizer", "$text $latin")
            assertEquals(latin, latin.filter { it.code < 128 })
        }
    }

    @Test fun sheetsReadOnAndroid() {
        val sheet = TtmlParser.parse(
            """<?xml version="1.0"?><tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><head><metadata><ttm:agent type="person" xml:id="v1"/><ttm:agent type="person" xml:id="v2"/></metadata></head>
            <body><p begin="1" end="2" ttm:agent="v1"><span begin="1" end="1.5">a</span> <span begin="1.5" end="2">b</span></p><p begin="2" end="3" ttm:agent="v2">c</p></body></tt>""", 0,
        )!!
        assertEquals(listOf("a b", "c"), sheet.lines.map { it.text })
        assertEquals(listOf(false, true), sheet.lines.map { it.second })
    }
}
