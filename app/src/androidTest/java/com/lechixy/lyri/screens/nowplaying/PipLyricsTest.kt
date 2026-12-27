package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.lyricRows
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.testing.shoot
import com.lechixy.lyri.theme.LyriTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What the small window and the overlay show of a song. */
@RunWith(AndroidJUnit4::class)
class PipLyricsTest {
    @get:Rule val compose = createComposeRule()

    private val long = "A line so long that it can only fit in such a small window when its letters are made a good deal smaller"
    private val rows = lyricRows(listOf(LyricLine("First words", 0, 2_000), LyricLine(long, 2_000, 4_000), LyricLine("Last", 4_000, 6_000)), 6_000)
    private fun at(positionMs: Long, lyrics: LyricsUiState = LyricsUiState.Timed(rows)) =
        NowPlayingUiState.Playing(NowPlaying(PlaybackOrigin.MediaSession("pkg"), "Title", "Artist", null, 6_000, positionMs, 0, 0f, null), lyrics)

    @Test fun showsTheLineAndTheNext() {
        compose.mainClock.autoAdvance = false
        var state by mutableStateOf(at(500))
        compose.setContent {
            LyriTheme {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Box(Modifier.requiredSize(240.dp, 135.dp).background(Color.Black).padding(16.dp)) { MiniLyrics(state, true, true, Color.Magenta, Modifier.fillMaxSize()) }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("First words").assertIsDisplayed()
        compose.onNodeWithText(long).assertIsDisplayed()
        state = at(2_500)
        compose.mainClock.advanceTimeBy(1_000)
        shoot("mini-long")
        val line = compose.onNodeWithText(long).fetchSemanticsNode().boundsInRoot
        val next = compose.onNodeWithText("Last").fetchSemanticsNode().boundsInRoot
        assertTrue("$line $next", line.bottom <= next.top + 1)
        state = at(2_500, LyricsUiState.Missing)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Title").assertIsDisplayed()
        compose.onNodeWithText("Artist").assertIsDisplayed()
    }

    /** A translation takes the place of the next line, also in the smallest window. */
    @Test fun aMeaningStandsUnderItsLine() {
        compose.mainClock.autoAdvance = false
        val meaning = "Uzun bir satırın iki satıra sığabilecek kadar uzun olan anlamı burada"
        compose.setContent {
            LyriTheme {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Box(Modifier.requiredSize(240.dp, 135.dp).background(Color.Black).padding(16.dp)) {
                        MiniLyrics(at(2_500, LyricsUiState.Timed(rows, translated = mapOf(long to meaning))), true, true, Color.Magenta, Modifier.fillMaxSize())
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        Thread.sleep(300) // until the screen shows it
        shoot("mini-translated")
        val line = compose.onNodeWithText(long).fetchSemanticsNode().boundsInRoot
        val under = compose.onNodeWithText(meaning).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("$line $under", line.bottom <= under.top + 1)
        compose.onNodeWithText("Last").assertDoesNotExist()
    }
}
