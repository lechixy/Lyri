package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.testing.FakeTimeSource
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SongCreditsTest {
    private val server = MockWebServer()
    private val kept = HashMap<String, List<String>>()
    private val cache = object : CreditsCache {
        override suspend fun get(key: String, now: Long) = kept[key]
        override suspend fun put(key: String, writers: List<String>, expiresAt: Long) { kept[key] = writers }
    }
    private val track = TrackInfo("Yalnız (feat. B) - Remastered 2011", "Ay Grubu; B", null, 200_000)

    @Before fun start() = server.start()
    @After fun stop() = server.close()

    private fun repository() = CreditsRepository(MusicBrainzClient(OkHttpClient(), server.url("/"), pauseMs = 0), cache, FakeTimeSource())
    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse.Builder().code(code).body(body).build())
    private fun recording(id: String, title: String = "Yalnız", artist: String = "Ay Grubu") =
        """{"id":"$id","score":100,"title":"$title","artist-credit":[{"name":"$artist"}]}"""
    private fun work(vararg writers: Pair<String, String>) =
        """{"relations":[{"work":{"relations":[${writers.joinToString { (type, name) -> """{"type":"$type","artist":{"name":"$name"}}""" }}]}}]}"""

    /** Not every recording is tied to a work, a busy server is asked again, and composers did not write the words. */
    @Test fun findsWhoWroteTheWords() = runTest {
        answer("busy", 503)
        answer("""{"recordings":[${recording("other", artist = "Cover Band")},${recording("live")},${recording("album")}]}""")
        answer("""{"relations":[]}""")
        answer(work("composer" to "C", "lyricist" to "Aysel", "writer" to "Attila", "lyricist" to "Aysel"))
        assertEquals(listOf("Aysel", "Attila"), repository().writers(track))
        server.takeRequest()
        assertEquals("recording:\"Yalnız\" AND artist:\"Ay Grubu\"", server.takeRequest().url.queryParameter("query"))
        assertEquals("/ws/2/recording/live", server.takeRequest().url.encodedPath)
        assertEquals("/ws/2/recording/album", server.takeRequest().url.encodedPath)
        assertEquals(listOf("Aysel", "Attila"), repository().writers(track))
        assertEquals(4, server.requestCount) // the second time came from the cache
    }

    /** Another song by the artist must not lend its writers; an unknown song is remembered as such. */
    @Test fun anotherSongDoesNotCount() = runTest {
        answer("""{"recordings":[${recording("x", title = "Yalnız Değilim")}]}""")
        assertEquals(emptyList<String>(), repository().writers(track))
        assertEquals(1, kept.size)
    }

    @Test fun failuresAreNotRemembered() = runTest {
        answer("no", 400)
        assertEquals(null, repository().writers(track))
        assertEquals(0, kept.size)
    }

    @Test fun titlesLoseTheirVersion() {
        assertEquals("Yesterday", songTitle("Yesterday - Remastered 2009"))
        assertEquals("Gül", songTitle("Gül [Akustik] (feat. X)"))
        assertEquals("(I Can't)", songTitle("(I Can't)"))
        assertEquals("Uh-Oh", songTitle("Uh-Oh"))
    }
}
