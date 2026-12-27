package com.lechixy.lyri.data.translate

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsTranslatorTest {
    private class FakeTranslator : Translator {
        val asked = ArrayList<List<String>>()
        var broken = false
        var brokenFrom: String? = null
        var slowFrom: String? = null
        override val downloading = MutableStateFlow<LanguageDownload?>(null)
        var deaf = false
        override suspend fun languageOf(text: String) = when { deaf -> throw IOException(); "\n" in text && "night" in text && text.any { it.code > 0x3000 } -> null; "night" in text || "you" in text -> "en"; "hola" in text -> "es"; "merhaba" in text -> "tr"; else -> null }
        override suspend fun translate(lines: List<String>, from: String, to: String): List<String>? {
            asked += lines
            if (from == brokenFrom) throw IOException()
            if (from == slowFrom) kotlinx.coroutines.delay(1_000)
            if (broken) throw IOException()
            return lines.map { if (it == "la la") "La la" else "$from-$to:$it" }
        }
    }

    private val language = MutableStateFlow<String?>("tr")
    private val translator = FakeTranslator()
    private val source = LyricsTranslator(language, translator)

    @Test fun onlyForeignLinesAreTranslated() = runTest {
        val seen = ArrayList<Map<String, String>>()
        backgroundScope.launch { source.of(listOf("hola", "", "la la", "merhaba", "hola", "♪")).collect { seen += it } }
        runCurrent()
        // Said twice, asked once; what stays the same needs no line of its own.
        assertEquals(listOf(listOf("hola", "la la")), translator.asked)
        assertEquals(mapOf("hola" to "es-tr:hola"), seen.last())
        language.value = "en"
        runCurrent()
        assertEquals("es-en:hola", seen.last()["hola"])
        language.value = null
        runCurrent()
        assertEquals(emptyMap<String, String>(), seen.last())
        // Known by now.
        language.value = "tr"
        runCurrent()
        assertEquals("es-tr:hola", seen.last()["hola"])
        assertEquals(2, translator.asked.size)
    }

    @Test fun lyricsInTheUsersLanguageStayAsTheyAre() = runTest {
        val seen = ArrayList<Map<String, String>>()
        backgroundScope.launch { source.of(listOf("merhaba", "hey")).collect { seen += it } }
        backgroundScope.launch { source.of(listOf("???")).collect { seen += it } }
        runCurrent()
        assertEquals(emptyList<List<String>>(), translator.asked)
        assertEquals(setOf(emptyMap<String, String>()), seen.toSet())
    }

    /** Japanese and English in one song: together they have no language, and each line is translated from its own. */
    @Test fun eachLineIsTranslatedFromItsOwnLanguage() = runTest {
        translator.slowFrom = "ja"
        val seen = ArrayList<Map<String, String>>()
        backgroundScope.launch { source.of(listOf("君のそばに", "all night", "世界中", "love you", "夜に Dance", "hola")).collect { seen += it } }
        runCurrent()
        // What is there does not wait for a language that is still on its way.
        val english = mapOf("all night" to "en-tr:all night", "love you" to "en-tr:love you", "hola" to "en-tr:hola")
        assertEquals(english, seen.last())
        testScheduler.advanceTimeBy(1_001)
        runCurrent()
        assertEquals(english + listOf("君のそばに", "世界中", "夜に Dance").associateWith { "ja-tr:$it" }, seen.last())
        language.value = "en"
        testScheduler.advanceTimeBy(1_001)
        runCurrent()
        assertEquals(setOf("君のそばに", "世界中", "夜に Dance"), seen.last().keys)
    }

    @Test fun oneLanguageMissingLeavesTheOthers() = runTest {
        translator.brokenFrom = "ja"
        val seen = ArrayList<Map<String, String>>()
        val lines = listOf("君のそばに", "all night")
        backgroundScope.launch { source.of(lines).collect { seen += it } }
        runCurrent()
        assertEquals(setOf("all night"), seen.last().keys)
        // It is tried again the next time.
        translator.brokenFrom = null
        backgroundScope.launch { source.of(lines).collect { seen += it } }
        runCurrent()
        assertEquals(lines.toSet(), seen.last().keys)
    }

    @Test fun anUnknownLanguageCostsOnlyTheTranslation() = runTest {
        translator.deaf = true
        val seen = ArrayList<Map<String, String>>()
        backgroundScope.launch { source.of(listOf("hola")).collect { seen += it } }
        runCurrent()
        assertEquals(listOf(emptyMap<String, String>()), seen)
        // It is asked anew when the user turns the translation off and on.
        translator.deaf = false
        language.value = null
        runCurrent()
        language.value = "tr"
        runCurrent()
        assertEquals(mapOf("hola" to "es-tr:hola"), seen.last())
    }

    @Test fun downloadsShowOnlyWhileTranslating() = runTest {
        val seen = ArrayList<LanguageDownload?>()
        backgroundScope.launch { source.downloading.collect { seen += it } }
        runCurrent()
        val download = LanguageDownload(setOf("ja"), waiting = false)
        translator.downloading.value = download
        runCurrent()
        language.value = null
        runCurrent()
        assertEquals(listOf(null, download, null), seen)
    }

    @Test fun aFailureCostsOnlyTheTranslation() = runTest {
        translator.broken = true
        val seen = ArrayList<Map<String, String>>()
        backgroundScope.launch { source.of(listOf("hola")).collect { seen += it } }
        runCurrent()
        assertEquals(listOf(emptyMap<String, String>()), seen)
        translator.broken = false
        backgroundScope.launch { source.of(listOf("hola")).collect { seen += it } }
        runCurrent()
        assertEquals(mapOf("hola" to "es-tr:hola"), seen.last())
    }
}
