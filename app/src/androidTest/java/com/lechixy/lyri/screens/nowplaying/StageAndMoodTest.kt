package com.lechixy.lyri.screens.nowplaying

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import com.lechixy.lyri.data.settings.CoverStyle
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.WeatherLook
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.screens.nowplaying.motion.WordFeel
import com.lechixy.lyri.screens.nowplaying.motion.WordHaptics
import com.lechixy.lyri.screens.nowplaying.weather.CoverWeather
import com.lechixy.lyri.screens.nowplaying.weather.realWeatherSupported
import com.lechixy.lyri.service.StageDream
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
        return LyricsUiState.Timed(rows, rows.flatMap { it.cues }.map { it.theme }.toSet().mapNotNull { id -> emphasis.style(id)?.let { id to it } }.toMap(), emphasis.tunnelUnits(rows.map { it.line }))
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
        for (look in listOf(WeatherLook.Realistic, WeatherLook.Simple)) for ((mood, lyrics) in listOf("rain" to rain, "sparks" to fire, "snow" to snow)) {
            val name = "$mood-$look"
            settings = LyriSettings(tunnel = false, weatherLook = look)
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

    /** Where the picture of the cover is, and a little above and below it. */
    private fun Bitmap.changed(from: Bitmap, box: Rect, density: Float, above: Float, below: Float): Int {
        var changed = 0
        for (y in (box.top - above * density).toInt() until (box.top + below * density).toInt() step 2) for (x in box.left.toInt() until box.right.toInt() step 2) {
            if (abs((getPixel(x, y) shr 8 and 255) - (from.getPixel(x, y) shr 8 and 255)) > 24) changed++
        }
        return changed
    }

    @Test fun rainAndSnowFlyThroughTheTunnelInsteadOfItsStars() {
        var state by mutableStateOf<NowPlayingUiState>(NowPlayingUiState.Idle)
        var settings by mutableStateOf(LyriSettings(tunnel = true))
        show(1_280, 800) { NowPlayingContent(state, settings, LyricsActions()) {} }
        for (look in listOf(WeatherLook.Realistic, WeatherLook.Simple)) for ((mood, lyrics) in listOf("rain" to rain, "snow" to snow)) {
            settings = LyriSettings(tunnel = true, weatherLook = look)
            state = NowPlayingUiState.Playing(song(0xFF20304F.toInt(), 0xFF6080A0.toInt(), 9_300, speed = 0f), lyrics)
            run(3_200)
            val with = capture("tunnel-$mood-$look")
            settings = settings.copy(songMood = false)
            run(3_200)
            val without = capture("tunnel-$mood-$look-off")
            var changed = 0
            for (y in 0 until with.height step 3) for (x in 0 until with.width step 3) {
                if (abs((with.getPixel(x, y) shr 8 and 255) - (without.getPixel(x, y) shr 8 and 255)) > 12) changed++
            }
            assertTrue("$mood $look $changed", changed > 300)
        }
    }

    @Test fun theWeatherIsOnTheCoverUnlessSwitchedOff() {
        assumeTrue(realWeatherSupported)
        val album = AlbumColors(Color(0xFF6080A0), Color(0xFF20304F), Color(0xFF90A0C0))
        val image = song(0xFF20304F.toInt(), 0xFF6080A0.toInt(), 0).artwork!!.asImageBitmap()
        var weather by mutableStateOf<CoverWeather?>(null)
        var style by mutableStateOf(CoverStyle.Cover)
        var ms by mutableLongStateOf(1_000)
        show(400, 400) {
            val look = rememberCoverLook(style, album, true, true, { ms }, { 0f }, weather) { 0.3f }
            Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) { Cover(image, 18.dp, look, Modifier.size(260.dp).testTag("cover")) }
        }
        fun pass(millis: Int) = repeat(millis / 32) { ms += 32; compose.mainClock.advanceTimeByFrame(); Thread.sleep(2) }
        pass(320)
        val box = compose.onNodeWithTag("cover").fetchSemanticsNode().boundsInRoot
        val density = box.width / 260
        val page = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot
        val place = box.translate(-page.left, -page.top)
        val dry = capture("cover-dry")
        for (mood in listOf(Mood.Snow, Mood.Rain)) {
            weather = CoverWeather(mood, 2f)
            // The pictures of snow are made beside.
            pass(320)
            Thread.sleep(600)
            pass(16_000)
            val wet = capture("cover-$mood")
            val changed = if (mood == Mood.Snow) wet.changed(dry, place, density, 12f, 2f) else wet.changed(dry, place, density, 0f, 250f)
            assertTrue("$mood $changed", changed > 60)
            weather = null
            pass(6_000)
            assertEquals("$mood gone", 0, capture("cover-$mood-off").changed(dry, place, density, 12f, 250f))
        }
        // Snow does not stay where the outline of the picture was once that is a record.
        weather = CoverWeather(Mood.Snow, 2f)
        pass(12_000)
        style = CoverStyle.Vinyl
        pass(4_000)
        val record = capture("cover-snow-record")
        val corner = Rect(place.left, place.top - 12 * density, place.left + 18 * density, place.top + 18 * density)
        for (y in corner.top.toInt() until corner.bottom.toInt() step 2) for (x in corner.left.toInt() until corner.right.toInt() step 2) {
            assertTrue("$x $y", (record.getPixel(x, y) shr 8 and 255) < 60)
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
