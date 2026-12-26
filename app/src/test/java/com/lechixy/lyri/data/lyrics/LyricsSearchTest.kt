package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.testing.FakeLyricsCache
import com.lechixy.lyri.testing.FakeTimeSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class LyricsSearchTest {
    private val server = MockWebServer()
    private val time = FakeTimeSource(now = 1_000_000L)
    private val track = TrackInfo("Shape of You (Remix)", "Ed Sheeran, Someone", null, 234_000)
    private lateinit var repository: LyricsRepository

    @Before fun start() {
        server.start()
        repository = LyricsRepository(LrclibClient(OkHttpClient(), server.url("/")), FakeLyricsCache(), time)
    }

    @After fun stop() = server.close()

    private fun respond(code: Int, body: String = "") = server.enqueue(MockResponse.Builder().code(code).body(body).build())
    private fun song(id: Int, artist: String, seconds: Int, lyrics: String) =
        """{"id":$id,"trackName":"Shape of You","artistName":"$artist","albumName":"Divide","duration":$seconds.0,$lyrics}"""

    @Test fun bestMatchesComeFirstAndEmptyOnesAreLeftOut() = runBlocking { // the server answers in real time, which a test clock would skip
        val synced = """"syncedLyrics":"[00:01.00]a""""
        respond(200, listOf(
            song(1, "Cover Band", 234, synced), song(2, "Ed Sheeran", 263, synced), song(3, "Ed Sheeran", 233, """"plainLyrics":"a""""),
            song(4, "Ed Sheeran", 234, synced), song(5, "Ed Sheeran", 234, """"plainLyrics":null"""),
        ).joinToString(",", "[", "]"))
        val found = repository.search("shape", track) as LyricsSearchResult.Found
        assertEquals(listOf(4L, 3L, 2L, 1L), found.candidates.map { it.id })
        assertEquals("shape", server.takeRequest().url.queryParameter("q"))
        with(found.candidates.first()) {
            assertEquals("Shape of You", title)
            assertEquals("Divide", album)
            assertEquals(234_000L, durationMs)
        }
    }

    @Test fun rateLimitIsSharedWithTheLyrics() = runBlocking { // the server answers in real time, which a test clock would skip
        respond(429)
        assertEquals(LyricsSearchResult.RateLimited(time.now + 60_000), repository.search("a", track))
        assertEquals(LyricsResult.RateLimited(time.now + 60_000), repository.get(track))
        assertEquals(1, server.requestCount)
    }

    @Test fun brokenAnswerIsFailure() = runTest {
        respond(200, "<html>")
        assertEquals(LyricsSearchResult.Failed, repository.search("a", track))
        respond(500)
        assertEquals(LyricsSearchResult.Failed, repository.search("a", track))
    }

    @Test fun searchesForTheSongsOwnTitleAndMainArtist() = assertEquals("Shape of You Ed Sheeran", searchText(track))
}
