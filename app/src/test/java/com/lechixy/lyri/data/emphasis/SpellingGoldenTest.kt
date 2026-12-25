package com.lechixy.lyri.data.emphasis

import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class SpellingGoldenTest {
    @Test fun normalizeMatchesGolden() {
        val mismatches = Mismatches("normalize/spelling/keywordSpelling")
        Golden.section("normalize").forEach { row ->
            val word = row[0].str()
            mismatches.check(word, listOf(row[1].str(), row[2].str(), row[3].str()), listOf(normalize(word), spelling(word), keywordSpelling(word)))
        }
        mismatches.assertNone()
    }

    @Test fun tokensMatchGolden() {
        val mismatches = Mismatches("wordTokens")
        Golden.section("tokens").forEach { row ->
            val text = row[0].str()
            val expected = row[1].jsonArray.map { t ->
                val f = t.jsonArray
                Token(f[0].str(), f[1].str(), f[2].str(), f[3].jsonPrimitive.int, f[4].jsonPrimitive.int)
            }
            mismatches.check(text, expected, wordTokens(text))
        }
        mismatches.assertNone()
    }
}
