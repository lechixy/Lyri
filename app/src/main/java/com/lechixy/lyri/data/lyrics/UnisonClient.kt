package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.util.TimeSource
import kotlin.math.roundToLong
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

private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.number(name: String) = (this[name] as? JsonPrimitive)?.doubleOrNull

/** Unison, the lyrics that listeners time by hand for Better Lyrics. It wants the song's page and whoever shared it named. */
class UnisonClient(
    private val http: OkHttpClient,
    private val time: TimeSource,
    private val baseUrl: HttpUrl = "https://unison.betterlyrics.org/".toHttpUrl(),
) : LyricsProvider {
    override val id = LyricsProviderId.Unison

    override suspend fun find(track: TrackInfo): LyricsResult {
        val url = baseUrl.newBuilder().addPathSegment("lyrics").addQueryParameter("song", songTitle(track.title)).addQueryParameter("artist", track.mainArtist).apply {
            if (track.durationMs > 0) addQueryParameter("duration", (track.durationMs / 1000.0).roundToLong().toString())
        }.build()
        val reply = http.read(request(url))
        if (reply.code != 200) return reply.refusal(time)
        val answer = runCatching { Json.parseToJsonElement(reply.body).jsonObject["data"] as? JsonObject }.getOrNull() ?: return LyricsResult.Failed("Unreadable answer")
        // It tells no length, but takes the song's into account.
        if (!sameSong(track, answer.text("song").orEmpty(), answer.text("artist").orEmpty(), 0)) return LyricsResult.Loaded(Lyrics.Missing)
        return lyrics(answer, track.durationMs)
    }

    override suspend fun search(text: String, track: TrackInfo): LyricsSearchResult {
        val reply = http.read(request(baseUrl.newBuilder().addPathSegments("lyrics/search").addQueryParameter("q", text).build()))
        if (reply.code != 200) return reply.refusal(time).asSearch()
        val songs = runCatching { Json.parseToJsonElement(reply.body).jsonObject["data"] as? JsonArray }.getOrNull() ?: return LyricsSearchResult.Failed
        return LyricsSearchResult.Found(songs.filterIsInstance<JsonObject>().mapNotNull { song ->
            // It always fills its list, with songs that have little to do with the words when there is nothing better.
            if ((song.number("matchScore") ?: 1.0) < LEAST_MATCH) return@mapNotNull null
            LyricsCandidate(
                -(song.number("id")?.toLong()?.takeIf { it > 0 } ?: return@mapNotNull null), song.text("song") ?: return@mapNotNull null, song.text("artist").orEmpty(),
                song.text("album"), ((song.number("duration") ?: 0.0) * 1000).toLong(), null, id, when (song.text("syncType")) {
                    "richsync" -> LyricsTiming.Word
                    "linesync" -> LyricsTiming.Line
                    else -> LyricsTiming.Plain
                },
            )
        })
    }

    override suspend fun load(candidate: LyricsCandidate): LyricsResult {
        val reply = http.read(request(baseUrl.newBuilder().addPathSegments("lyrics/${-candidate.id}").build()))
        if (reply.code != 200) return reply.refusal(time)
        val answer = runCatching { Json.parseToJsonElement(reply.body).jsonObject["data"] as? JsonObject }.getOrNull() ?: return LyricsResult.Failed("Unreadable answer")
        return lyrics(answer, candidate.durationMs)
    }

    private fun lyrics(answer: JsonObject, durationMs: Long): LyricsResult {
        val text = answer.text("lyrics") ?: return LyricsResult.Loaded(Lyrics.Missing)
        val sharer = answer["submitter"] as? JsonObject
        val origin = LyricsOrigin(
            id, page = answer.text("videoId")?.let { page("song", it) },
            sharedBy = sharer?.text("displayName"), sharerPage = sharer?.text("keyId")?.let { page("curator", it) },
        )
        val end = if (durationMs > 0) durationMs else Long.MAX_VALUE
        return when (answer.text("format")) {
            "ttml" -> TtmlParser.parse(text, end)?.let { LyricsResult.Loaded(it.lyrics(origin.copy(writers = it.writers))) } ?: LyricsResult.Failed("Unreadable lyrics")
            "lrc" -> LyricsParser.lrcLines(text, end).let { lines -> LyricsResult.Loaded(if (lines.isEmpty()) Lyrics.Plain(text.trim(), origin) else Lyrics.Timed(lines, origin)) }
            else -> LyricsResult.Loaded(Lyrics.Plain(text.trim(), origin))
        }
    }

    private fun request(url: HttpUrl) = Request.Builder().url(url).header("User-Agent", LrclibClient.CLIENT_NAME).build()

    private fun page(kind: String, name: String) = id.url.toHttpUrl().newBuilder().addPathSegment(kind).addPathSegment(name).build().toString()

    private companion object {
        /** Of 1; a song by the same artist gets a half. */
        const val LEAST_MATCH = 0.6
    }
}
