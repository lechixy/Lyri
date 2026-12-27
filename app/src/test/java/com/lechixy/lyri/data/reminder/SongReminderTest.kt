package com.lechixy.lyri.data.reminder

import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.LyricsResult
import com.lechixy.lyri.data.lyrics.LyricsSource
import com.lechixy.lyri.data.lyrics.TrackInfo
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.playback.PlaybackSourceState
import com.lechixy.lyri.util.TimeSource
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SongReminderTest {
    private class Memory : ReminderMemory {
        var history = ReminderHistory()
        override fun read() = history
        override fun update(change: (ReminderHistory) -> ReminderHistory) { history = change(history) }
    }

    private val playback = MutableStateFlow<PlaybackSourceState>(PlaybackSourceState.Idle)
    private val mode = MutableStateFlow(ReminderMode.Session)
    private val favorites = MutableStateFlow(emptyList<FavoriteLine>())
    private val seen = MutableStateFlow(false)
    private val memory = Memory()
    private val shown = ArrayList<Reminder>()
    private var visible = false
    private val start = 100.days.inWholeMilliseconds

    private val lyrics = object : LyricsSource {
        override suspend fun get(track: TrackInfo) = when (track.title) {
            "Nothing" -> LyricsResult.Loaded(Lyrics.Missing)
            "Broken" -> throw java.io.IOException()
            else -> LyricsResult.Loaded(Lyrics.Plain("♪\n\nfirst of ${track.title}\nsecond"))
        }
    }

    private fun TestScope.begin() {
        val time = object : TimeSource {
            override fun elapsedRealtime() = currentTime
            override fun currentTimeMillis() = start + currentTime
        }
        val reminder = SongReminder(playback, lyrics, mode, favorites, seen, memory, time, { shown += it; visible = true }, { visible = false })
        backgroundScope.launch { reminder.run() }
        runCurrent()
    }

    private fun TestScope.play(title: String, position: Long = 0) {
        playback.value = PlaybackSourceState.Active(NowPlaying(PlaybackOrigin.MediaSession("music"), title, "Band", null, 200_000, position, currentTime, 1f, null))
        runCurrent()
    }

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun TestScope.stop() {
        playback.value = PlaybackSourceState.Idle
        runCurrent()
    }

    @Test fun onceInASession() = runTest {
        begin()
        play("One")
        wait(LISTENED_MS - 1)
        assertEquals(0, shown.size)
        wait(1)
        assertEquals("first of One", shown.single().line)
        assertTrue(visible)
        play("Two")
        assertFalse(visible)
        wait(100_000)
        // A short break is no new session; a long one is.
        stop()
        wait(10.minutes.inWholeMilliseconds)
        play("Three")
        wait(100_000)
        assertEquals(1, shown.size)
        stop()
        wait(SESSION_AFTER)
        play("Four")
        wait(LISTENED_MS)
        assertEquals("Four", shown.last().song.title)
    }

    @Test fun skippedSongsAndThoseWithoutLyricsAreLeftOut() = runTest {
        begin()
        play("One")
        wait(5_000)
        play("Nothing")
        wait(60_000)
        play("Broken")
        wait(60_000)
        assertEquals(0, shown.size)
        play("Two")
        wait(LISTENED_MS)
        assertEquals("Two", shown.single().song.title)
    }

    @Test fun itGoesByItselfAndWithTheMusic() = runTest {
        begin()
        play("One")
        wait(LISTENED_MS)
        wait(REMINDER_STAYS_MS)
        assertFalse(visible)
        stop()
        wait(SESSION_AFTER)
        play("Two")
        wait(LISTENED_MS)
        assertTrue(visible)
        stop()
        assertFalse(visible)
    }

    @Test fun nobodyWhoReadsTheLyricsIsAsked() = runTest {
        seen.value = true
        begin()
        play("One")
        wait(LISTENED_MS)
        seen.value = false
        play("Two")
        wait(LISTENED_MS)
        assertEquals(0, shown.size)
        stop()
        wait(SESSION_AFTER)
        play("Three")
        wait(LISTENED_MS)
        assertTrue(visible)
        // Opening the app by hand takes it away too.
        seen.value = true
        runCurrent()
        assertFalse(visible)
    }

    @Test fun offStaysQuiet() = runTest {
        mode.value = ReminderMode.Off
        begin()
        play("One")
        wait(LISTENED_MS)
        assertEquals(0, shown.size)
    }

    @Test fun momentsAreFavouritesAndSongsOnRepeat() = runTest {
        mode.value = ReminderMode.Moments
        favorites.value = listOf(FavoriteLine("Loved", "Band", "a line\nanother", 1, 0, 0, 0))
        begin()
        play("One")
        wait(190_000)
        assertEquals(0, shown.size)
        play("Loved")
        wait(LISTENED_MS)
        assertEquals("a line" to true, shown.single().let { it.line to it.favorite })
        stop()
        wait(SESSION_AFTER)
        repeat(PLAYS_OF_A_MOMENT) {
            assertEquals(1, shown.size)
            play("Again")
            wait(190_000)
        }
        assertEquals("Again" to false, shown.last().let { it.song.title to it.favorite })
    }

    /** The player reports the same song anew when it is paused or moved. */
    @Test fun aJumpIsNotAnotherPlay() = runTest {
        mode.value = ReminderMode.Moments
        begin()
        repeat(6) {
            play("One", position = 30_000L * it)
            wait(30_000)
        }
        assertEquals(0, shown.size)
    }

    @Test fun swipedAwayItComesLessOften() {
        val day = 1.days.inWholeMilliseconds
        fun soon(swipes: Int, since: Long, mode: ReminderMode = ReminderMode.Session) = ReminderHistory(shownAt = start, swipes = swipes).isTooSoon(mode, start + since)
        assertFalse(soon(2, SESSION_AFTER))
        assertTrue(soon(3, day - 1))
        assertFalse(soon(3, day))
        assertTrue(soon(6, 7 * day - 1))
        assertFalse(soon(6, 7 * day))
        assertTrue(soon(0, day - 1, ReminderMode.Daily))
        assertFalse(soon(0, day, ReminderMode.Daily))
        // The clock was set back.
        assertFalse(soon(6, -day))
        assertTrue(ReminderHistory(mutedUntil = start + 1).isTooSoon(ReminderMode.Session, start))
        assertFalse(ReminderHistory(mutedUntil = start).isTooSoon(ReminderMode.Session, start))
    }
}
