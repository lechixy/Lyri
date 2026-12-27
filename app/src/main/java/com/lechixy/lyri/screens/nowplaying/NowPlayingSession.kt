package com.lechixy.lyri.screens.nowplaying

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.emphasis.EmphasisSource
import com.lechixy.lyri.data.lyrics.CreditsSource
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.LyricsCandidate
import com.lechixy.lyri.data.lyrics.LyricsSearch
import com.lechixy.lyri.data.lyrics.LyricsSearchResult
import com.lechixy.lyri.data.lyrics.SongChoice
import com.lechixy.lyri.data.lyrics.SongChoices
import com.lechixy.lyri.data.lyrics.searchText
import com.lechixy.lyri.data.lyrics.TrackInfo
import com.lechixy.lyri.data.lyrics.ownLyrics
import com.lechixy.lyri.data.playback.isLikely
import com.lechixy.lyri.data.lyrics.ownLyricsId
import com.lechixy.lyri.data.lyrics.songChoiceKey
import com.lechixy.lyri.data.lyrics.songTitle
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.lyrics.LyricsResult
import com.lechixy.lyri.data.lyrics.LyricsSource
import com.lechixy.lyri.data.lyrics.lyricRows
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackSource
import com.lechixy.lyri.data.playback.PlaybackSourceState
import com.lechixy.lyri.data.playback.isSameTrack
import com.lechixy.lyri.data.playback.track
import com.lechixy.lyri.data.romanize.NoRomanization
import com.lechixy.lyri.data.romanize.RomanizationSource
import com.lechixy.lyri.data.romanize.Romanized
import com.lechixy.lyri.data.translate.LanguageDownload
import com.lechixy.lyri.data.translate.NoTranslation
import com.lechixy.lyri.data.translate.TranslationSource
import com.lechixy.lyri.util.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

private const val IDLE_AFTER_MS = 700L
/** How long a seek shows before the player confirms it; one that never does has refused it. */
private const val SEEK_WAIT_MS = 2_000L
/** The queue is often still changed as a song begins, and the song's own lyrics come first. */
internal const val PRELOAD_AFTER_MS = 5_000L
internal const val MAX_OFFSET_MS = 15_000L

private class Shown(val song: NowPlaying, val lyricsId: Long?, val lyrics: LyricsUiState)
private class Seek(val song: NowPlaying, val positionMs: Long, val at: Long)

/** The song playing now with its lyrics. The app has one, which the page, picture-in-picture and the overlay all show. */
@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingSession(
    private val source: PlaybackSource,
    private val lyrics: LyricsSource,
    private val time: TimeSource,
    private val emphasis: EmphasisSource,
    private val credits: CreditsSource,
    private val choices: SongChoices,
    private val finder: LyricsSearch,
    /** Runs on the main thread. */
    private val scope: CoroutineScope,
    private val romanizer: RomanizationSource = NoRomanization,
    private val translator: TranslationSource = NoTranslation,
) {
    /** The languages that a translation waits for; null while there are none. */
    val languageDownload: Flow<LanguageDownload?> = translator.downloading

    /** Lets the languages that wait for Wi-Fi be downloaded over mobile data. */
    fun downloadOverMobile() = translator.downloadOverMobile()

    private val retries = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The lyrics shown last. The flow stops while another page is open; coming back must not load them again. */
    private var latest: Shown? = null

    /** The lyrics of the song that is to come. Its length was not known, so they may be those of another recording. */
    private var ahead: Pair<TrackInfo, Lyrics>? = null

    private val seeking = MutableStateFlow<Seek?>(null)

    /** The choice for the song on the page, with that song's key. */
    private val choice = MutableStateFlow<Pair<String, SongChoice>?>(null)
    private val saves = Channel<Pair<String, SongChoice>>(Channel.UNLIMITED)

    private val searching = MutableStateFlow<LyricsSearchState?>(null)
    /** The search for other lyrics; null while it is closed. */
    val search: StateFlow<LyricsSearchState?> = searching.asStateFlow()
    private var searchJob: Job? = null

    init {
        // One at a time, so the last change is the one that stays.
        scope.launch {
            for ((key, value) in saves) try {
                choices.put(key, value)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // A broken database costs only the memory of it.
            }
        }
    }

    init {
        // The library changed: the lyrics on the page get their themed words anew.
        scope.launch { emphasis.changes.drop(1).collect { retry() } }
        // Another provider may have better lyrics, or the user turned off the one they are from.
        scope.launch { lyrics.changes.collect { retry() } }
        scope.launch {
            choices.restored.collect {
                val key = choice.value?.first ?: return@collect
                val restored = choices.get(key)
                choice.update { if (it?.first == key) key to restored else it }
            }
        }
    }

    /** Lyrics are fetched once per track; position updates of the same track only refresh [NowPlaying]. */
    val uiState: StateFlow<NowPlayingUiState> = source.state
        .distinctUntilChanged(::sameTrackState)
        .flatMapLatest { state ->
            when (state) {
                PlaybackSourceState.NoPermission -> flowOf(NowPlayingUiState.NoPermission)
                PlaybackSourceState.Idle -> flow {
                    // Some players drop their song for a moment before the next one.
                    delay(IDLE_AFTER_MS)
                    emit(NowPlayingUiState.Idle)
                }
                is PlaybackSourceState.Active -> {
                    val chosen = choiceOf(state.nowPlaying)
                    val lyrics = chosen.distinctUntilChangedBy { it.lyricsId }.flatMapLatest { lyricsFor(state.nowPlaying, it) }.explained()
                    val playing = combine(updatesOf(state.nowPlaying), lyrics, chosen) { nowPlaying, shown, choice ->
                        NowPlayingUiState.Playing(nowPlaying, shown, choice.offsetMs)
                    }
                    merge(playing, preload(state.nowPlaying))
                }
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), NowPlayingUiState.Idle)

    /** The user may have granted or revoked notification access while away. */
    fun onResume() {
        source.refreshPermission()
    }

    fun retry() {
        latest = null
        ahead = null
        retries.tryEmit(Unit)
    }

    private fun playing(): NowPlaying? = (source.state.value as? PlaybackSourceState.Active)?.nowPlaying

    fun send(command: PlaybackCommand) {
        source.send((playing() ?: return).origin, command)
    }

    /** Moves the song to [positionMs]. The page shows it at once; the player's own word follows. */
    fun seekTo(positionMs: Long) {
        val song = playing() ?: return
        val target = positionMs.coerceIn(0, if (song.durationMs > 0) song.durationMs else Long.MAX_VALUE)
        val seek = Seek(song, target, time.elapsedRealtime())
        seeking.value = seek
        source.send(song.origin, PlaybackCommand.SeekTo(target))
        scope.launch {
            delay(SEEK_WAIT_MS)
            seeking.compareAndSet(seek, null)
        }
    }

    /** Shows this song's lyrics [deltaMs] later than now, and remembers it. */
    fun shiftLyrics(deltaMs: Long) = changeChoice { it.copy(offsetMs = (it.offsetMs + deltaMs).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)) }

    fun resetLyricsTiming() = changeChoice { it.copy(offsetMs = 0) }

    private fun changeChoice(change: (SongChoice) -> SongChoice) {
        val (key, current) = choice.value ?: return
        if (playing()?.let { songChoiceKey(it.track()) } != key) return
        val changed = key to change(current)
        choice.value = changed
        saves.trySend(changed)
    }

    /** Opens the search for other lyrics and looks for the song on the page. */
    fun openSearch() {
        val song = playing() ?: return
        val chosen = choice.value?.takeIf { it.first == songChoiceKey(song.track()) }?.second
        val text = searchText(song.track())
        find(LyricsSearchState(song, text, chosen?.lyricsId), songTitle(song.title).takeIf { it != text })
    }

    fun search(text: String) {
        val open = searching.value ?: return
        if (text.isNotBlank()) find(open.copy(query = text.trim(), result = null, loadingId = null, failedId = null))
    }

    fun closeSearch() {
        searchJob?.cancel()
        searching.value = null
    }

    /** Searches for [state]'s query, and for [otherwise] when that finds nothing. */
    private fun find(state: LyricsSearchState, otherwise: String? = null) {
        searchJob?.cancel()
        searching.value = state
        searchJob = scope.launch {
            val result = finder.search(state.query, state.song.track())
            if (otherwise != null && (result as? LyricsSearchResult.Found)?.candidates?.isEmpty() == true) find(state.copy(query = otherwise))
            else searching.value = state.copy(result = result)
        }
    }

    /** Gives the searched song [candidate]'s lyrics, or with null those found for it. Their timing starts afresh. */
    fun chooseLyrics(candidate: LyricsCandidate?) {
        val open = searching.value ?: return
        if (candidate == null || candidate.lyrics != null) return choose(open.song, candidate?.id, candidate?.lyrics)
        searchJob?.cancel()
        searching.value = open.copy(loadingId = candidate.id, failedId = null)
        searchJob = scope.launch {
            val lyrics = finder.load(candidate)
            if (lyrics != null) choose(open.song, candidate.id, lyrics) else searching.value = open.copy(loadingId = null, failedId = candidate.id)
        }
    }

    /** Gives the searched song the lyrics in [text], the user's own. False when there are none in it. */
    fun useOwnLyrics(text: String): Boolean {
        val open = searching.value ?: return false
        val lyrics = ownLyrics(text, open.song.durationMs) ?: return false
        choose(open.song, ownLyricsId(text), lyrics)
        return true
    }

    /** Gives [song] the lyrics in [text], the user's own, as [useOwnLyrics] does for the searched one. */
    fun useOwnLyrics(song: NowPlaying, text: String): Boolean {
        choose(song, ownLyricsId(text), ownLyrics(text, song.durationMs) ?: return false)
        return true
    }

    private fun choose(song: NowPlaying, lyricsId: Long?, lyrics: Lyrics?) {
        val key = songChoiceKey(song.track())
        val changed = key to SongChoice(lyricsId = lyricsId, lyrics = lyrics)
        saves.trySend(changed)
        if (choice.value?.first == key) choice.value = changed
        closeSearch()
    }

    private fun choiceOf(song: NowPlaying): Flow<SongChoice> = flow {
        val key = songChoiceKey(song.track())
        if (choice.value?.first != key) {
            val loaded = try {
                choices.get(key)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                SongChoice()
            }
            choice.update { if (it?.first == key) it else key to loaded }
        }
        emitAll(choice.mapNotNull { known -> known?.takeIf { it.first == key }?.second })
    }

    private fun updatesOf(first: NowPlaying): Flow<NowPlaying> = combine(reported(first), seeking) { song, seek ->
        // What the player last said about the position is older than the seek.
        if (seek != null && seek.song.isSameTrack(song) && song.anchorRealtime <= seek.at) song.copy(positionMs = seek.positionMs, anchorRealtime = seek.at)
        else song
    }.distinctUntilChanged()

    private fun reported(first: NowPlaying): Flow<NowPlaying> = source.state
        .filterIsInstance<PlaybackSourceState.Active>()
        .map { it.nowPlaying }
        .filter { it.isSameTrack(first) }
        .onStart { emit(first) }

    /** Loads the lyrics of what plays after [song], and shows nothing itself. */
    private fun preload(song: NowPlaying): Flow<Nothing> = reported(song).map { it.next }.distinctUntilChanged().transformLatest { next ->
        if (next == null || ahead?.first == next) return@transformLatest
        delay(PRELOAD_AFTER_MS)
        val found = (lyrics.get(next) as? LyricsResult.Loaded)?.lyrics ?: return@transformLatest
        if (found is Lyrics.Timed || found is Lyrics.Plain) ahead = next to found
    }

    /** What was loaded ahead for [song]. Its last line lasts as long as the song, which was not known before. */
    private fun loadedAhead(song: NowPlaying): Lyrics? {
        val found = ahead?.takeIf { it.first.isLikely(song.track()) }?.second
        if (found !is Lyrics.Timed || song.durationMs <= 0) return found
        return found.copy(lines = found.lines.map { if (it.endMs > song.durationMs) it.copy(endMs = maxOf(it.startMs, song.durationMs)) else it })
    }

    private fun lyricsFor(nowPlaying: NowPlaying, choice: SongChoice): Flow<LyricsUiState> = retries.onStart { emit(Unit) }.flatMapLatest {
        flow {
            latest?.takeIf { it.song.isSameTrack(nowPlaying) && it.lyricsId == choice.lyricsId }?.lyrics?.let { shown ->
                emit(shown)
                findWriters(nowPlaying, choice.lyricsId, shown)
                return@flow
            }
            val early = if (choice.lyrics == null) loadedAhead(nowPlaying) else null
            val earlyShown = early?.toUiState(nowPlaying.durationMs)?.withCues()
            emit(earlyShown ?: LyricsUiState.Loading)
            while (true) {
                when (val result = choice.lyrics?.let { LyricsResult.Loaded(it) } ?: lyrics.get(nowPlaying.track())) {
                    is LyricsResult.Loaded -> {
                        // The same lyrics stay as they are, so the page does not build them anew.
                        val loaded = if (earlyShown != null && result.lyrics.sameWords(early)) earlyShown else result.lyrics.toUiState(nowPlaying.durationMs).withCues()
                        latest = Shown(nowPlaying, choice.lyricsId, loaded)
                        emit(loaded)
                        findWriters(nowPlaying, choice.lyricsId, loaded)
                        break
                    }
                    is LyricsResult.RateLimited -> {
                        if (earlyShown == null) emit(LyricsUiState.RateLimited(result.retryAt))
                        delay((result.retryAt - time.currentTimeMillis()).coerceAtLeast(0))
                    }
                    is LyricsResult.Failed -> {
                        if (earlyShown == null) emit(LyricsUiState.Error)
                        break
                    }
                }
            }
        }
    }

    /** What stands under a song's lines: how they are read and what they mean. */
    private data class Notes(val romanized: Map<String, Romanized> = emptyMap(), val translated: Map<String, String> = emptyMap())

    /** The last song's lines and their notes, so that lyrics shown again have them at once. */
    private var noted: Pair<List<String>, Notes> = emptyList<String>() to Notes()

    /** Adds how the lines are read and what they mean, which may take a moment, to lyrics that are already on the page. */
    private fun Flow<LyricsUiState>.explained(): Flow<LyricsUiState> = flatMapLatest { shown ->
        val lines = when (shown) {
            is LyricsUiState.Timed -> shown.rows.filterIsInstance<LyricRow.Line>().flatMap { row -> listOfNotNull(row.lead?.line?.text, row.backing?.line?.text) }
            is LyricsUiState.Plain -> shown.text.lines()
            else -> return@flatMapLatest flowOf(shown)
        }
        fun with(notes: Notes) =
            if (shown is LyricsUiState.Timed) shown.copy(romanized = notes.romanized, translated = notes.translated)
            else (shown as LyricsUiState.Plain).copy(romanized = notes.romanized, translated = notes.translated)
        flow {
            val before = noted.takeIf { it.first == lines }?.second ?: Notes()
            emit(before)
            // Neither waits for the other: a translation may first have to download its language.
            combine(romanizer.of(lines).onStart { emit(before.romanized) }, translator.of(lines).onStart { emit(before.translated) }, ::Notes).collect {
                noted = lines to it
                emit(it)
            }
        }.distinctUntilChanged().map(::with)
    }

    /** Adds who wrote the words to lyrics that are already on the page. */
    private suspend fun FlowCollector<LyricsUiState>.findWriters(song: NowPlaying, lyricsId: Long?, shown: LyricsUiState) {
        val known = when (shown) {
            is LyricsUiState.Timed -> shown.writers
            is LyricsUiState.Plain -> shown.writers
            else -> return
        }
        if (known != null) return
        val writers = credits.writers(song.track()) ?: return
        val complete = if (shown is LyricsUiState.Timed) shown.copy(writers = writers) else (shown as LyricsUiState.Plain).copy(writers = writers)
        latest = Shown(song, lyricsId, complete)
        emit(complete)
    }

    /** Whether both have the same words at the same times; the end of the last line depends on what was known of the song. */
    private fun Lyrics.sameWords(other: Lyrics?): Boolean =
        if (this is Lyrics.Timed && other is Lyrics.Timed) lines.map { Triple(it.text, it.startMs, it.words) } == other.lines.map { Triple(it.text, it.startMs, it.words) }
        else this == other

    private fun Lyrics.toUiState(durationMs: Long): LyricsUiState = when (this) {
        is Lyrics.Timed -> LyricsUiState.Timed(lyricRows(lines, durationMs), writers = origin.writers.ifEmpty { null }, origin = origin)
        is Lyrics.Plain -> LyricsUiState.Plain(text, writers = origin.writers.ifEmpty { null }, origin = origin)
        Lyrics.Instrumental -> LyricsUiState.Instrumental
        Lyrics.Missing -> LyricsUiState.Missing
    }

    /** Themed words, found once per line when the lyrics arrive. */
    private suspend fun LyricsUiState.withCues(): LyricsUiState = try {
        withCuesOrThrow()
    } catch (e: Exception) {
        // A matcher failure costs only the highlights, never the lyrics.
        if (e is CancellationException) throw e
        this
    }

    private suspend fun LyricsUiState.withCuesOrThrow(): LyricsUiState = when (this) {
        is LyricsUiState.Timed -> {
            val withCues = rows.map { row -> if (row is LyricRow.Line) emphasis.row(row) else row }
            val lines = rows.filterIsInstance<LyricRow.Line>().map { it.line }
            val tunnel = emphasis.tunnel(lines)
            val lineWords = emphasis.lineWords(lines)
            val themes = withCues.flatMap { (it as? LyricRow.Line)?.cues.orEmpty() }.mapTo(HashSet()) { it.theme }
            (tunnel + lineWords).mapNotNullTo(themes) { it.cue?.theme }
            copy(rows = withCues, themes = emphasis.styles(themes), tunnel = tunnel, lineWords = lineWords)
        }
        is LyricsUiState.Plain -> {
            val found = this@NowPlayingSession.emphasis.plain(text)
            val styles = this@NowPlayingSession.emphasis.styles(found.highlights.mapTo(HashSet()) { it.theme })
            copy(emphasis = found.highlights, effects = found.effects, themes = styles)
        }
        else -> this
    }

    private fun sameTrackState(old: PlaybackSourceState, new: PlaybackSourceState): Boolean = when {
        old is PlaybackSourceState.Active && new is PlaybackSourceState.Active -> old.nowPlaying.isSameTrack(new.nowPlaying)
        else -> old == new
    }
}
