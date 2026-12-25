package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.graphics.Color
import com.lechixy.lyri.data.emphasis.ThemeStyle
import kotlin.math.cbrt
import kotlin.math.pow

/*
 * Theme colours of highlighted words, as the site mixes them in CSS (`color-mix(in oklab, …)`).
 * Kept free of drawing so the numbers are unit tested.
 */

private fun toLinear(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
private fun toGamma(c: Float) = (if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f).coerceIn(0f, 1f)

private fun oklab(color: Color): FloatArray {
    val r = toLinear(color.red)
    val g = toLinear(color.green)
    val b = toLinear(color.blue)
    val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
    val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
    val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
    return floatArrayOf(
        0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
        1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
        0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s,
    )
}

private fun fromOklab(lab: FloatArray, alpha: Float): Color {
    val l = (lab[0] + 0.3963377774f * lab[1] + 0.2158037573f * lab[2]).pow(3)
    val m = (lab[0] - 0.1055613458f * lab[1] - 0.0638541728f * lab[2]).pow(3)
    val s = (lab[0] - 0.0894841775f * lab[1] - 1.2914855480f * lab[2]).pow(3)
    return Color(
        toGamma(4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s),
        toGamma(-1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s),
        toGamma(-0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s),
        alpha.coerceIn(0f, 1f),
    )
}

/** `color-mix(in oklab, a, b t)`: [t] = 0 gives [a], 1 gives [b]. */
fun mixOklab(a: Color, b: Color, t: Float): Color {
    val x = oklab(a)
    val y = oklab(b)
    return fromOklab(FloatArray(3) { x[it] + (y[it] - x[it]) * t }, a.alpha + (b.alpha - a.alpha) * t)
}

/** `color-mix(in srgb, a, b t)`: mixes the gamma-encoded channels. */
fun mixSrgb(a: Color, b: Color, t: Float): Color = Color(
    a.red + (b.red - a.red) * t,
    a.green + (b.green - a.green) * t,
    a.blue + (b.blue - a.blue) * t,
    a.alpha + (b.alpha - a.alpha) * t,
)

/** The three stops of a theme's gradient. */
data class EmphasisPalette(val start: Color, val middle: Color, val end: Color)

private val hexDigits = Regex("[0-9a-fA-F]+")

/** A CSS hex colour (#rgb, #rgba, #rrggbb or #rrggbbaa), or null for anything else. */
internal fun cssColor(value: String): Color? {
    val digits = value.removePrefix("#")
    if (!value.startsWith("#") || !hexDigits.matches(digits)) return null
    val long = when (digits.length) {
        3, 4 -> digits.map { "$it$it" }.joinToString("")
        6, 8 -> digits
        else -> return null
    }
    val rgb = long.substring(0, 6).toLong(16)
    val alpha = if (long.length == 8) long.substring(6).toLong(16) else 0xFF
    return Color((alpha shl 24) or rgb)
}

/** A theme's colours; without a middle colour, the sRGB mix of start and end (`--meaning-midpoint`). Null for bad data. */
fun ThemeStyle.palette(): EmphasisPalette? {
    val start = colors.firstOrNull()?.let(::cssColor) ?: return null
    val end = colors.lastOrNull()?.let(::cssColor) ?: return null
    val middle = if (middle != null) cssColor(middle) ?: return null else mixSrgb(start, end, 0.5f)
    return EmphasisPalette(start, middle, end)
}

/** Default sung and unsung colours of the active line, the site's white and #a9adbd. */
val SungWhite = Color.White
val UnsungGrey = Color(0xFFA9ADBD)

/** Sung colours of a highlight at [level]: from [sung] (level 0) to the theme's colours (level 1). */
fun litPalette(palette: EmphasisPalette, level: Float, sung: Color = SungWhite) = EmphasisPalette(
    mixOklab(sung, palette.start, level),
    mixOklab(sung, palette.middle, level),
    mixOklab(sung, palette.end, level),
)

/** Not yet sung letters of a highlight: [unsung] tinted 26% toward the theme's end colour at full level. */
fun unsungEmphasis(palette: EmphasisPalette, level: Float, unsung: Color = UnsungGrey): Color = mixOklab(unsung, palette.end, 0.26f * level)

private val Onset: Easing = CubicBezierEasing(0.2f, 0.7f, 0.26f, 1f)
private val Release: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f) // CSS ease-out
/** Longer than the site's 150 ms, so a word lets go of its colours softly. */
private const val RELEASE_MS = 450f

/**
 * The emphasis level of each cue of a line, as the site's CSS transitions: the active cue rises to 1 over
 * min(185, remaining·0.48) ms, every other cue falls to 0 over [RELEASE_MS], each from wherever it was.
 */
class EmphasisLevels(count: Int) {
    private val from = FloatArray(count)
    private val to = FloatArray(count)
    private val startMs = LongArray(count)
    private val durationMs = FloatArray(count)
    private val values = FloatArray(count)

    operator fun get(index: Int): Float = values[index]

    fun update(active: Int?, remainingMs: Long, nowMs: Long) {
        for (i in values.indices) {
            val target = if (i == active) 1f else 0f
            if (target != to[i]) {
                from[i] = values[i]
                to[i] = target
                startMs[i] = nowMs
                durationMs[i] = if (target == 1f) minOf(185f, remainingMs * 0.48f) else RELEASE_MS
            }
            val fraction = if (durationMs[i] <= 0f) 1f else ((nowMs - startMs[i]) / durationMs[i]).coerceIn(0f, 1f)
            val eased = (if (to[i] == 1f) Onset else Release).transform(fraction)
            values[i] = from[i] + (to[i] - from[i]) * eased
        }
    }
}

/** Levels of a line's cues, driven by the playback position: only the site's active cue rises. */
class CueLevels(private val cues: List<com.lechixy.lyri.data.emphasis.Cue>, private val rowEndMs: Long, private val nextStartMs: Long?) {
    private val levels = EmphasisLevels(cues.size)

    operator fun get(index: Int): Float = levels[index]

    /** While [suspended] (a tapped word is replaying) no highlight is lit. */
    fun advance(positionMs: Long, nowMs: Long, suspended: Boolean = false) {
        val cue = if (suspended) null else com.lechixy.lyri.data.emphasis.activeCue(cues, positionMs, rowEndMs, nextStartMs)
        val index = cue?.let { active -> cues.indexOfFirst { it === active } }
        val remaining = cue?.let { minOf(it.endMs, rowEndMs, nextStartMs ?: Long.MAX_VALUE) - positionMs } ?: 0L
        levels.update(index, remaining, nowMs)
    }
}

fun oklabLightness(color: Color): Float = oklab(color)[0]

private const val DARK_TEXT_MAX_LIGHTNESS = 0.6f

private fun Color.darkenedTo(maxLightness: Float): Color {
    val lab = oklab(this)
    if (lab[0] <= maxLightness) return this
    lab[0] = maxLightness
    return fromOklab(lab, alpha)
}

/**
 * The site only draws on dark backdrops; with dark [text] (a light backdrop) its pastel theme colours would vanish,
 * so they keep their hue but are darkened to oklab lightness 0.6.
 */
fun EmphasisPalette.readableOn(text: Color): EmphasisPalette =
    if (oklabLightness(text) >= 0.5f) this
    else EmphasisPalette(start.darkenedTo(DARK_TEXT_MAX_LIGHTNESS), middle.darkenedTo(DARK_TEXT_MAX_LIGHTNESS), end.darkenedTo(DARK_TEXT_MAX_LIGHTNESS))
