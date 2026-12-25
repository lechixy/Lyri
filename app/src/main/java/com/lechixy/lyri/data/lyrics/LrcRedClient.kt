package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.util.TimeSource
import java.io.IOException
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

private val isrcPattern = Regex("[A-Z0-9]{12}")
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

        val reply = http.read(request(baseUrl.newBuilder().addPathSegments("s/${best.isrc}.ttml").build()))
        if (reply.code != 200) return reply.refusal(time)
        val sheet = TtmlParser.parse(reply.body, if (track.durationMs > 0) track.durationMs else Long.MAX_VALUE) ?: return LyricsResult.Failed("Unreadable lyrics")
        return LyricsResult.Loaded(sheet.lyrics(LyricsOrigin(id, sheet.writers, "${id.url}/s/${best.isrc}")))
    }

    private suspend fun search(track: TrackInfo, query: Map<String, String>): Result<List<Song>> {
        val url = baseUrl.newBuilder().addPathSegments("api/v1").apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }.build()
        val reply = http.read(request(url))
        if (reply.code == 404) return Result.success(emptyList())
        if (reply.code != 200) return Result.failure(Refused(reply.refusal(time)))
        val results = runCatching { Json.parseToJsonElement(reply.body).jsonObject["results"] as? JsonArray }.getOrNull()
            ?: return Result.failure(Refused(LyricsResult.Failed("Unreadable answer")))
        return Result.success(results.filterIsInstance<JsonObject>().mapNotNull { song ->
            val isrc = song.text("isrc")?.takeIf(isrcPattern::matches) ?: return@mapNotNull null
            val durationMs = ((song["duration"] as? JsonPrimitive)?.doubleOrNull ?: 0.0).let { (it * 1000).toLong() }
            if (!sameSong(track, song.text("track_name").orEmpty(), song.text("artist_name").orEmpty(), durationMs)) return@mapNotNull null
            Song(isrc, song.text("timing_type") in setOf("word", "syllable"), if (track.durationMs > 0) abs(durationMs - track.durationMs) else 0)
        })
    }

    private fun request(url: HttpUrl) = Request.Builder().url(url).header("User-Agent", LrclibClient.CLIENT_NAME).build()

    private class Refused(val answer: LyricsResult) : IOException()
    private fun Throwable.result() = (this as Refused).answer
}

/** The timed lines of a sheet, or its text when it has no timing. */
internal fun TtmlSheet.lyrics(origin: LyricsOrigin): Lyrics = when {
    lines.isNotEmpty() -> Lyrics.Timed(lines, origin)
    plain.isNotBlank() -> Lyrics.Plain(plain.trim(), origin)
    else -> Lyrics.Missing
}
