package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.data.emphasis.Cue
import kotlin.math.exp
import kotlin.math.roundToLong

/** What the lyrics lookup knows about a track; artists are joined with "; " like the site's Lanyard data. */
data class TrackInfo(val title: String, val artist: String, val album: String?, val durationMs: Long)

/** One voice of a line: its text, its themed words, and the words in them that replay their effect when tapped. */
data class VocalLayer(val line: LyricLine, val cues: List<Cue> = emptyList(), val effects: List<IntRange> = emptyList())

/** A display row: a lyric line, or an instrumental gap long enough to show on its own. */
sealed interface LyricRow {
    val startMs: Long
    val endMs: Long

    /** [lead] and [backing] are the line's voices, with their themed words; plain until those are found. */
    data class Line(
        val line: LyricLine,
        override val endMs: Long,
        val lead: VocalLayer? = VocalLayer(line),
        val backing: VocalLayer? = null,
    ) : LyricRow {
        override val startMs: Long get() = line.startMs

        /** The themed words of both voices, the lead's first. */
        val cues: List<Cue> = lead?.cues.orEmpty() + backing?.cues.orEmpty()
    }

    data class Gap(override val startMs: Long, override val endMs: Long) : LyricRow
}

const val MINIMUM_INTERLUDE_MS = 900L
private const val TRAILING_WORD_SLACK_MS = 1500L

/** Port of `lyricRows` in lechixynext `src/utils/lyrics.ts`. */
fun lyricRows(lines: List<LyricLine>, durationMs: Long): List<LyricRow> {
    val rows = mutableListOf<LyricRow>()
    var coveredUntil = 0L
    for (line in lines) {
        if (line.startMs - coveredUntil >= MINIMUM_INTERLUDE_MS) rows += LyricRow.Gap(coveredUntil, line.startMs)
        val lastWordEnd = line.words?.fold(line.startMs) { end, word -> maxOf(end, word.endMs) }
        val endMs = if (lastWordEnd != null && line.endMs - lastWordEnd >= TRAILING_WORD_SLACK_MS) lastWordEnd else line.endMs
        rows += LyricRow.Line(line, endMs)
        coveredUntil = maxOf(coveredUntil, endMs)
    }
    if (durationMs - coveredUntil >= MINIMUM_INTERLUDE_MS) rows += LyricRow.Gap(coveredUntil, durationMs)
    return rows
}

/** A line stays on screen through a pause too short to become a gap row. */
fun lyricDisplayEnd(row: LyricRow, next: LyricRow?): Long {
    if (row !is LyricRow.Line || next !is LyricRow.Line) return row.endMs
    val gap = next.startMs - row.endMs
    return if (gap in 1 until MINIMUM_INTERLUDE_MS) next.startMs else row.endMs
}

/** Index of the last start at or before [elapsedMs]; -1 before the first. */
fun findLyricLine(starts: List<Long>, elapsedMs: Long): Int {
    var low = 0
    var high = starts.size
    while (low < high) {
        val mid = (low + high) / 2
        if (starts[mid] <= elapsedMs) low = mid + 1 else high = mid
    }
    return low - 1
}

fun lyricsQuery(track: TrackInfo): Map<String, String> = buildMap {
    put("track_name", track.title)
    put("artist_name", track.artist)
    if (!track.album.isNullOrEmpty()) put("album_name", track.album)
    val seconds = (track.durationMs / 1000.0).roundToLong()
    if (seconds in 1..3600) put("duration", seconds.toString())
}

fun lyricsCacheKey(track: TrackInfo): String =
    listOf(track.title, track.artist, track.album.orEmpty(), (track.durationMs / 1000.0).roundToLong())
        .joinToString("|").lowercase()

/**
 * How fast the stars behind the lyrics fly while [row] is sung, 1 being their usual speed: faster with quicker words, with a
 * small push at the start of each. Port of `lyricParticleSpeed`.
 */
fun lyricParticleSpeed(row: LyricRow, elapsedMs: Long, nextStartMs: Long?): Double {
    if (row !is LyricRow.Line) return 0.66
    val words = row.line.words.orEmpty()
    val index = findLyricLine(words.map { it.startMs }, elapsedMs)
    val word = words.getOrNull(index)
    if (word != null) {
        val cadence = (words.getOrNull(index + 1)?.startMs ?: word.endMs) - word.startMs
        return (500.0 / maxOf(200, cadence)).coerceIn(0.75, 1.95) + 0.55 * exp(-(elapsedMs - word.startMs) / 140.0)
    }
    val duration = maxOf(500, minOf(row.endMs, nextStartMs ?: row.endMs) - row.startMs)
    return (3400.0 / duration).coerceIn(0.85, 1.32) + 0.3 * exp(-(elapsedMs - row.startMs) / 200.0)
}
