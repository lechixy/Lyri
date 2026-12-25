package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.Emphasis
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.lyrics.VocalLayer
import com.lechixy.lyri.screens.nowplaying.sung.SungFrame
import com.lechixy.lyri.screens.nowplaying.sung.SungModel
import com.lechixy.lyri.screens.nowplaying.sung.SungText
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SungTextTest {
    @get:Rule val compose = createComposeRule()

    private val pink = mapOf("love" to ThemeStyle(listOf("#ffd1ed", "#ff7fbd"), listOf("♥", "♥"), direction = -1))
    private val timed = LyricLine("my love", 0, 3_000, listOf(LyricWord("my ", 0, 500), LyricWord("love", 500, 1_500)))
    private val cue = Cue(3, 7, "love", 500, 1_500, automatic = true, particles = true)

    /** Word-timed, right-to-left and untimed lines all draw something and keep their text for screen readers. */
    @Test fun allLineKindsRender() {
        val lines = listOf(
            LyricLine("I been tryna call", 0, 3_000, listOf(LyricWord("I ", 0, 300), LyricWord("been ", 300, 600), LyricWord("tryna ", 600, 1_400), LyricWord("call", 1_400, 2_900))),
            LyricLine("أنا أحاول الاتصال", 0, 3_000, listOf(LyricWord("أنا ", 0, 500), LyricWord("أحاول ", 500, 1_500), LyricWord("الاتصال", 1_500, 3_000))),
            LyricLine("no word timing here", 0, 3_000),
        )
        compose.setContent {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                val colors = sungColors(Color.Cyan)
                Column(Modifier.fillMaxWidth().background(Color(0xFF202030))) {
                    lines.forEach { SungText(SungModel(it), leadType(), emptyList(), null, { SungFrame(colors, active = true, positionMs = 1_700) }) }
                }
            }
        }
        for (line in lines) {
            val image = compose.onNodeWithText(line.text).captureToImage().asAndroidBitmap()
            val bright = (0 until image.width).sumOf { x -> (0 until image.height).count { y -> (image.getPixel(x, y) shr 8 and 0xFF) > 150 } }
            assertTrue("\"${line.text}\" drew $bright bright pixels", bright > 200)
        }
    }

    /** With the "love" cue lit, its letters turn toward the theme's pink while "my" stays white. */
    @Test fun emphasisedWordIsColoured() {
        var position by mutableLongStateOf(1_440L)
        list(LyricRow.Line(timed, 3_000, VocalLayer(timed, listOf(cue)))) { position }
        Thread.sleep(400) // the level rises over at most 185 ms of real time
        position = 1_460L
        compose.waitForIdle()
        val (my, love) = redOverBlue("my love")
        assertTrue("\"my\" should stay white, red-blue=$my", abs(my) < 12)
        assertTrue("\"love\" should turn pink, red-blue=$love", love > 20)
    }

    /** Lyrics without timing show themed words in their colours. */
    @Test fun plainLyricsAreColoured() {
        compose.setContent {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                PlainLyrics(LyricsUiState.Plain("my love", listOf(Emphasis(3, 7, "love")), listOf(3..6), pink), Color.Cyan, motion = false, particles = false, Modifier.fillMaxSize().background(Color(0xFF202030)))
            }
        }
        val (my, love) = redOverBlue("my love")
        assertTrue("\"my\" should stay white, red-blue=$my", abs(my) < 12)
        assertTrue("\"love\" should be pink, red-blue=$love", love > 20)
    }

    /** A tap on a themed word replays its colours and symbols, also on a line that is not being sung; a tap beside it does not. */
    @Test fun tappedWordReplays() {
        val other = LyricLine("now", 10_000, 12_000)
        var position by mutableLongStateOf(10_100L)
        list(LyricRow.Line(timed, 3_000, VocalLayer(timed, listOf(cue), listOf(3..6))), LyricRow.Line(other, 12_000)) { position }
        fun tapAt(share: Float): Double {
            compose.onNodeWithText("my love").performTouchInput { click(Offset(share * em(), height / 2f)) }
            Thread.sleep(300)
            position += 1
            compose.waitForIdle()
            return redOverBlue("my love", bright = 300).second
        }
        val beside = tapAt(0.3f)
        val on = tapAt(2.6f)
        assertTrue("beside the word: $beside, on it: $on", on > beside + 15)
    }

    private fun em() = compose.density.run { 28f * density * fontScale }

    private fun list(vararg rows: LyricRow, position: () -> Long) {
        compose.setContent {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                LyricsList(rows.toList(), position, Modifier.fillMaxSize().background(Color(0xFF202030)).testTag("list"), pink, motionAllowed = true)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("list").assertExists()
    }

    /** Mean red minus blue of the text's pixels in its first fifth ("my") and its second half ("love"). */
    private fun redOverBlue(text: String, bright: Int = 520): Pair<Double, Double> {
        val image = compose.onNodeWithText(text).captureToImage().asAndroidBitmap()
        val pixels = ArrayList<IntArray>()
        // The notice about the timing sits at the bottom of a plain text's node.
        for (y in 0 until minOf(image.height, 400)) for (x in 0 until image.width) {
            val c = image.getPixel(x, y)
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            if (r + g + b > bright) pixels += intArrayOf(x, r - b)
        }
        val left = pixels.minOf { it[0] }
        val width = pixels.maxOf { it[0] } - left
        fun mean(part: List<IntArray>) = part.map { it[1] }.average()
        return mean(pixels.filter { it[0] < left + width * 0.2 }) to mean(pixels.filter { it[0] > left + width * 0.5 })
    }
}
