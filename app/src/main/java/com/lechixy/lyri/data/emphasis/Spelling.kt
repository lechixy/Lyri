package com.lechixy.lyri.data.emphasis

import java.text.Normalizer
import java.util.Locale

/*
 * Port of the spelling helpers in lechixynext `src/utils/lyricEmphasis.ts`.
 * Offsets are UTF-16 indices, as in JavaScript strings, so they agree with the site's highlights.
 */

private val turkish = Locale.forLanguageTag("tr")
private val marks = Regex("\\p{M}")

/** Lower case, accents removed, dotless ı as i: the loosest comparison form. */
fun normalize(word: String): String =
    Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFKD).replace(marks, "").replace('ı', 'i')

/** Keeps consonant marks and circumflex distinctions, including aşk/ask and kar/kâr. */
fun spelling(word: String): String = Normalizer.normalize(word, Normalizer.Form.NFC).lowercase(turkish)

fun keywordSpelling(word: String): String = word.replace('ı', 'i')

internal val shortProgressiveEndings = mapOf(
    "" to "", "m" to "um", "n" to "sun", "z" to "uz", "sun" to "sun", "sunuz" to "sunuz", "lar" to "lar",
)
internal val shortProgressive = Regex("([ıiuü])yo(m|n|z|sun|sunuz|lar)?$")
internal val apostrophe = Regex("^['’ʼ‘]$")
internal val closingApostrophe = Regex("^['’ʼ‘](?![\\p{L}\\p{M}])")
internal val comma = Regex("[,،，]")
internal val vowel = Regex("[aeıioöuüâîû]")
private val repeatedLetters = Regex("(\\p{L})\\1+")
private val letters = Regex("[\\p{L}\\p{M}]+")
private val shortProgressiveEnd = Regex("[ıiuü]yo$")

/** English “-in'” with the g dropped, as in “dyin'”, “pretendin'”, “thinkin'”. */
internal val droppedG = Regex("^\\p{L}{2,}in$")

/** The word with its dropped g back (“dyin'” → “dying”), when an apostrophe follows it. */
private fun restoreDroppedG(word: String, after: String): String =
    if (droppedG.containsMatchIn(word) && closingApostrophe.containsMatchIn(after)) word + "g" else word

fun expandProgressive(word: String): String = shortProgressive.replace(word) { match ->
    val ending = match.groups[2]?.value ?: ""
    "${match.groupValues[1]}yor${shortProgressiveEndings.getValue(ending)}"
}

/** A word of a lyric line: [word] for loose matching, [spelling] as sung, [expanded] with `-iyo` written out. */
data class Token(val word: String, val spelling: String, val expanded: String, val start: Int, val end: Int)

fun wordTokens(text: String): List<Token> {
    val matches = letters.findAll(text.replace('ʼ', '’')).toList()
    val tokens = ArrayList<Token>(matches.size)
    var index = 0
    while (index < matches.size) {
        val match = matches[index]
        var original = spelling(match.value)
        val start = match.range.first
        var end = match.range.last + 1
        val next = matches.getOrNull(index + 1)
        if (next != null && next.range.first == end + 1 && apostrophe.matches(text[end].toString()) && shortProgressiveEnd.containsMatchIn(original)) {
            val ending = spelling(next.value)
            if (ending in shortProgressiveEndings) {
                original += ending
                end = next.range.last + 1
                index++
            }
        }
        val restored = restoreDroppedG(original, text.substring(end))
        val expanded = if (restored != original) restored else expandProgressive(original)
        val tokenEnd = if (expanded != original && closingApostrophe.containsMatchIn(text.substring(end))) end + 1 else end
        tokens += Token(normalize(expanded), original, expanded, start, tokenEnd)
        index++
    }
    return tokens
}

fun runSignature(word: String): String = repeatedLetters.replace(word, "$1")
