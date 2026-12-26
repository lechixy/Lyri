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
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

private const val IDLE_AFTER_MS = 700L
/** How long a seek shows before the player confirms it; one that never does has refused it. */
private const val SEEK_WAIT_MS = 2_000L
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
) {
    private val retries = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The lyrics shown last. The flow stops while another page is open; coming back must not load them again. */
    private var latest: Shown? = null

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
                    val lyrics = chosen.distinctUntilChangedBy { it.lyricsId }.flatMapLatest { lyricsFor(state.nowPlaying, it) }.romanized()
                    combine(updatesOf(state.nowPlaying), lyrics, chosen) { nowPlaying, shown, choice ->
                        NowPlayingUiState.Playing(nowPlaying, shown, choice.offsetMs)
                    }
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
        if (candidate == null || candidate.lyrics != null) return choose(open, candidate?.id, candidate?.lyrics)
        searchJob?.cancel()
        searching.value = open.copy(loadingId = candidate.id, failedId = null)
        searchJob = scope.launch {
            val lyrics = finder.load(candidate)
            if (lyrics != null) choose(open, candidate.id, lyrics) else searching.value = open.copy(loadingId = null, failedId = candidate.id)
        }
    }

    private fun choose(open: LyricsSearchState, lyricsId: Long?, lyrics: Lyrics?) {
        val key = songChoiceKey(open.song.track())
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

    private fun lyricsFor(nowPlaying: NowPlaying, choice: SongChoice): Flow<LyricsUiState> = retries.onStart { emit(Unit) }.flatMapLatest {
        flow {
            latest?.takeIf { it.song.isSameTrack(nowPlaying) && it.lyricsId == choice.lyricsId }?.lyrics?.let { shown ->
                emit(shown)
                findWriters(nowPlaying, choice.lyricsId, shown)
                return@flow
            }
            emit(LyricsUiState.Loading)
            while (true) {
                when (val result = choice.lyrics?.let { LyricsResult.Loaded(it) } ?: lyrics.get(nowPlaying.track())) {
                    is LyricsResult.Loaded -> {
                        val loaded = result.lyrics.toUiState(nowPlaying.durationMs).withCues()
                        latest = Shown(nowPlaying, choice.lyricsId, loaded)
                        emit(loaded)
                        findWriters(nowPlaying, choice.lyricsId, loaded)
                        break
                    }
                    is LyricsResult.RateLimited -> {
                        emit(LyricsUiState.RateLimited(result.retryAt))
                        delay((result.retryAt - time.currentTimeMillis()).coerceAtLeast(0))
                    }
                    is LyricsResult.Failed -> {
                        emit(LyricsUiState.Error)
                        break
                    }
                }
            }
        }
    }

    /** The last song's lines and how they are read, so that lyrics shown again have them at once. */
    private var readings: Pair<List<String>, Map<String, String>> = emptyList<String>() to emptyMap()

    /** Adds how the lines are read, which may take a moment, to lyrics that are already on the page. */
    private fun Flow<LyricsUiState>.romanized(): Flow<LyricsUiState> = flatMapLatest { shown ->
        val lines = when (shown) {
            is LyricsUiState.Timed -> shown.rows.filterIsInstance<LyricRow.Line>().flatMap { row -> listOfNotNull(row.lead?.line?.text, row.backing?.line?.text) }
            is LyricsUiState.Plain -> shown.text.lines()
            else -> return@flatMapLatest flowOf(shown)
        }
        fun with(found: Map<String, String>) = if (shown is LyricsUiState.Timed) shown.copy(romanized = found) else (shown as LyricsUiState.Plain).copy(romanized = found)
        flow {
            emit(with(readings.takeIf { it.first == lines }?.second.orEmpty()))
            romanizer.of(lines).collect {
                readings = lines to it
                emit(with(it))
            }
        }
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
            val tunnel = emphasis.tunnel(rows.filterIsInstance<LyricRow.Line>().map { it.line })
            val themes = withCues.flatMap { (it as? LyricRow.Line)?.cues.orEmpty() }.mapTo(HashSet()) { it.theme }
            tunnel.mapNotNullTo(themes) { it.cue?.theme }
            copy(rows = withCues, themes = emphasis.styles(themes), tunnel = tunnel)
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
