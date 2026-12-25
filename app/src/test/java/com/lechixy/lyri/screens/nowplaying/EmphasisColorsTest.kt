package com.lechixy.lyri.screens.nowplaying

import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import androidx.compose.ui.graphics.Color
import com.lechixy.lyri.data.emphasis.ThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class EmphasisColorsTest {
    private fun assertColor(expected: Color, actual: Color) {
        listOf(expected.red to actual.red, expected.green to actual.green, expected.blue to actual.blue, expected.alpha to actual.alpha)
            .forEach { (e, a) -> assertEquals("expected $expected, got $actual", e, a, 1.5f / 255) }
    }

    private val pink = Color(0xFFFF7FBD)
    private val sky = Color(0xFF6FC3FF)

    @Test fun oklabMixEndpoints() {
        assertColor(pink, mixOklab(pink, sky, 0f))
        assertColor(sky, mixOklab(pink, sky, 1f))
    }

    /** Oklab lightness is perceptual: halfway from black to white is #636363, not sRGB's #808080. */
    @Test fun oklabMidpointOfBlackWhite() {
        assertColor(Color(0xFF636363), mixOklab(Color.Black, Color.White, 0.5f))
    }

    /** Without a middle colour the site uses `color-mix(in srgb, start, end)`. */
    @Test fun midpointDefaultsToSrgbMix() {
        val love = ThemeStyle(listOf("#ffd1ed", "#ff7fbd"), emptyList(), -1).palette()!!
        assertColor(Color(0xFFFFD1ED), love.start)
        assertColor(Color(0xFFFF7FBD), love.end)
        assertColor(mixSrgb(Color(0xFFFFD1ED), Color(0xFFFF7FBD), 0.5f), love.middle)
        assertColor(Color(0xFFFFA8D5), love.middle)
        val hell = ThemeStyle(listOf("#ffe4cb", "#f07269"), emptyList(), 1, middle = "#ffb182").palette()!!
        assertColor(Color(0xFFFFB182), hell.middle)
    }

    /** CSS short hex: the "white" theme is #fff, not dark blue. */
    @Test fun shortHexExpands() {
        val white = ThemeStyle(listOf("#fff", "#d9ebff"), emptyList(), 1).palette()!!
        assertColor(Color.White, white.start)
        assertColor(Color(0x88FF0000), ThemeStyle(listOf("#f008", "#f008"), emptyList(), 1).palette()!!.start)
    }

    /** Bad colour data leaves a theme uncoloured instead of crashing the screen. */
    @Test fun badColoursGiveNoPalette() {
        assertNull(ThemeStyle(emptyList(), emptyList(), 1).palette())
        assertNull(ThemeStyle(listOf("pink", "#ff7fbd"), emptyList(), 1).palette())
        assertNull(ThemeStyle(listOf("#ffd1ed", "#ff7fbd"), emptyList(), 1, middle = "#12").palette())
    }

    @Test fun everyCatalogThemeHasAPalette() {
        val catalog = com.lechixy.lyri.data.emphasis.ThemeCatalog.parseOrNull(com.lechixy.lyri.data.emphasis.resource("lyric-themes.json"))!!
        assertEquals(emptyList<String>(), catalog.themes.filter { it.style.palette() == null }.map { it.id })
    }

    /** On a light backdrop (dark text) pastel theme colours are darkened until they read: oklab lightness at most 0.6 (+8-bit rounding). */
    @Test fun paletteDarkensForDarkText() {
        val pastel = EmphasisPalette(Color(0xFFFFD1ED), Color(0xFFFFA8D5), Color(0xFFFF7FBD))
        val dark = pastel.readableOn(Color(0xFF1B1B1F))
        listOf(dark.start, dark.middle, dark.end).forEach { assertTrue("too light: $it", oklabLightness(it) <= 0.605f) }
        assertEquals(pastel, pastel.readableOn(Color.White))
    }

    @Test fun litAtZeroIsWhite() {
        val palette = EmphasisPalette(pink, sky, pink)
        val lit = litPalette(palette, 0f)
        listOf(lit.start, lit.middle, lit.end).forEach { assertColor(Color.White, it) }
        assertColor(pink, litPalette(palette, 1f).start)
        assertColor(Color(0xFFA9ADBD), unsungEmphasis(palette, 0f))
        assertColor(mixOklab(Color(0xFFA9ADBD), pink, 0.26f), unsungEmphasis(palette, 1f))
    }

    /** The site's transitions: onset over min(185, remaining·0.48) ms, release over 450 ms, each cue on its own. */
    @Test fun levelsRiseAndFallPerCue() {
        val levels = EmphasisLevels(2)
        levels.update(active = 0, remainingMs = 1_000, nowMs = 0)
        assertEquals(0f, levels[0], 0.001f)
        levels.update(active = 0, remainingMs = 1_000, nowMs = 185)
        assertEquals(1f, levels[0], 0.001f)
        levels.update(active = 1, remainingMs = 100, nowMs = 1_000)
        levels.update(active = 1, remainingMs = 100, nowMs = 1_048)
        assertEquals(1f, levels[1], 0.001f) // a short cue rises in 48 ms
        assertEquals(true, levels[0] in 0.01f..0.99f) // the first is still fading out
        levels.update(active = null, remainingMs = 0, nowMs = 1_450)
        assertEquals(0f, levels[0], 0.001f)
        levels.update(active = null, remainingMs = 0, nowMs = 1_900)
        assertEquals(0f, levels[1], 0.001f)
    }
}
