package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.LyricsCandidate
import com.lechixy.lyri.data.lyrics.LyricsSearchResult
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.PlaybackControls
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.theme.LyriTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongControlsTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun label(id: Int) = compose.onNodeWithContentDescription(context.getString(id))
    private val sent = ArrayList<PlaybackCommand>()
    private var offset by mutableLongStateOf(0L)
    private val actions = LyricsActions(onCommand = { sent += it }, onOffset = { offset += it }, onOffsetReset = { offset = 0 })
    private fun song(speed: Float, controls: PlaybackControls) =
        NowPlaying(PlaybackOrigin.MediaSession("pkg"), "T", "A", null, 100_000, 50_000, 0, speed, null, null, controls)

    @Test fun buttonsDoWhatThePlayerAllows() {
        var song by mutableStateOf(song(1f, PlaybackControls(playPause = true, seek = true, next = true)))
        compose.setContent { LyriTheme { SongControls(song, true, offset, actions, Color.Red, Modifier.width(ControlsWidth)) } }
        label(R.string.control_previous).assertIsNotEnabled()
        label(R.string.control_next).performClick()
        label(R.string.control_pause).performClick()
        song = song.copy(speed = 0f)
        label(R.string.control_play).performClick()
        assertEquals(listOf(PlaybackCommand.Next, PlaybackCommand.Pause, PlaybackCommand.Play), sent)
    }

    /** One tap is one step; holding goes on, and letting go adds nothing. */
    @Test fun timingStepsAndResets() {
        compose.setContent { LyriTheme { SongControls(song(1f, PlaybackControls()), true, offset, actions, Color.Red, Modifier.width(ControlsWidth)) } }
        label(R.string.lyrics_timing).performClick()
        repeat(2) { label(R.string.lyrics_timing_later).performClick() }
        compose.waitForIdle()
        assertEquals(200L, offset)
        compose.onNodeWithText(context.getString(R.string.lyrics_timing_value, timingText(200))).assertIsDisplayed()
        label(R.string.lyrics_timing_earlier).performTouchInput { down(center); advanceEventTime(1_000) }
        compose.mainClock.advanceTimeBy(1_000)
        val held = offset
        assertTrue("$held", held <= -200L)
        label(R.string.lyrics_timing_earlier).performTouchInput { up() }
        compose.waitForIdle()
        assertTrue("$held then $offset", held - offset <= 100)
        label(R.string.lyrics_timing_reset).performClick()
        compose.waitForIdle()
        assertEquals(0L, offset)
        label(R.string.lyrics_timing_done).performClick()
        label(R.string.lyrics_timing).assertIsDisplayed()
    }

    @Test fun barSeeksWhereTheFingerLeavesIt() {
        val sought = ArrayList<Long>()
        val song = song(0f, PlaybackControls(seek = true))
        compose.setContent { LyriTheme { Progress(song, { 50_000 }, { 0 }, Color.Red, Modifier.width(300.dp), onSeek = { sought += it }) } }
        val bar = label(R.string.control_seek)
        bar.performTouchInput { down(center); moveTo(percentOffset(0.6f, 0.5f)); moveTo(percentOffset(0.8f, 0.5f)) }
        compose.onNodeWithText("1:20").assertIsDisplayed()
        assertEquals(emptyList<Long>(), sought.toList())
        bar.performTouchInput { up() }
        compose.waitForIdle()
        bar.performTouchInput { click(percentOffset(0.25f, 0.5f)) }
        compose.waitForIdle()
        assertEquals(80_000f, sought[0].toFloat(), 600f)
        assertEquals(25_000f, sought[1].toFloat(), 600f)
        assertEquals(2, sought.size)
    }

    /** A tap is over within a frame; the bar must still go on with the song afterwards. */
    @Test fun barFollowsTheSongAfterATap() {
        var position by mutableLongStateOf(50_000L)
        val song = song(0f, PlaybackControls(seek = true))
        compose.setContent { LyriTheme { Progress(song, { position }, { 0 }, Color.Red, Modifier.width(300.dp), onSeek = { position = it }) } }
        label(R.string.control_seek).performTouchInput { click(percentOffset(0.25f, 0.5f)) }
        compose.mainClock.advanceTimeBy(1_000)
        position = 70_000
        compose.waitForIdle()
        compose.onNodeWithText("1:10").assertIsDisplayed()
    }

    @Test fun searchShowsAndPicksLyrics() {
        val found = LyricsCandidate(7, "Türkan", "Another", "Album", 191_000, Lyrics.Timed(listOf(LyricLine("ilk satır", 0, 1_000))))
        var state by mutableStateOf(LyricsSearchState(song(1f, PlaybackControls()), "T A", 7, LyricsSearchResult.Found(listOf(found))))
        val searched = ArrayList<String>()
        val chosen = ArrayList<LyricsCandidate?>()
        compose.setContent { LyriTheme { LyricsSearchDialog(state, { searched += it }, { chosen += it }, {}) } }
        compose.onNodeWithText("ilk satır", substring = true).assertIsDisplayed()
        compose.onNodeWithText("T A").performTextReplacement("Türkan")
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performImeAction()
        compose.onNodeWithText("3:11", substring = true).performClick()
        compose.onNodeWithText(context.getString(R.string.lyrics_search_automatic)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("Türkan"), searched)
        assertEquals(listOf(found, null), chosen.toList())
        state = state.copy(result = LyricsSearchResult.Found(emptyList()))
        compose.onNodeWithText(context.getString(R.string.lyrics_search_empty)).assertIsDisplayed()
    }
}
