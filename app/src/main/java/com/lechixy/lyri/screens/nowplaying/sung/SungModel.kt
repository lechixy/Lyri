package com.lechixy.lyri.screens.nowplaying.sung

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.emphasis.lyricPieces
import com.lechixy.lyri.data.emphasis.sliceWords
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.lyrics.WordAccents
import com.lechixy.lyri.data.lyrics.wordAccents
import com.lechixy.lyri.screens.nowplaying.motion.LetterFlight
import com.lechixy.lyri.screens.nowplaying.motion.LetterMotion
import com.lechixy.lyri.screens.nowplaying.motion.Scatter
import com.lechixy.lyri.screens.nowplaying.motion.scatter
import com.lechixy.lyri.screens.nowplaying.motion.shardSeed
import java.text.BreakIterator

/** A letter drawn on its own: [start] until [end] of the text, and its [scatter] if its theme moves letters. */
class LetterPart(val start: Int, val end: Int, val index: Int, val count: Int, val scatter: Scatter?) {
    private var flight: LetterFlight? = null

    /** How this letter goes through [motion]; null when it does not move by itself. */
    fun flight(motion: LetterMotion): LetterFlight? {
        val scatter = scatter ?: return null
        return flight?.takeIf { it.motion === motion } ?: LetterFlight(motion, scatter).also { flight = it }
    }
}

/**
 * A run of a line drawn as one: a word ([word] set) or untimed text. [cue] and [effect] are the highlight and the tappable
 * word it belongs to, or -1. [letters] is set when it is drawn letter by letter.
 */
class SungPart(val start: Int, val end: Int, val word: LyricWord?, val cue: Int, val effect: Int, val letters: List<LetterPart>?)

/** A tappable word of the highlight [cue]. */
class EffectRange(val start: Int, val end: Int, val cue: Int)

/** A line of lyrics cut into the parts it is drawn from, as the site's `renderLyricWords` does. */
class SungModel(
    line: LyricLine,
    val cues: List<Cue> = emptyList(),
    effects: List<IntRange> = emptyList(),
    val styles: Map<String, ThemeStyle> = emptyMap(),
    accents: WordAccents = wordAccents(line.words.orEmpty()),
) {
    val text: String
    val timed: Boolean
    val parts: List<SungPart>
    val effects: List<EffectRange> = effects.mapNotNull { range ->
        cues.indices.firstOrNull { range.first >= cues[it].start && range.last < cues[it].end }?.let { EffectRange(range.first, range.last + 1, it) }
    }

    init {
        val joined = line.words?.joinToString("") { it.text }
        // Words that do not add up to the line's text are shown as they are, unless highlights were found in the text.
        val words = line.words?.takeIf { joined == line.text || cues.isEmpty() }
        text = if (words != null) joined!! else line.text
        timed = words != null
        val result = ArrayList<SungPart>()
        for (piece in lyricPieces(line.copy(text = text, words = words), cues)) {
            val shatter = piece.cue != null && style(piece.cue)?.letters != null
            var cursor = piece.start
            val end = piece.start + piece.text.length
            fun add(until: Int, effect: Int) {
                if (cursor >= until) return
                val timing = piece.words?.let { sliceWords(it, cursor - piece.start, until - piece.start) }
                if (timing != null) addWords(result, timing, cursor, piece.cue ?: -1, effect, shatter, accents)
                else result += SungPart(cursor, until, null, piece.cue ?: -1, effect, if (shatter && effect >= 0) shards(cursor, until) else null)
                cursor = until
            }
            this.effects.forEachIndexed { index, effect ->
                if (effect.cue != piece.cue) return@forEachIndexed
                add(effect.start, -1)
                add(effect.end, index)
            }
            add(end, -1)
        }
        parts = result
    }

    fun style(cue: Int): ThemeStyle? = cues.getOrNull(cue)?.let { styles[it.theme] }

    private fun addWords(result: ArrayList<SungPart>, words: List<LyricWord>, start: Int, cue: Int, effect: Int, shatter: Boolean, accents: WordAccents) {
        var offset = start
        for (word in words) {
            val end = offset + word.text.length
            val core = word.text.trim()
            if (core.isEmpty() || !(shatter || accents.isAccented(word))) result += SungPart(offset, end, word, cue, effect, null)
            else {
                val from = offset + word.text.indexOf(core)
                val to = from + core.length
                if (from > offset) result += SungPart(offset, from, word, cue, effect, null)
                val letters = letters(core)
                result += SungPart(from, to, word, cue, effect, letters.mapIndexed { index, range ->
                    LetterPart(from + range.first, from + range.last + 1, index, letters.size, if (shatter) scatter(word.startMs, index, letters.size) else null)
                })
                if (to < end) result += SungPart(to, end, word, cue, effect, null)
            }
            offset = end
        }
    }

    private fun shards(start: Int, end: Int): List<LetterPart> {
        val part = text.substring(start, end)
        val seed = shardSeed(part)
        val graphemes = graphemes(part)
        return graphemes.mapIndexed { index, range ->
            LetterPart(start + range.first, start + range.last + 1, index, graphemes.size, scatter(seed, index, graphemes.size))
        }
    }
}

private val lettered = setOf(Character.UnicodeScript.LATIN, Character.UnicodeScript.GREEK, Character.UnicodeScript.CYRILLIC)

/** Letters of [core] for Latin, Greek and Cyrillic words; other scripts join their letters, so they move as one piece. */
private fun letters(core: String): List<IntRange> {
    val splittable = core.codePoints().allMatch { point ->
        Character.UnicodeScript.of(point) in lettered || when (Character.getType(point).toByte()) {
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK,
            Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
            Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION,
            Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
            else -> false
        }
    }
    return if (splittable) graphemes(core) else listOf(core.indices)
}

private fun graphemes(text: String): List<IntRange> {
    val iterator = BreakIterator.getCharacterInstance().apply { setText(text) }
    val ranges = ArrayList<IntRange>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        ranges += start until end
        start = end
        end = iterator.next()
    }
    return ranges
}
