package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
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
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The whole page, on a phone and at a tablet's size, with a song that plays in real time. */
@RunWith(AndroidJUnit4::class)
class NowPlayingContentTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(context.assets.open("lyric-themes.json").bufferedReader().readText())!!)
    private val lines = listOf("Geceler uzun, yollar karanlık", "Sen benim en güzel şarkımsın", "Yıldızlar düşerken avuçlarıma", "I love you until the morning light")
        .mapIndexed { index, text ->
            val start = index * 3_000L
            LyricLine(text, start, start + 2_900, Regex("\\S+\\s*").findAll(text).toList().let { parts ->
                parts.mapIndexed { word, part -> LyricWord(part.value, start + word * 2_900L / parts.size, start + (word + 1) * 2_900L / parts.size) }
            })
        }

    private fun lyrics(): LyricsUiState.Timed {
        val rows = lines.map { emphasis.layered(LyricRow.Line(it, it.endMs)) }
        val units = emphasis.tunnelUnits(lines)
        val themes = (rows.flatMap { it.cues }.map { it.theme } + units.mapNotNull { it.cue?.theme }).toSet()
        return LyricsUiState.Timed(rows, themes.mapNotNull { id -> emphasis.style(id)?.let { id to it } }.toMap(), units)
    }

    private fun cover(from: Int, to: Int) = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, 400f, 400f, from, to, Shader.TileMode.CLAMP) }
        Canvas(this).drawRect(0f, 0f, 400f, 400f, paint)
        Canvas(this).drawCircle(230f, 180f, 90f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = to })
    }

    private fun song(title: String, artist: String, art: Bitmap?, at: Long) = NowPlaying(
        PlaybackOrigin.MediaSession("com.spotify.music"), title, artist, "Album", 192_000, at, SystemClock.elapsedRealtime(), 1f, null, art,
    )

    private var state by mutableStateOf<NowPlayingUiState>(NowPlayingUiState.Idle)
    private var settings by mutableStateOf(LyriSettings(tunnel = false))

    /** [widthDp] by [heightDp] squeezed into the test window by a smaller density. */
    private fun show(widthDp: Int, heightDp: Int) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat())
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                LyriTheme(darkTheme = true) {
                    Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) {
                        Box(Modifier.fillMaxSize()) { NowPlayingContent(state, settings, LyricsActions()) {} }
                    }
                }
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

    private fun walk(name: String) {
        val red = cover(0xFFB3261E.toInt(), 0xFFFFB74D.toInt())
        val blue = cover(0xFF1A3A8F.toInt(), 0xFF4DD0E1.toInt())
        val lyrics = lyrics()
        state = NowPlayingUiState.Playing(song("Gece Yolculuğu", "Melike Şahin", red, 3_200), lyrics)
        run(1_500)
        capture("$name-list")
        settings = LyriSettings(tunnel = true)
        run(350)
        capture("$name-opening")
        run(900)
        capture("$name-tunnel")
        // The next song: its cover comes later than its title, and its lyrics have to load.
        state = NowPlayingUiState.Playing(song("Mavi", "Başka Biri", null, 0), LyricsUiState.Loading)
        run(150)
        capture("$name-change")
        state = NowPlayingUiState.Playing(song("Mavi", "Başka Biri", blue, 300), LyricsUiState.Loading)
        run(200)
        state = NowPlayingUiState.Playing(song("Mavi", "Başka Biri", blue, 3_000), lyrics)
        run(1_500)
        capture("$name-next")
        compose.onNodeWithText("Mavi").assertIsDisplayed()
        assertTrue(compose.onNodeWithText("Gece Yolculuğu").let { runCatching { it.assertDoesNotExist() }.isSuccess })
        settings = LyriSettings(tunnel = false)
        state = NowPlayingUiState.Playing(song("Mavi", "Başka Biri", blue, 3_000), LyricsUiState.Missing)
        run(1_200)
        capture("$name-missing")
    }

    /** The song's details slide away and the lyrics stay; the end of the song says where they come from and who wrote them. */
    private fun hideAndFinish(name: String) {
        state = NowPlayingUiState.Playing(song("Gece Yolculuğu", "Melike Şahin", cover(0xFFB3261E.toInt(), 0xFFFFB74D.toInt()), 3_200), lyrics().copy(writers = listOf("Aysel Gürel", "Attila Özdemiroğlu")))
        run(1_200)
        compose.onNodeWithText("Gece Yolculuğu").assertIsDisplayed()
        settings = LyriSettings(tunnel = false, songInfo = false)
        run(120)
        capture("$name-hiding")
        run(1_200)
        capture("$name-hidden")
        compose.onNodeWithText("Gece Yolculuğu").assertIsNotDisplayed()
        state = NowPlayingUiState.Playing(song("Gece Yolculuğu", "Melike Şahin", cover(0xFFB3261E.toInt(), 0xFFFFB74D.toInt()), 13_000), (state as NowPlayingUiState.Playing).lyrics)
        run(1_500)
        capture("$name-credits")
        val writers = "Aysel Gürel, Attila Özdemiroğlu"
        compose.onNodeWithText(writers).assertIsDisplayed()
        settings = LyriSettings(tunnel = true, songInfo = false)
        run(1_200)
        capture("$name-credits-tunnel")
        compose.onNodeWithText(writers).assertIsDisplayed()
    }

    private val art = cover(0xFFB3261E.toInt(), 0xFFFFB74D.toInt())

    /** Pausing and going on each show their sign for a moment, in the middle of the lyrics. */
    @Test fun aPauseShowsItsSign() {
        show(1400, 860)
        for (tunnel in listOf(false, true)) {
            settings = LyriSettings(tunnel = tunnel)
            val lyrics = lyrics()
            state = NowPlayingUiState.Playing(song("Gece", "Biri", art, 3_200), lyrics)
            run(1_500)
            compose.onNodeWithTag("playback sign").assertDoesNotExist()
            for (speed in listOf(0f, 1f)) {
                state = NowPlayingUiState.Playing(song("Gece", "Biri", art, 5_000).copy(speed = speed), lyrics)
                val end = SystemClock.uptimeMillis() + 5_000
                while (runCatching { compose.onNodeWithTag("playback sign").fetchSemanticsNode() }.isFailure && SystemClock.uptimeMillis() < end) run(32)
                run(350)
                capture("sign-${if (tunnel) "tunnel" else "list"}-${if (speed == 0f) "pause" else "play"}")
                compose.onNodeWithTag("playback sign").assertIsDisplayed()
                run(1_600)
                compose.onNodeWithTag("playback sign").assertDoesNotExist()
            }
        }
    }

    /** With its details hidden, the next song shows itself and goes again. */
    private fun introduces(name: String) {
        settings = LyriSettings(tunnel = false, songInfo = false)
        val lyrics = lyrics()
        state = NowPlayingUiState.Playing(song("Gece", "Biri", art, 3_200), lyrics)
        run(1_500)
        compose.onNodeWithText("Gece").assertIsNotDisplayed()
        state = NowPlayingUiState.Playing(song("Mavi", "Başka Biri", art, 0), lyrics)
        run(1_500)
        capture("$name-intro")
        compose.onAllNodesWithText("Mavi").fetchSemanticsNodes().let { nodes -> assertTrue("${nodes.size}", nodes.any { it.boundsInRoot.width > 0 && it.boundsInRoot.left >= 0 }) }
        run(9_000)
        capture("$name-after")
        compose.onNodeWithText("Mavi").assertIsNotDisplayed()
    }

    @Test fun theNextSongShowsItsDetailsOnATablet() {
        show(1400, 860)
        introduces("page-tablet")
    }

    @Test fun theNextSongShowsACardOnAPhone() {
        show(400, 860)
        introduces("page-phone")
    }

    @Test fun phoneWithoutTheSong() {
        show(400, 860)
        hideAndFinish("page-phone")
    }

    @Test fun tabletWithoutTheSong() {
        show(1400, 860)
        hideAndFinish("page-tablet")
    }

    @Test fun phone() {
        show(400, 860)
        walk("page-phone")
    }

    @Test fun tablet() {
        show(1400, 860)
        walk("page-tablet")
        // Without lyrics the message stands beside the song: both together are in the middle.
        val page = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot
        val message = compose.onNodeWithText(context.getString(R.string.lyrics_missing)).fetchSemanticsNode().boundsInRoot
        assertTrue("$message in $page", message.center.x < page.left + page.width * 0.75f)
    }

    /** A phone held sideways is wide but low: the cover gives way so the controls stay on the page. */
    @Test fun controlsFitALowWindow() {
        show(900, 400)
        state = NowPlayingUiState.Playing(song("Gece Yolculuğu", "Melike Şahin", cover(0xFFB3261E.toInt(), 0xFFFFB74D.toInt()), 3_200), lyrics())
        run(1_500)
        capture("page-low")
        val page = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot
        val play = compose.onNodeWithContentDescription(context.getString(R.string.control_pause)).fetchSemanticsNode()
        compose.onNodeWithText("Gece Yolculuğu").assertIsDisplayed()
        // Squeezed out, the button would have no height left.
        assertTrue("${play.size}", play.size.height > 0 && play.size.height == play.size.width)
        assertTrue("${play.positionInRoot} in $page", play.positionInRoot.y + play.size.height <= page.bottom)
    }
}
