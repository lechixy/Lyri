package com.lechixy.lyri.data.lyrics

import kotlin.math.abs
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Lyrics a search found, which the user may pick for a song. */
data class LyricsCandidate(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String?,
    /** 0 when unknown. */
    val durationMs: Long,
    val lyrics: Lyrics,
)

sealed interface LyricsSearchResult {
    data class Found(val candidates: List<LyricsCandidate>) : LyricsSearchResult
    data class RateLimited(val retryAt: Long) : LyricsSearchResult
    data object Failed : LyricsSearchResult
}

interface LyricsSearch {
    /** Songs matching free [text], those that suit [track] best first. */
    suspend fun search(text: String, track: TrackInfo): LyricsSearchResult
}

/** Null for an answer that has no id or no lyrics to show. */
internal fun lyricsCandidate(payload: JsonObject): LyricsCandidate? {
    fun text(name: String) = (payload[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    val id = (payload["id"] as? JsonPrimitive)?.longOrNull ?: return null
    val durationMs = (payload["duration"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 }?.let { (it * 1000).toLong() } ?: 0L
    val lyrics = LyricsParser.parse(payload, if (durationMs > 0) durationMs else Long.MAX_VALUE)
    if (lyrics == Lyrics.Missing) return null
    return LyricsCandidate(id, text("trackName") ?: return null, text("artistName").orEmpty(), text("albumName"), durationMs, lyrics)
}

/** Lyrics timed for another recording drift, so a length this close counts as the same one. */
private const val SAME_LENGTH_MS = 3_000L

private val Lyrics.timing: Int get() = when (this) {
    is Lyrics.Timed -> if (lines.any { it.words != null }) 0 else 1
    is Lyrics.Plain -> 2
    else -> 3
}

/** The same artist first, then the same length, then the finest timing; otherwise as the search ranked them. */
internal fun List<LyricsCandidate>.bestFor(track: TrackInfo): List<LyricsCandidate> {
    fun plain(text: String) = text.lowercase().filter(Char::isLetterOrDigit)
    val artist = plain(track.artist)
    return sortedWith(
        compareBy<LyricsCandidate> { candidate -> plain(candidate.artist).let { it.isEmpty() || (it !in artist && plain(track.artist.split(';', ',').first()) !in it) } }
            .thenBy { track.durationMs > 0 && abs(it.durationMs - track.durationMs) > SAME_LENGTH_MS }
            .thenBy { it.lyrics.timing },
    )
}

/** What to search for first: the song's own title and its main artist. */
internal fun searchText(track: TrackInfo): String = "${songTitle(track.title)} ${track.artist.split(';', ',').first().trim()}".trim()
