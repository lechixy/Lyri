package com.lechixy.lyri.screens.nowplaying.sung

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.data.effects.LyricEffects
import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.screens.nowplaying.leadType
import com.lechixy.lyri.screens.nowplaying.motion.SymbolPainter
import com.lechixy.lyri.screens.nowplaying.motion.scatter
import com.lechixy.lyri.screens.nowplaying.palette
import com.lechixy.lyri.screens.nowplaying.sungColors
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every letter motion moves the letters of a word and leaves them where they were. Saves `letters.png` to look at. */
@RunWith(AndroidJUnit4::class)
class LetterGalleryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun everyLetterMotionMovesAndReturns() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val effects = LyricEffects.load(context)
        val themes = effects.catalog.themes.filter { it.style.letters != null }.distinctBy { it.style.letters }.sortedBy { it.style.letters }
        val painter = SymbolPainter(effects.sheet)
        var theme by mutableStateOf(themes.first())
        var moments by mutableStateOf(MOMENTS)
        var single by mutableStateOf(false)
        var held by mutableStateOf(false)
        compose.setContent {
            val colors = sungColors(Color.Cyan)
            val word = theme.style.letters!!.let { if (single) it.take(1).uppercase() else it }
            val line = LyricLine(word, 0, 3_000, listOf(LyricWord(word, 0, if (held) 2_500 else 300)))
            // Only the letters: the theme's symbols would hide whether they move.
            val style = theme.style.copy(symbols = listOf("", ""), motion = "steady")
            val model = SungModel(line, listOf(Cue(0, word.length, "x", 0, 3_000, automatic = true, particles = true)), styles = mapOf("x" to style))
            Row(Modifier.background(Color(0xFF141826)).testTag("strip")) {
                for (elapsed in moments) Box(Modifier.width(64.dp).height(26.dp).padding(start = 5.dp, top = 7.dp)) {
                    SungText(model, leadType().let { it.copy(sizePx = it.sizePx * 0.34f) }, listOf(style.palette()), painter, {
                        SungFrame(colors, active = true, positionMs = 2_000, level = { 1f }, bursts = listOf(RunningBurst(0, elapsed, 740f)))
                    })
                }
            }
        }
        fun strip(): Bitmap {
            compose.waitForIdle()
            return compose.onNodeWithTag("strip").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        }
        fun strip(at: List<Float>): Bitmap {
            moments = at
            return strip()
        }
        val strips = themes.map { theme = it; strip(MOMENTS) }
        val half = (strips.size + 1) / 2
        val sheet = Bitmap.createBitmap(strips[0].width * 2, half * strips[0].height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet)
        strips.forEachIndexed { index, strip -> canvas.drawBitmap(strip, (index / half * strip.width).toFloat(), (index % half * strip.height).toFloat(), null) }
        File(context.getExternalFilesDir(null), "letters.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // Whole strips are compared, as cells of one strip do not all start on a full pixel.
        val still = ArrayList<String?>()
        val away = ArrayList<String?>()
        themes.forEachIndexed { index, next ->
            theme = next
            val rest = strip(MOMENTS.map { -1f })
            if (strips[index].sameAs(rest)) still += next.style.letters
            if (!strip(MOMENTS.map { 2_000f }).sameAs(rest)) away += next.style.letters
        }
        // The word's own glow is back by the time a letter is, instead of coming on in one frame. Letters set off one
        // after another, so a word of one letter shows it.
        single = true
        val jumps = themes.mapNotNull { next ->
            theme = next
            val motion = effects.sheet.letters(next.style.letters!!)!!
            val delays = (0..5).map { motion.delay.of(scatter(it * 977L, 0, 1)) }.distinct()
            if (motion.eases.any { it == null } || delays.size > 1) return@mapNotNull null
            val end = delays[0] + 740f * motion.share + motion.extra
            val jump = difference(strip(MOMENTS.map { end - 2 }), strip(MOMENTS.map { end + 2 }))
            android.util.Log.i("LetterGallery", "${next.style.letters} jumps $jump")
            next.style.letters.takeIf { jump > 0.3 }
        }
        // A long held letter is swollen all the while, so it must not grow back at once either.
        held = true
        val growth = themes.mapNotNull { next ->
            theme = next
            val motion = effects.sheet.letters(next.style.letters!!)!!
            val delays = (0..5).map { motion.delay.of(scatter(it * 977L, 0, 1)) }.distinct()
            if (motion.eases.any { it == null } || delays.size > 1) return@mapNotNull null
            val end = delays[0] + 740f * motion.share + motion.extra
            val jump = maxOf(
                difference(strip(MOMENTS.map { delays[0] - 1 }), strip(MOMENTS.map { delays[0] + 1 })),
                difference(strip(MOMENTS.map { end - 2 }), strip(MOMENTS.map { end + 2 })),
            )
            android.util.Log.i("LetterGallery", "${next.style.letters} held jumps $jump")
            // A letter that lost its swell would differ by 3 or more; the first frame of a turn makes up to 1.
            next.style.letters.takeIf { jump > 1.5 }
        }
        assertEquals("held letters whose size jumps", emptyList<String?>(), growth)
        assertEquals("letters that never move", emptyList<String?>(), still)
        assertEquals("letters that do not come back", emptyList<String?>(), away)
        assertEquals("letters whose glow jumps at the end", emptyList<String?>(), jumps)
    }

    /** How far two pictures are apart: the mean difference of a pixel's colours, 0 to 255. */
    private fun difference(a: Bitmap, b: Bitmap): Double {
        fun pixels(bitmap: Bitmap) = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
        val other = pixels(b)
        return pixels(a).withIndex().sumOf { (index, pixel) ->
            listOf(0, 8, 16).sumOf { kotlin.math.abs((pixel shr it and 0xFF) - (other[index] shr it and 0xFF)) }
        } / (3.0 * other.size)
    }

    private companion object {
        /** Before the burst, through it, and after its last letter. */
        val MOMENTS = listOf(-1f, 180f, 320f, 470f, 640f, 2_000f)
    }
}
