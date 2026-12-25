package com.lechixy.lyri.screens.nowplaying.motion

import com.lechixy.lyri.data.effects.LyricEffects
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.resource
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The motions the app carries. */
fun ownSheet(): MotionSheet = LyricEffects.sheet(Json.parseToJsonElement(File("src/main/assets/lyric-motions.json").readText()).jsonObject)

class MotionSheetTest {
    private val sheet = ownSheet()
    private val catalog = ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!

    @Test fun everyThemeMotionExists() {
        val named = catalog.themes.mapNotNull { it.style.motion }.toSet()
        assertEquals(emptySet<String>(), named - sheet.names)
    }

    @Test fun unknownMotionPlaysTheDefault() {
        assertSame(sheet.motion(null), sheet.motion("not a motion"))
        assertNotNull(sheet.motion(null).before)
    }

    /** Every transform function and easing in the sheet is one the interpreter knows, at every moment of a burst. */
    @Test fun everyMotionCanBeSampled() {
        for (name in sheet.names) {
            val motion = sheet.motion(name)
            for (animation in listOfNotNull(motion.box.animation, motion.before?.animation, motion.after?.animation)) {
                for (step in 0..20) for (direction in listOf(-1, 1)) {
                    val progress = animation.progress(step * 37f, 740f)
                    val matrix = animation.matrixAt(progress, 200f, 80f, 40f, direction)
                    assertTrue("$name at $progress", matrix.values.all { it.isFinite() })
                    assertTrue("$name at $progress", animation.opacityAt(progress, 1f) in -0.001f..1.5f)
                }
            }
        }
    }

    /** `linear-gradient(to right, …)` runs left to right: the lights and the gloss fade out at their ends, not at their edges. */
    @Test fun sidewaysGradientsKeepTheirDirection() {
        val headlights = sheet.motion("headlights")
        val sideways = listOf(headlights.before, headlights.after, sheet.motion("gloss").before)
        assertEquals(listOf(90f, 90f, 90f), sideways.map { it!!.layers.single().angle })
    }

    private fun animation(vararg keys: TransformKey, easing: String = "linear", delay: Float = 0f, cap: Float? = null, reverse: Boolean = false) =
        SymbolAnimation(1f, easing, listOf(NumberKey(0f, 0f), NumberKey(0.5f, 1f)), keys.toList(), delay = delay, delayCap = cap, reverse = reverse)

    @Test fun opacityReturnsToItsOwnValue() {
        val animation = animation()
        assertEquals(0.5f, animation.opacityAt(0.25f, 0.4f), 1e-4f)
        assertEquals(1f, animation.opacityAt(0.5f, 0.4f), 1e-4f)
        assertEquals(0.4f, animation.opacityAt(1f, 0.4f), 1e-4f)
    }

    @Test fun delayIsCapped() {
        assertEquals(0f, animation(delay = 0.5f, cap = 100f).progress(100f, 1_000f), 0f)
        assertEquals(0.1f, animation(delay = 0.5f, cap = 100f).progress(200f, 1_000f), 1e-4f)
        assertEquals(0.75f, animation(reverse = true).progress(250f, 1_000f), 1e-4f)
    }

    @Test fun stepsHoldUntilTheNextKey() {
        assertEquals(0f, animation(easing = "steps(1)").opacityAt(0.49f, 1f), 0f)
        assertEquals(1f, animation(easing = "steps(1)").opacityAt(0.5f, 1f), 0f)
    }

    /** Matching functions interpolate one by one, so half of a 180 degree turn is 90 degrees. */
    @Test fun matchingFunctionsInterpolateInPairs() {
        val animation = animation(TransformKey(0f, listOf(TransformOp("rotate", listOf(0f)))), TransformKey(1f, listOf(TransformOp("rotate", listOf(180f)))))
        assertArrayEquals(floatArrayOf(0f, -1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f), animation.matrixAt(0.5f, 10f, 10f, 10f, 1).values, 1e-4f)
    }

    /** Lists that do not match interpolate as decomposed matrices, as in a browser. */
    @Test fun otherFunctionsInterpolateAsMatrices() {
        val animation = animation(
            TransformKey(0f, listOf(TransformOp("scale", listOf(1f, 1f)))),
            TransformKey(1f, listOf(TransformOp("rotate", listOf(90f)), TransformOp("scale", listOf(3f, 3f)))),
        )
        val half = kotlin.math.sqrt(2f) // scale 2, turned by 45 degrees
        assertArrayEquals(floatArrayOf(half, -half, 0f, half, half, 0f, 0f, 0f, 1f), animation.matrixAt(0.5f, 10f, 10f, 10f, 1).values, 1e-3f)
    }
}

class SymbolGlyphTest {
    @Test fun textPresentation() {
        assertEquals("♡\uFE0E", symbolGlyph("♡"))
        assertEquals("♏\uFE0E", symbolGlyph("♏\uFE0E"))
        assertEquals("✨\uFE0F", symbolGlyph("✨\uFE0F"))
        assertNull(symbolGlyph(""))
    }
}
