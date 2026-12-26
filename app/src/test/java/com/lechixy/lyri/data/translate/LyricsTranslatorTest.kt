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
        override suspend fun languageOf(text: String) = when { "hola" in text -> "es"; "merhaba" in text -> "tr"; else -> null }
        override suspend fun translate(lines: List<String>, from: String, to: String): List<String>? {
            asked += lines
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
