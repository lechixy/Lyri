package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.util.TimeSource
import kotlin.math.roundToLong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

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
        val reply = http.read(Request.Builder().url(url).header("User-Agent", LrclibClient.CLIENT_NAME).build())
        if (reply.code != 200) return reply.refusal(time)
        val answer = runCatching { Json.parseToJsonElement(reply.body).jsonObject["data"] as? JsonObject }.getOrNull() ?: return LyricsResult.Failed("Unreadable answer")
        // It tells no length, but takes the song's into account.
        if (!sameSong(track, answer.text("song").orEmpty(), answer.text("artist").orEmpty(), 0)) return LyricsResult.Loaded(Lyrics.Missing)
        val text = answer.text("lyrics") ?: return LyricsResult.Loaded(Lyrics.Missing)
        val sharer = answer["submitter"] as? JsonObject
        val origin = LyricsOrigin(
            id, page = answer.text("videoId")?.let { page("song", it) },
            sharedBy = sharer?.text("displayName"), sharerPage = sharer?.text("keyId")?.let { page("curator", it) },
        )
        val end = if (track.durationMs > 0) track.durationMs else Long.MAX_VALUE
        return when (answer.text("format")) {
            "ttml" -> TtmlParser.parse(text, end)?.let { LyricsResult.Loaded(it.lyrics(origin.copy(writers = it.writers))) } ?: LyricsResult.Failed("Unreadable lyrics")
            "lrc" -> LyricsParser.lrcLines(text, end).let { lines -> LyricsResult.Loaded(if (lines.isEmpty()) Lyrics.Plain(text.trim(), origin) else Lyrics.Timed(lines, origin)) }
            else -> LyricsResult.Loaded(Lyrics.Plain(text.trim(), origin))
        }
    }

    private fun page(kind: String, name: String) = id.url.toHttpUrl().newBuilder().addPathSegment(kind).addPathSegment(name).build().toString()
}
