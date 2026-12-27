package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import com.lechixy.lyri.data.lyrics.LyricWord
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.VocalLayer
import com.lechixy.lyri.data.lyrics.splitBackingVocals
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LyricsListTest {
    @get:Rule val compose = createComposeRule()

    private val rows = listOf(
        LyricRow.Line(LyricLine("first", 0, 10_000), 10_000),
        LyricRow.Line(LyricLine("second", 10_000, 20_000), 20_000),
        LyricRow.Line(LyricLine("third", 20_000, 30_000), 30_000),
    )

    /** A pause or seek hands the list a new position provider for the same rows; the highlight must follow it. */
    @Test fun activeRowFollowsNewPositionProvider() {
        var provider by mutableStateOf({ 5_000L })
        compose.setContent { LyricsList(rows, provider) }
        compose.onNodeWithText("first").assertIsSelected()

        provider = { 15_000L }
        compose.waitForIdle()

        compose.onNodeWithText("second").assertIsSelected()
        compose.onNodeWithText("first").assertIsNotSelected()
    }

    /** The mark of a picked line has its full size from the first moment, though the line itself is faint and blurred. */
    @Test fun aPickIsMarkedWhole() {
        val picks = LinePicks()
        compose.setContent { Box(Modifier.background(Color.Black).padding(40.dp).testTag("page")) { LyricsList(rows, { 5_000L }, Modifier.fillMaxSize(), accent = Color.White, picks = picks) } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val row = compose.onNodeWithText("second").fetchSemanticsNode().boundsInRoot
        val page = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot
        val step = with(compose.density) { 5.dp.toPx() }
        picks.toggle(1)
        val seen = List(16) {
            compose.mainClock.advanceTimeByFrame()
            val image = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            val (inside, beside) = listOf(-step, step).map { image.getPixel((row.right + it - page.left).toInt(), (row.center.y - page.top).toInt()) and 255 }
            assertEquals("frame $it", inside.toFloat(), beside.toFloat(), 4f)
            inside
        }
        assertTrue("$seen", seen.first() < 25 && seen.last() > 35 && seen.zipWithNext().all { (a, b) -> b >= a - 2 })
    }

    /** Scrolling by hand stops the list following the song; the follow button brings it back. */
    @Test fun followButtonAppearsAfterUserScroll() {
        val many = (0 until 60).map { LyricRow.Line(LyricLine("line $it", it * 10_000L, (it + 1) * 10_000L), (it + 1) * 10_000L) }
        compose.setContent { LyricsList(many, { 5_000L }, Modifier.fillMaxSize().testTag("lyrics")) }
        val follow = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.lyrics_follow)
        compose.onNodeWithText(follow).assertDoesNotExist()

        compose.onNodeWithTag("lyrics").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithText(follow).assertIsDisplayed().performClick()
        compose.waitForIdle()

        compose.onNodeWithText(follow).assertDoesNotExist()
        compose.onNodeWithText("line 0").assertIsDisplayed().assertIsSelected()
    }

    private val many = (0 until 60).map { LyricRow.Line(LyricLine("line $it", it * 10_000L, (it + 1) * 10_000L), (it + 1) * 10_000L) }

    /** The last line can end while the follow button is fading out; tapping it then must not crash. */
    @Test fun followTapAfterLastLineDoesNotCrash() {
        var position by mutableStateOf(5_000L)
        compose.setContent { LyricsList(many, { position }, Modifier.fillMaxSize().testTag("lyrics")) }
        val follow = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.lyrics_follow)
        compose.onNodeWithTag("lyrics").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        position = 10_000_000L
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText(follow).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** A new song's lyrics follow again even if the user had scrolled the previous song's. */
    @Test fun newLyricsFollowAgain() {
        var shown by mutableStateOf(many)
        compose.setContent { LyricsList(shown, { 5_000L }, Modifier.fillMaxSize().testTag("lyrics")) }
        val follow = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.lyrics_follow)
        compose.onNodeWithTag("lyrics").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithText(follow).assertIsDisplayed()

        shown = many.map { LyricRow.Line(it.line.copy(text = "next " + it.line.text), it.endMs) }
        compose.waitForIdle()
        compose.onNodeWithText(follow).assertDoesNotExist()
    }

    /** The current line's centre sits a third of the way down the list, as on the site. */
    @Test fun activeLineSitsAtOneThird() {
        compose.setContent { LyricsList(many, { 205_000L }, Modifier.height(900.dp).fillMaxWidth().testTag("lyrics")) }
        compose.waitForIdle()
        val list = compose.onNodeWithTag("lyrics").getUnclippedBoundsInRoot()
        val line = compose.onNodeWithText("line 20").getUnclippedBoundsInRoot()
        val centre = (line.top + line.bottom) / 2 - list.top
        assertEquals(300f, centre.value, 12f)
    }

    /** A resized window or a rotation moves the current line back to its place at once, not at the next line. */
    @Test fun resizingKeepsTheActiveLineInPlace() {
        var height by mutableStateOf(900.dp)
        compose.setContent { LyricsList(many, { 205_000L }, Modifier.height(height).fillMaxWidth().testTag("lyrics")) }
        compose.waitForIdle()
        height = 420.dp
        compose.waitForIdle()
        val list = compose.onNodeWithTag("lyrics").getUnclippedBoundsInRoot()
        val line = compose.onNodeWithText("line 20").getUnclippedBoundsInRoot()
        assertEquals(420 * 0.33f, ((line.top + line.bottom) / 2 - list.top).value, 8f)
    }

    /** After a scroll by hand the list follows the song again on its own, four seconds later. */
    @Test fun followsAgainAfterAWhile() {
        compose.setContent { LyricsList(many, { 5_000L }, Modifier.fillMaxSize().testTag("lyrics")) }
        val follow = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.lyrics_follow)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("lyrics").performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithText(follow).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText(follow).assertDoesNotExist()
        compose.onNodeWithText("line 0").assertIsDisplayed()
    }

    /** Bracketed backing vocals sit under the lead, in smaller type. */
    @Test fun backingVocalsSitUnderTheLead() {
        val split = splitBackingVocals(LyricLine("stay with me (with me)", 0, 5_000))
        val row = LyricRow.Line(LyricLine("stay with me (with me)", 0, 5_000), 5_000, split.lead?.let { VocalLayer(it) }, split.backing?.let { VocalLayer(it) })
        compose.setContent { LyricsList(listOf(row), { 100L }, Modifier.fillMaxSize()) }
        val lead = compose.onNodeWithText("stay with me", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val backing = compose.onNodeWithText("with me", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("backing at ${backing.top}, lead ends at ${lead.bottom}", backing.top >= lead.bottom)
        assertTrue(backing.bottom - backing.top < (lead.bottom - lead.top) * 0.8f)
    }

    /** A tap on a line plays the song from there, and a list the user had scrolled follows again. */
    @Test fun tappedLinePlaysFromThere() {
        var position by mutableStateOf(5_000L)
        val sought = ArrayList<Long>()
        compose.setContent {
            LyricsList(many, { position }, Modifier.fillMaxSize().testTag("lyrics"), motionAllowed = true, onSeek = { sought += it; position = it })
        }
        compose.onNodeWithTag("lyrics").performTouchInput { swipeUp(durationMillis = 600) }
        compose.mainClock.advanceTimeBy(300)
        val line = (2 until 60).first { runCatching { compose.onNodeWithText("line $it").assertIsDisplayed() }.isSuccess } + 2
        compose.onNodeWithText("line $line").performTouchInput { click(centerLeft + androidx.compose.ui.geometry.Offset(20f, 0f)) }
        compose.waitForIdle()
        assertEquals(listOf(line * 10_000L), sought.toList())
        compose.onNodeWithText("line $line").assertIsDisplayed().assertIsSelected()
        val follow = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.lyrics_follow)
        compose.onNodeWithText(follow).assertDoesNotExist()
        val list = compose.onNodeWithTag("lyrics").getUnclippedBoundsInRoot()
        val bounds = compose.onNodeWithText("line $line").getUnclippedBoundsInRoot()
        assertEquals((list.bottom - list.top).value * 0.33f, ((bounds.top + bounds.bottom) / 2 - list.top).value, 12f)
    }

    /** The reading of the current line fills with its words, and stays as it is when the user does not want that. */
    @Test fun aReadingFillsWithTheWords() {
        val words = listOf(LyricWord("君の", 0, 4_000), LyricWord("世界", 4_000, 8_000))
        val song = listOf(LyricRow.Line(LyricLine("君の世界", 0, 8_000, words), 8_000))
        val reading = com.lechixy.lyri.data.romanize.Romanized("kimino sekai", listOf(com.lechixy.lyri.data.romanize.ReadMark(0, 0), com.lechixy.lyri.data.romanize.ReadMark(6, 2), com.lechixy.lyri.data.romanize.ReadMark(11, 4)))
        val fill = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalRomanizedFill provides fill.value, LocalContentColor provides Color.White) {
                LyricsList(song, { 4_000L }, Modifier.height(700.dp).fillMaxWidth().background(Color.Black).testTag("lyrics"), romanized = mapOf("君の世界" to reading))
            }
        }
        fun brightest(): Pair<Float, Float> {
            compose.waitForIdle()
            val image = compose.onNodeWithText("kimino sekai", useUnmergedTree = true).captureToImage().toPixelMap()
            fun side(columns: IntRange) = columns.maxOf { x -> (0 until image.height).maxOf { y -> image[x, y].luminance() } }
            val ink = (0 until image.width).filter { x -> (0 until image.height).any { y -> image[x, y].luminance() > 0.08f } }
            val width = ink.last() - ink.first()
            return side(ink.first()..ink.first() + width / 4) to side(ink.last() - width / 5..ink.last())
        }
        val (sung, unsung) = brightest()
        assertTrue("$sung and $unsung", sung > 0.8f && unsung < 0.4f)
        fill.value = false
        val (start, end) = brightest()
        assertEquals(start, end, 0.08f)
    }

    /** Every line's reading fills in its turn, not only that of the line that was current when the lyrics came up. */
    @Test fun theNextReadingFillsToo() {
        val song = listOf("君の" to 0L, "世界" to 8_000L, "空の" to 16_000L).map { (text, start) ->
            LyricRow.Line(LyricLine(text, start, start + 8_000, listOf(LyricWord(text, start, start + 4_000))), start + 8_000)
        }
        val readings = mapOf("君の" to "kimino", "世界" to "sekai", "空の" to "sorano").mapValues { com.lechixy.lyri.data.romanize.Romanized(it.value) }
        var position by mutableStateOf(6_000L)
        compose.setContent {
            CompositionLocalProvider(LocalRomanizedFill provides true, LocalContentColor provides Color.White) {
                LyricsList(song, { position }, Modifier.height(700.dp).fillMaxWidth().background(Color.Black).testTag("lyrics"), romanized = readings)
            }
        }
        fun light(reading: String): Float {
            compose.waitForIdle()
            val image = compose.onNodeWithText(reading, useUnmergedTree = true).captureToImage().toPixelMap()
            return (0 until image.width).maxOf { x -> (0 until image.height).maxOf { y -> image[x, y].luminance() } }
        }
        for ((at, sung) in listOf(6_000L to "kimino", 14_000L to "sekai", 22_000L to "sorano")) {
            position = at
            val lights = readings.values.associate { it.text to light(it.text) }
            assertTrue("$sung in $lights", lights.all { (text, light) -> if (text == sung) light > 0.8f else light < 0.6f })
        }
    }

    /** Translations that come later push the lines apart little by little, and the current line keeps its place. */
    @Test fun notesComeInAndTheCurrentLineStays() {
        val rows = List(20) { LyricRow.Line(LyricLine("line $it", it * 10_000L, (it + 1) * 10_000L), (it + 1) * 10_000L) }
        val notes = mutableStateOf(emptyMap<String, String>())
        compose.setContent { LyricsList(rows, { 85_000L }, Modifier.height(700.dp).fillMaxWidth().testTag("lyrics"), motionAllowed = true, particles = false, translated = notes.value) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        fun height() = compose.onNodeWithText("line 8", substring = true).getUnclippedBoundsInRoot().run { (bottom - top).value }
        fun centre() = compose.onNodeWithText("line 8", substring = true).getUnclippedBoundsInRoot().run { (bottom + top).value / 2 }
        val before = height()
        val place = centre()
        notes.value = rows.associate { it.line.text to "meaning of ${it.line.text}" }
        val heights = List(60) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals("Frame $it", place, centre(), 9f)
            height()
        }
        assertTrue("$before $heights", heights.count { it > before + 1 && it < heights.last() - 1 } > 5 && heights.last() > before + 10)
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(place, centre(), 1.5f)
        notes.value = emptyMap()
        compose.mainClock.advanceTimeBy(2_500)
        assertEquals(before, height(), 0.5f)
        assertEquals(place, centre(), 1.5f)
    }

    /** In a duet the second singer's lines stand at the far side, and nobody's line takes the whole width. */
    @Test fun theSecondSingerStandsAtTheOtherSide() {
        val duet = listOf(
            LyricRow.Line(LyricLine("mine", 0, 10_000), 10_000),
            LyricRow.Line(LyricLine("yours", 10_000, 20_000, second = true), 20_000),
        )
        compose.setContent { LyricsList(duet, { 5_000L }, Modifier.height(700.dp).fillMaxWidth().testTag("lyrics"), romanized = mapOf("yours" to com.lechixy.lyri.data.romanize.Romanized("reading"))) }
        compose.waitForIdle()
        val image = compose.onNodeWithTag("lyrics").captureToImage()
        val pixels = image.toPixelMap()
        val list = compose.onNodeWithTag("lyrics").getUnclippedBoundsInRoot()
        val scale = image.width / (list.right - list.left).value
        fun inkCentre(text: String): Float {
            val bounds = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val back = pixels[0, 0]
            val columns = (0 until image.width).filter { x -> ((bounds.top.value * scale).toInt()..(bounds.bottom.value * scale).toInt().coerceAtMost(image.height - 1)).any { y -> abs(pixels[x, y].luminance() - back.luminance()) > 0.25f } } // letters, not the glow of the line above
            return (columns.first() + columns.last()) / 2f / image.width
        }
        assertTrue("mine at ${inkCentre("mine")}", inkCentre("mine") < 0.4f)
        assertTrue("yours at ${inkCentre("yours")}", inkCentre("yours") > 0.6f)
        assertTrue("reading at ${inkCentre("reading")}", inkCentre("reading") > 0.6f)
        assertTrue(compose.onNodeWithText("reading", useUnmergedTree = true).getUnclippedBoundsInRoot().top >= compose.onNodeWithText("yours", useUnmergedTree = true).getUnclippedBoundsInRoot().bottom - 1.dp)
    }
}
