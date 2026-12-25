package com.lechixy.lyri.data.library

import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.emphasis.prepare
import com.lechixy.lyri.data.emphasis.resource
import com.lechixy.lyri.data.lyrics.LyricLine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeLibraryDao : LibraryDao {
    private val rows = MutableStateFlow(emptyList<LibraryEntry>())
    override fun all(): Flow<List<LibraryEntry>> = rows
    override suspend fun put(entries: List<LibraryEntry>) = rows.update { old -> old.filter { row -> entries.none { it.kind == row.kind && it.id == row.id } } + entries }
    override suspend fun delete(kind: String, id: String) = rows.update { old -> old.filterNot { it.kind == kind && it.id == id } }
    override suspend fun clear() = rows.update { emptyList() }
}

class LibraryTest {
    private val catalog = ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!
    private val json = Json { ignoreUnknownKeys = true }
    private val style = ThemeStyle(listOf("#ffffff", "#ff0000"), listOf("*", "+"), 1)

    private fun found(text: String, custom: Customization) =
        LyricEmphasis(catalog, custom).plain(text).map { text.substring(it.start, it.end) to it.theme }

    @Test fun nothingChangedKeepsTheCatalog() = assertSame(catalog, catalog.customized(Customization()))

    @Test fun ownWordsWinOverBuiltInOnes() {
        val custom = Customization(themes = listOf(UserTheme("user-1", "Mine", style)), keywords = listOf(UserKeyword("user-1", "Aşk"), UserKeyword("fire", "Çelişki dolu")))
        assertEquals(listOf("ASK" to "user-1"), found("ASK", custom))
        assertEquals(listOf("celiski DOLU" to "fire"), found("bir celiski DOLU", custom))
        assertEquals(style, LyricEmphasis(catalog, custom).style("user-1"))
        // Whole words only, without Turkish endings.
        assertEquals(emptyList<Any>(), found("çelişkiler dolu", custom))
    }

    @Test fun ownWordsLightUpEverywhere() {
        val lit = LyricEmphasis(catalog, Customization(keywords = listOf(UserKeyword("person", "lala")))).prepare(LyricLine("lala lay", 0, 2_000))
        assertEquals(listOf("lala".length to true), lit.map { it.end to it.automatic })
    }

    @Test fun aWordSwitchedOffIsNotFoundThroughItsStem() {
        assertEquals(listOf("seviyorum" to "love"), found("seviyorum", Customization()))
        val off = Customization(disabledWords = setOf(BuiltinWord("love", WordKind.Phrase, "seviyorum")))
        assertEquals(emptyList<Any>(), found("seviyorum", off))
        assertEquals(listOf("love" to "love"), found("love", off))
    }

    @Test fun aThemeSwitchedOffFindsNothing() {
        val off = Customization(changes = mapOf("love" to ThemeChange(disabled = true), "message" to ThemeChange(disabled = true)))
        assertTrue(found("love seviyorum mesaj attı", off).none { it.second == "love" || it.second == "message" })
    }

    @Test fun looksAreReplaced() {
        val changed = catalog.customized(Customization(changes = mapOf("love" to ThemeChange(style, particles = false))))
        assertEquals(style, changed.theme("love")!!.style)
        assertEquals(false, changed.theme("love")!!.particles)
        assertEquals(catalog.theme("kiss"), changed.theme("kiss"))
    }

    @Test fun everyBuiltInWordCanBeSwitchedOff() {
        for (theme in catalog.themes) {
            val words = catalog.builtinWords(theme)
            assertTrue(theme.id, words.isNotEmpty())
            val left = catalog.customized(Customization(disabledWords = words.toSet()))
            assertEquals(theme.id, emptyList<Any>(), left.builtinWords(left.theme(theme.id)!!))
        }
    }

    @Test fun changesAreKeptAndForgotten() = runTest {
        val library = LibraryRepository(FakeLibraryDao(), json)
        val word = BuiltinWord("love", WordKind.Verb, "sev")
        library.addKeyword("love", " Kalp ")
        library.addKeyword("fire", "kalp")
        library.addKeyword("fire", "123")
        library.setWord(word, false)
        library.setChange("love", ThemeChange(disabled = true))
        assertEquals(Customization(changes = mapOf("love" to ThemeChange(disabled = true)), keywords = listOf(UserKeyword("fire", "kalp")), disabledWords = setOf(word)), library.customization.first())
        library.setChange("love", ThemeChange())
        library.setWord(word, true)
        library.reset("fire")
        assertEquals(Customization(), library.customization.first())
    }

    @Test fun backupsMergeAndDropWhatIsBroken() = runTest {
        val from = LibraryRepository(FakeLibraryDao(), json)
        from.saveTheme(UserTheme("user-1", "Mine", style))
        from.addKeyword("user-1", "deniz")
        from.setChange("love", ThemeChange(style.copy(colors = listOf("red", "#ff0000"))))
        val to = LibraryRepository(FakeLibraryDao(), json)
        to.addKeyword("love", "gece")
        to.import(from.export())
        assertEquals(
            Customization(themes = listOf(UserTheme("user-1", "Mine", style)), keywords = listOf(UserKeyword("love", "gece"), UserKeyword("user-1", "deniz"))),
            to.customization.first(),
        )
        assertTrue(runCatching { to.import("""{"version":2}""") }.exceptionOrNull() is NewerBackupException)
        assertTrue(runCatching { to.import("[]") }.isFailure)
    }
}
