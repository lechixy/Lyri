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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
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
    private var settings by mutableStateOf(LyriSettings(tunnel = false))
    private val chrome = LyriChrome()

    private fun show(widthDp: Int, heightDp: Int) {
        val rows = List(8) { LyricLine("Yıldızlar düşerken avuçlarıma", it * 3_000L, it * 3_000L + 2_900) }.map { LyricRow.Line(it, it.endMs) }
        val art = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawColor(0xFF1A6A8F.toInt()) }
        val state = NowPlayingUiState.Playing(
            NowPlaying(PlaybackOrigin.MediaSession("com.spotify.music"), "Mavi", "Başka Biri", "Album", 192_000, 3_200, SystemClock.elapsedRealtime(), 1f, null, art),
            LyricsUiState.Timed(rows, tunnel = emphasis.tunnelUnits(rows.map { it.line })),
        )
        val actions = LyricsActions(onBackdrop = { settings = settings.copy(tunnelBackdrop = it) }, onEdgeLight = { settings = settings.copy(edgeLight = it.style, edgeLightColor = it.color, edgeLightStrength = it.strength, edgeLightSize = it.size) })
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat())
            CompositionLocalProvider(LocalDensity provides Density(density, 1f), LocalLyriChrome provides chrome) {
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

    private fun run(ms: Int) = repeat(ms / 16) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(8)
    }

    private fun text(id: Int) = context.getString(id)
    private fun slide(id: Int, percent: Float) = compose.onNodeWithContentDescription(text(id)).performSemanticsAction(SemanticsActions.SetProgress) { it(percent) }

    private fun walk(name: String, widthDp: Int, heightDp: Int) {
        show(widthDp, heightDp)
        run(2_000)
        shoot("bubble-$name-default")
        compose.onNodeWithContentDescription(text(R.string.settings_edge_light)).performClick()
        run(900)
        assertTrue(chrome.holdsBar)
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

    @Test fun onATablet() = walk("tablet", 1_280, 800)
    @Test fun onAPhone() = walk("phone", 400, 860)

    /** The tunnel's background has a bubble of its own, which stays open to try them all. */
    @Test fun theBackdropIsChosenInABubbleToo() {
        settings = LyriSettings(tunnel = true)
        show(1_280, 800)
        run(2_000)
        compose.onNodeWithContentDescription(context.getString(R.string.tunnel_backdrop, text(R.string.tunnel_backdrop_album))).performClick()
        run(900)
        assertTrue(chrome.holdsBar)
        for (backdrop in listOf(TunnelBackdrop.Tint, TunnelBackdrop.Amoled, TunnelBackdrop.Album)) {
            compose.onNodeWithText(text(backdrop.label)).performClick()
            run(700)
            assertEquals(backdrop, settings.tunnelBackdrop)
            shoot("bubble-backdrop-$backdrop")
        }
    }

    @Test fun theLeastAndTheMost() {
        show(1_280, 800)
        for (percent in listOf(10, 100)) for (style in EdgeLight.entries - EdgeLight.Off) {
            settings = LyriSettings(tunnel = false, edgeLight = style, edgeLightStrength = percent, edgeLightSize = percent)
            run(1_000)
            shoot("edge-$style-$percent")
        }
        assertFalse(chrome.holdsBar)
    }
}
