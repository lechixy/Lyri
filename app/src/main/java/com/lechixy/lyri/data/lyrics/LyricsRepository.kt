package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.util.TimeSource
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

sealed interface LyricsResult {
    data class Loaded(val lyrics: Lyrics) : LyricsResult
    data class RateLimited(val retryAt: Long) : LyricsResult
    data class Failed(val message: String) : LyricsResult
}

/** Seam for the view model; [LyricsRepository] is the real implementation. */
interface LyricsSource {
    /** Emits when the user changed where lyrics come from, so those on the page may be others now. */
    val changes: Flow<Unit> get() = emptyFlow()

    suspend fun get(track: TrackInfo): LyricsResult
}

/** LRCLIB as one of the places to look in. */
private class Lrclib(private val client: LrclibClient, private val time: TimeSource) : LyricsProvider {
    override val id = LyricsProviderId.Lrclib

    override suspend fun find(track: TrackInfo): LyricsResult = when (val response = client.get(lyricsQuery(track))) {
        is LrclibResponse.Found -> LyricsResult.Loaded(LyricsParser.parse(response.payload, duration(response.payload, track)))
        LrclibResponse.NotFound -> LyricsResult.Loaded(Lyrics.Missing)
        is LrclibResponse.RateLimited -> LyricsResult.RateLimited(retryDeadline(response.retryAfterHeader, time.currentTimeMillis()))
        is LrclibResponse.Failed -> LyricsResult.Failed("Lyrics request failed (${response.code})")
    }

    override suspend fun search(text: String, track: TrackInfo): LyricsSearchResult = when (val response = client.search(text)) {
        is LrclibResponse.Found -> withContext(Dispatchers.Default) { LyricsSearchResult.Found(response.payload.mapNotNull(::lyricsCandidate)) }
        LrclibResponse.NotFound -> LyricsSearchResult.Found(emptyList())
        is LrclibResponse.RateLimited -> LyricsSearchResult.RateLimited(retryDeadline(response.retryAfterHeader, time.currentTimeMillis()))
        is LrclibResponse.Failed -> LyricsSearchResult.Failed
    }

    private fun duration(payload: JsonObject, track: TrackInfo): Long {
        val seconds = (payload["duration"] as? JsonPrimitive)?.doubleOrNull
        return when {
            seconds != null && seconds > 0 -> (seconds * 1000).toLong()
            track.durationMs > 0 -> track.durationMs
            else -> Long.MAX_VALUE
        }
    }
}

/**
 * Asks the user's lyrics providers all at once, each through the cache, and takes the best answer: the finest timing, then
 * the provider highest in the user's list. A provider that says it has had enough requests is left alone until then.
 */
class LyricsRepository(
    client: LrclibClient,
    private val cache: LyricsCache,
    private val time: TimeSource,
    others: List<LyricsProvider> = emptyList(),
    private val preferences: Flow<LyricsPreferences> = flowOf(LyricsPreferences()),
) : LyricsSource, LyricsSearch {
    private val providers = (others + Lrclib(client, time)).associateBy { it.id }
    private val retryAfter = ConcurrentHashMap<LyricsProviderId, Long>()

    override val changes: Flow<Unit> = preferences.distinctUntilChanged().drop(1).map { }

    override suspend fun get(track: TrackInfo): LyricsResult {
        val wanted = preferences.first()
        val asked = wanted.asked.filter { it in providers }
        val answers = Channel<Pair<LyricsProviderId, LyricsResult>>(Channel.UNLIMITED)
        return coroutineScope {
            val jobs = asked.map { id -> launch { answers.send(id to ask(providers.getValue(id), track)) } }
            val pending = asked.toMutableSet()
            val results = HashMap<LyricsProviderId, LyricsResult>()
            fun best() = asked.mapNotNull { id -> (results[id] as? LyricsResult.Loaded)?.let { id to it } }
                .maxByOrNull { (_, result) -> result.lyrics.grade(wanted.wordsFirst) } // the first of equals, so the user's order decides

            suspend fun receive() = answers.receive().let { (id, result) ->
                pending -= id
                results[id] = result
            }
            /** Whether an answer still to come could take the place of the best one so far. */
            fun open(): Boolean {
                val (id, result) = best() ?: return pending.isNotEmpty()
                val top = result.lyrics.grade(wanted.wordsFirst) == bestGrade(wanted.wordsFirst)
                return pending.any { !top || asked.indexOf(it) < asked.indexOf(id) }
            }
            // Until there is something to show, every answer is worth its wait.
            while (open() && (best()?.second?.lyrics ?: Lyrics.Missing).grade(wanted.wordsFirst) < SHOWABLE) receive()
            withTimeoutOrNull(BETTER_WAIT_MS) { while (open()) receive() }
            jobs.forEach { it.cancel() }

            val found = best()?.second
            val limits = results.values.filterIsInstance<LyricsResult.RateLimited>()
            when {
                found != null && (found.lyrics != Lyrics.Missing || limits.isEmpty()) -> found
                limits.isNotEmpty() -> LyricsResult.RateLimited(limits.minOf { it.retryAt })
                else -> results.values.first()
            }
        }
    }

    /** One provider's answer: the one kept, or a new one, which is kept from then on. */
    private suspend fun ask(provider: LyricsProvider, track: TrackInfo): LyricsResult {
        // LRCLIB was the only provider once, so its answers have no name before their key.
        val key = (if (provider.id == LyricsProviderId.Lrclib) "" else "${provider.id.name}|") + lyricsCacheKey(track)
        val now = time.currentTimeMillis()
        cachedOrNull(key)?.takeIf { it.expiresAt > now }?.let { return LyricsResult.Loaded(it.lyrics) }
        retryAfter[provider.id]?.takeIf { now < it }?.let { return LyricsResult.RateLimited(it) }

        val result = try {
            provider.find(track)
        } catch (error: IOException) {
            LyricsResult.Failed(error.message ?: "Network error")
        }
        if (result is LyricsResult.RateLimited) retryAfter.merge(provider.id, result.retryAt, ::maxOf)
        if (result is LyricsResult.Loaded) {
            val ttl = if (result.lyrics == Lyrics.Missing) MISSING_TTL_MS else FOUND_TTL_MS
            try {
                cache.put(key, CachedLyrics(result.lyrics, time.currentTimeMillis() + ttl))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // A broken cache (full disk, corrupt database) only costs the cache.
            }
        }
        return result
    }

    /** Asks the user's providers all at once; one that fails or takes too long only leaves its songs out. */
    override suspend fun search(text: String, track: TrackInfo): LyricsSearchResult = coroutineScope {
        val asked = preferences.first().asked.mapNotNull { providers[it] }
        val results = asked.map { provider -> async { provider.id to searchIn(provider, text, track) } }.awaitAll()
        val found = results.mapNotNull { it.second as? LyricsSearchResult.Found }
        val limits = results.mapNotNull { it.second as? LyricsSearchResult.RateLimited }
        when {
            found.isNotEmpty() -> withContext(Dispatchers.Default) {
                LyricsSearchResult.Found(
                    found.flatMap { it.candidates }.distinctBy { it.id }.bestFor(track), results.filter { it.second !is LyricsSearchResult.Found }.map { it.first },
                )
            }
            limits.isNotEmpty() -> LyricsSearchResult.RateLimited(limits.minOf { it.retryAt })
            else -> LyricsSearchResult.Failed
        }
    }

    private suspend fun searchIn(provider: LyricsProvider, text: String, track: TrackInfo): LyricsSearchResult {
        val now = time.currentTimeMillis()
        retryAfter[provider.id]?.takeIf { now < it }?.let { return LyricsSearchResult.RateLimited(it) }
        val result = try {
            withTimeoutOrNull(SEARCH_WAIT_MS) { provider.search(text, track) } ?: LyricsSearchResult.Failed
        } catch (_: IOException) {
            LyricsSearchResult.Failed
        }
        if (result is LyricsSearchResult.RateLimited) retryAfter.merge(provider.id, result.retryAt, ::maxOf)
        return result
    }

    override suspend fun load(candidate: LyricsCandidate): Lyrics? {
        candidate.lyrics?.let { return it }
        val provider = providers[candidate.provider] ?: return null
        val now = time.currentTimeMillis()
        if (retryAfter[provider.id]?.let { now < it } == true) return null
        val result = try {
            provider.load(candidate)
        } catch (_: IOException) {
            return null
        }
        if (result is LyricsResult.RateLimited) retryAfter.merge(provider.id, result.retryAt, ::maxOf)
        return (result as? LyricsResult.Loaded)?.lyrics?.takeIf { it != Lyrics.Missing }
    }

    private suspend fun cachedOrNull(key: String): CachedLyrics? = try {
        cache.get(key)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    companion object {
        const val FOUND_TTL_MS = 30L * 24 * 60 * 60 * 1000
        const val MISSING_TTL_MS = 24L * 60 * 60 * 1000
        const val DEFAULT_RETRY_MS = 60_000L
        /** Floor for any server-given wait, so a zero or past deadline cannot start a tight retry loop. */
        const val MIN_RETRY_MS = 5_000L
        /** How long lyrics wait for better ones once there is something to show. */
        const val BETTER_WAIT_MS = 2_500L
        /** How long a search waits for a provider while the others may have answered. */
        const val SEARCH_WAIT_MS = 8_000L
        /** The least [grade] that is worth showing while others still look. */
        private const val SHOWABLE = 2
    }
}
