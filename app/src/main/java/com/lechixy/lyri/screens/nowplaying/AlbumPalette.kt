package com.lechixy.lyri.screens.nowplaying

import androidx.compose.ui.graphics.Color
import java.util.TreeMap
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The site's album colours: the extract-colors package with the options of `pages/index.tsx`, then `utils/albumPalette.ts`.
 */

/** The three accents a cover gives the lyrics and the stars (`--home-primary`, `--home-secondary`, `--home-tertiary`). */
data class AlbumColors(val primary: Color, val secondary: Color, val tertiary: Color) {
    val list: List<Color> get() = listOf(primary, secondary, tertiary)
}

/** The site's fallbacks where no cover is known. */
val DefaultAlbumColors = AlbumColors(Color(0xFFAECFFF), Color(0xFFC9B6FF), Color(0xFFFFC6E2))

const val ALBUM_PIXELS = 40_000
private const val MERGE_DISTANCE = 0.055
private const val HUE_DISTANCE = 1.0 / 12
private const val SATURATION_DISTANCE = 0.2
private const val LIGHTNESS_DISTANCE = 0.2

private class Swatch(val red: Int, val green: Int, val blue: Int, var count: Int) {
    val lightness: Double
    val saturation: Double
    val hue: Double
    val intensity: Double

    init {
        val r = red / 255.0
        val g = green / 255.0
        val b = blue / 255.0
        val high = maxOf(r, g, b)
        val low = minOf(r, g, b)
        val spread = high - low
        lightness = (high + low) / 2
        if (spread == 0.0) {
            hue = 0.0
            saturation = 0.0
            intensity = 0.0
        } else {
            saturation = if (lightness > 0.5) spread / (2 - high - low) else spread / (high + low)
            intensity = saturation * ((0.5 - abs(0.5 - lightness)) * 2)
            hue = when (high) {
                r -> ((g - b) / spread + if (g < b) 6 else 0) / 6
                g -> ((b - r) / spread + 2) / 6
                else -> ((r - g) / spread + 4) / 6
            }
        }
    }

    fun distance(other: Swatch) = (abs(other.red - red) + abs(other.green - green) + abs(other.blue - blue)) / (3 * 255.0)

    fun samePalette(other: Swatch): Boolean {
        val direct = abs(hue - other.hue)
        val wrapped = abs((hue + 0.5) % 1 - (other.hue + 0.5) % 1)
        return min(direct, wrapped) < HUE_DISTANCE && abs(saturation - other.saturation) < SATURATION_DISTANCE &&
            abs(lightness - other.lightness) < LIGHTNESS_DISTANCE
    }
}

/** extract-colors: near pixels merged into swatches, then swatches of one hue, saturation and lightness averaged. */
private fun swatches(pixels: IntArray): List<Swatch> {
    val groups = TreeMap<Int, TreeMap<Int, Int>>()
    for (argb in pixels) {
        if ((argb ushr 24) <= 200) continue
        val rgb = argb and 0xFFFFFF
        val key = ((rgb shr 20) and 0xF shl 8) or ((rgb shr 12) and 0xF shl 4) or ((rgb shr 4) and 0xF)
        groups.getOrPut(key) { TreeMap() }.merge(rgb, 1, Int::plus)
    }
    val waiting = groups.values.map { leaf ->
        val main = leaf.entries.reduce { a, b -> if (a.value >= b.value) a else b }.key
        Swatch(main shr 16, (main shr 8) and 0xFF, main and 0xFF, leaf.values.sum())
    }.sortedByDescending { it.count }.toMutableList()
    val merged = ArrayList<Swatch>()
    while (waiting.isNotEmpty()) {
        val current = waiting.removeAt(0)
        waiting.removeAll { near -> (current.distance(near) < MERGE_DISTANCE).also { if (it) current.count += near.count } }
        merged += current
    }
    val palettes = ArrayList<ArrayList<Swatch>>()
    for (swatch in merged) {
        val same = palettes.firstOrNull { group -> group.all { it.samePalette(swatch) } }
        if (same != null) same += swatch else palettes += arrayListOf(swatch)
    }
    val total = pixels.size.toDouble()
    return palettes.map { group ->
        fun mean(channel: (Swatch) -> Int) = Math.round(group.sumOf(channel).toDouble() / group.size).toInt()
        Swatch(mean { it.red }, mean { it.green }, mean { it.blue }, group.sumOf { it.count })
    }.sortedByDescending { (it.intensity + 0.1) * (0.9 - it.count / total) }
}

private class Lab(val lightness: Double, val a: Double, val b: Double)

private fun lab(swatch: Swatch): Lab {
    fun linear(channel: Int): Double {
        val srgb = channel / 255.0
        return if (srgb <= 0.04045) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
    }
    val r = linear(swatch.red)
    val g = linear(swatch.green)
    val b = linear(swatch.blue)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return Lab(
        0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s,
    )
}

private fun linearRgb(lightness: Double, a: Double, b: Double): DoubleArray {
    val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val s = (lightness - 0.0894841775 * a - 1.291485548 * b).pow(3)
    return doubleArrayOf(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
    )
}

/** The colour at a readable lightness, as colourful as sRGB can show it up to [chromaGain]. */
private fun accent(color: Lab, minLightness: Double, chromaGain: Double): Color {
    val lightness = min(0.93, max(minLightness, color.lightness))
    var low = 0.0
    var high = chromaGain
    repeat(10) {
        val scale = (low + high) / 2
        if (linearRgb(lightness, color.a * scale, color.b * scale).all { it in 0.0..1.0 }) low = scale else high = scale
    }
    val (r, g, b) = linearRgb(lightness, color.a * low, color.b * low).map { channel ->
        val srgb = if (channel <= 0.0031308) channel * 12.92 else 1.055 * channel.pow(1 / 2.4) - 0.055
        (255 * srgb).roundToInt().coerceIn(0, 255)
    }
    return Color(r, g, b)
}

/** The album colours of a cover's ARGB [pixels] (about [ALBUM_PIXELS] of them); null when it has no opaque pixel. */
fun albumColors(pixels: IntArray): AlbumColors? {
    class Scored(val swatch: Swatch, val lab: Lab, val area: Double) {
        val chroma = hypot(lab.a, lab.b)
        val score = min(chroma / 0.2, 1.0) * 0.48 + max(0.0, 1 - abs(lab.lightness - 0.8) * 1.8) * 0.39 + sqrt(area) * 0.13
    }
    val all = swatches(pixels).map { Scored(it, lab(it), it.count / pixels.size.toDouble()) }
    if (all.isEmpty()) return null
    val usable = all.filter { it.area >= 0.008 }.ifEmpty { all }
    val ranked = usable.filter { it.chroma >= 0.035 }.ifEmpty { usable }.sortedByDescending { it.score }
    val selected = arrayListOf(ranked.first())
    for (candidate in ranked.drop(1)) {
        if (selected.size == 3) break
        if (selected.all { hypot(candidate.lab.a - it.lab.a, candidate.lab.b - it.lab.b) >= 0.058 }) selected += candidate
    }
    val primary = selected[0].lab
    val secondary = selected.getOrNull(1)?.lab ?: primary
    val tertiary = selected.getOrNull(2)?.lab ?: secondary
    return AlbumColors(accent(primary, 0.82, 1.15), accent(secondary, 0.88, 1.0), accent(tertiary, 0.92, 0.86))
}
