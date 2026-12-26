package com.lechixy.lyri.data.lyrics

import kotlin.math.abs
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** How finely lyrics follow the song, the finest first. */
enum class LyricsTiming { Word, Mixed, Line, Plain, Instrumental }

internal val List<LyricLine>.timing: LyricsTiming get() = when {
    all { it.words != null } -> LyricsTiming.Word
    any { it.words != null } -> LyricsTiming.Mixed
    else -> LyricsTiming.Line
}

internal val Lyrics.timing: LyricsTiming get() = when (this) {
    is Lyrics.Timed -> lines.timing
    is Lyrics.Plain -> LyricsTiming.Plain
    else -> LyricsTiming.Instrumental
}

/** Lyrics a search found, which the user may pick for a song. */
data class LyricsCandidate(
    /** Its own among all providers: LRCLIB's ids are positive, Unison's are kept negative, and lrc.red's are ISRCs read in base 36. */
    val id: Long,
    val title: String,
    val artist: String,
    val album: String?,
    /** 0 when unknown. */
    val durationMs: Long,
    /** Null while the search told only about them; [LyricsSearch.load] gets them. */
    val lyrics: Lyrics?,
    val provider: LyricsProviderId = LyricsProviderId.Lrclib,
    val timing: LyricsTiming = lyrics?.timing ?: LyricsTiming.Plain,
)

sealed interface LyricsSearchResult {
    /** [silent] are the providers that gave no answer. */
    data class Found(val candidates: List<LyricsCandidate>, val silent: List<LyricsProviderId> = emptyList()) : LyricsSearchResult
    data class RateLimited(val retryAt: Long) : LyricsSearchResult
    data object Failed : LyricsSearchResult
}

interface LyricsSearch {
    /** Songs matching free [text], those that suit [track] best first. */
    suspend fun search(text: String, track: TrackInfo): LyricsSearchResult

    /** The lyrics of [candidate], or null when they cannot be had now. */
    suspend fun load(candidate: LyricsCandidate): Lyrics? = candidate.lyrics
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

/** The same artist first, then the same length, then the finest timing; otherwise as the search ranked them. */
internal fun List<LyricsCandidate>.bestFor(track: TrackInfo): List<LyricsCandidate> {
    fun plain(text: String) = text.lowercase().filter(Char::isLetterOrDigit)
    val artist = plain(track.artist)
    return sortedWith(
        compareBy<LyricsCandidate> { candidate -> plain(candidate.artist).let { it.isEmpty() || (it !in artist && plain(track.artist.split(';', ',').first()) !in it) } }
            .thenBy { track.durationMs > 0 && abs(it.durationMs - track.durationMs) > SAME_LENGTH_MS }
            .thenBy { it.timing },
    )
}

/** What to search for first: the song's own title and its main artist. */
internal fun searchText(track: TrackInfo): String = "${songTitle(track.title)} ${track.artist.split(';', ',').first().trim()}".trim()
