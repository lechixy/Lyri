package com.lechixy.lyri.data.lyrics

import com.lechixy.lyri.data.lyrics.LyricsProviderId.Lrclib
import com.lechixy.lyri.data.lyrics.LyricsProviderId.LrcRed
import com.lechixy.lyri.data.lyrics.LyricsProviderId.Unison
import com.lechixy.lyri.testing.FakeLyricsCache
import com.lechixy.lyri.testing.FakeTimeSource
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Where lyrics come from, and which of several answers wins. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LyricsProvidersTest {
    private val server = MockWebServer()
    private val cache = FakeLyricsCache()
    private val time = FakeTimeSource(now = 1_000_000L)
    private val track = TrackInfo("goosebumps", "Travis Scott; Kendrick Lamar", null, 243_800)
    private val preferences = MutableStateFlow(LyricsPreferences())

    @Before fun start() = server.start()
    @After fun stop() = server.close()

    private fun worded(name: String) = Lyrics.Timed(listOf(LyricLine(name, 0, 9, listOf(LyricWord(name, 0, 9)))))
    private fun lined(name: String) = Lyrics.Timed(listOf(LyricLine(name, 0, 9)))

    private class Fake(override val id: LyricsProviderId, val waitMs: Long = 0, val answer: () -> LyricsResult) : LyricsProvider {
        var asked = 0
        override suspend fun find(track: TrackInfo): LyricsResult { asked++; delay(waitMs); return answer() }
    }

    /** LRCLIB answers with what is in the cache for it, so these tests need no server. */
    private fun repository(lrclib: Lyrics, vararg others: LyricsProvider): LyricsRepository {
        cache.entries[lyricsCacheKey(track)] = CachedLyrics(lrclib, time.now + 1)
        return LyricsRepository(LrclibClient(OkHttpClient(), server.url("/")), cache, time, others.toList(), preferences)
    }

    @Test fun wordTimingWinsOverTheOrder() = runTest {
        val repository = repository(worded("lrclib"), Fake(LrcRed) { LyricsResult.Loaded(lined("red")) })
        assertEquals(LyricsResult.Loaded(worded("lrclib")), repository.get(track))
        preferences.value = LyricsPreferences(wordsFirst = false)
        assertEquals(LyricsResult.Loaded(lined("red")), repository.get(track))
    }

    @Test fun theOrderDecidesBetweenEquals() = runTest {
        val repository = repository(worded("lrclib"), Fake(LrcRed) { LyricsResult.Loaded(worded("red")) }, Fake(Unison) { LyricsResult.Loaded(worded("unison")) })
        assertEquals(LyricsResult.Loaded(worded("unison")), repository.get(track))
        preferences.value = LyricsPreferences(order = listOf(Lrclib, LrcRed, Unison))
        assertEquals(LyricsResult.Loaded(worded("lrclib")), repository.get(track))
    }

    @Test fun anAnswerThatCannotBeBeatenIsNotKeptWaiting() = runTest {
        preferences.value = LyricsPreferences(order = listOf(Lrclib, LrcRed, Unison))
        assertEquals(LyricsResult.Loaded(worded("lrclib")), repository(worded("lrclib"), Fake(LrcRed, 60_000) { error("late") }).get(track))
        assertEquals(0, currentTime)
    }

    @Test fun aSlowProviderHoldsLyricsUpOnlyShortly() = runTest {
        val repository = repository(worded("lrclib"), Fake(LrcRed, 60_000) { LyricsResult.Loaded(worded("red")) })
        assertEquals(LyricsResult.Loaded(worded("lrclib")), repository.get(track))
        assertEquals(LyricsRepository.BETTER_WAIT_MS, currentTime)
    }

    @Test fun nothingToShowIsWorthTheWait() = runTest {
        assertEquals(LyricsResult.Loaded(lined("red")), repository(Lyrics.Missing, Fake(LrcRed, 9_000) { LyricsResult.Loaded(lined("red")) }).get(track))
    }

    @Test fun oneBrokenProviderCostsNothing() = runTest {
        assertEquals(LyricsResult.Loaded(lined("lrclib")), repository(lined("lrclib"), Fake(LrcRed) { throw IOException("down") }).get(track))
    }

    @Test fun aProviderThatHadEnoughIsLeftAlone() = runTest {
        val red = Fake(LrcRed) { LyricsResult.RateLimited(time.now + 30_000) }
        val repository = repository(lined("lrclib"), red)
        repeat(2) { assertEquals(LyricsResult.Loaded(lined("lrclib")), repository.get(track)) }
        assertEquals(1, red.asked)
    }

    @Test fun providersTurnedOffAreNotAsked() = runTest {
        val red = Fake(LrcRed) { LyricsResult.Loaded(worded("red")) }
        preferences.value = LyricsPreferences(off = setOf(LrcRed))
        assertEquals(LyricsResult.Loaded(lined("lrclib")), repository(lined("lrclib"), red).get(track))
        assertEquals(0, red.asked)
    }

    @Test fun answersAreKeptForEachProvider() = runTest {
        val red = Fake(LrcRed) { LyricsResult.Loaded(worded("red")) }
        val repository = repository(lined("lrclib"), red)
        repeat(2) { assertEquals(LyricsResult.Loaded(worded("red")), repository.get(track)) }
        assertEquals(1, red.asked)
    }

    @Test fun storedListsSurviveNewAndUnknownNames() {
        assertEquals(LyricsPreferences(), LyricsPreferences.of("", "", true))
        assertEquals(listOf(Lrclib, Unison, LrcRed), LyricsPreferences.of("Lrclib,Gone,Unison", "", true).order)
        assertEquals(listOf(Lrclib), LyricsPreferences.of("", "Unison,LrcRed,Lrclib", true).asked)
    }

    @Test fun songsAreToldApart() {
        assertTrue(sameSong(track, "Goosebumps (feat. Kendrick Lamar)", "Travis Scott", 244_000))
        assertTrue(sameSong(TrackInfo("Işık", "Perdenin Ardındakiler", null, 0), "ışık", "PERDENİN ARDINDAKİLER", 5))
        assertFalse(sameSong(track, "goosebumps", "Someone", 244_000))
        assertFalse(sameSong(track, "goosebumps", "Travis Scott, HVME", 163_000))
        assertFalse(sameSong(track, "antidote", "Travis Scott", 244_000))
    }

    private fun respond(body: String, code: Int = 200) = server.enqueue(MockResponse.Builder().code(code).body(body).build())
    private fun song(isrc: String, seconds: Int, timing: String) =
        """{"isrc":"$isrc","track_name":"Goosebumps","artist_name":"Travis Scott","duration":$seconds,"timing_type":"$timing","lyricsUrl":"https://elsewhere.example/x"}"""

    @Test fun lrcRedPrefersWordsThenTheClosestLength() = runTest {
        respond("""{"results":[${song("USSM11607551", 244, "line")},${song("USSM11607552", 246, "word")},${song("USSM11607553", 244, "word")},${song("USSM11607554", 163, "word")}]}""")
        respond(ttml("""<p begin="1" end="2" ttm:agent="v1">a</p><p begin="2" end="3" ttm:agent="v2">b</p>"""))
        val found = (LrcRedClient(OkHttpClient(), time, server.url("/")).find(track) as LyricsResult.Loaded).lyrics as Lyrics.Timed
        val asked = server.takeRequest().url
        assertEquals("Travis Scott", asked.queryParameter("artist"))
        assertEquals("/s/USSM11607553.ttml", server.takeRequest().url.encodedPath)
        assertEquals(listOf(false, true), found.lines.map { it.second })
        assertEquals(LyricsOrigin(LrcRed, listOf("Ann", "Bo"), "https://lrc.red/s/USSM11607553"), found.origin)
    }

    @Test fun lrcRedIsAskedAgainWithoutTheArtist() = runTest {
        repeat(2) { respond("""{"results":[]}""") }
        assertEquals(LyricsResult.Loaded(Lyrics.Missing), LrcRedClient(OkHttpClient(), time, server.url("/")).find(track))
        server.takeRequest()
        assertEquals(null, server.takeRequest().url.queryParameter("artist"))
    }

    @Test fun unisonNamesWhoSharedTheLyrics() = runTest {
        respond("""{"success":true,"data":{"videoId":"v/1","song":"goosebumps","artist":"Travis Scott","lyrics":"[00:01.00]a","format":"lrc","submitter":{"keyId":"k","displayName":"Mo"}}}""")
        val found = (UnisonClient(OkHttpClient(), time, server.url("/")).find(track) as LyricsResult.Loaded).lyrics as Lyrics.Timed
        assertEquals("a", found.lines.single().text)
        assertEquals(LyricsOrigin(Unison, emptyList(), "https://unison.betterlyrics.org/song/v%2F1", "Mo", "https://unison.betterlyrics.org/curator/k"), found.origin)
    }

    @Test fun unknownSongsAreMissingAndTooManyRequestsWait() = runTest {
        val unison = UnisonClient(OkHttpClient(), time, server.url("/"))
        respond("{}", 404)
        assertEquals(LyricsResult.Loaded(Lyrics.Missing), unison.find(track))
        respond("", 429)
        assertEquals(LyricsResult.RateLimited(time.now + LyricsRepository.DEFAULT_RETRY_MS), unison.find(track))
    }

    @Test fun lrcRedIsSearchedAndLoadedByItsIsrc() = runTest {
        val red = LrcRedClient(OkHttpClient(), time, server.url("/"))
        respond("""{"results":[${song("USSM11607553", 244, "word")},${song("USSM11607554", 163, "line")},${song("USSM11607555", 163, "none")},${song("bad", 1, "word")}]}""")
        val found = (red.search("goosebumps", track) as LyricsSearchResult.Found).candidates
        assertEquals("goosebumps", server.takeRequest().url.queryParameter("q"))
        assertEquals(listOf(LyricsTiming.Word, LyricsTiming.Line, LyricsTiming.Plain), found.map { it.timing })
        assertEquals(setOf(LrcRed), found.map { it.provider }.toSet())
        respond(ttml("""<p begin="1" end="2">a</p>"""))
        val lyrics = (red.load(found.first()) as LyricsResult.Loaded).lyrics as Lyrics.Timed
        assertEquals("/s/USSM11607553.ttml", server.takeRequest().url.encodedPath)
        assertEquals("https://lrc.red/s/USSM11607553", lyrics.origin.page)
    }

    @Test fun unisonLeavesOutWhatHardlyMatches() = runTest {
        val unison = UnisonClient(OkHttpClient(), time, server.url("/"))
        fun hit(id: Int, match: Double) = """{"id":$id,"song":"goosebumps","artist":"Travis Scott","album":null,"duration":244,"syncType":"richsync","matchScore":$match}"""
        respond("""{"success":true,"data":[${hit(5, 1.0)},${hit(6, 0.5)}]}""")
        val found = (unison.search("goosebumps", track) as LyricsSearchResult.Found).candidates.single()
        assertEquals("/lyrics/search?q=goosebumps", server.takeRequest().url.run { "$encodedPath?$encodedQuery" })
        assertEquals(LyricsCandidate(-5, "goosebumps", "Travis Scott", null, 244_000, null, Unison, LyricsTiming.Word), found)
        respond("""{"success":true,"data":{"videoId":"v","song":"x","artist":"y","lyrics":"[00:01.00]a","format":"lrc"}}""")
        assertEquals("a", ((unison.load(found) as LyricsResult.Loaded).lyrics as Lyrics.Timed).lines.single().text)
        assertEquals("/lyrics/5", server.takeRequest().url.encodedPath)
    }

    private class Searched(override val id: LyricsProviderId, val answer: () -> LyricsSearchResult) : LyricsProvider {
        var asked = 0
        override suspend fun find(track: TrackInfo) = LyricsResult.Loaded(Lyrics.Missing)
        override suspend fun search(text: String, track: TrackInfo): LyricsSearchResult { asked++; return answer() }
        override suspend fun load(candidate: LyricsCandidate): LyricsResult = if (candidate.id == 1L) LyricsResult.Loaded(Lyrics.Plain("words")) else throw IOException("down")
    }

    private fun candidate(id: Long, provider: LyricsProviderId, timing: LyricsTiming) = LyricsCandidate(id, "goosebumps", "Travis Scott", null, 244_000, null, provider, timing)

    @Test fun aSearchAsksEveryProviderAndNamesTheSilentOnes() = runBlocking { // the server answers in real time, which a test clock would skip
        respond("[]")
        val repository = repository(Lyrics.Missing, Searched(Unison) { throw IOException("down") }, Searched(LrcRed) {
            LyricsSearchResult.Found(listOf(candidate(1, LrcRed, LyricsTiming.Line), candidate(2, LrcRed, LyricsTiming.Word)))
        })
        val found = repository.search("a", track) as LyricsSearchResult.Found
        assertEquals(listOf(2L, 1L), found.candidates.map { it.id })
        assertEquals(listOf(Unison), found.silent)
        assertEquals(Lyrics.Plain("words"), repository.load(found.candidates[1]))
        assertEquals(null, repository.load(found.candidates[0]))
    }

    @Test fun aSearchLeavesProvidersTurnedOffAlone() = runBlocking { // the server answers in real time, which a test clock would skip
        preferences.value = LyricsPreferences(off = setOf(LrcRed))
        respond("[]")
        val red = Searched(LrcRed) { error("asked") }
        assertEquals(LyricsSearchResult.Found(emptyList()), repository(Lyrics.Missing, red).search("a", track))
        assertEquals(0, red.asked)
    }

    /** What earlier versions kept has neither singers nor an origin. */
    @Test fun olderCachedLyricsStillRead() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val old = """{"type":"com.lechixy.lyri.data.lyrics.Lyrics.Timed","lines":[{"text":"a","startMs":0,"endMs":9}]}"""
        assertEquals(lined("a"), json.decodeFromString<Lyrics>(old))
        val sung = Lyrics.Timed(listOf(LyricLine("a", 0, 9, second = true)), LyricsOrigin(LrcRed, listOf("Ann")))
        assertEquals(sung, json.decodeFromString<Lyrics>(json.encodeToString<Lyrics>(sung)))
    }
}
