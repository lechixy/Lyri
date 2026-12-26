package com.lechixy.lyri.data.timing

import com.lechixy.lyri.data.lyrics.LrclibClient
import com.lechixy.lyri.data.lyrics.TrackInfo
import com.lechixy.lyri.data.lyrics.read
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/** Gives lyrics to everyone. */
fun interface LyricsPublisher {
    /** False when they did not arrive. */
    suspend fun publish(track: TrackInfo, draft: TimingDraft): Boolean
}

/** Whether LRCLIB can tell which recording the lyrics belong to. */
fun TrackInfo.canBePublished() = title.isNotBlank() && artist.isNotBlank() && !album.isNullOrBlank() && durationMs > 0

/** Puts lyrics on LRCLIB. It has no accounts: whoever sends some first has to solve a puzzle that takes a phone some seconds. */
class LrclibPublisher(private val http: OkHttpClient, private val baseUrl: HttpUrl = "https://lrclib.net/".toHttpUrl()) : LyricsPublisher {
    override suspend fun publish(track: TrackInfo, draft: TimingDraft): Boolean {
        if (!track.canBePublished() || !draft.finished) return false
        val body = buildJsonObject {
            put("trackName", track.title)
            put("artistName", track.artist)
            put("albumName", track.album)
            put("duration", track.durationMs / 1000.0)
            put("plainLyrics", draft.lines.joinToString("\n"))
            put("syncedLyrics", draft.toLrc())
        }
        return try {
            val challenge = post("api/request-challenge", ByteArray(0).toRequestBody()).takeIf { it.code == 200 }?.body ?: return false
            val (prefix, target) = Json.parseToJsonElement(challenge).jsonObject.let { it.getValue("prefix").jsonPrimitive.content to it.getValue("target").jsonPrimitive.content }
            val nonce = withTimeoutOrNull(CHALLENGE_LASTS_MS) { solveChallenge(prefix, target) } ?: return false
            post("api/publish", body.toString().toRequestBody("application/json".toMediaType()), "$prefix:$nonce").code == 201
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            // The answer had another shape.
            false
        } catch (_: NoSuchElementException) {
            false
        }
    }

    private suspend fun post(path: String, body: RequestBody, token: String? = null) = http.read(
        Request.Builder().url(baseUrl.newBuilder().addPathSegments(path).build()).header("Lrclib-Client", LrclibClient.CLIENT_NAME)
            .apply { if (token != null) header("X-Publish-Token", token) }.post(body).build(),
    )

    private companion object {
        /** LRCLIB takes the answer for five minutes. */
        const val CHALLENGE_LASTS_MS = 270_000L
    }
}

/** The number that, written after [prefix], has a SHA-256 of at most [target], which is in hexadecimal. */
@OptIn(ExperimentalStdlibApi::class)
internal suspend fun solveChallenge(prefix: String, target: String): String = withContext(Dispatchers.Default) {
    val limit = target.hexToByteArray()
    require(limit.size == 32)
    // One core stays free for the page.
    val workers = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
    val answer = AtomicReference<String>()
    coroutineScope {
        List(workers) { worker ->
            async {
                val digest = MessageDigest.getInstance("SHA-256")
                val start = prefix.toByteArray()
                var nonce = worker.toLong()
                while (answer.get() == null) {
                    ensureActive()
                    repeat(2_048) {
                        val written = nonce.toString()
                        digest.update(start)
                        if (digest.digest(written.toByteArray()).isAtMost(limit)) answer.compareAndSet(null, written)
                        nonce += workers
                    }
                }
            }
        }.awaitAll()
    }
    answer.get()
}

private fun ByteArray.isAtMost(limit: ByteArray): Boolean {
    for (index in indices) {
        val own = this[index].toInt() and 0xFF
        val most = limit[index].toInt() and 0xFF
        if (own != most) return own < most
    }
    return true
}
