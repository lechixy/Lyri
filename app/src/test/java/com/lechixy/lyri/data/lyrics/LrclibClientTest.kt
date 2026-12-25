package com.lechixy.lyri.data.lyrics

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LrclibClientTest {
    private val server = MockWebServer()

    @Before fun start() = server.start()
    @After fun stop() = server.close()

    @Test fun sendsClientHeaderAndQuery() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("""{"plainLyrics":"a"}""").build())
        val response = LrclibClient(OkHttpClient(), server.url("/")).get(mapOf("track_name" to "Şarkı", "artist_name" to "A"))
        val request = server.takeRequest()
        assertEquals("/api/get", request.url.encodedPath)
        assertEquals("Şarkı", request.url.queryParameter("track_name"))
        assertEquals("A", request.url.queryParameter("artist_name"))
        assertEquals("Lyri (https://github.com/lechixy/Lyri)", request.headers["Lrclib-Client"])
        assertTrue(response is LrclibResponse.Found)
    }

    @Test fun mapsStatusCodes() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "30").build())
        server.enqueue(MockResponse.Builder().code(500).build())
        val client = LrclibClient(OkHttpClient(), server.url("/"))
        assertEquals(LrclibResponse.NotFound, client.get(emptyMap()))
        assertEquals(LrclibResponse.RateLimited("30"), client.get(emptyMap()))
        assertEquals(LrclibResponse.Failed(500), client.get(emptyMap()))
    }

    /** A proxy page or a JSON array served with 200 is a failed request, not a crash. */
    @Test fun unreadableBodyIsFailure() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("<html>gateway</html>").build())
        server.enqueue(MockResponse.Builder().code(200).body("[]").build())
        val client = LrclibClient(OkHttpClient(), server.url("/"))
        assertEquals(LrclibResponse.Failed(200), client.get(emptyMap()))
        assertEquals(LrclibResponse.Failed(200), client.get(emptyMap()))
    }
}
