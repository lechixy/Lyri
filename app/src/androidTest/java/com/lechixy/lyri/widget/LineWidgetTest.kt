package com.lechixy.lyri.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.screens.library.FavoriteList
import com.lechixy.lyri.theme.LyriTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LineWidgetTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val line = FavoriteLine("Mavi", "Başka Biri", "Sen benim en güzel şarkımsın\nYıldızlar düşerken avuçlarıma", 1, 0xFFFFB74D.toInt(), 0xFFFF8A80.toInt(), 0xFFB3261E.toInt())

    /** What a home screen does with it; pictures stay on the device. */
    @Test fun showsTheLineOrHowToGetOne() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for ((name, shown) in listOf("line" to line, "empty" to null)) {
                val view = LineWidget.views(context, shown).apply(context, FrameLayout(context))
                val density = context.resources.displayMetrics.density
                val width = (300 * density).toInt()
                val height = (130 * density).toInt()
                view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
                view.layout(0, 0, width, height)
                assertEquals(shown?.text ?: context.getString(R.string.widget_empty), view.findViewById<TextView>(R.id.widget_text).text.toString())
                val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(image))
                File(context.getExternalFilesDir(null), "widget-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    /** A favourite taken out stays in sight, so that it can be put back. */
    @Test fun aFavouriteTakenOutCanBePutBack() {
        var lines by mutableStateOf(listOf(line))
        compose.setContent { LyriTheme { FavoriteList(lines, {}, { toggled -> lines = if (lines.isEmpty()) listOf(toggled) else emptyList() }, {}) } }
        compose.onNodeWithContentDescription(context.getString(R.string.favorite_remove)).performClick()
        compose.waitForIdle()
        assertEquals(0, lines.size)
        compose.onNodeWithText(line.text).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.favorite_add)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(line), lines)
    }
}
