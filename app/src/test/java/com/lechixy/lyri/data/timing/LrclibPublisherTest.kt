package com.lechixy.lyri.data.timing

import com.lechixy.lyri.data.lyrics.TrackInfo
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** All against a server on this computer: nothing here reaches the real LRCLIB. */
@OptIn(ExperimentalStdlibApi::class)
class LrclibPublisherTest {
    private val server = MockWebServer()
    private val target = "000F" + "F".repeat(60)
    private val track = TrackInfo("Şarkı", "Biri", "Albüm", 95_500)
    private val draft = TimingDraft(listOf("bir", "iki")).line(1_000).line(2_000)

    @Before fun start() = server.start()
    @After fun stop() = server.close()

    private fun publisher() = LrclibPublisher(OkHttpClient(), server.url("/"))
    private fun answer(code: Int, body: String = "") = server.enqueue(MockResponse.Builder().code(code).body(body).build())

    @Test fun solvesTheChallengeAndSendsTheLyrics() = runBlocking {
        answer(200, """{"prefix":"abc","target":"$target"}""")
        answer(201)
        assertTrue(publisher().publish(track, draft))
        assertEquals("POST /api/request-challenge", server.takeRequest().let { "${it.method} ${it.url.encodedPath}" })
        val sent = server.takeRequest()
        assertEquals("/api/publish", sent.url.encodedPath)
        val (prefix, nonce) = sent.headers["X-Publish-Token"]!!.split(":")
        assertEquals("abc", prefix)
        val hash = MessageDigest.getInstance("SHA-256").digest("$prefix$nonce".toByteArray()).toHexString().uppercase()
        assertTrue(hash, hash <= target)
        val body = Json.parseToJsonElement(sent.body!!.utf8()).jsonObject.mapValues { it.value.jsonPrimitive.content }
        assertEquals(
            mapOf(
                "trackName" to "Şarkı", "artistName" to "Biri", "albumName" to "Albüm", "duration" to "95.5",
                "plainLyrics" to "bir\niki", "syncedLyrics" to "[00:01.00]bir\n[00:02.00]iki",
            ),
            body,
        )
    }

    @Test fun refusalsAndOddAnswersAreFailures() = runBlocking {
        answer(200, """{"prefix":"abc","target":"$target"}""")
        answer(400)
        assertFalse(publisher().publish(track, draft))
        answer(500)
        assertFalse(publisher().publish(track, draft))
        answer(200, "<html>")
        assertFalse(publisher().publish(track, draft))
        answer(200, """{"prefix":"abc","target":"12"}""")
        assertFalse(publisher().publish(track, draft))
    }

    @Test fun nothingIsSentWithoutTheWholeSong() = runBlocking {
        assertFalse(publisher().publish(track.copy(album = null), draft))
        assertFalse(publisher().publish(track.copy(durationMs = 0), draft))
        assertFalse(publisher().publish(track, draft.undo()))
        assertEquals(0, server.requestCount)
    }
}
