package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.util.TimeSource
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Finds who wrote a song's words. */
interface CreditsSource {
    /** The writers' names, empty when nobody has recorded them; null when that cannot be told now. */
    suspend fun writers(track: TrackInfo): List<String>?
}

/** Keeps found writers; an entry past its time counts as missing. */
interface CreditsCache {
    suspend fun get(key: String, now: Long): List<String>?
    suspend fun put(key: String, writers: List<String>, expiresAt: Long)
}

/** Shares the lyrics' table, whose rows are a key with some JSON. */
class RoomCreditsCache(private val dao: LyricsDao, private val json: Json) : CreditsCache {
    override suspend fun get(key: String, now: Long): List<String>? = dao.get("writers|$key")?.takeIf { it.expiresAt > now }
        ?.let { runCatching { json.decodeFromString<List<String>>(it.json) }.getOrNull() }

    override suspend fun put(key: String, writers: List<String>, expiresAt: Long) =
        dao.put(LyricsCacheEntity("writers|$key", json.encodeToString(writers), expiresAt))
}

/**
 * MusicBrainz, the open music encyclopedia; LRCLIB has no writers. It takes about one request a second and answers 503
 * when it is busy, so requests wait [pauseMs] for each other and a busy answer is asked again.
 */
class MusicBrainzClient(
    private val http: OkHttpClient,
    private val baseUrl: HttpUrl = "https://musicbrainz.org/".toHttpUrl(),
    private val pauseMs: Long = 1_100,
) {
    private val turn = Mutex()

    /** Calls `/ws/2/[path]`; null when it stays busy or answers with something else than JSON. */
    suspend fun get(path: String, query: Map<String, String>): JsonObject? {
        val url = baseUrl.newBuilder().addPathSegments("ws/2/$path").apply {
            query.forEach { (name, value) -> addQueryParameter(name, value) }
            addQueryParameter("fmt", "json")
        }.build()
        repeat(TRIES) { attempt ->
            val (code, body) = turn.withLock {
                withContext(Dispatchers.IO) {
                    http.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use { it.code to it.body.string() }
                }.also { delay(pauseMs) }
            }
            if (code == 200) return runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
            if (code != 503) return null
            delay(pauseMs * (attempt + 1))
        }
        return null
    }

    private companion object {
        const val USER_AGENT = "LyricsApp/1.0"
        const val TRIES = 4
    }
}

private val versionNote = Regex("""\s*[(\[][^)\]]*[)\]]""")
private val versionTail = Regex("""\s+-\s+.*$""")
private val notLetters = Regex("""[^\p{L}\p{N}]+""")

/** The song's own title, without "(feat. …)" or "- Remastered 2011". */
internal fun songTitle(title: String): String = title.replace(versionNote, "").replace(versionTail, "").trim().ifEmpty { title.trim() }

private fun plain(text: String) = text.lowercase().replace(notLetters, "")
private fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
private fun JsonObject.list(name: String) = (this[name] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull

/** Reads the writers from MusicBrainz: a song's recordings, then the work each performs and who wrote its words. */
@Singleton
class CreditsRepository @Inject constructor(
    private val client: MusicBrainzClient,
    private val cache: CreditsCache,
    private val time: TimeSource,
) : CreditsSource {
    override suspend fun writers(track: TrackInfo): List<String>? {
        val key = lyricsCacheKey(track)
        return try {
            cache.get(key, time.currentTimeMillis()) ?: find(track)?.also {
                cache.put(key, it, time.currentTimeMillis() + if (it.isEmpty()) LyricsRepository.FOUND_TTL_MS / 4 else LyricsRepository.FOUND_TTL_MS)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: IOException) {
            null
        } catch (_: Exception) {
            // A broken cache costs only the credits.
            null
        }
    }

    private suspend fun find(track: TrackInfo): List<String>? {
        val title = songTitle(track.title)
        val artist = track.artist.split(';', ',').first().trim()
        if (title.isEmpty() || artist.isEmpty()) return emptyList()
        val found = client.get("recording", mapOf("query" to "recording:${quoted(title)} AND artist:${quoted(artist)}", "limit" to "10")) ?: return null
        val recordings = found.list("recordings").filter { recording ->
            plain(songTitle(recording.text("title").orEmpty())) == plain(title) && (recording["score"] as? JsonPrimitive)?.intOrNull.let { it == null || it >= 80 } &&
                recording.list("artist-credit").any { credit -> plain(credit.text("name").orEmpty()).let { it.isNotEmpty() && (it in plain(track.artist) || plain(artist) in it) } }
        }
        for (recording in recordings.take(RECORDINGS)) {
            val details = client.get("recording/${recording.text("id") ?: continue}", mapOf("inc" to "work-rels+work-level-rels+artist-rels")) ?: return null
            val names = details.list("relations").mapNotNull { it["work"] as? JsonObject }.flatMap { it.list("relations") }
                .filter { it.text("type") in WRITERS }.mapNotNull { (it["artist"] as? JsonObject)?.text("name") }.distinct()
            if (names.isNotEmpty()) return names
        }
        return emptyList()
    }

    private companion object {
        /** Not every recording of a song is tied to its work. */
        const val RECORDINGS = 3
        val WRITERS = setOf("writer", "lyricist")
    }
}
