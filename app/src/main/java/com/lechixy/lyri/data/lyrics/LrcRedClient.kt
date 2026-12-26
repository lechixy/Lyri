package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.util.TimeSource
import java.io.IOException
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** The first letter is the country's, which also keeps their numbers apart from other providers' ids. */
private val isrcPattern = Regex("[A-Z][A-Z0-9]{11}")
private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull

/** lrc.red, an open catalogue of 30 million songs, many with word timing and with who sings which line. It needs no account. */
class LrcRedClient(
    private val http: OkHttpClient,
    private val time: TimeSource,
    private val baseUrl: HttpUrl = "https://lrc.red/".toHttpUrl(),
) : LyricsProvider {
    override val id = LyricsProviderId.LrcRed

    private class Song(val isrc: String, val words: Boolean, val apart: Long)

    override suspend fun find(track: TrackInfo): LyricsResult {
        val title = songTitle(track.title)
        var songs = search(track, mapOf("track" to title, "artist" to track.mainArtist)).getOrElse { return it.result() }
        // Its search does not find artists with some letters, such as the Turkish dotless i.
        if (songs.isEmpty()) songs = search(track, mapOf("track" to title)).getOrElse { return it.result() }
        val best = songs.minWithOrNull(compareBy({ !it.words }, { it.apart })) ?: return LyricsResult.Loaded(Lyrics.Missing)

        return sheet(best.isrc, track.durationMs)
    }

    override suspend fun search(text: String, track: TrackInfo): LyricsSearchResult {
        var songs = results(mapOf("q" to text)).getOrElse { return it.result().asSearch() }
        // As in [find]: the artist's letters may hide a song that its title finds.
        val title = songTitle(track.title)
        if (songs.isEmpty() && text == searchText(track) && text != title) songs = results(mapOf("track" to title)).getOrElse { return it.result().asSearch() }
        return LyricsSearchResult.Found(songs.mapNotNull { song ->
            val isrc = song.text("isrc")?.takeIf(isrcPattern::matches) ?: return@mapNotNull null
            LyricsCandidate(
                isrc.toLong(ISRC_BASE), song.text("track_name") ?: return@mapNotNull null, song.text("artist_name").orEmpty(), song.text("album_name")?.ifBlank { null },
                song.durationMs, null, id, when (song.text("timing_type")) {
                    "word", "syllable" -> LyricsTiming.Word
                    "line" -> LyricsTiming.Line
                    else -> LyricsTiming.Plain
                },
            )
        })
    }

    override suspend fun load(candidate: LyricsCandidate): LyricsResult = sheet(candidate.id.toString(ISRC_BASE).uppercase(Locale.ROOT), candidate.durationMs)

    private suspend fun sheet(isrc: String, durationMs: Long): LyricsResult {
        val reply = http.read(request(baseUrl.newBuilder().addPathSegments("s/$isrc.ttml").build()))
        if (reply.code != 200) return reply.refusal(time)
        val sheet = TtmlParser.parse(reply.body, if (durationMs > 0) durationMs else Long.MAX_VALUE) ?: return LyricsResult.Failed("Unreadable lyrics")
        return LyricsResult.Loaded(sheet.lyrics(LyricsOrigin(id, sheet.writers, "${id.url}/s/$isrc")))
    }

    private val JsonObject.durationMs: Long get() = ((this["duration"] as? JsonPrimitive)?.doubleOrNull ?: 0.0).let { (it * 1000).toLong() }

    private suspend fun search(track: TrackInfo, query: Map<String, String>): Result<List<Song>> = results(query).map { songs ->
        songs.mapNotNull { song ->
            val isrc = song.text("isrc")?.takeIf(isrcPattern::matches) ?: return@mapNotNull null
            if (!sameSong(track, song.text("track_name").orEmpty(), song.text("artist_name").orEmpty(), song.durationMs)) return@mapNotNull null
            Song(isrc, song.text("timing_type") in setOf("word", "syllable"), if (track.durationMs > 0) abs(song.durationMs - track.durationMs) else 0)
        }
    }

    private suspend fun results(query: Map<String, String>): Result<List<JsonObject>> {
        val url = baseUrl.newBuilder().addPathSegments("api/v1").apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }.build()
        val reply = http.read(request(url))
        if (reply.code == 404) return Result.success(emptyList())
        if (reply.code != 200) return Result.failure(Refused(reply.refusal(time)))
        val results = runCatching { Json.parseToJsonElement(reply.body).jsonObject["results"] as? JsonArray }.getOrNull()
            ?: return Result.failure(Refused(LyricsResult.Failed("Unreadable answer")))
        return Result.success(results.filterIsInstance<JsonObject>())
    }

    private fun request(url: HttpUrl) = Request.Builder().url(url).header("User-Agent", LrclibClient.CLIENT_NAME).build()

    private class Refused(val answer: LyricsResult) : IOException()
    private fun Throwable.result() = (this as Refused).answer

    private companion object {
        const val ISRC_BASE = 36
    }
}

/** The timed lines of a sheet, or its text when it has no timing. */
internal fun TtmlSheet.lyrics(origin: LyricsOrigin): Lyrics = when {
    lines.isNotEmpty() -> Lyrics.Timed(lines, origin)
    plain.isNotBlank() -> Lyrics.Plain(plain.trim(), origin)
    else -> Lyrics.Missing
}
