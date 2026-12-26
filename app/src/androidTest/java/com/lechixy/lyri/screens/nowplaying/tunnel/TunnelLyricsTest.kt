package com.lechixy.lyri.screens.nowplaying.tunnel

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import com.lechixy.lyri.screens.nowplaying.LyricsControls
import com.lechixy.lyri.screens.nowplaying.LyricsControlsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.layered
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.TunnelBackdrop
import com.lechixy.lyri.data.settings.TunnelWords
import com.lechixy.lyri.data.tunnel.lineUnits
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.LyricsActions
import com.lechixy.lyri.screens.nowplaying.LyricsUiState
import com.lechixy.lyri.screens.nowplaying.TimedLyrics
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TunnelLyricsTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val album = AlbumColors(Color(0xFFFFB36B), Color(0xFF9BE7FF), Color(0xFFFFC6E2))
    private val lines = listOf("gördün mü beni", "I love you (love you baby)", "yağmur yağıyor bu gece", "come back home").mapIndexed { index, text ->
        val start = 2_000L + index * 3_000
        LyricLine(text, start, start + 2_800, Regex("\\S+\\s*").findAll(text).toList().let { parts ->
            parts.mapIndexed { word, part -> LyricWord(part.value, start + word * 2_800L / parts.size, start + (word + 1) * 2_800L / parts.size) }
        })
    }

    private fun lyrics(): LyricsUiState.Timed {
        val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(context.assets.open("lyric-themes.json").bufferedReader().readText())!!)
        val rows = lines.map { emphasis.layered(LyricRow.Line(it, it.endMs)) }
        val units = emphasis.tunnelUnits(lines)
        val words = emphasis.lineUnits(lines)
        val themes = (rows.flatMap { it.cues }.map { it.theme } + (units + words).mapNotNull { it.cue?.theme }).toSet()
        return LyricsUiState.Timed(rows, themes.mapNotNull { id -> emphasis.style(id)?.let { id to it } }.toMap(), units, words)
    }

    /** A cover in two colours, bright enough to tell from the other backdrops. */
    private val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until 64) for (x in 0 until 64) setPixel(x, y, if (x + y < 64) 0xFFE0702A.toInt() else 0xFF2A9BE0.toInt())
    }.asImageBitmap()

    private var position by mutableStateOf(0L)
    private var settings by mutableStateOf(LyriSettings(tunnel = true))
    private var fullscreen by mutableStateOf(false)

    /** The words over the background that fills the window behind them, and the controls that the top bar shows. */
    private fun show(actions: LyricsActions = LyricsActions()) {
        val lyrics = lyrics()
        compose.mainClock.autoAdvance = false // the stars never rest, so the screen is never idle
        compose.setContent {
            val sky = remember { TunnelSky() }
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Column {
                    Row { LyricsControls(LyricsControlsState(true, settings.tunnel!!, fullscreen, settings, actions, album.primary) { fullscreen = it }) }
                    Box(Modifier.fillMaxWidth().height(560.dp).testTag("stage")) {
                        TunnelBackground(sky, album, cover, settings.tunnelBackdrop, true, { 1f }, Modifier.fillMaxSize())
                        TimedLyrics(lyrics, { position }, settings, settings.tunnel!!, {}, true, album.primary, sky, Modifier.fillMaxSize())
                    }
                }
            }
        }
        Thread.sleep(300) // the motion sheet loads off the main thread
        run(200)
    }

    /** Plays [ms] of the song, a frame at a time. */
    private fun run(ms: Int) = repeat(ms / 16) {
        position += 16
        compose.mainClock.advanceTimeByFrame()
    }

    private fun capture(name: String): Bitmap {
        val image = compose.onNodeWithTag("stage").captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
    }

    private fun Bitmap.count(test: (r: Int, g: Int, b: Int) -> Boolean): Int {
        val pixels = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        return pixels.count { test(it shr 16 and 0xFF, it shr 8 and 0xFF, it and 0xFF) }
    }

    /** The word being sung is large and white; long after the last word only stars are left. */
    @Test fun sungWordIsDrawnBigAndBright() {
        show()
        position = 1_900
        run(500)
        val sung = capture("tunnel-sung").count { r, g, b -> r > 235 && g > 235 && b > 235 }
        position = 60_000
        run(1_600)
        val empty = capture("tunnel-empty").count { r, g, b -> r > 235 && g > 235 && b > 235 }
        assertTrue("sung $sung, empty $empty", sung > empty + 1_500)
    }

    /** A themed lead with backing vocals under it, for a look at both; nothing here may crash. */
    @Test fun flightThroughTheSong() {
        show()
        for (at in listOf(3_400L, 5_900L, 6_700L, 8_300L, 9_600L, 12_500L)) {
            position = at - 480
            run(480)
            Thread.sleep(40)
            capture("tunnel-$at")
        }
    }

    /** Whole lines build up in the middle, and the view can change between the two while a song plays. */
    @Test fun linesBuildUp() {
        settings = LyriSettings(tunnel = true, tunnelWords = TunnelWords.Lines)
        show()
        fun bright(at: Long): Int {
            position = at - 480
            run(480)
            Thread.sleep(40)
            run(32)
            return capture("lines-$at").count { r, g, b -> r > 200 && g > 200 && b > 200 }
        }
        val first = bright(2_700)
        val whole = bright(4_850)
        assertTrue("first word $first, whole line $whole", whole > first * 1.5)
        for (at in listOf(5_900L, 7_600L, 8_300L, 10_600L, 12_500L)) bright(at)
        settings = LyriSettings(tunnel = true, tunnelWords = TunnelWords.Flying)
        bright(9_600)
        settings = LyriSettings(tunnel = true, tunnelWords = TunnelWords.Lines)
        bright(10_600)
    }

    @Test fun backdropsDiffer() {
        show()
        position = 60_000
        fun corner(backdrop: TunnelBackdrop): Triple<Double, Double, Double> {
            settings = LyriSettings(tunnel = true, tunnelBackdrop = backdrop)
            run(900)
            val image = capture("backdrop-$backdrop")
            val pixels = (image.width / 4 until image.width / 2 step 3).flatMap { x -> (image.height / 5 until image.height / 2 step 3).map { y -> image.getPixel(x, y) } }
            return Triple(pixels.map { it shr 16 and 0xFF }.average(), pixels.map { it shr 8 and 0xFF }.average(), pixels.map { it and 0xFF }.average())
        }
        val black = corner(TunnelBackdrop.Amoled)
        val tint = corner(TunnelBackdrop.Tint)
        val albumCover = corner(TunnelBackdrop.Album)
        assertTrue("amoled $black, tint $tint", tint.first > black.first + 8)
        assertTrue("tint $tint, cover $albumCover", albumCover.first > tint.first + 15)
    }

    /** The controls change the view, the background and full screen; the list has its own. */
    @Test fun controlsWork() {
        val calls = ArrayList<String>()
        show(LyricsActions(onTunnel = { calls += "tunnel $it" }, onBackdrop = { calls += "$it" }, onStarSync = { calls += "stars $it" }))
        fun button(label: String) = compose.onNodeWithContentDescription(label)
        fun string(id: Int, vararg args: Any) = context.getString(id, *args)
        button(string(R.string.star_sync)).assertDoesNotExist()
        button(string(R.string.tunnel_view)).assertIsDisplayed().performClick()
        button(string(R.string.tunnel_backdrop, string(R.string.tunnel_backdrop_album))).performClick()
        run(600)
        compose.onNodeWithText(string(R.string.tunnel_backdrop_tint)).performClick()
        run(50)
        assertEquals("Tint", calls.last())
        androidx.test.espresso.Espresso.pressBack()
        run(600)
        button(string(R.string.tunnel_fullscreen)).performClick()
        run(50)
        assertEquals(listOf("tunnel false", "Tint"), calls)
        assertTrue(fullscreen)
        button(string(R.string.tunnel_fullscreen_exit)).assertIsDisplayed()
        settings = LyriSettings(tunnel = false)
        run(500)
        button(string(R.string.tunnel_fullscreen_exit)).assertDoesNotExist()
        button(string(R.string.star_sync)).performClick()
        run(50)
        assertEquals("stars false", calls.last())
    }

    /** Opening and closing the tunnel moves no button that stays, on any frame, and the tunnel's own is the last. */
    @Test fun theButtonsKeepTheirPlaces() {
        show()
        fun left(id: Int) = compose.onNodeWithContentDescription(context.getString(id)).fetchSemanticsNode().boundsInRoot.left
        // The row grows at its start, so places are told from its end, where the top bar holds it.
        fun gap() = left(R.string.tunnel_view) - left(R.string.song_info)
        val gap = gap()
        for (tunnel in listOf(false, true)) {
            settings = LyriSettings(tunnel = tunnel)
            repeat(40) {
                run(16)
                assertEquals("frame $it, tunnel $tunnel", gap, gap(), 1f)
            }
            if (!tunnel) assertTrue(left(R.string.star_sync) < left(R.string.tunnel_view))
        }
    }
}
