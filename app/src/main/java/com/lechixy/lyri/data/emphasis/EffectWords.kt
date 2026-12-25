package com.lechixy.lyri.data.emphasis

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord

/*
 * Ports of `sliceWords`, the pieces of `prepareLyricEmphasis` and `splitLyricEffectWords` in lechixynext
 * `src/utils/lyricEmphasis.ts`. Offsets are UTF-16 indices.
 */

/** The parts of [words] inside [start] until [end] of their joined text, with cut words timed by their letters. */
fun sliceWords(words: List<LyricWord>, start: Int, end: Int): List<LyricWord> {
    val result = ArrayList<LyricWord>()
    var offset = 0
    for (word in words) {
        val from = maxOf(0, start - offset)
        val to = minOf(word.text.length, end - offset)
        if (offset < end && offset + word.text.length > start) {
            result += if (from == 0 && to == word.text.length) word else LyricWord(
                word.text.substring(from, to),
                if (from == 0) word.startMs else Math.round(divideWordTime(word, from)),
                if (to == word.text.length) word.endMs else Math.round(divideWordTime(word, to)),
            )
        }
        offset += word.text.length
    }
    return result
}

/** A run of a line: plain text, or the words of the highlight [cue] (an index into the line's cues). */
data class LyricPiece(val start: Int, val text: String, val words: List<LyricWord>?, val cue: Int?)

/** Cuts [line] at the edges of its [cues]. */
fun lyricPieces(line: LyricLine, cues: List<Cue>): List<LyricPiece> {
    if (cues.isEmpty()) return listOf(LyricPiece(0, line.text, line.words, null))
    val timed = line.words?.takeIf { words -> words.joinToString("") { it.text } == line.text }
    val pieces = ArrayList<LyricPiece>()
    fun add(start: Int, end: Int, cue: Int?) {
        if (start < end) pieces += LyricPiece(start, line.text.substring(start, end), timed?.let { sliceWords(it, start, end) }, cue)
    }
    var cursor = 0
    cues.forEachIndexed { index, cue ->
        add(cursor, cue.start, null)
        add(cue.start, cue.end, index)
        cursor = cue.end
    }
    add(cursor, line.text.length, null)
    return pieces
}

private val effectWord = Regex("[\\p{L}\\p{M}]+(?:['’‘‐‑-][\\p{L}\\p{M}]+)*")

/** The words of the highlighted [text] that replay its effect when tapped, as UTF-16 ranges. */
fun LyricEmphasis.effectWords(text: String): List<IntRange> = effectWord.findAll(text.replace('ʼ', '’')).map { match ->
    val end = match.range.last + 1
    val original = spelling(match.value)
    val apostrophe = closingApostrophe.containsMatchIn(text.substring(end)) &&
        (shortProgressive.containsMatchIn(original) || droppedG.containsMatchIn(original) || endsWithApostrophe(original))
    match.range.first until if (apostrophe) end + 1 else end
}.toList()
