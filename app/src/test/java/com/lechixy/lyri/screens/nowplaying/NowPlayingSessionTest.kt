package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.EmphasisSource
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.PlainEmphasis
import com.lechixy.lyri.data.emphasis.layered
import com.lechixy.lyri.data.emphasis.plainEmphasis
import com.lechixy.lyri.data.tunnel.TunnelUnit
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.resource
import kotlinx.coroutines.test.advanceUntilIdle
import com.lechixy.lyri.data.lyrics.CreditsSource
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.LyricsResult
import com.lechixy.lyri.data.lyrics.LyricsSource
import com.lechixy.lyri.data.lyrics.TrackInfo
import com.lechixy.lyri.data.lyrics.LyricsCandidate
import com.lechixy.lyri.data.lyrics.LyricsSearch
import com.lechixy.lyri.data.lyrics.LyricsSearchResult
import com.lechixy.lyri.data.lyrics.SongChoice
import com.lechixy.lyri.data.lyrics.SongChoices
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.playback.PlaybackSource
import com.lechixy.lyri.data.playback.PlaybackSourceState
import com.lechixy.lyri.testing.FakeTimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import com.lechixy.lyri.data.lyrics.LyricsOrigin
import com.lechixy.lyri.data.lyrics.LyricsProviderId
import com.lechixy.lyri.data.romanize.RomanizationSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingSessionTest {
    private val dispatcher = StandardTestDispatcher()
    private val time = FakeTimeSource(now = 0)
    private val source = FakePlaybackSource()
    private val lyrics = FakeLyricsSource()
    private var emphasis: EmphasisSource = ImmediateEmphasis(LyricEmphasis(ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!))

    private val credits = FakeCredits()
    private val choices = FakeSongChoices()
    private val finder = FakeSearch()

    private val romanizer = FakeRomanizer()

    private val translations = MutableStateFlow(emptyMap<String, String>())
    private val translator = object : com.lechixy.lyri.data.translate.TranslationSource {
        override fun of(lines: List<String>) = translations
    }

    private fun model() = NowPlayingSession(source, lyrics, time, emphasis, credits, choices, finder, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), romanizer, translator)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun track(title: String, positionMs: Long = 0) =
        NowPlaying(PlaybackOrigin.MediaSession("pkg"), title, "A", null, 60_000, positionMs, 0, 1f, null)

    private fun TestScope.collect(viewModel: NowPlayingSession): List<NowPlayingUiState> {
        val states = mutableListOf<NowPlayingUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect { states += it } }
        return states
    }

    @Test fun noPermissionPassesThrough() = runTest(dispatcher) {
        source.state.value = PlaybackSourceState.NoPermission
        val vm = model()
        val states = collect(vm)
        runCurrent()
        assertEquals(NowPlayingUiState.NoPermission, states.last())
    }

    /** Some players drop their song for a moment before the next one; the page must not flash empty. */
    @Test fun shortGapBetweenSongsIsNotIdle() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Missing)
        lyrics.results["U"] = LyricsResult.Loaded(Lyrics.Missing)
        val states = collect(model())
        fun titles() = states.map { (it as? NowPlayingUiState.Playing)?.nowPlaying?.title }.fold(listOf<String?>()) { all, t -> if (all.lastOrNull() == t && all.isNotEmpty()) all else all + t }
        source.state.value = PlaybackSourceState.Active(track("T"))
        advanceTimeBy(100)
        source.state.value = PlaybackSourceState.Idle
        advanceTimeBy(300)
        source.state.value = PlaybackSourceState.Active(track("U"))
        advanceTimeBy(1_000)
        assertEquals(listOf(null, "T", "U"), titles())
        source.state.value = PlaybackSourceState.Idle
        advanceTimeBy(1_000)
        assertEquals(NowPlayingUiState.Idle, states.last())
    }

    /** Words added in the library must show on the song that is playing. */
    @Test fun aChangedLibraryFindsTheWordsAnew() = runTest(dispatcher) {
        val changed = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(replay = 1).also { it.tryEmit(Unit) }
        var engine = LyricEmphasis(ThemeCatalog.EMPTY)
        emphasis = object : EmphasisSource by ImmediateEmphasis(engine) {
            override val changes = changed
            override suspend fun row(row: LyricRow.Line) = engine.layered(row)
        }
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("love", 0, 1_000))))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        fun cues() = ((states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed).rows.filterIsInstance<LyricRow.Line>().first().cues.size
        advanceTimeBy(1_000)
        assertEquals(0, cues())
        engine = LyricEmphasis(ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!)
        changed.tryEmit(Unit)
        advanceTimeBy(1_000)
        assertEquals(1, cues())
    }

    /** Access granted in system settings must be seen when the user comes back to Now Playing. */
    @Test fun resumeRechecksPermission() = runTest(dispatcher) {
        val vm = model()
        vm.onResume()
        assertEquals(1, source.permissionRefreshes)
    }

    @Test fun loadingThenTimedRows() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("hi", 0, 1000))))
        lyrics.delays["T"] = 100
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        runCurrent()
        assertEquals(LyricsUiState.Loading, (states.last() as NowPlayingUiState.Playing).lyrics)
        advanceTimeBy(101)
        val timed = (states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed
        assertEquals("hi", (timed.rows.first() as LyricRow.Line).line.text)
    }

    /** The words show at once; who wrote them is added when it is found, and is not looked up again. */
    @Test fun writersFollowTheLyrics() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("hi", 0, 1000))))
        credits.names = listOf("Aysel", "Attila")
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        fun timed() = (states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed
        runCurrent()
        assertEquals(null, timed().writers)
        val rows = timed().rows
        advanceTimeBy(501)
        assertEquals(listOf("Aysel", "Attila"), timed().writers)
        assertEquals(true, rows === timed().rows) // the same rows, so the list does not start over
        assertEquals(1, credits.calls)
    }

    /** A sheet that names its writers needs no second place to look them up. */
    @Test fun writersOfTheSheetAreEnough() = runTest(dispatcher) {
        val origin = LyricsOrigin(LyricsProviderId.LrcRed, listOf("Aysel"), "https://lrc.red/s/1")
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("hi", 0, 1000)), origin))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        advanceTimeBy(1_000)
        val timed = (states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed
        assertEquals(listOf("Aysel"), timed.writers)
        assertEquals(origin, timed.origin)
        assertEquals(0, credits.calls)
    }

    @Test fun readingsFollowTheLyrics() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("君 (夜)", 0, 1000), LyricLine("hi", 1000, 2000))))
        romanizer.waitMs = 100
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        fun timed() = (states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed
        runCurrent()
        assertEquals(0, timed().romanized.size)
        val rows = timed().rows
        advanceTimeBy(101)
        assertEquals(listOf(listOf("君", "夜", "hi")), romanizer.asked.distinct())
        assertEquals("<君>", timed().romanized["君"]?.text)
        assertEquals(true, rows === timed().rows)
        // A translation that comes later joins them.
        translations.value = mapOf("夜" to "night")
        runCurrent()
        assertEquals("<君>" to "night", timed().romanized["君"]?.text to timed().translated["夜"])
        // Turned off in the settings, they go at once.
        romanizer.on.value = false
        advanceTimeBy(101)
        assertEquals(0, timed().romanized.size)
    }

    /** The user chose other lyrics sources, so the song on the page is looked up again. */
    @Test fun changedSourcesAreAskedAnew() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("old", 0, 1000))))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        advanceTimeBy(1_000)
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("new", 0, 1000))))
        lyrics.changes.emit(Unit)
        advanceTimeBy(1_000)
        val timed = (states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed
        assertEquals("new", timed.rows.filterIsInstance<LyricRow.Line>().first().line.text)
    }

    @Test fun noWritersForAMissingSong() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Missing)
        source.state.value = PlaybackSourceState.Active(track("T"))
        collect(model())
        advanceTimeBy(1_000)
        assertEquals(0, credits.calls)
    }

    /** Coming back from another page must not take the lyrics away and load them again. */
    @Test fun returningToTheSameSongKeepsItsLyrics() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("hi", 0, 1000))))
        lyrics.delays["T"] = 100
        source.state.value = PlaybackSourceState.Active(track("T"))
        val vm = model()
        val visit = launch { vm.uiState.collect { } }
        advanceTimeBy(200)
        visit.cancel()
        advanceTimeBy(10_000)
        val states = collect(vm)
        advanceTimeBy(200)
        assertEquals(emptyList<NowPlayingUiState>(), states.filter { (it as? NowPlayingUiState.Playing)?.lyrics !is LyricsUiState.Timed })
    }

    @Test fun staleLyricsAreDroppedWhenTrackChanges() = runTest(dispatcher) {
        lyrics.results["A"] = LyricsResult.Loaded(Lyrics.Plain("lines of A"))
        lyrics.results["B"] = LyricsResult.Loaded(Lyrics.Plain("lines of B"))
        lyrics.delays["A"] = 1_000
        lyrics.delays["B"] = 100
        source.state.value = PlaybackSourceState.Active(track("A"))
        val states = collect(model())
        advanceTimeBy(500)
        source.state.value = PlaybackSourceState.Active(track("B"))
        advanceTimeBy(2_000)
        assertFalse(states.any { (it as? NowPlayingUiState.Playing)?.lyrics == LyricsUiState.Plain("lines of A") })
        val last = states.last() as NowPlayingUiState.Playing
        assertEquals("B", last.nowPlaying.title)
        assertEquals(LyricsUiState.Plain("lines of B"), last.lyrics)
    }

    @Test fun positionUpdateDoesNotRefetch() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Plain("x"))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        runCurrent()
        source.state.value = PlaybackSourceState.Active(track("T", positionMs = 30_000))
        runCurrent()
        assertEquals(1, lyrics.calls)
        assertEquals(30_000L, (states.last() as NowPlayingUiState.Playing).nowPlaying.positionMs)
    }

    @Test fun rateLimitedRetriesAtRetryAt() = runTest(dispatcher) {
        lyrics.queue += LyricsResult.RateLimited(retryAt = 5_000)
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Plain("x"))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        runCurrent()
        assertEquals(LyricsUiState.RateLimited(5_000), (states.last() as NowPlayingUiState.Playing).lyrics)
        advanceTimeBy(4_999)
        assertEquals(1, lyrics.calls)
        advanceTimeBy(2)
        assertEquals(2, lyrics.calls)
        assertEquals(LyricsUiState.Plain("x"), (states.last() as NowPlayingUiState.Playing).lyrics)
    }

    @Test fun timedLyricsCarryCues() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("my love", 0, 1000))))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        advanceUntilIdle()
        val timed = (states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed
        assertEquals(listOf("love"), (timed.rows.first() as LyricRow.Line).cues.map { it.theme })
    }

    /** A matcher failure must not take the lyrics down with it: they show without highlights. */
    @Test fun emphasisFailureStillShowsLyrics() = runTest(dispatcher) {
        emphasis = object : EmphasisSource {
            override suspend fun row(row: LyricRow.Line): LyricRow.Line = throw IndexOutOfBoundsException("broken row")
            override suspend fun plain(text: String) = throw IndexOutOfBoundsException("broken row")
            override suspend fun tunnel(lines: List<LyricLine>) = throw IndexOutOfBoundsException("broken row")
            override suspend fun styles(themes: Set<String>) = emptyMap<String, com.lechixy.lyri.data.emphasis.ThemeStyle>()
        }
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("my love", 0, 1000))))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        advanceUntilIdle()
        val timed = (states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed
        assertEquals("my love", (timed.rows.first() as LyricRow.Line).line.text)
    }

    /** Without theme data the lyrics still show, only without highlights. */
    @Test fun missingCatalogStillShowsLyrics() = runTest(dispatcher) {
        emphasis = ImmediateEmphasis(LyricEmphasis(ThemeCatalog.EMPTY))
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Timed(listOf(LyricLine("my love", 0, 1000))))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val states = collect(model())
        advanceUntilIdle()
        val timed = (states.last() as NowPlayingUiState.Playing).lyrics as LyricsUiState.Timed
        val row = timed.rows.first() as LyricRow.Line
        assertEquals("my love", row.line.text)
        assertEquals(emptyList<Cue>(), row.cues)
    }

    private fun timed(text: String) = Lyrics.Timed(listOf(LyricLine(text, 0, 1000)))
    private val List<NowPlayingUiState>.playing get() = last() as NowPlayingUiState.Playing
    private val NowPlayingUiState.Playing.words get() = (((lyrics as LyricsUiState.Timed).rows.first()) as LyricRow.Line).line.text

    /** The page must not wait for the player, whose old position is still the last one it told. */
    @Test fun seekShowsAtOnceThenFollowsThePlayer() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Plain("x"))
        source.state.value = PlaybackSourceState.Active(track("T", positionMs = 1_000))
        val vm = model()
        val states = collect(vm)
        runCurrent()
        time.realtime = 500
        vm.seekTo(40_000)
        runCurrent()
        assertEquals(listOf<PlaybackCommand>(PlaybackCommand.SeekTo(40_000)), source.sent)
        assertEquals(40_100L, states.playing.nowPlaying.positionAt(600))
        source.state.value = PlaybackSourceState.Active(track("T", positionMs = 39_950).copy(anchorRealtime = 700))
        runCurrent()
        assertEquals(39_950L, states.playing.nowPlaying.positionAt(700))
    }

    @Test fun refusedSeekGoesBack() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Plain("x"))
        source.state.value = PlaybackSourceState.Active(track("T", positionMs = 1_000))
        val vm = model()
        val states = collect(vm)
        runCurrent()
        vm.seekTo(90_000)
        runCurrent()
        assertEquals(60_000L, states.playing.nowPlaying.positionMs) // the song's end
        advanceTimeBy(2_100)
        assertEquals(1_000L, states.playing.nowPlaying.positionMs)
    }

    @Test fun lyricsTimingIsKeptPerSong() = runTest(dispatcher) {
        lyrics.results["A"] = LyricsResult.Loaded(timed("a"))
        lyrics.results["B"] = LyricsResult.Loaded(timed("b"))
        source.state.value = PlaybackSourceState.Active(track("A"))
        val vm = model()
        val states = collect(vm)
        runCurrent()
        repeat(3) { vm.shiftLyrics(100) }
        runCurrent()
        assertEquals(300L, states.playing.offsetMs)
        source.state.value = PlaybackSourceState.Active(track("B"))
        runCurrent()
        assertEquals(0L, states.playing.offsetMs)
        source.state.value = PlaybackSourceState.Active(track("A"))
        runCurrent()
        assertEquals(300L, states.playing.offsetMs)
        assertEquals(300L, choices.kept.values.single().offsetMs)
        vm.resetLyricsTiming()
        runCurrent()
        assertEquals(0L, states.playing.offsetMs)
    }

    @Test fun chosenLyricsReplaceTheFoundOnesAndStay() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(timed("wrong"))
        val right = LyricsCandidate(7, "T", "A", null, 60_000, timed("right"))
        finder.answers["T A"] = LyricsSearchResult.Found(listOf(right))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val vm = model()
        val states = collect(vm)
        runCurrent()
        vm.shiftLyrics(500)
        vm.openSearch()
        runCurrent()
        assertEquals(LyricsSearchResult.Found(listOf(right)), vm.search.value?.result)
        vm.chooseLyrics(right)
        runCurrent()
        assertEquals(null, vm.search.value)
        assertEquals("right", states.playing.words)
        assertEquals(0L, states.playing.offsetMs) // the shift belonged to the other lyrics

        // Another start of the app, then back to the automatic ones.
        val again = model()
        val later = collect(again)
        runCurrent()
        assertEquals("right", later.playing.words)
        again.openSearch()
        assertEquals(7L, again.search.value?.chosenId)
        again.chooseLyrics(null)
        runCurrent()
        assertEquals("wrong", later.playing.words)
        assertEquals(SongChoice(), choices.kept.values.single())
    }

    /** Some providers tell only about lyrics when searched; picking them fetches them, and a failure keeps the search open. */
    @Test fun pickedLyricsAreFetchedWhenTheSearchHadNone() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(timed("wrong"))
        val far = LyricsCandidate(9, "T", "A", null, 60_000, null)
        finder.answers["T A"] = LyricsSearchResult.Found(listOf(far))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val vm = model()
        val states = collect(vm)
        runCurrent()
        vm.openSearch()
        runCurrent()
        vm.chooseLyrics(far)
        assertEquals(9L, vm.search.value?.loadingId)
        runCurrent()
        assertEquals(9L, vm.search.value?.failedId)
        assertEquals("wrong", states.playing.words)
        finder.loads[9] = timed("far")
        vm.chooseLyrics(far)
        runCurrent()
        assertEquals(null, vm.search.value)
        assertEquals("far", states.playing.words)
    }

    /** The next song's lyrics are there as it begins, and give way only to others found with its length. */
    @Test fun theNextSongsLyricsAreLoadedAhead() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(timed("now"))
        lyrics.results["U"] = LyricsResult.Loaded(timed("early"))
        val next = TrackInfo("U", "A", null, 0)
        source.state.value = PlaybackSourceState.Active(track("T").copy(next = next))
        val states = collect(model())
        advanceTimeBy(1_000)
        assertEquals(1, lyrics.calls)
        advanceTimeBy(PRELOAD_AFTER_MS)
        assertEquals(2, lyrics.calls)
        assertEquals("now", states.playing.words)
        lyrics.delays["U"] = 2_000
        source.state.value = PlaybackSourceState.Active(track("U"))
        runCurrent()
        assertEquals("early", states.playing.words)
        val shown = states.playing.lyrics
        advanceTimeBy(3_000)
        assertEquals(3, lyrics.calls)
        assertEquals("the same lyrics are not built again", true, (shown as LyricsUiState.Timed).rows === (states.playing.lyrics as LyricsUiState.Timed).rows)
    }

    @Test fun lyricsLoadedAheadGiveWayToBetterOnesOnly() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(timed("now"))
        lyrics.results["U"] = LyricsResult.Loaded(timed("early"))
        source.state.value = PlaybackSourceState.Active(track("T").copy(next = TrackInfo("U", "A", null, 0)))
        val vm = model()
        val states = collect(vm)
        advanceTimeBy(PRELOAD_AFTER_MS + 1_000)
        lyrics.results["U"] = LyricsResult.Failed("offline")
        source.state.value = PlaybackSourceState.Active(track("U"))
        advanceTimeBy(1_000)
        assertEquals("early", states.playing.words)
        source.state.value = PlaybackSourceState.Active(track("T"))
        advanceTimeBy(1_000)
        lyrics.results["U"] = LyricsResult.Loaded(timed("right"))
        source.state.value = PlaybackSourceState.Active(track("U"))
        advanceTimeBy(1_000)
        assertEquals("right", states.playing.words)
    }

    @Test fun ownLyricsReplaceThoseFound() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(timed("wrong"))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val vm = model()
        val states = collect(vm)
        runCurrent()
        vm.openSearch()
        runCurrent()
        assertEquals(false, vm.useOwnLyrics("[ar:Nobody]"))
        assertEquals("wrong", states.playing.words)
        assertEquals(true, vm.useOwnLyrics("[00:00.00]mine"))
        runCurrent()
        assertEquals(null, vm.search.value)
        assertEquals("mine", states.playing.words)
        // Others may take their place again.
        vm.openSearch()
        runCurrent()
        vm.chooseLyrics(null)
        runCurrent()
        assertEquals("wrong", states.playing.words)
    }

    /** The studio's times stay with the user until they say that everyone may have them. */
    @Test fun aSongIsTimedAndSentOnlyWhenAsked() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Plain("bir\n\niki"))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val vm = model()
        val states = collect(vm)
        runCurrent()
        val sent = ArrayList<String>()
        var works = false
        val studio = TimingStudio(vm, { _, draft -> sent += draft.toLrc(); works }, backgroundScope)
        studio.open()
        assertEquals(listOf("bir", "iki"), studio.state.value?.draft?.lines)
        assertEquals(PlaybackCommand.SeekTo(0), source.sent.last())
        studio.line(1_000)
        // Closed by accident, it goes on where it was.
        studio.close()
        assertEquals(null, studio.state.value)
        studio.open()
        assertEquals(PlaybackCommand.SeekTo(1_000), source.sent.last())
        studio.save()
        assertEquals(false, studio.state.value?.saved)
        studio.line(2_000)
        studio.publish()
        runCurrent()
        assertEquals(emptyList<String>(), sent)
        studio.save()
        runCurrent()
        assertEquals(true, studio.state.value?.saved)
        val shown = states.playing.lyrics as LyricsUiState.Timed
        assertEquals(listOf(1_000L, 2_000L), shown.rows.filterIsInstance<LyricRow.Line>().map { it.line.startMs })
        assertEquals(emptyList<String>(), sent)
        studio.publish()
        runCurrent()
        assertEquals(Sending.Failed, studio.state.value?.sending)
        works = true
        studio.publish()
        runCurrent()
        assertEquals(Sending.Sent, studio.state.value?.sending)
        // Once is enough.
        studio.publish()
        runCurrent()
        assertEquals(2, sent.size)
    }

    /** lrclib finds nothing when the artist is spelled another way, so the title alone is tried too. */
    @Test fun searchFallsBackToTheTitle() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(Lyrics.Missing)
        val found = LyricsSearchResult.Found(listOf(LyricsCandidate(1, "T", "B", null, 0, Lyrics.Plain("x"))))
        finder.answers["T"] = found
        source.state.value = PlaybackSourceState.Active(track("T"))
        val vm = model()
        collect(vm)
        runCurrent()
        vm.openSearch()
        runCurrent()
        assertEquals("T", vm.search.value?.query)
        assertEquals(found, vm.search.value?.result)
    }

    /** The song may end while the user reads the results; the choice is still for the one they searched. */
    @Test fun choiceGoesToTheSearchedSong() = runTest(dispatcher) {
        lyrics.results["T"] = LyricsResult.Loaded(timed("t"))
        lyrics.results["U"] = LyricsResult.Loaded(timed("u"))
        source.state.value = PlaybackSourceState.Active(track("T"))
        val vm = model()
        val states = collect(vm)
        runCurrent()
        vm.openSearch()
        source.state.value = PlaybackSourceState.Active(track("U"))
        runCurrent()
        vm.chooseLyrics(LyricsCandidate(7, "T", "A", null, 0, timed("right")))
        runCurrent()
        assertEquals("u", states.playing.words)
        source.state.value = PlaybackSourceState.Active(track("T"))
        runCurrent()
        assertEquals("right", states.playing.words)
    }
}

private class FakeSongChoices : SongChoices {
    val kept = mutableMapOf<String, SongChoice>()
    override suspend fun get(key: String) = kept[key] ?: SongChoice()
    override suspend fun put(key: String, choice: SongChoice) { kept[key] = choice }
}

private class FakeSearch : LyricsSearch {
    val answers = mutableMapOf<String, LyricsSearchResult>()
    val loads = mutableMapOf<Long, Lyrics>()
    override suspend fun search(text: String, track: TrackInfo) = answers[text] ?: LyricsSearchResult.Found(emptyList())
    override suspend fun load(candidate: LyricsCandidate) = candidate.lyrics ?: loads[candidate.id]
}

private class FakePlaybackSource : PlaybackSource {
    val sent = mutableListOf<PlaybackCommand>()
    override fun send(origin: PlaybackOrigin, command: PlaybackCommand) { sent += command }
    override val state = MutableStateFlow<PlaybackSourceState>(PlaybackSourceState.Idle)
    var permissionRefreshes = 0
    override fun refreshPermission() { permissionRefreshes++ }
}

private class FakeRomanizer : RomanizationSource {
    val asked = mutableListOf<List<String>>()
    val on = MutableStateFlow(true)
    var waitMs = 0L
    override fun of(lines: List<String>) = on.map { on ->
        asked += lines
        delay(waitMs)
        if (on) lines.filter { line -> line.any { it.code > 0x3000 } }.associateWith { com.lechixy.lyri.data.romanize.Romanized("<$it>") } else emptyMap()
    }
}

private class FakeLyricsSource : LyricsSource {
    override val changes = MutableSharedFlow<Unit>()
    val results = mutableMapOf<String, LyricsResult>()
    val delays = mutableMapOf<String, Long>()
    val queue = ArrayDeque<LyricsResult>()
    var calls = 0
    override suspend fun get(track: TrackInfo): LyricsResult {
        calls++
        delays[track.title]?.let { delay(it) }
        return queue.removeFirstOrNull() ?: results.getValue(track.title)
    }
}

/** Prepares cues on the caller's thread, so tests run them on the test scheduler. */
private class ImmediateEmphasis(private val emphasis: LyricEmphasis) : EmphasisSource {
    override suspend fun row(row: LyricRow.Line) = emphasis.layered(row)
    override suspend fun plain(text: String) = emphasis.plainEmphasis(text)
    override suspend fun tunnel(lines: List<LyricLine>) = emphasis.tunnelUnits(lines)
    override suspend fun styles(themes: Set<String>) = themes.mapNotNull { id -> emphasis.style(id)?.let { id to it } }.toMap()
}

private class FakeCredits : CreditsSource {
    var names: List<String>? = null
    var calls = 0
    override suspend fun writers(track: TrackInfo): List<String>? {
        calls++
        delay(500)
        return names
    }
}
