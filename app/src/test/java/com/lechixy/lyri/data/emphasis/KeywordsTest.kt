package com.lechixy.lyri.data.emphasis

import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Test

class KeywordsTest {
    private val catalog = ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!

    @Test fun verbFormsMatchGolden() {
        val mismatches = Mismatches("verbForms")
        Golden.section("verbForms").forEach { row ->
            val root = row[0].str()
            val forms = verbForms(root)
            mismatches.check(root, row[1].jsonArray.map { it.str() } to row[2].jsonArray.map { it.str() }, forms.forms.toList() to forms.nominals.toList())
        }
        mismatches.assertNone()
    }

    @Test fun harmonyMatchesGolden() {
        val mismatches = Mismatches("harmony")
        Golden.section("harmony").forEach { row ->
            val stem = row[0].str()
            mismatches.check(stem, Harmony(row[1].str(), row[2].str()), harmony(stem))
        }
        mismatches.assertNone()
    }

    @Test fun colorOnlyThemesFromParticles() {
        val index = KeywordIndex(catalog)
        assertEquals(catalog.themes.filter { !it.particles }.map { it.id }.toSet(), index.colorOnlyThemes)
        assertEquals("love", index.keywords["i love you"]?.theme)
        assertEquals("love", index.verbKeywords["seviyorum"])
    }
}
