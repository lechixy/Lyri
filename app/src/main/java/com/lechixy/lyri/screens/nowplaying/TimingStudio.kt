package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.isSameTrack
import com.lechixy.lyri.data.playback.track
import com.lechixy.lyri.data.timing.LyricsPublisher
import com.lechixy.lyri.data.timing.TimingDraft
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Sending { No, Working, Sent, Failed }

/** What the studio shows: the [song] whose lines get their times, and how far that is. */
data class TimingState(val song: NowPlaying, val draft: TimingDraft, val saved: Boolean = false, val sending: Sending = Sending.No)

/** Lets the user time a song's lines by tapping along. A studio that is closed and opened again goes on where it was. */
class TimingStudio(private val session: NowPlayingSession, private val publisher: LyricsPublisher, private val scope: CoroutineScope) {
    private val open = MutableStateFlow<TimingState?>(null)
    /** Null while it is closed. */
    val state: StateFlow<TimingState?> = open.asStateFlow()
    private var left: TimingState? = null

    /** Opens it for the song on the page, whose lyrics give the lines. */
    fun open() {
        val playing = session.uiState.value as? NowPlayingUiState.Playing ?: return
        val draft = TimingDraft.of(playing.lyrics.words ?: return)
        if (draft.lines.isEmpty()) return
        val before = left?.takeIf { it.song.isSameTrack(playing.nowPlaying) && it.draft.lines == draft.lines && !it.saved }
        open.value = before ?: TimingState(playing.nowPlaying, draft)
        session.closeSearch()
        session.seekTo(before?.draft?.marks?.lastOrNull()?.atMs ?: 0)
    }

    fun close() {
        left = open.value
        open.value = null
    }

    private fun change(change: (TimingDraft) -> TimingDraft) = open.update { it?.copy(draft = change(it.draft), saved = false, sending = Sending.No) }

    fun line(positionMs: Long) = change { it.line(positionMs) }
    fun pause(positionMs: Long) = change { it.pause(positionMs) }
    fun retimeFrom(positionMs: Long) = change { it.from(positionMs) }

    fun undo() {
        val draft = open.value?.draft?.takeIf { it.marks.isNotEmpty() } ?: return
        session.seekTo(draft.undoPosition())
        change { it.undo() }
    }

    /** Gives the song these times, on this device only. */
    fun save() {
        val shown = open.value?.takeIf { it.draft.finished } ?: return
        if (session.useOwnLyrics(shown.song, shown.draft.toLrc())) open.update { it?.copy(saved = true) }
    }

    /** Puts the lyrics on LRCLIB for everyone. Only for a tap of the user that says so. */
    fun publish() {
        val shown = open.value?.takeIf { it.saved && it.sending != Sending.Working && it.sending != Sending.Sent } ?: return
        open.value = shown.copy(sending = Sending.Working)
        scope.launch {
            val sent = publisher.publish(shown.song.track(), shown.draft)
            fun TimingState.done() = if (song.isSameTrack(shown.song) && draft == shown.draft) copy(sending = if (sent) Sending.Sent else Sending.Failed) else this
            open.update { it?.done() }
            left = left?.done()
        }
    }
}

/** The words of lyrics that have any, a line each. */
internal val LyricsUiState.words: String? get() = when (this) {
    is LyricsUiState.Timed -> rows.filterIsInstance<LyricRow.Line>().joinToString("\n") { it.line.text }
    is LyricsUiState.Plain -> text
    else -> null
}
