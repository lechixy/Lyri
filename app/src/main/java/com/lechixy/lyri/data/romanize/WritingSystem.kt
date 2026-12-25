package com.lechixy.lyri.data.romanize

import java.lang.Character.UnicodeScript
import java.text.Normalizer

/** The scripts that lyrics can show a romanization for. The names are stored: do not rename them. */
enum class WritingSystem {
    Japanese, Chinese, Korean, Cyrillic, Greek, Arabic, Other;

    companion object {
        fun of(names: String): Set<WritingSystem> = names.split(',').mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } }.toSet()
    }
}

/** Letters of the Latin script and those shared by all, such as the long mark of kana, are read as they are. */
internal fun isForeignLetter(codePoint: Int): Boolean = Character.isLetter(codePoint) &&
    UnicodeScript.of(codePoint).let { it != UnicodeScript.LATIN && it != UnicodeScript.COMMON && it != UnicodeScript.INHERITED }

/** The usual letters for their look-alikes: radicals for kanji, half-width kana, full-width Latin. */
internal fun plainLetters(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC)

internal fun hasForeignLetters(text: String): Boolean = text.codePoints().anyMatch(::isForeignLetter)

/**
 * The script of a whole song, null for one in Latin letters. Any kana makes it Japanese, so that its lines of kanji alone
 * are not taken for Chinese; otherwise most of its letters decide.
 */
internal fun writingSystemOf(texts: Iterable<String>): WritingSystem? {
    val counts = IntArray(WritingSystem.entries.size)
    for (text in texts) for (letter in plainLetters(text).codePoints()) {
        if (!isForeignLetter(letter)) continue
        val system = when (UnicodeScript.of(letter)) {
            UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA -> return WritingSystem.Japanese
            UnicodeScript.HAN -> WritingSystem.Chinese
            UnicodeScript.HANGUL -> WritingSystem.Korean
            UnicodeScript.CYRILLIC -> WritingSystem.Cyrillic
            UnicodeScript.GREEK -> WritingSystem.Greek
            UnicodeScript.ARABIC -> WritingSystem.Arabic
            else -> WritingSystem.Other
        }
        counts[system.ordinal]++
    }
    return WritingSystem.entries.maxBy { counts[it.ordinal] }.takeIf { counts[it.ordinal] > 0 }
}
