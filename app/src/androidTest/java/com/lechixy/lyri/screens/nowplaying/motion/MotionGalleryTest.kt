package com.lechixy.lyri.screens.nowplaying.motion

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.data.effects.LyricEffects
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.screens.nowplaying.palette
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MotionGalleryTest {
    /** Every motion of the catalogue draws symbols part way through its burst, and nothing once it is over. */
    @Test fun everyMotionDraws() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalog = ThemeCatalog.parseOrNull(context.assets.open("lyric-themes.json").bufferedReader().readText())!!
        val painter = SymbolPainter(LyricEffects.load(context).sheet)
        val themes = catalog.themes.distinctBy { it.style.motion }.sortedBy { it.style.motion.orEmpty() }
        for (elapsed in listOf(120f, 260f, 420f)) {
            val sheet = Bitmap.createBitmap(COLUMNS * CELL, (themes.size + COLUMNS - 1) / COLUMNS * CELL, Bitmap.Config.ARGB_8888)
            val native = android.graphics.Canvas(sheet).apply { drawColor(BACKGROUND) }
            val label = Paint().apply { color = 0xFF8890A8.toInt(); textSize = 20f }
            themes.forEachIndexed { index, theme ->
                val x = index % COLUMNS * CELL
                val y = index / COLUMNS * CELL
                native.drawText(theme.style.motion ?: "default", x + 6f, y + CELL - 8f, label)
                draw(painter, native, sheet, x, y, theme.style, elapsed)
            }
            File(context.getExternalFilesDir(null), "motions-${elapsed.toInt()}.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        fun ink(elapsed: Float, index: Int): Int {
            val cell = Bitmap.createBitmap(CELL, CELL, Bitmap.Config.ARGB_8888)
            val native = android.graphics.Canvas(cell).apply { drawColor(BACKGROUND) }
            draw(painter, native, cell, 0, 0, themes[index].style, elapsed)
            return IntArray(CELL * CELL).also { cell.getPixels(it, 0, CELL, 0, 0, CELL, CELL) }.count { it != BACKGROUND }
        }
        val silent = themes.indices.filter { index -> listOf(120f, 260f, 420f).all { ink(it, index) < 30 } }.map { themes[it].style.motion }
        assertEquals(emptyList<String?>(), silent)
        val lasting = themes.indices.filter { ink(2_000f, it) > 0 }.map { themes[it].style.motion }
        assertEquals(emptyList<String?>(), lasting)
    }

    /** The site shows symbols as text in the theme's colours, also those the phone's font only has as a coloured emoji. */
    @Test fun symbolsTakeTheThemeColour() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalog = ThemeCatalog.parseOrNull(context.assets.open("lyric-themes.json").bufferedReader().readText())!!
        val painter = SymbolPainter(LyricEffects.load(context).sheet)
        val wrong = catalog.themes.flatMap { it.style.symbols }.filter { it.isNotBlank() }.distinct().filter { symbol ->
            val cell = Bitmap.createBitmap(CELL, CELL, Bitmap.Config.ARGB_8888)
            val native = android.graphics.Canvas(cell).apply { drawColor(0xFF000000.toInt()) }
            draw(painter, native, cell, 0, 0, ThemeStyle(listOf("#ff0000", "#ff0000"), listOf(symbol, symbol), direction = 1), 260f)
            IntArray(CELL * CELL).also { cell.getPixels(it, 0, CELL, 0, 0, CELL, CELL) }.any { (it shr 8 and 0xFF) > 40 || (it and 0xFF) > 40 }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    private fun draw(painter: SymbolPainter, native: android.graphics.Canvas, target: Bitmap, x: Int, y: Int, style: ThemeStyle, elapsed: Float) {
        CanvasDrawScope().draw(Density(DENSITY), LayoutDirection.Ltr, Canvas(native), Size(target.width.toFloat(), target.height.toFloat())) {
            // An 80 by 40 dp word in 32 dp type, in the middle of its cell.
            val left = x + (CELL - 80 * DENSITY) / 2
            val top = y + (CELL - 40 * DENSITY) / 2
            painter.run { drawSymbols(style, style.palette()!!, Rect(left, top, left + 80 * DENSITY, top + 40 * DENSITY), 32 * DENSITY, elapsed, 740f) }
        }
    }

    private companion object {
        const val DENSITY = 1.5f
        const val CELL = 225
        const val COLUMNS = 9
        const val BACKGROUND = 0xFF141826.toInt()
    }
}
