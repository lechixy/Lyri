package com.lechixy.lyri.screens.nowplaying

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.layered
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.screens.nowplaying.motion.WordFeel
import com.lechixy.lyri.screens.nowplaying.motion.WordHaptics
import com.lechixy.lyri.service.StageDream
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The screen saver, the weather behind a song and the words that are felt; pictures stay on the device. */
@RunWith(AndroidJUnit4::class)
class StageAndMoodTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(context.assets.open("lyric-themes.json").bufferedReader().readText())!!)

    private fun lyrics(vararg texts: String): LyricsUiState.Timed {
        val rows = texts.mapIndexed { index, text -> emphasis.layered(LyricRow.Line(LyricLine(text, index * 3_000L, index * 3_000L + 2_900), index * 3_000L + 2_900)) }
        return LyricsUiState.Timed(rows, rows.flatMap { it.cues }.map { it.theme }.toSet().mapNotNull { id -> emphasis.style(id)?.let { id to it } }.toMap())
    }

    private val rain = lyrics("The rain is falling again", "Rain on my window tonight", "Walking home in the rain", "I miss you")
    private val fire = lyrics("Fire in my hands", "The fire will not sleep", "Dance around the fire", "I miss you")
    private val snow = lyrics("Snow on the rooftops", "Snow is all I see", "Lost in the snow", "I miss you")

    private fun song(from: Int, to: Int, at: Long, speed: Float = 1f) = NowPlaying(
        PlaybackOrigin.MediaSession("com.spotify.music"), "Mavi", "Başka Biri", "Album", 192_000, at, SystemClock.elapsedRealtime(), speed, null,
        Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawRect(0f, 0f, 400f, 400f, Paint().apply { shader = LinearGradient(0f, 0f, 400f, 400f, from, to, Shader.TileMode.CLAMP) })
        },
    )

    private fun show(widthDp: Int, heightDp: Int, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat())
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                LyriTheme(darkTheme = true) { Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) { content() } }
            }
        }
    }

    private fun run(ms: Int) = repeat(ms / 16) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(8)
    }

    private fun capture(name: String): Bitmap {
        val image = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
    }

    @Test fun theStageShowsTheSongAndThenOnlyTheClock() {
        var state by mutableStateOf<NowPlayingUiState>(NowPlayingUiState.Playing(song(0xFF1A3A8F.toInt(), 0xFF4DD0E1.toInt(), 500), rain))
        val lit = ArrayList<Boolean>()
        show(1_280, 800) { Stage(state, LyriSettings()) { lit += it } }
        run(3_000)
        capture("stage")
        compose.onNodeWithTag("stage clock").assertExists()
        compose.onNodeWithTag("stage lyrics").assertExists()
        compose.onNodeWithText("Mavi").assertExists()
        state = NowPlayingUiState.Idle
        run(2_500)
        capture("stage-night")
        compose.onNodeWithTag("stage clock").assertExists()
        compose.onNodeWithTag("stage lyrics").assertDoesNotExist()
        assertEquals(listOf(true, false), lit)
    }

    @Test fun theStageFitsAnUprightScreen() {
        show(800, 1_280) { Stage(NowPlayingUiState.Playing(song(0xFFB3261E.toInt(), 0xFFFFB74D.toInt(), 500), fire), LyriSettings()) }
        run(3_000)
        capture("stage-upright")
        compose.onNodeWithTag("stage lyrics").assertExists()
    }

    @Test fun eachMoodChangesThePage() {
        var state by mutableStateOf<NowPlayingUiState>(NowPlayingUiState.Idle)
        var settings by mutableStateOf(LyriSettings(tunnel = false))
        show(1_280, 800) { NowPlayingContent(state, settings, LyricsActions()) {} }
        for ((name, lyrics) in listOf("rain" to rain, "sparks" to fire, "snow" to snow)) {
            settings = LyriSettings(tunnel = false)
            state = NowPlayingUiState.Playing(song(0xFF20304F.toInt(), 0xFF6080A0.toInt(), 9_300, speed = 0f), lyrics)
            run(3_200)
            val with = capture("mood-$name")
            settings = settings.copy(songMood = false)
            run(3_200)
            val without = capture("mood-$name-off")
            var changed = 0
            for (y in 0 until with.height step 3) for (x in 0 until with.width step 3) {
                if (abs((with.getPixel(x, y) shr 8 and 255) - (without.getPixel(x, y) shr 8 and 255)) > 12) changed++
            }
            assertTrue("$name $changed", changed > 300)
        }
    }

    @Test fun wordsAreFeltAsTheyAreSung() {
        val felt = ArrayList<WordFeel>()
        val start = SystemClock.elapsedRealtime()
        show(400, 400) { WordHaptics(fire.rows, true, { SystemClock.elapsedRealtime() - start }) { felt += it } }
        run(2_000)
        assertEquals(listOf(WordFeel.Crackle), felt)
    }

    @Test fun theSystemOffersTheStageAsAScreenSaver() {
        val found = context.packageManager.queryIntentServices(Intent("android.service.dreams.DreamService").setPackage(context.packageName), 0).map { it.serviceInfo }
        assertEquals(listOf(ComponentName(context, StageDream::class.java).className), found.map { it.name })
        assertEquals("android.permission.BIND_DREAM_SERVICE", found.single().permission)
    }
}
