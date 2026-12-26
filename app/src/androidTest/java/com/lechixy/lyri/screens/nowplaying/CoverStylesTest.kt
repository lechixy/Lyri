package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.components.LocalLyriChrome
import com.lechixy.lyri.components.LyriChrome
import com.lechixy.lyri.components.LyriTopBar
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.layered
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.settings.CoverStyle
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The cover as a picture and as a record, and the song's details in full screen. Pictures stay on the device. */
@RunWith(AndroidJUnit4::class)
class CoverStylesTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(context.assets.open("lyric-themes.json").bufferedReader().readText())!!)
    private val art = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply {
        val canvas = Canvas(this)
        canvas.drawRect(0f, 0f, 600f, 600f, Paint().apply { shader = LinearGradient(0f, 0f, 600f, 600f, 0xFF3A1C71.toInt(), 0xFFFFAF7B.toInt(), Shader.TileMode.CLAMP) })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE3C2.toInt() }
        canvas.drawCircle(380f, 220f, 110f, paint)
        canvas.drawText("GECE", 60f, 520f, paint.apply { textSize = 130f; isFakeBoldText = true })
    }
    private val page = LyriChrome()
    private var settings by mutableStateOf(LyriSettings(tunnel = false))
    private var state by mutableStateOf<NowPlayingUiState>(NowPlayingUiState.Idle)
    private val actions = LyricsActions(
        onSongInfo = { settings = settings.copy(songInfo = it) }, onFullscreenInfo = { settings = settings.copy(fullscreenInfo = it) },
        onCoverStyle = { settings = settings.copy(coverStyle = it) },
    )

    private fun play(at: Long, speed: Float = 1f) {
        val lines = List(12) { LyricLine(if (it % 2 == 0) "Geceler uzun, yollar karanlık" else "Sen benim en güzel şarkımsın", it * 3_000L, it * 3_000L + 2_800) }
        val rows = lines.map { emphasis.layered(LyricRow.Line(it, it.endMs)) }
        state = NowPlayingUiState.Playing(
            NowPlaying(PlaybackOrigin.MediaSession("com.spotify.music"), "Gece Yolculuğu", "Başka Biri", "Album", 36_000, at, SystemClock.elapsedRealtime(), speed, null, art),
            LyricsUiState.Timed(rows, emptyMap(), emphasis.tunnelUnits(lines)),
        )
    }

    private fun show(widthDp: Int, heightDp: Int) {
        compose.mainClock.autoAdvance = false
        play(9_000)
        compose.setContent {
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat())
            CompositionLocalProvider(LocalDensity provides Density(density, 1f), LocalLyriChrome provides page) {
                LyriTheme(darkTheme = true) { Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) {
                    page.backdrop?.invoke()
                    NowPlayingContent(state, settings, actions) {}
                    if (!page.fullscreen || page.barOver) LyriTopBar(brand = page.brand, actions = page.actions)
                } }
            }
        }
        run(1_600)
    }

    private fun run(ms: Int) = repeat(ms / 16) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(8)
    }

    private fun picture() = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap()

    private fun capture(name: String) =
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use { picture().compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun cover(style: CoverStyle) = compose.onNodeWithContentDescription(context.getString(R.string.cover_description, context.getString(style.label)))

    private fun walk(name: String, widthDp: Int, heightDp: Int) {
        show(widthDp, heightDp)
        capture("cover-$name-Cover")
        // Each tap goes on to the next look, and the last one leads back to the first.
        for (style in listOf(CoverStyle.Cover, CoverStyle.Vinyl, CoverStyle.PictureDisc)) {
            cover(style).assertIsDisplayed().performClick()
            run(180)
            capture("cover-$name-after-$style")
            run(2_000)
            if (style != CoverStyle.PictureDisc) capture("cover-$name-${settings.coverStyle}")
        }
        assertEquals(CoverStyle.Cover, settings.coverStyle)
        settings = settings.copy(coverStyle = CoverStyle.Vinyl)
        play(30_000, speed = 0f)
        run(3_500)
        capture("cover-$name-paused")
    }

    @Test fun onAPhone() = walk("phone", 400, 860)
    @Test fun onATablet() = walk("tablet", 1_280, 800)

    /** Full screen hides the song until it is wanted there too; the bar that a touch brings back does not lie on it. */
    private fun fullScreen(name: String, widthDp: Int, heightDp: Int) {
        settings = LyriSettings(tunnel = true, coverStyle = CoverStyle.Vinyl)
        show(widthDp, heightDp)
        fun shown() = compose.onNodeWithContentDescription(context.getString(R.string.cover_description, context.getString(R.string.cover_style_vinyl)))
        page.fullscreen = true
        run(1_200)
        shown().assertIsNotDisplayed()
        capture("full-$name-hidden")
        settings = settings.copy(fullscreenInfo = true)
        run(1_200)
        val alone = shown().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        capture("full-$name")
        page.barOver = true
        run(800)
        val under = shown().fetchSemanticsNode().boundsInRoot
        capture("full-$name-bar")
        val density = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot.width / widthDp
        assertTrue("$alone, then $under", under.top >= 60 * density)
        page.barOver = false
        settings = settings.copy(fullscreenInfo = false)
        run(1_200)
        shown().assertIsNotDisplayed()
        // The choice outside of it is another one.
        assertTrue(settings.songInfo)
        page.fullscreen = false
        run(1_200)
        shown().assertIsDisplayed()
        assertFalse(settings.fullscreenInfo)
    }

    @Test fun fullScreenOnAPhone() = fullScreen("phone", 400, 860)
    @Test fun fullScreenOnATablet() = fullScreen("tablet", 1_280, 800)
}
