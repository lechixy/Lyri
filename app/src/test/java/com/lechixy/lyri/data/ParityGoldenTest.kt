package com.lechixy.lyri.data

import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.LyricEmphasis
import com.lechixy.lyri.data.emphasis.Mismatches
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.effectWords
import com.lechixy.lyri.data.emphasis.resource
import com.lechixy.lyri.data.emphasis.str
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricWord
import com.lechixy.lyri.data.lyrics.VocalLayers
import com.lechixy.lyri.data.lyrics.splitBackingVocals
import com.lechixy.lyri.data.lyrics.wordAccents
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.screens.nowplaying.LyricSweep
import com.lechixy.lyri.screens.nowplaying.albumColors
import com.lechixy.lyri.screens.nowplaying.motion.scatter
import com.lechixy.lyri.screens.nowplaying.tunnel.springTo
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Kotlin ports against `lyric-parity-golden.json`, written by the site's own code (scripts/export-parity-golden.cjs). */
class ParityGoldenTest {
    private val golden = Json.parseToJsonElement(resource("lyric-parity-golden.json")).jsonObject
    private fun section(name: String) = golden.getValue(name).jsonArray.map { it.jsonObject }
    private val emphasis = LyricEmphasis(ThemeCatalog.parseOrNull(resource("lyric-themes.json"))!!)

    private val JsonElement.number get() = jsonPrimitive.double
    private fun JsonElement?.orNull() = this?.takeIf { it !is JsonNull }
    private fun words(element: JsonElement?) = element.orNull()?.jsonArray?.map { word(it.jsonObject) }
    private fun word(o: JsonObject) = LyricWord(o.getValue("text").str(), Math.round(o.getValue("startMs").number), Math.round(o.getValue("endMs").number))
    private fun line(element: JsonElement) = element.jsonObject.let { word(it).run { LyricLine(text, startMs, endMs, words(it["words"])) } }

    @Test fun vocalLayers() {
        val mismatches = Mismatches("layers")
        section("layers").forEach { entry ->
            val input = line(entry.getValue("line"))
            mismatches.check(input, VocalLayers(entry["lead"].orNull()?.let(::line), entry["backing"].orNull()?.let(::line)), splitBackingVocals(input))
        }
        mismatches.assertNone()
    }

    @Test fun effectWordRanges() {
        val mismatches = Mismatches("effect words")
        section("effectWords").forEach { entry ->
            val text = line(entry.getValue("line")).text
            var offset = 0
            val expected = entry.getValue("parts").jsonArray.mapNotNull { part ->
                val length = part.jsonObject.getValue("text").str().length
                (offset until offset + length).takeIf { part.jsonObject.getValue("interactive").jsonPrimitive.boolean }.also { offset += length }
            }
            mismatches.check(text, expected, emphasis.effectWords(text))
        }
        mismatches.assertNone()
    }

    @Test fun accents() = section("accents").forEach { entry ->
        val actual = wordAccents(words(entry["words"])!!)
        assertEquals(entry.getValue("threshold").number, actual.thresholdMs, 1e-3)
        assertEquals(entry["ending"].orNull()?.let { word(it.jsonObject) }, actual.ending)
    }

    @Test fun scatterMatches() = section("scatter").forEach { entry ->
        val (seed, index, count) = entry.getValue("input").jsonArray.map { it.number.toLong() }
        val value = scatter(seed, index.toInt(), count.toInt())
        val expected = entry.getValue("value").jsonArray.map { it.number.toFloat() }
        listOf(value.x, value.y, value.spin, value.delayMs.toFloat()).zip(expected).forEach { (a, e) -> assertEquals(e, a, 0.011f) }
    }

    @Test fun sweepFront() = section("strips").forEach { entry ->
        val widths = entry.getValue("widths").jsonArray.map { it.number.toFloat() }.toFloatArray()
        val sweep = LyricSweep(words(entry["words"])!!, widths, 20f)
        entry.getValue("at").jsonArray.zip(entry.getValue("reach").jsonArray).forEach { (at, reach) ->
            assertEquals(reach.number, sweep.curve(at.number.toLong()), 1e-3)
        }
    }

    @Test fun cameraSpring() = section("spring").forEach { entry ->
        val (value, velocity, target, dt) = entry.getValue("input").jsonArray.map { it.number }
        val (next, nextVelocity) = springTo(value, velocity, target, dt)
        val expected = entry.getValue("value").jsonArray.map { it.number }
        assertEquals(expected[0], next, 1e-5)
        assertEquals(expected[1], nextVelocity, 1e-5)
    }

    @Test fun tunnelUnitsMatch() {
        val mismatches = Mismatches("tunnel units")
        fun near(a: Double, b: Double, tolerance: Double) = abs(a - b) <= tolerance
        section("songs").forEach { song ->
            val actual = emphasis.tunnelUnits(song.getValue("lines").jsonArray.map(::line))
            val expected = song.getValue("units").jsonArray.map { it.jsonObject }
            mismatches.check("unit texts", expected.map { it.getValue("text").str() }, actual.map { it.text })
            expected.zip(actual).forEach { (e, a) ->
                val cue = e["cue"].orNull()?.jsonArray
                mismatches.check(a.text, listOf(e.getValue("backing").jsonPrimitive.boolean, e["partner"].orNull()?.jsonPrimitive?.int, cue?.get(0)?.str(), words(e["words"])!!.map { it.text }),
                    listOf(a.backing, a.partner, a.cue?.theme, a.words.map { it.text }))
                val place = e.getValue("place").jsonArray.map { it.number }
                val route = listOf(a.x, a.y, a.route.curveX, a.route.curveY, a.route.exitX, a.route.exitY, a.route.spin)
                mismatches.check("place of ${a.text}: $place $route", true, place.zip(route).all { (x, y) -> near(x, y, 2e-6) })
                val times = listOf(e.getValue("startMs"), e.getValue("endMs")).map { it.number } + listOfNotNull(cue?.get(1)?.number, cue?.get(2)?.number)
                val own = listOfNotNull(a.startMs, a.endMs, a.cue?.startMs, a.cue?.endMs).map { it.toDouble() }
                mismatches.check("times of ${a.text}: $times $own", true, times.size == own.size && times.zip(own).all { (x, y) -> near(x, y, 1.5) })
            }
        }
        mismatches.assertNone()
    }

    @Test fun albumPalettes() = section("palettes").forEach { entry ->
        val pixels = entry.getValue("pixels").jsonArray.map { it.jsonPrimitive.int or (0xFF shl 24) }.toIntArray()
        val expected = entry.getValue("accents").jsonArray.map { it.str() }
        assertEquals(expected, albumColors(pixels)!!.list.map { "#%06x".format(it.toArgb() and 0xFFFFFF) })
    }

    @Test fun transparentCoverHasNoPalette() = assertTrue(albumColors(IntArray(10)) == null)
}
