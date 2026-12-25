package com.lechixy.lyri.screens.nowplaying

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.data.effects.LyricEffects
import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.lyrics.VocalLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MotionTest {
    @get:Rule val compose = createComposeRule()

    /** The motions are read off the main thread; have them ready, so that a burst is not over before they are. */
    @Before fun loadMotions() {
        LyricEffects.load(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    /** A red theme whose symbols fly upward (direction -1), so red pixels above the line can only be symbols. */
    private val themes = mapOf("love" to ThemeStyle(listOf("#ff0000", "#ff0000"), listOf("♥", "♥"), direction = -1))
    private val rows = listOf(
        LyricRow.Line(LyricLine("before", 0, 400), 400),
        themed(
            LyricLine("my love", 400, 3_000, listOf(LyricWord("my ", 400, 500), LyricWord("love", 500, 2_000))),
            Cue(3, 7, "love", 500, 2_000, automatic = true, particles = true),
        ),
        LyricRow.Line(LyricLine("after", 3_000, 6_000), 6_000),
    )

    private fun themed(line: LyricLine, cue: Cue) =
        LyricRow.Line(line, line.endMs, VocalLayer(line, listOf(cue), listOf(cue.start until cue.end)))

    /** Red pixels in the list above the active line's top edge, a quarter of a second into the burst. */
    private fun redAboveLine(motionAllowed: Boolean): Int {
        var position by mutableLongStateOf(100L) // the first frames are slow: the burst begins after them
        compose.setContent {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                LyricsList(rows, { position }, Modifier.fillMaxSize().background(Color(0xFF202030)).testTag("list"), themes = themes, motionAllowed = motionAllowed)
            }
        }
        compose.waitForIdle()
        position = 510L
        compose.waitForIdle()
        Thread.sleep(250)
        position = 520L
        compose.waitForIdle()
        val line = compose.onNodeWithText("my love").fetchSemanticsNode().boundsInRoot
        val list = compose.onNodeWithTag("list").fetchSemanticsNode().boundsInRoot
        val image = compose.onNodeWithTag("list").captureToImage().asAndroidBitmap()
        val bottom = (line.top - list.top).toInt().coerceIn(0, image.height)
        var red = 0
        for (y in 0 until bottom) for (x in 0 until image.width) {
            val c = image.getPixel(x, y)
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            if (r > 150 && g < 100 && b < 100) red++
        }
        return red
    }

    @Test fun burstDrawsSymbols() {
        val red = redAboveLine(motionAllowed = true)
        assertTrue("expected symbol pixels above the line, got $red", red > 20)
    }

    @Test fun motionOffDrawsNoSymbols() {
        assertEquals(0, redAboveLine(motionAllowed = false))
    }

    /** A theme that explodes breaks its word into letters that leave the line; the rest of the line stays. */
    @Test fun explodingLettersLeaveTheLine() {
        val boom = mapOf("boom" to ThemeStyle(listOf("#ff0000", "#ff0000"), listOf("", ""), direction = -1, letters = "explode"))
        val line = LyricLine("my boom", 0, 5_000, listOf(LyricWord("my ", 0, 50), LyricWord("boom", 50, 5_000)))
        var position by mutableLongStateOf(10L)
        compose.setContent {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                LyricsList(
                    listOf(themed(line, Cue(3, 7, "boom", 50, 5_000, automatic = true, particles = true))), { position },
                    Modifier.fillMaxSize().background(Color(0xFF202030)).testTag("list"), themes = boom, motionAllowed = true,
                )
            }
        }
        compose.waitForIdle()
        fun ink(): Int {
            position += 1
            compose.waitForIdle()
            val row = compose.onNodeWithText("my boom").fetchSemanticsNode().boundsInRoot
            val image = compose.onNodeWithTag("list").captureToImage().asAndroidBitmap()
            return (0 until row.top.toInt()).sumOf { y -> (0 until image.width).count { x -> (image.getPixel(x, y) shr 16 and 0xFF) > 90 } }
        }
        position = 60L
        compose.waitForIdle()
        Thread.sleep(330)
        val flying = ink()
        Thread.sleep(1_100)
        assertTrue("expected letters above the line, got $flying", flying > 20)
        assertEquals("the letters did not come back", 0, ink())
    }

    /** A line that just became active is still fading in; its burst must not be clipped to the line's box. */
    @Test fun burstOnNewlyActiveLineIsNotClipped() {
        var position by mutableLongStateOf(100L)
        compose.setContent {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                LyricsList(rows, { position }, Modifier.fillMaxSize().background(Color(0xFF202030)).testTag("list"), themes = themes, motionAllowed = true)
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        fun capture(): Pair<android.graphics.Bitmap, Long> {
            // Off the line first, so that the highlight starts anew.
            position = 100L
            compose.mainClock.advanceTimeBy(1_000)
            val began = SystemClock.uptimeMillis()
            position = 505L // the line becomes active and its highlight starts
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeByFrame()
            // The burst runs on the wall clock, the row's fade-in on the test clock (barely started).
            Thread.sleep((began + 200 - SystemClock.uptimeMillis()).coerceAtLeast(0))
            position = 520L
            compose.mainClock.advanceTimeByFrame()
            return compose.onNodeWithTag("list").captureToImage().asAndroidBitmap() to SystemClock.uptimeMillis() - began
        }
        // A slow emulator can take the picture after the burst is over; such a picture says nothing.
        val (image, took) = generateSequence(::capture).take(8).let { tries -> tries.firstOrNull { it.second < 550 } } ?: throw AssertionError("Too slow to catch the burst")
        val line = compose.onNodeWithText("my love").fetchSemanticsNode().boundsInRoot
        val list = compose.onNodeWithTag("list").fetchSemanticsNode().boundsInRoot
        val bottom = (line.top - list.top).toInt().coerceIn(0, image.height)
        var red = 0
        for (y in 0 until bottom) for (x in 0 until image.width) {
            val c = image.getPixel(x, y)
            if (((c shr 16) and 0xFF) > 120 && ((c shr 8) and 0xFF) < 100 && (c and 0xFF) < 100) red++
        }
        assertTrue("expected symbol pixels above the line during its fade-in, got $red after $took ms", red > 20)
    }
}
