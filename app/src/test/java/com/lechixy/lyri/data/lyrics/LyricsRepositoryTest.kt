package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.testing.FakeLyricsCache
import com.lechixy.lyri.testing.FakeTimeSource
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LyricsRepositoryTest {
    private val server = MockWebServer()
    private val cache = FakeLyricsCache()
    private val time = FakeTimeSource(now = 1_000_000L)
    private val track = TrackInfo("T", "A", null, 180_000)
    private val key = lyricsCacheKey(track)
    private lateinit var repository: LyricsRepository

    @Before fun start() {
        server.start()
        repository = LyricsRepository(LrclibClient(OkHttpClient(), server.url("/")), cache, time)
    }

    @After fun stop() = server.close()

    private fun respond(code: Int, body: String = "", retryAfter: String? = null) = server.enqueue(
        MockResponse.Builder().code(code).body(body).apply { retryAfter?.let { addHeader("Retry-After", it) } }.build(),
    )

    @Test fun cachedLyricsSkipNetwork() = runTest {
        cache.entries[key] = CachedLyrics(Lyrics.Plain("cached"), expiresAt = time.now + 1)
        assertEquals(LyricsResult.Loaded(Lyrics.Plain("cached")), repository.get(track))
        assertEquals(0, server.requestCount)
    }

    @Test fun expiredCacheRefetches() = runTest {
        cache.entries[key] = CachedLyrics(Lyrics.Plain("old"), expiresAt = time.now)
        respond(200, """{"plainLyrics":"new"}""")
        assertEquals(LyricsResult.Loaded(Lyrics.Plain("new")), repository.get(track))
        assertEquals(1, server.requestCount)
    }

    @Test fun notFoundCachedForOneDay() = runTest {
        respond(404)
        assertEquals(LyricsResult.Loaded(Lyrics.Missing), repository.get(track))
        assertEquals(time.now + 86_400_000L, cache.entries.getValue(key).expiresAt)
    }

    @Test fun foundCachedForThirtyDays() = runTest {
        respond(200, """{"plainLyrics":"a"}""")
        repository.get(track)
        assertEquals(time.now + 2_592_000_000L, cache.entries.getValue(key).expiresAt)
    }

    @Test fun rateLimitUsesRetryAfterSeconds() = runTest {
        respond(429, retryAfter = "30")
        assertEquals(LyricsResult.RateLimited(time.now + 30_000), repository.get(track))
        assertEquals(LyricsResult.RateLimited(time.now + 30_000), repository.get(TrackInfo("Other", "B", null, 1000)))
        assertEquals(1, server.requestCount)
    }

    @Test fun rateLimitWithoutHeaderWaitsSixtySeconds() = runTest {
        respond(429)
        assertEquals(LyricsResult.RateLimited(time.now + 60_000), repository.get(track))
    }

    @Test fun rateLimitAcceptsHttpDate() = runTest {
        respond(429, retryAfter = "Thu, 01 Jan 1970 00:20:00 GMT")
        assertEquals(LyricsResult.RateLimited(1_200_000L), repository.get(track))
    }

    /** A zero or already-past deadline must still wait, or the view model retries in a tight loop. */
    @Test fun rateLimitDeadlineIsNeverInThePast() = runTest {
        respond(429, retryAfter = "0")
        assertEquals(LyricsResult.RateLimited(time.now + LyricsRepository.MIN_RETRY_MS), repository.get(track))
    }

    @Test fun rateLimitPastHttpDateStillWaits() = runTest {
        respond(429, retryAfter = "Thu, 01 Jan 1970 00:00:01 GMT")
        assertEquals(LyricsResult.RateLimited(time.now + LyricsRepository.MIN_RETRY_MS), repository.get(track))
    }

    /** A broken cache only costs the cache: lyrics still load from the network. */
    @Test fun brokenCacheStillLoadsLyrics() = runTest {
        cache.broken = true
        respond(404)
        assertEquals(LyricsResult.Loaded(Lyrics.Missing), repository.get(track))
    }

    @Test fun serverErrorIsNotCached() = runTest {
        respond(500)
        assertTrue(repository.get(track) is LyricsResult.Failed)
        assertEquals(0, cache.puts)
    }

    @Test fun payloadDurationDrivesLastLineEnd() = runTest {
        respond(200, """{"duration":10,"syncedLyrics":"[00:01.00]a"}""")
        val lyrics = (repository.get(track) as LyricsResult.Loaded).lyrics as Lyrics.Timed
        assertEquals(10_000L, lyrics.lines.single().endMs)
    }
}
