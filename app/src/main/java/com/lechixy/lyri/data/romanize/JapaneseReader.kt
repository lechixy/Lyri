package com.lechixy.lyri.data.romanize

import com.atilika.kuromoji.ipadic.Token
import com.atilika.kuromoji.ipadic.Tokenizer
import java.lang.ref.SoftReference

/** Reads Japanese with a dictionary, as kanji do not say how they sound. The dictionary is large, so it goes when memory is short. */
internal class JapaneseReader {
    private var loaded = SoftReference<Tokenizer>(null)

    private fun tokenizer(): Tokenizer = loaded.get() ?: Tokenizer().also { loaded = SoftReference(it) }

    fun words(line: String): List<JapaneseWord> {
        val tokens = tokenizer().tokenize(line)
        val words = ArrayList<JapaneseWord>(tokens.size)
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            val attached = index > 0 && attached(tokens[index - 1], token)
            // The dictionary counts people as "ichinin" and "ninin", which nobody says.
            val people = PEOPLE[token.surface].takeIf { tokens.getOrNull(index + 1)?.surface == "人" && tokens.getOrNull(index - 1)?.partOfSpeechLevel2 != "数" }
            words += if (people != null) JapaneseWord(token.surface + "人", people, attached) else JapaneseWord(token.surface, reading(token), attached)
            index += if (people != null) 2 else 1
        }
        return words
    }

    /** The kana of a word. An unknown one has none and stays as it is written. */
    private fun reading(token: Token): String {
        val kana = token.reading.takeIf { it != "*" } ?: return token.surface
        val spoken = token.pronunciation
        if (spoken.length != kana.length) return kana
        // は and へ are written for the "wa" and "e" that are said; other differences are only long vowels.
        return String(CharArray(kana.length) { index ->
            when {
                kana[index] == 'ハ' && spoken[index] == 'ワ' -> 'ワ'
                kana[index] == 'ヘ' && spoken[index] == 'エ' -> 'エ'
                else -> kana[index]
            }
        })
    }

    /** Endings are part of their verb or adjective ("tabete-imasu" is one word to a reader), while particles stand alone. */
    private fun attached(before: Token, token: Token): Boolean {
        val kind = token.partOfSpeechLevel1
        val detail = token.partOfSpeechLevel2
        val inflected = before.partOfSpeechLevel1 in INFLECTED
        return when {
            kind == "助動詞" -> inflected
            detail == "接尾" -> true
            kind == "助詞" && detail == "接続助詞" -> inflected && token.surface in JOINING
            kind == "動詞" && detail == "非自立" -> before.surface in JOINING
            before.partOfSpeechLevel1 == "接頭詞" -> true
            else -> false
        }
    }

    private companion object {
        val PEOPLE = mapOf("一" to "ヒトリ", "二" to "フタリ")
        val INFLECTED = setOf("動詞", "形容詞", "助動詞")
        val JOINING = setOf("て", "で", "ちゃ", "じゃ", "ば")
    }
}
