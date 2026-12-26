package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.timing.TimingDraft
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.LyricsCandidate
import com.lechixy.lyri.data.lyrics.LyricsProviderId
import com.lechixy.lyri.data.lyrics.LyricsTiming
import com.lechixy.lyri.data.lyrics.LyricsSearchResult
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.PlaybackControls
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.theme.LyriTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        // While it is held the number never comes to rest, so nothing may wait for that.
        compose.mainClock.autoAdvance = false
        label(R.string.lyrics_timing_earlier).performTouchInput { down(center); advanceEventTime(1_000) }
        compose.mainClock.advanceTimeBy(1_000)
        val held = offset
        assertTrue("$held", held <= -200L)
        label(R.string.lyrics_timing_earlier).performTouchInput { up() }
        compose.mainClock.advanceTimeBy(100)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertTrue("$held then $offset", held - offset <= 100)
        label(R.string.lyrics_timing_reset).performClick()
        compose.waitForIdle()
        assertEquals(0L, offset)
        // Nothing is left to take back.
        label(R.string.lyrics_timing_reset).assertDoesNotExist()
    }

    /** The timing opens in a bubble that leaves the controls in sight; the same button closes it. */
    @Test fun timingOpensInABubble() {
        compose.setContent { LyriTheme { SongControls(song(1f, PlaybackControls(playPause = true)), true, offset, actions, Color.Red, Modifier.width(ControlsWidth)) } }
        val button = label(R.string.lyrics_timing)
        button.assertIsOff()
        label(R.string.lyrics_timing_later).assertDoesNotExist()
        button.performClick()
        button.assertIsOn()
        // The bubble is a window of its own, so only places on the screen compare.
        val controls = label(R.string.control_pause).assertIsDisplayed().fetchSemanticsNode()
        val steps = label(R.string.lyrics_timing_later).assertIsDisplayed().fetchSemanticsNode()
        assertTrue("${steps.positionOnScreen} under ${controls.positionOnScreen}", steps.positionOnScreen.y >= controls.positionOnScreen.y + controls.size.height)
        button.performClick()
        button.assertIsOff()
        label(R.string.lyrics_timing_later).assertDoesNotExist()
        label(R.string.control_pause).assertIsDisplayed()
    }

    /** Players stop for a moment between two songs; the button shows a stop only if it lasts, but the user's own at once. */
    @Test fun aSkipDoesNotFlashPlay() {
        val controls = PlaybackControls(playPause = true, next = true)
        var song by mutableStateOf(song(1f, controls))
        compose.mainClock.autoAdvance = false
        compose.setContent { LyriTheme { SongControls(song, true, offset, actions, Color.Red, Modifier.width(ControlsWidth)) } }
        compose.mainClock.advanceTimeBy(100)
        label(R.string.control_next).performClick()
        compose.mainClock.advanceTimeBy(100)
        song = song.copy(speed = 0f)
        compose.mainClock.advanceTimeBy(300)
        label(R.string.control_pause).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_500)
        label(R.string.control_play).assertIsDisplayed()
        song = song.copy(speed = 1f)
        compose.mainClock.advanceTimeBy(100)
        label(R.string.control_pause).assertIsDisplayed()
        song = song.copy(speed = 0f)
        compose.mainClock.advanceTimeBy(100)
        label(R.string.control_play).assertIsDisplayed()
    }

    /** However fast it is tapped, the icon comes to rest in the middle of its button. */
    @Test fun skipIconComesToRest() {
        val controls = PlaybackControls(next = true, previous = true)
        compose.setContent { LyriTheme(darkTheme = true) { SongControls(song(1f, controls), true, offset, actions, Color.Red, Modifier.width(ControlsWidth)) } }
        fun look() = label(R.string.control_next).captureToImage().asAndroidBitmap()
        val before = look()
        compose.mainClock.autoAdvance = false
        label(R.string.control_next).performClick()
        compose.mainClock.advanceTimeBy(120)
        assertFalse(look().sameAs(before))
        repeat(2) { label(R.string.control_next).performClick() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        // The system draws the ripple on its own clock.
        Thread.sleep(900)
        assertTrue(look().sameAs(before))
        assertEquals(List(3) { PlaybackCommand.Next }, sent)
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

    /** A tap on either time switches the right one between the song's length and the time left; the two always add up. */
    @Test fun aTapOnATimeShowsTheTimeLeft() {
        var left by mutableStateOf(false)
        var position by mutableLongStateOf(50_900L)
        val song = song(0f, PlaybackControls(seek = true))
        compose.setContent { LyriTheme { Progress(song, { position }, { 0 }, Color.Red, Modifier.width(300.dp), timeLeft = left, onTimeLeft = { left = it }) } }
        compose.onNodeWithText("1:40").performClick()
        compose.onNodeWithText("0:50").assertIsDisplayed()
        compose.onNodeWithText("\u22120:50").assertIsDisplayed()
        position = 51_000
        compose.onNodeWithText("0:51").assertIsDisplayed()
        compose.onNodeWithText("\u22120:49").assertIsDisplayed()
        compose.onNodeWithText("0:51").performClick()
        compose.onNodeWithText("1:40").assertIsDisplayed()
        assertFalse(left)
    }

    /** Only while it is wanted does a digit move; either way the time ends up looking the same. */
    @Test fun digitsRollOnlyWhenWanted() {
        var rolling by mutableStateOf(true)
        var position by mutableLongStateOf(59_000L)
        compose.setContent { LyriTheme(darkTheme = true) { Box(Modifier.background(Color.Black).padding(40.dp).testTag("times")) {
            CompositionLocalProvider(LocalContentColor provides Color.White) { Progress(song(0f, PlaybackControls()), { position }, { 0 }, Color.Red, Modifier.width(300.dp), timeLeft = true, rolling = rolling) }
        } } }
        fun look() = compose.onNodeWithTag("times").captureToImage().asAndroidBitmap().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        fun change(to: Long): List<android.graphics.Bitmap> {
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            position = to
            val frames = List(8) { compose.mainClock.advanceTimeBy(48); look() }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            return frames + look()
        }
        val rolled = change(60_000)
        rolled.forEachIndexed { index, frame -> java.io.File(context.getExternalFilesDir(null), "digits-$index.png").outputStream().use { frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        assertFalse(rolled[1].sameAs(rolled.last()))
        change(59_000)
        rolling = false
        val still = change(60_000)
        assertTrue(still[1].sameAs(still.last()))
        assertTrue(still.last().sameAs(rolled.last()))
    }

    /** Sending to everyone takes a tap of its own and a yes. */
    @Test fun linesAreTimedAndSentOnlyAfterAYes() {
        val playing = song(0f, PlaybackControls(playPause = true, seek = true)).copy(album = "Album", positionMs = 5_000)
        var state by mutableStateOf(TimingState(playing, TimingDraft(listOf("bir", "iki", "üç"))))
        var published = 0
        val actions = TimingActions(
            onLine = { state = state.copy(draft = state.draft.line(it)) }, onUndo = { state = state.copy(draft = state.draft.undo()) },
            onSave = { state = state.copy(saved = true) }, onPublish = { published++ },
        )
        compose.setContent { LyriTheme { TimingStudioDialog(state, playing, actions) } }
        fun text(id: Int) = compose.onNodeWithText(context.getString(id))
        text(R.string.studio_tap).performClick()
        text(R.string.studio_tap).performClick()
        assertEquals(listOf(5_000L, 5_010L), state.draft.marks.map { it.atMs })
        java.io.File(context.getExternalFilesDir(null), "studio.png").outputStream().use {
            compose.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        text(R.string.studio_undo).performClick()
        text(R.string.studio_tap).performClick()
        text(R.string.studio_tap).performClick()
        text(R.string.studio_save).performClick()
        text(R.string.studio_send).performClick()
        text(R.string.action_cancel).performClick()
        assertEquals(0, published)
        text(R.string.studio_send).performClick()
        text(R.string.studio_send_confirm).performClick()
        assertEquals(1, published)
    }

    @Test fun ownLyricsAreWrittenAndCheckedBeforeUse() {
        val state = LyricsSearchState(song(1f, PlaybackControls()), "T A", null, LyricsSearchResult.Found(emptyList()))
        val given = ArrayList<String>()
        compose.setContent { LyriTheme { LyricsSearchDialog(state, {}, {}, {}) { text -> given += text; text == "right" } } }
        compose.onNodeWithText(context.getString(R.string.lyrics_own_file)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.lyrics_own_paste)).performClick()
        val field = compose.onNode(androidx.compose.ui.test.hasSetTextAction())
        field.performTextReplacement("nothing")
        compose.onNodeWithText(context.getString(R.string.lyrics_own_use)).performClick()
        compose.onNodeWithText(context.getString(R.string.lyrics_own_unread)).assertIsDisplayed()
        field.performTextReplacement("right")
        compose.onNodeWithText(context.getString(R.string.lyrics_own_unread)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.lyrics_own_use)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("nothing", "right"), given)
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
        // Each says where it is from and how it is timed.
        compose.onNodeWithText("LRCLIB").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.lyrics_mode_line)).assertIsDisplayed()
        val far = LyricsCandidate(-3, "Other", "A", null, 0, null, LyricsProviderId.Unison, LyricsTiming.Word)
        state = state.copy(result = LyricsSearchResult.Found(listOf(found, far), listOf(LyricsProviderId.LrcRed)), failedId = -3)
        compose.onNodeWithText("Unison").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.lyrics_mode_word)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.lyrics_search_load_failed)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.lyrics_search_silent, "lrc.red")).assertIsDisplayed()
        state = state.copy(result = LyricsSearchResult.Found(emptyList()))
        compose.onNodeWithText(context.getString(R.string.lyrics_search_empty)).assertIsDisplayed()
    }
}
