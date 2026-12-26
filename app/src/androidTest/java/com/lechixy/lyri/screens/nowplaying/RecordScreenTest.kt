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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.SemanticsActions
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
import android.content.ContentUris
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.test.onAllNodesWithText
import kotlin.math.PI
import kotlin.math.sin
import org.junit.After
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
        lastRecordOptions = RecordOptions(sound = false)
        forget()
    }

    @After fun forget() {
        // Also those that a test which broke off left unfinished.
        context.contentResolver.delete(videos, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) })
    }

    private val asked = mutableListOf<PlaybackCommand>()
    private var song by mutableStateOf(song(7_000, 0f))
    private var settings by mutableStateOf(LyriSettings(tunnel = false))
    private val actions = LyricsActions(
        onCommand = {
            asked += it
            if (it == PlaybackCommand.Pause) song = song(now(), 0f)
            if (it == PlaybackCommand.Play) song = song(now(), 1f)
        },
        onSilentPlayer = { name, silent -> settings = settings.copy(silentPlayers = if (silent) settings.silentPlayers + name else settings.silentPlayers - name) },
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
            CompositionLocalProvider(LocalDensity provides Density(density, 1f), LocalActivity provides null) {
                LyriTheme(darkTheme = true) { Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) {
                    NowPlayingContent(NowPlayingUiState.Playing(song, lyrics), settings, actions) {}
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
            run(300)
            assertEquals(PlaybackCommand.Pause, asked.first())
            val from = asked.filterIsInstance<PlaybackCommand.SeekTo>().last().positionMs
            assertTrue("$from", from % 3_000 == 2_000L)
            compose.onNodeWithText(text(R.string.record_start)).assertDoesNotExist()
            saved()
            assertEquals(PlaybackCommand.Pause, asked.last())
            check("$name-$look", RecordShape.Tall, 4_400L..5_600L)
            compose.onNodeWithText(text(R.string.record_again)).performClick()
            run(700)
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
        "wide-record" to RecordOptions(RecordLook.Record, RecordShape.Wide),
    )

    @Test fun itOpensWithTheCover() = made(
        "wide" to RecordOptions(RecordLook.One, RecordShape.Wide, opening = true), "one" to RecordOptions(RecordLook.One, opening = true, title = true),
        "green" to RecordOptions(RecordLook.Tunnel, ground = RecordGround.Green, mark = false),
    )

    /** Now Playing without the app around it, upright and lying. */
    @Test fun thePageItselfIsRecorded() = made(
        "page-tunnel" to RecordOptions(RecordLook.Page, pageTunnel = true), "page-list" to RecordOptions(RecordLook.Page, pageTunnel = false),
        "page-wide" to RecordOptions(RecordLook.Page, pageTunnel = true, shape = RecordShape.Wide),
        "page-wide-list" to RecordOptions(RecordLook.Page, pageTunnel = false, controls = false, shape = RecordShape.Wide),
    )

    @Test fun aTabletRecordsItToo() = made(
        "page-tablet" to RecordOptions(RecordLook.Page, pageTunnel = true, shape = RecordShape.Wide), "page-tablet-tall" to RecordOptions(RecordLook.Page, pageTunnel = false), lying = 1_280 to 800,
    )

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
            lastRecordOptions = options.copy(sound = false)
            wide = options.shape == RecordShape.Wide || lying.first > 1_000
            round++
            run(1_200)
            capture("record-made-$name-ready")
            asked.clear()
            compose.onNodeWithText(text(R.string.record_start)).performClick()
            run(300)
            val from = asked.filterIsInstance<PlaybackCommand.SeekTo>().last().positionMs
            assertEquals(name, if (options.opening) 6_800L else 8_000L, from)
            saved()
            check("made-$name", options.shape, if (options.opening) 5_500L..6_800L else 4_400L..5_600L)
        }
    }

    private val videos = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** Waits until the video is there. */
    private fun saved() {
        var waited = 0
        // While the system asks its question there is no page to look at.
        fun there() = try { compose.onAllNodesWithText(text(R.string.record_saved)).fetchSemanticsNodes().isNotEmpty() } catch (_: IllegalStateException) { false }
        while (!there() && waited < 25_000) { run(160); waited += 160 }
        run(400)
        compose.onNodeWithText(text(R.string.record_saved)).assertIsDisplayed()
    }

    /** The newest video has the [shape] and is as long as its part; some of its pictures stay on the device. Then it is deleted. */
    private fun check(name: String, shape: RecordShape, lasts: LongRange, sound: Boolean = false) {
        val uri = context.contentResolver.query(videos, arrayOf(MediaStore.Video.Media._ID), null, null, "${MediaStore.Video.Media._ID} DESC")!!.use {
            assertTrue("no video", it.moveToFirst())
            ContentUris.withAppendedId(videos, it.getLong(0))
        }
        MediaMetadataRetriever().use { video ->
            video.setDataSource(context, uri)
            fun number(key: Int) = video.extractMetadata(key)!!.toLong()
            assertEquals(shape.width.toLong(), number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
            assertEquals(shape.height.toLong(), number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
            val length = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val pictures = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
            Log.i("RecordScreenTest", "$name: $length ms, $pictures pictures")
            // An emulator draws and packs without help from its hardware, so the ends come late and pictures are few.
            assertTrue("$name lasts $length", length in lasts.first - 1_000..lasts.last + 700)
            assertTrue("$name has $pictures pictures", pictures > 5)
            assertEquals(sound, video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null)
            for ((part, at) in listOf("a" to 700L, "b" to length / 2)) {
                val picture = video.getFrameAtTime(at * 1_000, MediaMetadataRetriever.OPTION_CLOSEST)!!
                File(context.getExternalFilesDir(null), "video-$name-$part.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val colors = (0 until 400).map { picture.getPixel(picture.width * (it % 20) / 20, picture.height * (it / 20) / 20) }.toSet()
                assertTrue("$name $part is empty", colors.size > 1)
            }
        }
        context.contentResolver.delete(uri, null, null)
    }

    /** The song's sound is in the video. The system's question is answered beforehand. */
    @Test fun itHasTheSound() {
        allowSound()
        val rate = 48_000
        val tone = ShortArray(rate * 2) { (sin(it / 2 * 2 * PI * 440 / rate) * 12_000).toInt().toShort() }
        val player = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(tone.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
        player.write(tone, 0, tone.size)
        player.setLoopPoints(0, rate, -1)
        player.play()
        try {
            lastRecordOptions = RecordOptions(RecordLook.Lines, sound = true)
            show(400, 860)
            open()
            compose.onNodeWithText(text(R.string.record_start)).performClick()
            saved()
            compose.onNodeWithText(text(R.string.record_saved_where)).assertIsDisplayed()
            check("sound", RecordShape.Tall, 4_400L..5_900L, sound = true)
        } finally {
            player.release()
        }
    }

    private fun allowSound() {
        val shell = InstrumentationRegistry.getInstrumentation().uiAutomation
        for (command in listOf("pm grant ${context.packageName} android.permission.RECORD_AUDIO", "appops set ${context.packageName} PROJECT_MEDIA allow")) {
            ParcelFileDescriptor.AutoCloseInputStream(shell.executeShellCommand(command)).use { it.readBytes() }
        }
    }

    /** A music app that lets nothing be heard is not asked for its sound again, unless the user wants to. */
    @Test fun aSilentAppIsRemembered() {
        allowSound()
        lastRecordOptions = RecordOptions(RecordLook.Lines, sound = true)
        show(400, 860)
        open()
        compose.onNodeWithText(text(R.string.record_refused)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.record_start)).performClick()
        saved()
        check("silent", RecordShape.Tall, 4_400L..5_900L, sound = true)
        assertEquals(setOf("com.spotify.music"), settings.silentPlayers)
        compose.onNodeWithText(text(R.string.record_again)).performClick()
        run(700)
        compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(text(R.string.record_sound)))).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 9_000f) }
        run(800)
        compose.onNodeWithText(text(R.string.record_refused)).assertExists()
        capture("record-refused")
        // Another choice leaves it as it is, and the next video is made without a question.
        compose.onNodeWithText(text(R.string.record_mark)).performSemanticsAction(SemanticsActions.OnClick)
        run(200)
        assertTrue(lastRecordOptions.sound)
        compose.onNodeWithText(text(R.string.record_start)).performClick()
        saved()
        check("unasked", RecordShape.Tall, 4_400L..5_900L, sound = false)
        compose.onNodeWithText(text(R.string.record_again)).performClick()
        run(700)
        compose.onNodeWithText(text(R.string.record_sound)).performSemanticsAction(SemanticsActions.OnClick)
        run(200)
        assertEquals(emptySet<String>(), settings.silentPlayers)
        compose.onNodeWithText(text(R.string.record_refused)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.record_sound_note)).assertExists()
    }

    /** The song in a recording stands as it does in the app: the same distances, in proportion. */
    @Test fun thePageLooksLikeTheApp() {
        lastRecordOptions = RecordOptions(RecordLook.Page, shape = RecordShape.Wide, sound = false)
        show(1_280, 800)
        fun distances(): List<Float> {
            val title = compose.onNodeWithText(song.title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val time = compose.onNodeWithText("0:36", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            return listOf((time.top - title.bottom) / title.height, time.height / title.height)
        }
        compose.mainClock.advanceTimeBy(500)
        val app = distances()
        open()
        run(600)
        val recorded = distances()
        app.zip(recorded).forEach { (one, other) -> assertEquals("$app $recorded", one, other, 0.06f) }
    }

    @Test fun onAPhone() = walk("phone", 400, 860)
    @Test fun onATablet() = walk("tablet", 1_280, 800)

    @Test fun aTouchEndsIt() {
        show(400, 860)
        open()
        compose.onNodeWithText(text(R.string.record_start)).performClick()
        // The song plays in real time: on a slow device a fixed number of frames could outlast the recording.
        val limit = SystemClock.elapsedRealtime() + 20_000
        while (song.speed == 0f && SystemClock.elapsedRealtime() < limit) run(16)
        assertEquals("$asked", 1f, song.speed, 0f)
        run(160)
        compose.onNodeWithTag("page").performTouchInput { down(center); up() }
        run(600)
        assertEquals(0f, song.speed, 0f)
        compose.onNodeWithText(text(R.string.record_start)).assertIsDisplayed()
        // Nothing is left of it.
        run(600)
        context.contentResolver.query(videos, null, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }, null)!!.use { assertEquals(0, it.count) }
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
