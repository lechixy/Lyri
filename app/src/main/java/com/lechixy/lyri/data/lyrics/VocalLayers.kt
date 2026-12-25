package com.lechixy.lyri.data.lyrics

/*
 * Port of `splitBackingVocals` in lechixynext `src/utils/lyrics.ts` and `lineAccents` in `lyricWords.tsx`.
 */

/** A line split into the lead vocal and the backing vocals that lyrics write in brackets. */
data class VocalLayers(val lead: LyricLine?, val backing: LyricLine?)

private val bracket = Regex("[(\\[]")
private val leadingMark = Regex("^\\s*[,.;:!?]")
private val spaceBeforeMark = Regex("\\s+(?=[,.;:!?])")
private val doubleSpace = Regex("\\s{2,}")
private val spoken = Regex("[\\p{L}\\p{N}]")

/** Adds a word's leftover marks (the ", " after a bracket) to the word before, without a space in between. */
private fun joinMarks(text: String, marks: String) =
    if (leadingMark.containsMatchIn(marks)) text.trimEnd() + marks.trimStart() else text + marks

/**
 * Splits a line into its lead and backing vocals: "(Bur'dan manzara farklı) Gördün" gives the lead "Gördün" and the
 * backing "Bur'dan manzara farklı", each with its own word timing, so the two can be shown together as two rows.
 * The brackets themselves are dropped. A line with no brackets is all lead.
 */
fun splitBackingVocals(line: LyricLine): VocalLayers {
    if (!bracket.containsMatchIn(line.text)) return VocalLayers(line, null)
    var depth = 0
    fun split(text: String): Pair<String, String> {
        val lead = StringBuilder()
        val backing = StringBuilder()
        for (char in text) when {
            char == '(' || char == '[' -> depth++
            char == ')' || char == ']' -> depth = maxOf(0, depth - 1)
            depth > 0 -> backing.append(char)
            else -> lead.append(char)
        }
        return lead.toString() to backing.toString()
    }

    val timed = line.words?.takeIf { it.isNotEmpty() }
    if (timed == null) {
        // Where a bracket stood, "Masumum (masumum), dışarıdan" leaves "Masumum , dışarıdan".
        fun layer(text: String): LyricLine? {
            val tidy = text.replace(spaceBeforeMark, "").replace(doubleSpace, " ").trim()
            return if (spoken.containsMatchIn(tidy)) LyricLine(tidy, line.startMs, line.endMs) else null
        }
        val (lead, backing) = split(line.text)
        return VocalLayers(layer(lead), layer(backing))
    }

    val leadWords = ArrayList<LyricWord>()
    val backingWords = ArrayList<LyricWord>()
    fun add(words: ArrayList<LyricWord>, word: LyricWord, text: String) {
        if (text.isNotBlank()) words += word.copy(text = text)
        else if (text.isNotEmpty() && words.isNotEmpty()) words[words.lastIndex] = words.last().let { it.copy(text = joinMarks(it.text, text)) }
    }
    for (word in timed) {
        val (lead, backing) = split(word.text)
        add(leadWords, word, lead)
        add(backingWords, word, backing)
    }
    // The words keep their own times; the text is theirs joined, trimmed at the ends to match.
    fun layer(words: List<LyricWord>): LyricLine? {
        if (words.none { spoken.containsMatchIn(it.text) }) return null
        val cleaned = words.mapIndexed { index, word ->
            word.copy(text = when {
                words.size == 1 -> word.text.trim()
                index == 0 -> word.text.trimStart()
                index == words.lastIndex -> word.text.trimEnd()
                else -> word.text
            })
        }
        return LyricLine(cleaned.joinToString("") { it.text }, cleaned.first().startMs, cleaned.last().endMs, cleaned)
    }
    return VocalLayers(layer(leadWords), layer(backingWords))
}

/** Which words of a line are held long enough to animate letter by letter. */
data class WordAccents(val thresholdMs: Double, val ending: LyricWord?) {
    fun isAccented(word: LyricWord): Boolean = word.endMs - word.startMs >= thresholdMs ||
        (ending != null && word.startMs == ending.startMs && word.endMs == ending.endMs)
}

/** The site's rule: a word is sustained past max(650 ms, 1.45x the line's median); a held ending past max(550 ms, 1.35x). */
fun wordAccents(words: List<LyricWord>): WordAccents {
    val voiced = words.filter { word -> word.text.any(Char::isLetter) }
    val durations = voiced.map { it.endMs - it.startMs }.sorted()
    val typical = if (durations.size > 1) durations[(durations.size - 1) / 2] else 600L
    val ending = voiced.lastOrNull()?.takeIf { it.endMs - it.startMs >= maxOf(550.0, typical * 1.35) }
    return WordAccents(maxOf(650.0, typical * 1.45), ending)
}
