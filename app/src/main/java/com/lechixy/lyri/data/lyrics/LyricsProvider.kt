package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.util.TimeSource
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** The places lyrics come from, in the order a new install asks for them. The names are stored: do not rename them. */
enum class LyricsProviderId(val label: String, val url: String) {
    Unison("Unison", "https://unison.betterlyrics.org"),
    LrcRed("lrc.red", "https://lrc.red"),
    Lrclib("LRCLIB", "https://lrclib.net"),
}

/** A place to look a song's lyrics up. */
interface LyricsProvider {
    val id: LyricsProviderId

    /** Network failures surface as [IOException]. */
    suspend fun find(track: TrackInfo): LyricsResult

    /** Songs matching free [text]; [track] is the song they are for. Network failures surface as [IOException]. */
    suspend fun search(text: String, track: TrackInfo): LyricsSearchResult = LyricsSearchResult.Found(emptyList())

    /** The lyrics of a [candidate] this provider's [search] told about without them. */
    suspend fun load(candidate: LyricsCandidate): LyricsResult = LyricsResult.Failed("Nothing to load")
}

/** The user's say in where lyrics come from: [order] names every provider once, and those in [off] are not asked. */
data class LyricsPreferences(
    val order: List<LyricsProviderId> = LyricsProviderId.entries,
    val off: Set<LyricsProviderId> = emptySet(),
    /** Lyrics with word timing win over a provider higher in the list. */
    val wordsFirst: Boolean = true,
) {
    /** The providers to ask, best first. One is always left. */
    val asked: List<LyricsProviderId> = order.filter { it !in off }.ifEmpty { listOf(LyricsProviderId.Lrclib) }

    companion object {
        /** Reads stored lists of names. A provider that is new since then takes its place in the usual order. */
        fun of(order: String, off: String, wordsFirst: Boolean): LyricsPreferences {
            fun names(text: String) = text.split(',').mapNotNull { name -> LyricsProviderId.entries.firstOrNull { it.name == name.trim() } }.distinct()
            val known = names(order).toMutableList()
            LyricsProviderId.entries.forEachIndexed { index, id ->
                if (id in known) return@forEachIndexed
                val before = LyricsProviderId.entries.take(index).lastOrNull { it in known }
                known.add(if (before == null) 0 else known.indexOf(before) + 1, id)
            }
            return LyricsPreferences(known, names(off).toSet(), wordsFirst)
        }
    }
}

/** How good lyrics are, from 0 for none at all. Word timing counts more than line timing when [wordsFirst]. */
internal fun Lyrics.grade(wordsFirst: Boolean): Int = when (this) {
    is Lyrics.Timed -> if (wordsFirst && lines.any { it.words != null }) 4 else 3
    is Lyrics.Plain -> 2
    Lyrics.Instrumental -> 1
    Lyrics.Missing -> 0
}

internal fun bestGrade(wordsFirst: Boolean) = if (wordsFirst) 4 else 3

private val notLetters = Regex("""[^\p{L}\p{N}]+""")
private fun plain(text: String) = text.lowercase().replace('ı', 'i').replace("i̇", "i").replace(notLetters, "")

/** Lyrics timed for another recording drift, so a song whose length is further off is taken for another one. */
private const val OTHER_LENGTH_MS = 5_000L

internal val TrackInfo.mainArtist: String get() = artist.split(';', ',').first().trim()

/** Whether a provider's song is [track]: the same title without its notes, an artist in common, and about the same length. */
internal fun sameSong(track: TrackInfo, title: String, artist: String, durationMs: Long): Boolean {
    if (plain(songTitle(title)) != plain(songTitle(track.title))) return false
    val theirs = plain(artist)
    val main = plain(track.mainArtist)
    if (theirs.isEmpty() || main.isEmpty() || (main !in theirs && theirs !in plain(track.artist))) return false
    return durationMs <= 0 || track.durationMs <= 0 || abs(durationMs - track.durationMs) <= OTHER_LENGTH_MS
}

/** An answer over HTTP, read whole. */
internal class HttpReply(val code: Int, val body: String, val retryAfter: String?)

private const val LONGEST_WAIT_S = 15L

/** Longer answers are no lyrics. */
private const val LONGEST_REPLY = 4L * 1024 * 1024

/** Sends [request] without holding a thread; cancelling the caller cancels the request. */
internal suspend fun OkHttpClient.read(request: Request): HttpReply = suspendCancellableCoroutine { continuation ->
    val call = newCall(request).apply { timeout().timeout(LONGEST_WAIT_S, TimeUnit.SECONDS) }
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!continuation.isCancelled) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val reply = runCatching {
                response.use {
                    if (it.body.source().request(LONGEST_REPLY)) throw IOException("The answer is too long")
                    HttpReply(it.code, it.body.string(), it.header("Retry-After"))
                }
            }
            if (!continuation.isCancelled) reply.fold(continuation::resume) { continuation.resumeWithException(it as? IOException ?: IOException(it)) }
        }
    })
}

/** When a service that answered 429 wants to be asked again: what its header says, or in a minute. */
internal fun retryDeadline(header: String?, now: Long): Long {
    val value = header?.trim().orEmpty()
    val asked = value.toLongOrNull()?.takeIf { value.all(Char::isDigit) }?.let { now + it * 1000 }
        ?: runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
        ?: (now + LyricsRepository.DEFAULT_RETRY_MS)
    return maxOf(asked, now + LyricsRepository.MIN_RETRY_MS)
}

/** What a [refusal] of a search means. */
internal fun LyricsResult.asSearch(): LyricsSearchResult = when (this) {
    is LyricsResult.Loaded -> LyricsSearchResult.Found(emptyList())
    is LyricsResult.RateLimited -> LyricsSearchResult.RateLimited(retryAt)
    is LyricsResult.Failed -> LyricsSearchResult.Failed
}

/** What a refusal means for the caller. */
internal fun HttpReply.refusal(time: TimeSource): LyricsResult = when (code) {
    404 -> LyricsResult.Loaded(Lyrics.Missing)
    429 -> LyricsResult.RateLimited(retryDeadline(retryAfter, time.currentTimeMillis()))
    else -> LyricsResult.Failed("Lyrics request failed ($code)")
}
