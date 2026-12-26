package com.lechixy.lyri.data.lyrics

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** More than any song has; a file this long is something else. */
internal const val MAX_OWN_BYTES = 512 * 1024

private val wordStamp = Regex("""<(\d{1,4}):(\d{2})(?:[.:](\d{1,3}))?>""")
private val lineStamps = Regex("""^\s*(?:\[\d+:\d{2}(?:[.:]\d{1,3})?])+""")
private val infoLine = Regex("""^\s*\[[A-Za-z#][^\[\]:]*:.*]\s*$""")

/** The lyrics in [text] that the user gave: LRC, also with a time for each word, or else plain text. Null when it has none. */
fun ownLyrics(text: String, durationMs: Long): Lyrics? {
    val source = text.removePrefix("\uFEFF")
    val origin = LyricsOrigin(own = true)
    val lines = LyricsParser.lrcLines(source, if (durationMs > 0) durationMs else Long.MAX_VALUE).mapNotNull(::withWords)
    if (lines.isNotEmpty()) return Lyrics.Timed(lines, origin)
    val plain = source.lines().filterNot(infoLine::matches).joinToString("\n") { wordStamp.replace(lineStamps.replace(it, ""), "").trimEnd() }.trim()
    return if (plain.any(Char::isLetterOrDigit)) Lyrics.Plain(plain, origin) else null
}

/** Reads the times inside a line, as in "<00:12.00>so <00:12.40>far". Times that make no sense leave the line without them. */
private fun withWords(line: LyricLine): LyricLine? {
    val stamps = wordStamp.findAll(line.text).toList()
    if (stamps.isEmpty()) return line
    val text = wordStamp.replace(line.text, "").trim()
    if (text.isEmpty()) return null
    fun at(stamp: MatchResult): Long {
        val (minutes, seconds, fraction) = stamp.destructured
        return (minutes.toLong() * 60 + seconds.toLong()) * 1000 + fraction.padEnd(3, '0').toLong()
    }
    val starts = stamps.map(::at)
    // The first word may have only the line's time.
    val pieces = listOf(line.startMs to line.text.substring(0, stamps.first().range.first)) +
        stamps.mapIndexed { index, stamp -> starts[index] to line.text.substring(stamp.range.last + 1, stamps.getOrNull(index + 1)?.range?.first ?: line.text.length) }
    val words = pieces.mapIndexedNotNull { index, (start, piece) ->
        if (piece.isBlank()) null else LyricWord(piece, start, pieces.getOrNull(index + 1)?.first ?: line.endMs)
    }
    val trimmed = words.mapIndexed { index, word ->
        word.copy(text = word.text.let { if (index == 0) it.trimStart() else it }.let { if (index == words.lastIndex) it.trimEnd() else it })
    }
    val sound = trimmed.joinToString("") { it.text } == text && trimmed.all { it.startMs in line.startMs..it.endMs && it.endMs <= line.endMs }
    return line.copy(text = text, words = trimmed.takeIf { sound })
}

/** An id for lyrics of the user's own, far from those of the providers; other words get another one. */
internal fun ownLyricsId(text: String): Long = Long.MIN_VALUE + (text.hashCode().toLong() and 0xFFFF_FFFFL)

/** The text in a file, which older programs did not save as UTF-8. */
internal fun decodeLyrics(bytes: ByteArray): String {
    fun starts(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
    if (starts(0xFF, 0xFE) || starts(0xFE, 0xFF)) return String(bytes, Charsets.UTF_16)
    return try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        // The Turkish code page has nearly all of the Western one too.
        String(bytes, Charset.forName("windows-1254"))
    }
}
