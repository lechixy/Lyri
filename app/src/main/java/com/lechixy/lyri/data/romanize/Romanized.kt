package com.lechixy.lyri.data.romanize

import com.lechixy.lyri.data.lyrics.LyricWord

/** Once [read] letters of a romanization are said, [written] letters of its line are. Spaces do not count. */
data class ReadMark(val read: Int, val written: Int)

/** How a line is read, in Latin letters, and which of its letters each part stands for. */
data class Romanized(val text: String, val marks: List<ReadMark> = emptyList())

internal fun letterCount(text: CharSequence) = text.count { !it.isWhitespace() }

/** [raw] marks of a romanization that had [rawLetters] letters, for its final [text] of a line with [written] letters. */
internal fun romanized(text: String, raw: List<ReadMark>, rawLetters: Int, written: Int): Romanized {
    val letters = letterCount(text)
    val marks = ArrayList<ReadMark>(raw.size + 2)
    marks += ReadMark(0, 0)
    for (mark in raw) {
        // Tidying may have changed how many letters there are.
        val read = if (rawLetters == letters || rawLetters == 0) mark.read else mark.read * letters / rawLetters
        if (read > marks.last().read && read < letters && mark.written in marks.last().written until written) marks += ReadMark(read, mark.written)
    }
    marks += ReadMark(letters, written)
    return Romanized(text, marks)
}

/** The romanization cut into parts that are sung when the letters they stand for are; null when nothing says when that is. */
internal fun Romanized.timed(words: List<LyricWord>?): List<LyricWord>? {
    val sung = words.orEmpty().map { it to letterCount(plainLetters(it.text)) }.filter { it.second > 0 }
    val letters = letterCount(text)
    if (sung.isEmpty() || letters == 0) return null
    val total = sung.sumOf { it.second }
    val known = marks.ifEmpty { listOf(ReadMark(0, 0), ReadMark(letters, total)) }
    val scale = total.toDouble() / maxOf(1, known.last().written)

    fun written(read: Int): Double {
        val next = known.indexOfFirst { it.read >= read }.let { if (it < 0) known.lastIndex else it }
        if (next == 0) return known[0].written * scale
        val from = known[next - 1]
        val to = known[next]
        return (from.written + (to.written - from.written) * (read - from.read).toDouble() / maxOf(1, to.read - from.read)) * scale
    }

    /** When the letter [at] is reached. Between two words it is the end of the first or the [start] of the second. */
    fun time(at: Double, start: Boolean): Long {
        var before = 0
        for ((word, count) in sung) {
            if (if (start) at < before + count - NEAR else at <= before + count + NEAR) {
                val share = ((at - before) / count).coerceIn(0.0, 1.0)
                return word.startMs + ((word.endMs - word.startMs) * share).toLong()
            }
            before += count
        }
        return sung.last().first.endMs
    }

    val cuts = known.mapTo(HashSet()) { it.read }
    val parts = ArrayList<LyricWord>()
    var from = 0
    var read = 0
    var said = 0
    for (index in text.indices) {
        if (!text[index].isWhitespace()) read++
        val next = text.getOrNull(index + 1)
        // A part ends where a word or a mark does; the space after it belongs to it.
        val ends = next == null || !next.isWhitespace() && (text[index].isWhitespace() || read in cuts)
        if (!ends || read == said) continue
        val start = time(written(said), start = true)
        parts += LyricWord(text.substring(from, index + 1), start, maxOf(start, time(written(read), start = false)))
        from = index + 1
        said = read
    }
    return parts
}

private const val NEAR = 1e-6
