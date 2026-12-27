package com.lechixy.lyri.data.reminder

import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.LyricsResult
import com.lechixy.lyri.data.lyrics.LyricsSource
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackSourceState
import com.lechixy.lyri.data.playback.isSameTrack
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.playback.track
import com.lechixy.lyri.util.TimeSource
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/** When a playing song is offered with its lyrics. The names are stored: do not rename them. */
enum class ReminderMode { Off, Moments, Session, Daily }

/** What was heard and offered before. Times are those of the wall clock, as they outlive a restart. */
data class ReminderHistory(
    /** When music was last known to play. */
    val heardAt: Long = 0,
    val shownAt: Long = 0,
    /** How many offers in a row were swiped away. */
    val swipes: Int = 0,
    val mutedUntil: Long = 0,
)

interface ReminderMemory {
    fun read(): ReminderHistory
    fun update(change: (ReminderHistory) -> ReminderHistory)
}

/** An offer to open the lyrics of [song]: [line] is one of them, and a [favorite] of the user if they have one in it. */
data class Reminder(val song: NowPlaying, val line: String, val favorite: Boolean)

/** So long without music makes the next song the start of a new session. */
internal val SESSION_AFTER = 30.minutes.inWholeMilliseconds
/** A song is offered once it has played for a while, as one that is skipped is not listened to. */
internal const val LISTENED_MS = 25_000L
/** An offer nobody takes goes by itself. */
const val REMINDER_STAYS_MS = 4 * 60_000L
/** So many offers swiped away in a row make them rare, and twice as many rarer still. */
internal const val SWIPES_TO_REST = 3
/** A song on for this many times in a row is one to know the words of. */
internal const val PLAYS_OF_A_MOMENT = 3

/** Whether [now] is too soon for another offer in [mode]. */
internal fun ReminderHistory.isTooSoon(mode: ReminderMode, now: Long): Boolean {
    if (now < mutedUntil) return true
    val since = now - shownAt
    // A clock that was set back must not silence it for good.
    if (since < 0) return false
    val day = 1.days.inWholeMilliseconds
    val rest = when {
        swipes >= SWIPES_TO_REST * 2 -> 7 * day
        swipes >= SWIPES_TO_REST || mode == ReminderMode.Daily -> day
        else -> SESSION_AFTER
    }
    return since < rest
}

/**
 * Offers the lyrics of what plays in any app: once in a session of listening, once a day, or when a song is special to the
 * user. It says nothing while [seen], that is while Lyri or its small window is open.
 */
class SongReminder(
    private val playback: Flow<PlaybackSourceState>,
    private val lyrics: LyricsSource,
    private val mode: Flow<ReminderMode>,
    private val favorites: Flow<List<FavoriteLine>>,
    private val seen: Flow<Boolean>,
    private val memory: ReminderMemory,
    private val time: TimeSource,
    private val show: (Reminder) -> Unit,
    private val hide: () -> Unit,
) {
    /** A song from its start on; [plays] counts how often in a row it came. */
    private class Play(val song: NowPlaying, val plays: Int)

    /** Whether a session has begun and nothing was offered in it yet. */
    private var due = false
    private var listening = false

    /** Runs for as long as it is collected. */
    suspend fun run() = plays().collectLatest { play ->
        val before = memory.read().heardAt
        val now = time.currentTimeMillis()
        if (play == null) {
            if (listening) memory.update { it.copy(heardAt = now) }
            listening = false
            hide()
            return@collectLatest
        }
        if (!listening && (now - before >= SESSION_AFTER || now < before)) due = true
        listening = true
        memory.update { it.copy(heardAt = now) }
        hide()
        offer(play)
    }

    /** What plays, anew each time a song starts; null while nothing does. */
    private fun plays(): Flow<Play?> {
        var last: NowPlaying? = null
        var count = 0
        return playback.map { state ->
            val song = (state as? PlaybackSourceState.Active)?.nowPlaying?.takeIf { it.speed > 0f } ?: return@map null
            val before = last
            val now = time.elapsedRealtime()
            // A song on repeat stays the same to the player, but is back at its start.
            val again = before != null && song.isSameTrack(before) && song.durationMs > 0 &&
                before.positionAt(now) > song.durationMs / 2 && song.positionAt(now) < song.durationMs / 10
            count = if (before == null || !song.isSameTrack(before)) 1 else if (again) count + 1 else count
            last = song
            Play(song, count)
        }.distinctUntilChanged { old, new -> if (old == null || new == null) old == new else old.plays == new.plays && old.song.isSameTrack(new.song) }
    }

    private suspend fun offer(play: Play) {
        val mode = mode.first()
        if (mode == ReminderMode.Off || mode == ReminderMode.Session && !due) return
        delay(LISTENED_MS)
        if (memory.read().isTooSoon(mode, time.currentTimeMillis())) return
        if (seen.first()) {
            // The lyrics are being read already, so this session needs no offer.
            due = false
            return
        }
        val favorite = favorites.catch { emit(emptyList()) }.first().firstOrNull { it.title == play.song.title && it.artist == play.song.artist }?.text?.lines()?.firstOrNull { it.isNotBlank() }
        if (mode == ReminderMode.Moments && favorite == null && play.plays < PLAYS_OF_A_MOMENT) return
        // Without lyrics the next song may do.
        val line = favorite ?: firstLine(play.song) ?: return
        due = false
        memory.update { it.copy(shownAt = time.currentTimeMillis()) }
        show(Reminder(play.song, line, favorite != null))
        withTimeoutOrNull(REMINDER_STAYS_MS) { seen.first { it } }
        hide()
    }

    private suspend fun firstLine(song: NowPlaying): String? = try {
        when (val found = (lyrics.get(song.track()) as? LyricsResult.Loaded)?.lyrics) {
            is Lyrics.Timed -> found.lines.map { it.text }
            is Lyrics.Plain -> found.text.lines()
            else -> emptyList()
        }.firstOrNull { it.any(Char::isLetter) }?.trim()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}
