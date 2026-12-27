package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.components.LocalLyriChrome
import com.lechixy.lyri.components.LyriChrome
import com.lechixy.lyri.components.LyriTopBar
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.settings.EdgeLight
import com.lechixy.lyri.data.settings.EdgeLightColor
import com.lechixy.lyri.data.settings.EdgeLightLook
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.TunnelBackdrop
import com.lechixy.lyri.data.settings.TunnelWords
import com.lechixy.lyri.data.settings.edgeLightLook
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.testing.shoot
import com.lechixy.lyri.theme.LyriTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The buttons of the top bar that open a bubble, over the page they change; pictures stay on the device. */
@RunWith(AndroidJUnit4::class)
class BarBubblesTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(context.assets.open("lyric-themes.json").bufferedReader().readText())!!)
    private var overMobile = 0
    private var download by mutableStateOf<com.lechixy.lyri.data.translate.LanguageDownload?>(null)
    private var settings by mutableStateOf(LyriSettings(tunnel = false))
    private var timed = true
    private val chrome = LyriChrome()

    private fun show(widthDp: Int, heightDp: Int) {
        val rows = List(8) { LyricLine("Yıldızlar düşerken avuçlarıma", it * 3_000L, it * 3_000L + 2_900) }.map { LyricRow.Line(it, it.endMs) }
        val art = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawColor(0xFF1A6A8F.toInt()) }
        val state = NowPlayingUiState.Playing(
            NowPlaying(PlaybackOrigin.MediaSession("com.spotify.music"), "Mavi", "Başka Biri", "Album", 192_000, 3_200, SystemClock.elapsedRealtime(), 1f, null, art),
            if (!timed) LyricsUiState.Plain(rows.joinToString("\n") { it.line.text }) else LyricsUiState.Timed(rows, tunnel = emphasis.tunnelUnits(rows.map { it.line })),
        )
        val actions = LyricsActions(onSongInfo = { settings = settings.copy(songInfo = it) }, onCoverStyle = { settings = settings.copy(coverStyle = it) }, onTranslate = { settings = settings.copy(translate = it) }, onBackdrop = { settings = settings.copy(tunnelBackdrop = it) }, onTunnelWords = { settings = settings.copy(tunnelWords = it) }, onEdgeLight = { settings = settings.copy(edgeLight = it.style, edgeLightColor = it.color, edgeLightStrength = it.strength, edgeLightSize = it.size) })
        compose.mainClock.autoAdvance = false
        compose.setContent {
            // The device's own density: a bubble has a window of its own, which takes no other.
            CompositionLocalProvider(LocalLyriChrome provides chrome, LocalLanguageDownload provides download, LocalDownloadOverMobile provides { overMobile++ }) {
                LyriTheme(darkTheme = true) {
                    Box(Modifier.requiredSize(widthDp.dp, heightDp.dp)) {
                        chrome.backdrop?.invoke()
                        NowPlayingContent(state, settings, actions) {}
                        LyriTopBar(brand = chrome.brand, actions = chrome.actions)
                    }
                }
            }
        }
    }

    private val wide = context.resources.displayMetrics.run { widthPixels / density }.toInt()
    private val high = context.resources.displayMetrics.run { heightPixels / density }.toInt()
    private fun showWhole() = show(wide, high)

    private fun run(ms: Int) = repeat(ms / 16) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(8)
    }

    private fun text(id: Int) = context.getString(id)
    private fun slide(id: Int, percent: Float) = compose.onNodeWithContentDescription(text(id)).performSemanticsAction(SemanticsActions.SetProgress) { it(percent) }

    /** The bubble is where it was placed, so its tail, which is drawn for that place, is at the middle of the button. */
    private fun assertPointsAt(button: String) {
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val anchor = compose.onNodeWithContentDescription(button).fetchSemanticsNode()
        val middle = anchor.positionOnScreen.x + anchor.size.width / 2f
        val left = compose.onNodeWithTag("bubble").fetchSemanticsNode().positionOnScreen.x
        val expected = minOf(middle - 42 * density, metrics.widthPixels - (268 + 8) * density)
        assertEquals("Bubble's left edge for $button", expected, left, 2f)
    }

    /** Lyrics with one view have only this button at the end of the bar, close to the edge of the screen. */
    @Test fun theLastButtonHasItsTailToo() {
        settings = LyriSettings(tunnel = false)
        timed = false
        showWhole()
        run(2_000)
        compose.onNodeWithContentDescription(text(R.string.settings_edge_light)).performClick()
        run(900)
        assertPointsAt(text(R.string.settings_edge_light))
        shoot("bubble-last")
    }

    /** The point that stays where it is while the bubble grows is the tip of its tail, under the middle of the button. */
    @Test fun itGrowsOutOfItsButton() {
        showWhole()
        run(2_000)
        for (button in listOf(R.string.settings_edge_light, R.string.settings_translate)) {
            compose.onNodeWithContentDescription(text(button)).performClick()
            fun edges() = compose.onNodeWithTag("bubble").fetchSemanticsNode().run { positionOnScreen.x to positionOnScreen.x + boundsInWindow.width }
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeByFrame()
            val (left, right) = edges()
            run(1_200)
            val (whole, end) = edges()
            assertTrue("Still small: ${right - left} of ${end - whole}", right - left < (end - whole) * 0.95f)
            val still = (left * (end - whole) - whole * (right - left)) / ((end - whole) - (right - left))
            val anchor = compose.onNodeWithContentDescription(text(button)).fetchSemanticsNode()
            assertEquals(anchor.positionOnScreen.x + anchor.size.width / 2f, still, 6f)
            androidx.test.espresso.Espresso.pressBack()
            run(600)
        }
    }

    @Test fun lyricsAreTranslatedFromTheBar() {
        showWhole()
        run(2_000)
        compose.onNodeWithContentDescription(text(R.string.settings_translate)).performClick()
        run(900)
        shoot("bubble-translate")
        compose.onNodeWithText(text(R.string.option_on)).performClick()
        run(300)
        assertTrue(settings.translate)
        settings = settings.copy(tunnel = true)
        run(900)
        shoot("bubble-translate-tunnel")
        // Both the bubble and the page say that a language is on its way.
        val names = java.util.Locale.JAPANESE.getDisplayLanguage(context.resources.configuration.locales[0])
        for (waiting in listOf(false, true)) {
            download = com.lechixy.lyri.data.translate.LanguageDownload(setOf("ja"), waiting, mobile = waiting)
            run(900)
            compose.onAllNodesWithText(context.getString(if (waiting) R.string.translate_waiting else R.string.translate_downloading, names)).assertCountEquals(2)
            shoot("bubble-translate-download-$waiting")
        }
        // Without Wi-Fi, mobile data is one tap away on both.
        val mobile = compose.onAllNodesWithText(context.getString(R.string.translate_over_mobile, 30))
        mobile.assertCountEquals(2)
        for (index in 0..1) mobile[index].performClick()
        assertEquals(2, overMobile)
        download = download?.copy(mobile = false)
        run(900)
        mobile.assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(R.string.translate_offline, names)).assertCountEquals(2)
        download = null
        run(900)
        compose.onAllNodesWithText(context.getString(R.string.translate_waiting, names)).assertCountEquals(0)
    }

    @Test fun theSongAndItsCoverAreChosenInOneBubble() {
        showWhole()
        run(2_000)
        compose.onNodeWithContentDescription(text(R.string.song_info)).performClick()
        run(900)
        compose.onNodeWithText(text(R.string.cover_style_vinyl)).performClick()
        run(1_500)
        shoot("bubble-song")
        assertEquals(com.lechixy.lyri.data.settings.CoverStyle.Vinyl, settings.coverStyle)
        compose.onNodeWithText(text(R.string.option_off)).performClick()
        run(300)
        assertEquals(false, settings.songInfo)
        // Nothing is said about full screen outside of it.
        compose.onNodeWithText(text(R.string.fullscreen_info_note)).assertDoesNotExist()
    }

    private fun walk(name: String, widthDp: Int, heightDp: Int) {
        show(widthDp, heightDp)
        run(2_000)
        shoot("bubble-$name-default")
        compose.onNodeWithContentDescription(text(R.string.settings_edge_light)).performClick()
        run(900)
        assertTrue(chrome.holdsBar)
        assertPointsAt(text(R.string.settings_edge_light))
        shoot("bubble-$name-open")
        compose.onNodeWithText(text(R.string.edge_light_wave)).performClick()
        run(200)
        compose.onNodeWithText(text(R.string.edge_light_white)).performClick()
        run(200)
        slide(R.string.settings_edge_light_strength, 93f)
        run(200)
        slide(R.string.settings_edge_light_size, 24f)
        run(500)
        assertEquals(EdgeLightLook(EdgeLight.Wave, EdgeLightColor.White, 95, 25), settings.edgeLightLook)
        shoot("bubble-$name-wave")
        compose.onNodeWithText(text(R.string.option_off)).performClick()
        run(400)
        compose.onNodeWithContentDescription(text(R.string.settings_edge_light_size)).assertIsNotEnabled()
        assertEquals(EdgeLight.Off, settings.edgeLight)
    }

    @Test fun onATablet() = walk("tablet", wide, high)
    @Test fun onAPhone() = walk("phone", 400, 860)

    /** The tunnel's background has a bubble of its own, which stays open to try them all. */
    @Test fun theBackdropIsChosenInABubbleToo() {
        settings = LyriSettings(tunnel = true)
        showWhole()
        run(2_000)
        compose.onNodeWithContentDescription(context.getString(R.string.tunnel_backdrop, text(R.string.tunnel_backdrop_album))).performClick()
        run(900)
        assertTrue(chrome.holdsBar)
        assertPointsAt(context.getString(R.string.tunnel_backdrop, text(R.string.tunnel_backdrop_album)))
        for (backdrop in listOf(TunnelBackdrop.Tint, TunnelBackdrop.Amoled, TunnelBackdrop.Album)) {
            compose.onNodeWithText(text(backdrop.label)).performClick()
            run(700)
            assertEquals(backdrop, settings.tunnelBackdrop)
            shoot("bubble-backdrop-$backdrop")
        }
        compose.onNodeWithText(text(TunnelWords.Lines.label)).performClick()
        run(700)
        assertEquals(TunnelWords.Lines, settings.tunnelWords)
        shoot("bubble-tunnel-lines")
    }

    @Test fun theLeastAndTheMost() {
        showWhole()
        for (percent in listOf(10, 100)) for (style in EdgeLight.entries - EdgeLight.Off) {
            settings = LyriSettings(tunnel = false, edgeLight = style, edgeLightStrength = percent, edgeLightSize = percent)
            run(1_000)
            shoot("edge-$style-$percent")
        }
        assertFalse(chrome.holdsBar)
    }
}
