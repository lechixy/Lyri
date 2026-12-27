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
import com.lechixy.lyri.data.playback.PlaybackControls
import com.lechixy.lyri.data.playback.PlaybackOrigin
import com.lechixy.lyri.data.settings.EdgeLight
import com.lechixy.lyri.data.settings.EdgeLightColor
import com.lechixy.lyri.data.favorites.FavoriteLine
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.longClick
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.LyricTextSize
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import com.lechixy.lyri.components.LocalLyriChrome
import com.lechixy.lyri.components.LyriChrome
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    /** Null: the page draws its own backdrop. */
    private var chrome: LyriChrome? = null
    private var download by mutableStateOf<com.lechixy.lyri.data.translate.LanguageDownload?>(null)
    private var commands = 0
    private val liked = ArrayList<FavoriteLine>()

    /** [widthDp] by [heightDp] squeezed into the test window by a smaller density. */
    private fun show(widthDp: Int, heightDp: Int) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val metrics = context.resources.displayMetrics
            val density = minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat())
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                CompositionLocalProvider(LocalLyriChrome provides chrome, LocalLanguageDownload provides download) { LyriTheme(darkTheme = true) {
                    Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) {
                        Box(Modifier.fillMaxSize()) { NowPlayingContent(state, settings, LyricsActions(onCommand = { commands++ }, onFavorite = { liked += it })) {} }
                    }
                } }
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

    /** Larger words fill more of the list and of the tunnel; pictures of each stay on the device. */
    @Test fun lyricsGrowWithTheTextSize() {
        val art = cover(0xFF1A3A8F.toInt(), 0xFF4DD0E1.toInt())
        // Paused as a line ends, so that each size shows the same words sung.
        state = NowPlayingUiState.Playing(song("Mavi", "Başka Biri", art, 5_880).copy(speed = 0f), lyrics())
        show(1_280, 800)
        fun bright(): Int {
            val image = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            return (0 until image.height * 9 / 10 step 3).sumOf { y -> (0 until image.width step 3).count { x -> image.getPixel(x, y).let { minOf(it shr 16 and 255, it shr 8 and 255, it and 255) } > 190 } }
        }
        for (tunnel in listOf(false, true)) {
            val sizes = LyricTextSize.entries.map { size ->
                settings = LyriSettings(tunnel = tunnel, songInfo = false, edgeLight = EdgeLight.Off, textSize = size)
                run(1_800)
                capture("size-${if (tunnel) "tunnel" else "list"}-$size")
                bright()
            }
            assertTrue("tunnel $tunnel: $sizes", sizes.last() > sizes.first() * 1.5)
        }
        settings = LyriSettings(tunnel = false, textSize = LyricTextSize.ExtraLarge)
        run(1_500)
        capture("size-details")
    }

    /** A long press picks a line, taps pick more, and the heart keeps them in the order they are sung. */
    @Test fun linesArePickedAndKept() {
        val art = cover(0xFFB3261E.toInt(), 0xFFFFB74D.toInt())
        state = NowPlayingUiState.Playing(song("Mavi", "Başka Biri", art, 3_200).copy(speed = 0f), lyrics())
        settings = LyriSettings(tunnel = false, edgeLight = EdgeLight.Off)
        show(1_280, 800)
        run(1_500)
        fun line(index: Int) = compose.onNodeWithText(lines[index].text, substring = true, useUnmergedTree = true)
        line(2).performTouchInput { longClick(androidx.compose.ui.geometry.Offset(40f, centerY)) }
        run(400)
        line(1).performTouchInput { click(androidx.compose.ui.geometry.Offset(40f, centerY)) }
        run(500)
        capture("picked")
        compose.onNodeWithContentDescription(context.getString(R.string.favorite_add)).performClick()
        run(100)
        assertEquals(listOf(lines[1].text + "\n" + lines[2].text), liked.map { it.text })
        compose.onNodeWithContentDescription(context.getString(R.string.action_share)).performClick()
        run(1_500)
        compose.onNodeWithText(context.getString(R.string.card_tall)).assertExists()
    }

    /** Translations stand under their lines and name Google Translate; pictures of the list and of plain lyrics stay on the device. */
    @Test fun translationsStandUnderTheLines() {
        val art = cover(0xFF1A3A8F.toInt(), 0xFF4DD0E1.toInt())
        val meanings = mapOf(lines[0].text to "Nights are long, roads are dark", lines[3].text to "Sabah ışığına kadar seni seviyorum")
        val playing = song("Mavi", "Başka Biri", art, 3_200).copy(speed = 0f)
        settings = LyriSettings(tunnel = false, edgeLight = EdgeLight.Off)
        state = NowPlayingUiState.Playing(playing, lyrics().copy(translated = meanings))
        show(1_280, 800)
        run(1_200)
        for (meaning in meanings.values) compose.onNodeWithText(meaning, substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Google Translate", useUnmergedTree = true).assertExists()
        capture("translated-list")
        // The tunnel says it under the flying words.
        settings = settings.copy(tunnel = true)
        state = NowPlayingUiState.Playing(playing.copy(positionMs = 1_900), lyrics().copy(translated = meanings))
        run(1_600)
        compose.onNodeWithText(meanings.getValue(lines[0].text), useUnmergedTree = true).assertExists()
        capture("translated-tunnel")
        settings = settings.copy(tunnel = false)
        state = NowPlayingUiState.Playing(playing, LyricsUiState.Plain(lines.joinToString("\n") { it.text }, translated = meanings))
        run(1_200)
        compose.onNodeWithText(meanings.values.first(), useUnmergedTree = true).assertExists()
        capture("translated-plain")
    }

    /** A song in two languages: how the Japanese lines are read, filling with the words, and what every line means; pictures of the notes on their way in. */
    @Test fun aSongInTwoLanguages() {
        fun line(index: Int, vararg words: String) = LyricLine(words.joinToString(""), index * 3_000L, index * 3_000L + 2_900, words.mapIndexed { word, text -> LyricWord(text, index * 3_000L + word * 2_900L / words.size, index * 3_000L + (word + 1) * 2_900L / words.size) })
        val mixed = listOf(line(0, "I ", "will ", "stay ", "tonight"), line(1, "君", "の", "そば", "に", "いる", "よ"), line(2, "世界中", "の", "誰", "より", "も"), line(3, "夜", "に ", "Dance ", "with ", "me"), line(4, "Never ", "let ", "me ", "go"))
        val transforms = HashMap<String, android.icu.text.Transliterator>()
        val romanizer = com.lechixy.lyri.data.romanize.Romanizer({ id, text -> transforms.getOrPut(id) { android.icu.text.Transliterator.getInstance(id) }.transliterate(text) }, com.lechixy.lyri.data.romanize.JapaneseReader()::words)
        val read = mixed.mapNotNull { line -> romanizer.line(line.text, com.lechixy.lyri.data.romanize.WritingSystem.Japanese)?.let { line.text to it } }.toMap()
        val meanings = mixed.map { it.text }.zip(listOf("Bu gece kalacağım", "Senin yanındayım", "Dünyadaki herkesten çok", "Gece benimle dans et", "Beni hiç bırakma")).toMap()
        val shown = LyricsUiState.Timed(mixed.map { emphasis.layered(LyricRow.Line(it, it.endMs)) })
        val playing = song("Yoru", "Lyri", cover(0xFF3A1A6F.toInt(), 0xFFFF7A9C.toInt()), 4_400).copy(speed = 0f)
        settings = LyriSettings(tunnel = false, translate = true, edgeLight = EdgeLight.Off)
        state = NowPlayingUiState.Playing(playing, shown.copy(romanized = read))
        download = com.lechixy.lyri.data.translate.LanguageDownload(setOf("ja"), waiting = false)
        show(411, 891)
        run(1_200)
        capture("mixed-download")
        download = null
        state = NowPlayingUiState.Playing(playing, shown.copy(romanized = read, translated = meanings))
        for (step in 1..4) {
            run(130)
            capture("mixed-in-$step")
        }
        run(1_500)
        for (text in meanings.values + read.values.map { it.text }) compose.onNodeWithText(text, substring = true, useUnmergedTree = true).assertExists()
        capture("mixed-there")
    }

    /** The pictures stay on the device. */
    @Test fun cardsAreDrawn() {
        val art = cover(0xFFB3261E.toInt(), 0xFFFFB74D.toInt()).asImageBitmap()
        val timed = lyrics()
        val rows = timed.rows.filterIsInstance<LyricRow.Line>()
        val album = AlbumColors(androidx.compose.ui.graphics.Color(0xFFFFB74D), androidx.compose.ui.graphics.Color(0xFFFF8A80), androidx.compose.ui.graphics.Color(0xFFB3261E))
        val long = LyricCardContent(rows, timed.themes, "Çok uzun bir şarkı adı ki satıra sığmasın diye yazıldı", "Melike Şahin", album, art)
        val short = LyricCardContent(rows.take(1), timed.themes, "Mavi", "", album)
        for ((name, content) in listOf("long" to long, "short" to short)) for (shape in CardShape.entries) {
            val card = lyricCard(content, CardDesign(CardFrame(shape)), com.lechixy.lyri.data.effects.LyricEffects.load(context).sheet)
            assertEquals(shape.height, card.height)
            File(context.getExternalFilesDir(null), "card-$name-$shape.png").outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Every style lights the edge of the window, in the list and in the tunnel; pictures of each stay on the device. */
    @Test fun edgesLightUp() {
        val art = cover(0xFF1A3A8F.toInt(), 0xFF4DD0E1.toInt())
        state = NowPlayingUiState.Playing(song("Mavi", "Başka Biri", art, 3_200), lyrics())
        settings = LyriSettings(tunnel = false, songInfo = false, edgeLight = EdgeLight.Off)
        show(1_280, 800)
        /** The mean brightness of the window's outermost pixels. */
        fun edge(): Double {
            val image = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            val points = (0 until image.width step 8).flatMap { listOf(it to 1, it to image.height - 2) } +
                (0 until image.height step 8).flatMap { listOf(1 to it, image.width - 2 to it) }
            return points.map { (x, y) -> image.getPixel(x, y).let { (it shr 16 and 255) + (it shr 8 and 255) + (it and 255) } / 3.0 }.average()
        }
        for (tunnel in listOf(false, true)) {
            settings = LyriSettings(tunnel = tunnel, songInfo = false, edgeLight = EdgeLight.Off)
            run(1_500)
            val none = edge()
            for (style in EdgeLight.entries - EdgeLight.Off) for (color in EdgeLightColor.entries) {
                settings = LyriSettings(tunnel = tunnel, songInfo = false, edgeLight = style, edgeLightColor = color)
                run(700)
                capture("edge-${if (tunnel) "tunnel" else "list"}-$style-$color")
                val lit = edge()
                assertTrue("$style $color, tunnel $tunnel: $lit, without $none", lit > none + 5)
            }
        }
        settings = LyriSettings(tunnel = false)
        run(1_500)
        capture("edge-details")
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

    @Test fun theNextSongShowsACardOnATablet() {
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

    /** In the tunnel a double tap enters and leaves full screen, one tap does not; a control keeps its taps, and the list has no full screen. */
    @Test fun aDoubleTapTogglesFullScreenInTheTunnel() {
        val page = LyriChrome().also { chrome = it }
        show(1400, 860)
        state = NowPlayingUiState.Playing(song("Gece", "Biri", art, 3_200).copy(controls = PlaybackControls(playPause = true)), lyrics())
        fun tap(times: Int) {
            compose.onNodeWithTag("page").performTouchInput {
                val place = Offset(width * 0.7f, height * 0.5f)
                if (times == 2) doubleClick(place) else click(place)
            }
            run(700)
        }
        run(1_200)
        tap(2)
        assertFalse(page.fullscreen)
        settings = LyriSettings(tunnel = true)
        run(1_200)
        compose.onNodeWithContentDescription(context.getString(R.string.control_pause)).performClick()
        run(500)
        assertFalse(page.fullscreen)
        assertEquals(1, commands)
        tap(1)
        assertFalse(page.fullscreen)
        tap(2)
        assertTrue(page.fullscreen)
        tap(1)
        assertTrue(page.fullscreen)
        tap(2)
        assertFalse(page.fullscreen)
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
        // The timing opens over the page.
        compose.onNodeWithContentDescription(context.getString(R.string.lyrics_timing)).performClick()
        run(700)
        compose.onNodeWithContentDescription(context.getString(R.string.lyrics_timing_later)).assertIsDisplayed()
    }
}
