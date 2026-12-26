package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.layered
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.PlaybackControls
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The recording screen, with a player that does as it is told. Pictures stay on the device. */
@RunWith(AndroidJUnit4::class)
class RecordScreenTest {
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
    private val lines = listOf(
        "Geceler uzun, yollar karanlık", "Bir ışık yanar uzakta", "Rüzgâr adını söyler", "Sen benim en güzel şarkımsın", "Yağmur düşer camlara", "Kalbim ateş gibi yanar",
        "Yıldızlar iner şehre", "Bir deniz kadar derin", "Uyan artık sabah oldu", "Zaman durur seninle", "Ay doğar evimize", "Bitmesin bu şarkı",
    ).mapIndexed { index, text -> LyricLine(text, index * 3_000L, index * 3_000L + 2_800) }
    private val lyrics = lines.map { emphasis.layered(LyricRow.Line(it, it.endMs)) }.let { rows ->
        val units = emphasis.tunnelUnits(lines)
        val themes = (rows.flatMap { it.cues }.map { it.theme } + units.mapNotNull { it.cue?.theme }).toSet()
        LyricsUiState.Timed(rows, themes.mapNotNull { id -> emphasis.style(id)?.let { id to it } }.toMap(), units)
    }

    @Before fun startAnew() {
        lastRecordOptions = RecordOptions()
    }

    private val asked = mutableListOf<PlaybackCommand>()
    private var song by mutableStateOf(song(7_000, 0f))
    private val actions = LyricsActions(
        onCommand = {
            asked += it
            if (it == PlaybackCommand.Pause) song = song(now(), 0f)
            if (it == PlaybackCommand.Play) song = song(now(), 1f)
        },
        onSeek = { asked += PlaybackCommand.SeekTo(it); song = song(it, song.speed) },
    )

    private fun song(at: Long, speed: Float, controls: PlaybackControls = PlaybackControls(playPause = true, seek = true, previous = true, next = true)) =
        NowPlaying(PlaybackOrigin.MediaSession("com.spotify.music"), "Gece Yolculuğu", "Başka Biri", "Album", 36_000, at, SystemClock.elapsedRealtime(), speed, null, art, controls = controls)

    private fun now() = song.positionAt(SystemClock.elapsedRealtime())
    private fun text(id: Int) = context.getString(id)

    private fun show(widthDp: Int, heightDp: Int) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat())
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                LyriTheme(darkTheme = true) { Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) {
                    NowPlayingContent(NowPlayingUiState.Playing(song, lyrics), LyriSettings(tunnel = false), actions) {}
                } }
            }
        }
        run(1_600)
    }

    private fun run(ms: Int) = repeat(ms / 16) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(8)
    }

    private fun capture(name: String) = File(context.getExternalFilesDir(null), "$name.png").outputStream().use {
        compose.onNodeWithTag("page").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }

    private fun line() = compose.onNodeWithText(lines[3].text, substring = true, useUnmergedTree = true)

    /** Holds a line, and opens the recording screen for it. */
    private fun open() {
        line().performTouchInput { longClick(Offset(40f, centerY)) }
        run(600)
        compose.onNodeWithContentDescription(text(R.string.record_screen)).performClick()
        run(900)
        compose.onNodeWithText(text(R.string.record_hint)).assertIsDisplayed()
    }

    private fun walk(name: String, widthDp: Int, heightDp: Int) {
        show(widthDp, heightDp)
        open()
        capture("record-$name-ready")
        for ((look, label) in listOf("lines" to R.string.record_look_lines, "record" to R.string.cover_style_vinyl, "tunnel" to R.string.record_look_tunnel)) {
            compose.onNodeWithText(text(label)).performClick()
            run(700)
            asked.clear()
            compose.onNodeWithText(text(R.string.record_start)).performClick()
            run(700)
            // Nothing but the count is over the picture, and the song waits at the start of the part.
            compose.onNodeWithTag("countdown").assertIsDisplayed()
            compose.onNodeWithText(text(R.string.record_start)).assertDoesNotExist()
            assertEquals(0f, song.speed, 0f)
            if (look == "lines") capture("record-$name-count")
            run(2_400)
            assertEquals(PlaybackCommand.Pause, asked.first())
            val from = (asked[1] as PlaybackCommand.SeekTo).positionMs
            assertEquals(PlaybackCommand.Play, asked.last())
            assertTrue("$from", from % 3_000 == 2_000L)
            var waited = 0
            while (now() < from + 2_300 && waited < 12_000) { run(160); waited += 160 }
            compose.onNodeWithTag("countdown").assertDoesNotExist()
            capture("record-$name-$look")
            // It stops by itself after the last line, and only then do the controls come back.
            while (asked.last() != PlaybackCommand.Pause && waited < 24_000) { run(160); waited += 160 }
            assertEquals(PlaybackCommand.Pause, asked.last())
            assertTrue("${now()}", now() in from + 4_600..from + 5_600)
            compose.onNodeWithText(text(R.string.record_start)).assertDoesNotExist()
            run(1_800)
            compose.onNodeWithText(text(R.string.record_start)).assertIsDisplayed()
        }
        compose.onNodeWithText(text(R.string.action_close)).performClick()
        run(900)
        compose.onNodeWithText(text(R.string.record_hint)).assertDoesNotExist()
        line().assertIsDisplayed()
    }

    /** Every shape, ground and look can be recorded, with the cover first if it is wanted. */
    @Test fun itIsMadeToMeasure() = made(
        "square" to RecordOptions(RecordLook.Lines, RecordShape.Square, RecordGround.Black, title = true), "portrait" to RecordOptions(RecordLook.Record, RecordShape.Portrait),
        "wide-record" to RecordOptions(RecordLook.Record, RecordShape.Wide, countdown = 0),
    )

    @Test fun itOpensWithTheCover() = made(
        "wide" to RecordOptions(RecordLook.One, RecordShape.Wide, opening = true), "one" to RecordOptions(RecordLook.One, opening = true, countdown = 0, title = true),
        "green" to RecordOptions(RecordLook.Tunnel, ground = RecordGround.Green, mark = false),
    )

    /** Now Playing without the app around it, upright and lying. */
    @Test fun thePageItselfIsRecorded() = made(
        "page-tunnel" to RecordOptions(RecordLook.Page, pageTunnel = true), "page-list" to RecordOptions(RecordLook.Page, pageTunnel = false, countdown = 0),
        "page-wide" to RecordOptions(RecordLook.Page, pageTunnel = true, shape = RecordShape.Wide, countdown = 0),
        "page-wide-list" to RecordOptions(RecordLook.Page, pageTunnel = false, controls = false, shape = RecordShape.Wide, countdown = 0),
    )

    /** A tablet's window is filled, though it is a little shorter than the picture. */
    @Test fun thePageFillsATablet() = made("page-tablet" to RecordOptions(RecordLook.Page, pageTunnel = true, shape = RecordShape.Wide, countdown = 0), lying = 1_280 to 800)

    private fun made(vararg recordings: Pair<String, RecordOptions>, lying: Pair<Int, Int> = 860 to 400) {
        var round by mutableStateOf(0)
        var wide by mutableStateOf(false)
        song = song(9_000, 0f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val (widthDp, heightDp) = if (wide) lying else 400 to 860
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat())
            // Without an activity to turn: that would start the test's page anew.
            CompositionLocalProvider(LocalDensity provides Density(density, 1f), LocalActivity provides null) {
                LyriTheme(darkTheme = true) { Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) {
                    if (round > 0) key(round) { RecordScreen(NowPlayingUiState.Playing(song, lyrics), LyriSettings(tunnel = false), Take(9_000, 11_800), actions) {} }
                } }
            }
        }
        for ((name, options) in recordings) {
            lastRecordOptions = options
            wide = options.shape == RecordShape.Wide
            round++
            run(1_200)
            capture("record-made-$name-ready")
            asked.clear()
            compose.onNodeWithText(text(R.string.record_start)).performClick()
            run(500)
            val from = (asked[1] as PlaybackCommand.SeekTo).positionMs
            assertEquals(name, if (options.opening) 6_800L else 8_000L, from)
            if (options.countdown == 0) compose.onNodeWithTag("countdown").assertDoesNotExist() else run(2_700)
            var waited = 0
            while (now() < from + 1_100 && waited < 9_000) { run(96); waited += 96 }
            if (options.opening) capture("record-made-$name-opens")
            while (now() < 10_300 && waited < 12_000) { run(96); waited += 96 }
            assertEquals(1f, song.speed, 0f)
            capture("record-made-$name")
            compose.onNodeWithTag("page").performTouchInput { down(center); up() }
            run(500)
            assertEquals(0f, song.speed, 0f)
        }
    }

    @Test fun onAPhone() = walk("phone", 400, 860)
    @Test fun onATablet() = walk("tablet", 1_280, 800)

    @Test fun aTouchEndsIt() {
        show(400, 860)
        open()
        compose.onNodeWithText(text(R.string.record_start)).performClick()
        run(3_300)
        assertEquals(1f, song.speed, 0f)
        compose.onNodeWithTag("page").performTouchInput { down(center); up() }
        run(600)
        assertEquals(0f, song.speed, 0f)
        compose.onNodeWithText(text(R.string.record_start)).assertIsDisplayed()
    }

    /** A player that cannot be moved to the lines cannot be recorded that way. */
    @Test fun itNeedsAPlayerThatSeeks() {
        song = song(7_000, 0f, PlaybackControls(playPause = true))
        show(400, 860)
        line().performTouchInput { longClick(Offset(40f, centerY)) }
        run(600)
        compose.onNodeWithContentDescription(text(R.string.action_share)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.record_screen)).assertDoesNotExist()
    }
}
