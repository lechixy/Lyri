package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.lyricRows
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The page while there are no words: loading, a gap between two lines, and a song without any. Pictures stay on the device. */
@RunWith(AndroidJUnit4::class)
class WaitingPagesTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val art = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
        Canvas(this).drawRect(0f, 0f, 400f, 400f, Paint().apply { shader = LinearGradient(0f, 0f, 400f, 400f, 0xFF5A2A82.toInt(), 0xFFFF9E6D.toInt(), Shader.TileMode.CLAMP) })
    }
    private var state by mutableStateOf<NowPlayingUiState>(NowPlayingUiState.Idle)

    private fun song(at: Long, speed: Float = 1f) =
        NowPlaying(PlaybackOrigin.MediaSession("com.spotify.music"), "Gece Yolculuğu", "Başka Biri", "Album", 192_000, at, SystemClock.elapsedRealtime(), speed, null, art)

    private fun show(widthDp: Int, heightDp: Int) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat())
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                LyriTheme(darkTheme = true) { Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) { NowPlayingContent(state, LyriSettings(tunnel = false), LyricsActions()) {} } }
            }
        }
    }

    private fun run(ms: Int) = repeat(ms / 16) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(8)
    }

    private fun capture(name: String) {
        val image = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun walk(name: String, widthDp: Int, heightDp: Int) {
        state = NowPlayingUiState.Playing(song(1_000), LyricsUiState.Loading)
        show(widthDp, heightDp)
        run(2_600)
        compose.onNodeWithContentDescription(context.getString(R.string.lyrics_loading)).assertIsDisplayed()
        capture("wait-$name-loading")

        state = NowPlayingUiState.Playing(song(1_000), LyricsUiState.Instrumental)
        run(2_600)
        val messages = context.resources.getStringArray(R.array.instrumental_titles)
        compose.onNodeWithText(messages["Gece Yolculuğu".hashCode().mod(messages.size)]).assertIsDisplayed()
        capture("wait-$name-instrumental")
    }

    @Test fun onAPhone() = walk("phone", 412, 900)
    @Test fun onATablet() = walk("tablet", 1_280, 800)

    /** While the song is paused the strings are still, until a finger goes over them. */
    @Test fun aFingerPlaysTheStrings() {
        var now by mutableStateOf(1_000_000L)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LyriTheme(darkTheme = true) {
                Box(Modifier.requiredSize(400.dp, 400.dp).background(Color.Black).testTag("page")) {
                    InstrumentalStage("Gece", AlbumColors(Color(0xFFFFB085), Color(0xFFFFC0E0), Color(0xFFE0C0FF)), Color(0xFFFFB085), playing = false, motion = true, { now })
                }
            }
        }
        run(1_500)
        fun picture() = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val still = picture()
        now += 500
        run(50)
        assertTrue(still.sameAs(picture()))
        compose.onNodeWithTag("page").performTouchInput {
            down(Offset(width * 0.4f, height * 0.1f))
            repeat(12) { moveBy(Offset(2f, height * 0.04f)) }
            up()
        }
        now += 80
        run(50)
        capture("wait-plucked")
        assertFalse(still.sameAs(picture()))
        now += 6_000
        run(50)
        assertTrue(still.sameAs(picture()))
    }

    /** Far into the song lines stand above the current one too. */
    @Test fun loadingInTheMiddleOfASong() {
        state = NowPlayingUiState.Playing(song(90_000), LyricsUiState.Loading)
        show(412, 900)
        run(2_600)
        capture("wait-phone-loading-later")
    }

    /** The dots through one gap, up to the line after it. */
    @Test fun theDotsOfAGap() {
        val lines = listOf(LyricLine("Geceler uzun, yollar karanlık", 0, 2_000), LyricLine("Yıldızlar düşerken avuçlarıma", 8_000, 11_000), LyricLine("Sen benim en güzel şarkımsın", 11_000, 14_000))
        state = NowPlayingUiState.Playing(song(3_000), LyricsUiState.Timed(lyricRows(lines, 14_000)))
        show(412, 900)
        run(1_500)
        for (at in listOf(4_000, 5_800, 7_300, 7_520, 7_700, 7_850, 8_100)) {
            state = NowPlayingUiState.Playing(song(at.toLong(), speed = 0f), LyricsUiState.Timed(lyricRows(lines, 14_000)))
            run(900)
            capture("wait-dots-$at")
        }
    }
}
