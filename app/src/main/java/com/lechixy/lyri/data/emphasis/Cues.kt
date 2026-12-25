package com.lechixy.lyri.data.emphasis

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord
import kotlin.math.max
import kotlin.math.min

/**
 * A highlight with its time on the line, as the site's `Cue`: it lights up from [startMs] to [endMs]. [automatic] cues
 * light up by themselves while playing; "person" words only when sung as "me". [particles] is false for colour-only themes.
 */
data class Cue(
    val start: Int,
    val end: Int,
    val theme: String,
    val startMs: Long,
    val endMs: Long,
    val automatic: Boolean,
    val particles: Boolean,
)

private class PositionedWord(val word: LyricWord, val start: Int, val end: Int)

/** Time inside [word] at UTF-16 [offset], spread over its letters (`divideWordTime`). */
internal fun divideWordTime(word: LyricWord, offset: Int): Double {
    val tokens = wordTokens(word.text)
    val start = tokens.firstOrNull()?.start ?: 0
    val length = max(1, (tokens.lastOrNull()?.end ?: word.text.length) - start)
    val fraction = ((offset - start).toDouble() / length).coerceIn(0.0, 1.0)
    val duration = if (word.endMs == Long.MAX_VALUE) 500.0 else (word.endMs - word.startMs).toDouble()
    return word.startMs + duration * fraction
}

/** Sung syllables with no meaning: "la", "lay", "layla", "lalayla", "na na", "da dai". */
private val vocable = Regex("^(?:[lnd]+a+y*|d+a+i+)+$", RegexOption.IGNORE_CASE)
private val letterRuns = Regex("\\p{L}+")

/** A line of only vocables ("Lalayla layla lay la lala") gets no themes: its "lay" is not the word "lay". */
private fun isVocableLine(text: String): Boolean {
    val words = letterRuns.findAll(text.lowercase(java.util.Locale.ROOT)).map { it.value }.toList()
    return words.isNotEmpty() && words.all { vocable.containsMatchIn(it) }
}

/** Port of `prepareLyricEmphasis`: the line's highlights with start and end times. Lines without an end use [Long.MAX_VALUE]. */
fun LyricEmphasis.prepare(line: LyricLine): List<Cue> {
    // Words the user added count there too.
    val (highlights, count) = matches(line.text, ownOnly = isVocableLine(line.text))
    if (highlights.isEmpty()) return emptyList()
    val timedWords = line.words?.takeIf { words -> words.joinToString("") { it.text } == line.text }
    var offset = 0
    val words = timedWords?.map { word -> PositionedWord(word, offset, offset + word.text.length).also { offset += word.text.length } }
    val duration = if (line.endMs == Long.MAX_VALUE) max(1600.0, count * 500.0) else (line.endMs - line.startMs).toDouble()
    val ending = highlights.last()
    val hold = if (words == null && count > 1 && ending.last == count - 1 && ending.theme != "person" && ending.stretch > 0) {
        min(1.0, 0.32 + ending.stretch * 0.16)
    } else 0.0
    fun fallbackTime(position: Int) = line.startMs + duration * (position + if (position == count) hold else 0.0) / (count + hold)

    return highlights.map { highlight ->
        val overlaps = words?.filter { it.start < highlight.end && it.end > highlight.start }
        val firstWord = overlaps?.firstOrNull()
        val lastWord = overlaps?.lastOrNull()
        val sung = line.text.substring(highlight.start, highlight.end)
        Cue(
            start = highlight.start,
            end = highlight.end,
            theme = highlight.theme,
            startMs = Math.round(firstWord?.let { divideWordTime(it.word, highlight.start - it.start) } ?: fallbackTime(highlight.first)),
            endMs = Math.round(lastWord?.let { divideWordTime(it.word, highlight.end - it.start) } ?: fallbackTime(highlight.last + 1)),
            automatic = highlight.own || highlight.theme != "person" || runSignature(spelling(sung)) == "me",
            particles = highlight.theme !in colorOnlyThemes,
        )
    }
}

/**
 * The cue lit at [positionMs], as the site picks it each frame: the first automatic cue under way, and only while
 * time remains before its end, the row's end and the next line.
 */
fun activeCue(cues: List<Cue>, positionMs: Long, rowEndMs: Long, nextStartMs: Long?): Cue? {
    val cue = cues.firstOrNull { it.automatic && it.startMs <= positionMs && positionMs < it.endMs } ?: return null
    val remaining = minOf(cue.endMs, rowEndMs, nextStartMs ?: Long.MAX_VALUE) - positionMs
    return cue.takeIf { remaining > 0 }
}
