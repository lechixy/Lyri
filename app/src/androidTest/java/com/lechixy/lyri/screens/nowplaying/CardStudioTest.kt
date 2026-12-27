package com.lechixy.lyri.screens.nowplaying

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.effects.LyricEffects
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.layered
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The studio for lyric cards. Pictures stay on the device. */
@RunWith(AndroidJUnit4::class)
class CardStudioTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val effects = LyricEffects.load(context)
    private val emphasis = LyricEmphasis(effects.catalog)
    private val art = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, 400f, 400f, 0xFF3A1C71.toInt(), 0xFFFFAF7B.toInt(), Shader.TileMode.CLAMP) }
        Canvas(this).drawRect(0f, 0f, 400f, 400f, paint)
        Canvas(this).drawCircle(250f, 160f, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE3C2.toInt() })
    }

    private fun content(vararg lines: String): LyricCardContent {
        val rows = lines.map { emphasis.layered(LyricRow.Line(LyricLine(it, 0, 3_000), 3_000)) }
        val themes = rows.flatMap { it.cues }.map { it.theme }.toSet().mapNotNull { id -> emphasis.style(id)?.let { id to it } }.toMap()
        return LyricCardContent(rows, themes, "Gece Yolculu\u011Fu", "Ba\u015Fka Biri", AlbumColors(Color(0xFFFFAF7B), Color(0xFFD76D77), Color(0xFF3A1C71)), art.asImageBitmap())
    }
    private val song = content("Kalbim ate\u015F gibi yanar", "Seni seviyorum bu gece")

    private fun text(id: Int) = context.getString(id)
    private fun run(ms: Int) = repeat(ms / 16) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(4)
    }
    private fun save(name: String, image: Bitmap) = File(context.getExternalFilesDir(null), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun look(node: SemanticsNodeInteraction) = node.captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    private fun capture(name: String) = save(name, look(compose.onNodeWithTag("page")))

    private fun show(widthDp: Int, heightDp: Int, wide: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val metrics = context.resources.displayMetrics
            CompositionLocalProvider(LocalDensity provides Density(minOf(metrics.widthPixels / widthDp.toFloat(), metrics.heightPixels / heightDp.toFloat()), 1f)) {
                LyriTheme(darkTheme = true) { Surface(Modifier.requiredSize(widthDp.dp, heightDp.dp).testTag("page")) { CardStudioContent(song, wide, {}) } }
            }
        }
        var waited = 0
        while (compose.onAllNodesWithTag("card").fetchSemanticsNodes().isEmpty() && waited < 10_000) { run(160); waited += 160 }
        run(2_400)
    }

    /** Where the word [text] stands in the middle of the picture on the screen. */
    private fun place(text: String, shape: CardShape = CardShape.Square): Offset {
        val voices = cardVoices(song)
        val laid = layCard(song, voices, CardFrame(shape), emptySet(), effects.sheet)
        val box = laid.boxes(voices.flatMap { it.words }.first { it.text.contains(text, ignoreCase = true) }.id).first()
        val size = compose.onNodeWithTag("card").fetchSemanticsNode().size
        val scale = minOf(size.width / 1080f, size.height / laid.height)
        return Offset((size.width - 1080 * scale) / 2, (size.height - laid.height * scale) / 2) + box.center * scale
    }

    private fun tap(at: Offset) { compose.onNodeWithTag("card").performTouchInput { down(at); up() }; run(700) }
    private fun moment() = compose.onNodeWithTag("moment").fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    private fun walk(name: String, widthDp: Int, heightDp: Int, wide: Boolean) {
        show(widthDp, heightDp, wide)
        compose.onNodeWithText(text(R.string.card_tip_tap)).assertIsDisplayed()
        capture("studio-$name")
        tap(place("sev"))
        run(1_200)
        capture("studio-$name-word")
        val best = moment()
        assertTrue("$best", best in 0.1f..0.95f)
        // A finger that moves across the picture moves the word through its effect.
        compose.onNodeWithTag("card").performTouchInput { swipeRight(centerX, centerX + width * 0.2f, 160) }
        run(300)
        assertTrue("${moment()} after $best", moment() > best + 0.04f)
        capture("studio-$name-later")
        compose.onNodeWithText(text(R.string.card_best_moment)).performClick()
        run(1_300)
        assertEquals(best, moment(), 0.01f)
        compose.onNodeWithText(text(R.string.card_word_plain)).performClick()
        run(1_000)
        compose.onNodeWithTag("moment").assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.card_done)).performClick()
        run(500)
        // Words without a theme can be given an effect as well.
        tap(place("gibi"))
        compose.onNodeWithText(text(R.string.card_word_plain)).assertIsSelected()
        compose.onNodeWithText(text(R.string.card_word_effect)).performClick()
        run(1_600)
        compose.onNodeWithTag("moment").assertIsDisplayed()
        capture("studio-$name-given")
        compose.onNodeWithContentDescription(text(R.string.card_done)).performClick()
        run(500)
        // The picture grows into its new shape step by step.
        val before = look(compose.onNodeWithTag("card"))
        compose.onNodeWithText(text(R.string.card_tall)).performClick()
        run(150)
        val between = look(compose.onNodeWithTag("card"))
        run(1_500)
        val after = look(compose.onNodeWithTag("card"))
        assertFalse(between.sameAs(before) || between.sameAs(after))
        assertEquals("the room for it stays the same", before.width to before.height, after.width to after.height)
        save("studio-$name-between", between)
        capture("studio-$name-tall")
    }

    @Test fun onAPhone() = walk("phone", 400, 860, false)
    @Test fun onATablet() = walk("tablet", 940, 640, true)
    @Test fun onAPhoneOnItsSide() = walk("side", 860, 400, true)

    /** Looks of the picture that is shared. */
    @Test fun picturesAreMade() {
        val voices = cardVoices(song)
        val words = voices.flatMap { it.words }
        val given = words.first { it.text == "gibi" }
        val designs = mapOf(
            "effect" to CardDesign(), "color" to CardDesign(look = WordLook.Color), "plain" to CardDesign(look = WordLook.Plain),
            "cover" to CardDesign(CardFrame(CardShape.Portrait, CardSide.Middle), CardGround.Cover, words = mapOf(given.id to WordStyle(WordLook.Effect, tint = 0))),
            "dark" to CardDesign(CardFrame(CardShape.Tall, CardSide.End, 0.8f, song = false), CardGround.Dark),
        )
        val pictures = designs.mapValues { (name, design) -> lyricCard(song, design, effects.sheet).also { save("made-$name", it) } }
        assertFalse(pictures.getValue("effect").sameAs(pictures.getValue("color")))
        assertFalse(pictures.getValue("color").sameAs(pictures.getValue("plain")))
        for (at in listOf(0.2f, 0.4f, 0.6f, 0.8f)) save("moment-$at", lyricCard(song, CardDesign(words = words.filter { it.themed }.associate { it.id to WordStyle(WordLook.Effect, at) }), effects.sheet))
    }

    /** The dialog itself, as the page opens it. */
    @Test fun itOpensAndCloses() {
        var closed = false
        compose.setContent { LyriTheme(darkTheme = true) { Box(Modifier) { LyricCardDialog(song) { closed = true } } } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("card").fetchSemanticsNodes().isNotEmpty() }
        assertNotNull(compose.onNodeWithTag("card").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions))
        compose.onNodeWithContentDescription(text(R.string.action_close)).performClick()
        compose.waitForIdle()
        assertTrue(closed)
    }

    /** What the lines mean stands under them, and makes them smaller where the card is full; the card names Google Translate. */
    @Test fun aCardWithItsTranslation() {
        val plain = content("Kalbim ate\u015F gibi yanar", "Seni seviyorum bu gece", "Uzun geceler boyunca hep seni bekledim", "Sabah olmadan gel")
        val meanings = plain.lines.map { it.line.text }.zip(listOf("My heart burns like fire", "I love you tonight", "Through the long nights I have always waited for you", "Come before the morning")).toMap()
        val card = LyricCardContent(plain.lines, plain.themes, plain.title, plain.artist, plain.album, plain.cover, meanings)
        assertTrue(card.hasTranslation && !plain.hasTranslation)
        val voices = cardVoices(card)
        for (shape in CardShape.entries) for (side in CardSide.entries) {
            val frame = CardFrame(shape, side)
            val laid = layCard(card, voices, frame, emptySet(), effects.sheet)
            laid.voices.forEachIndexed { index, placed ->
                val bottom = placed.y + placed.layout.height + placed.note!!.height
                assertTrue("$shape $index", bottom < (laid.voices.getOrNull(index + 1)?.y ?: (laid.height - 84f - 132f)))
            }
            save("card-translated-$shape-$side", lyricCard(card, CardDesign(frame), effects.sheet))
        }
        assertTrue(layCard(card, voices, CardFrame(translation = false), emptySet(), effects.sheet).voices.all { it.note == null })
    }
}
