package com.lechixy.lyri.screens.nowplaying.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.lechixy.lyri.data.effects.LyricEffects
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/*
 * The site's symbol motions as data, measured by a browser from the site's own stylesheet (lechixynext
 * scripts/build-lyrics-effects.cjs; see LyricEffects for where they are read from). Lengths are [fraction of the box, em of the line, dp]. Colours are "s", "m" and "e"
 * for the theme's start, middle and end, or "#aarrggbb".
 */

typealias Length = List<Float>

@Serializable class GradientStop(val color: String, val at: Length? = null)

/** One CSS background or mask image. Without a [size] it fills the box. */
@Serializable
class GradientLayer(
    val type: String,
    val stops: List<GradientStop>,
    val repeating: Boolean = false,
    val angle: Float = 0f,
    /** "left" or "right" for `to top left` and `to top right`. */
    val corner: String? = null,
    val circle: Boolean = false,
    val closestSide: Boolean = false,
    val at: List<Float> = listOf(0.5f, 0.5f),
    val size: List<Length>? = null,
    val place: List<Float> = listOf(0f, 0f),
    val tileX: Boolean = false,
)

@Serializable class BoxShadow(val color: String, val blur: Float, val x: Float = 0f, val y: Float = 0f, val spread: Float = 0f)
@Serializable class BorderSide(val width: Length, val color: String, val dashed: Boolean = false)
@Serializable class NumberKey(val at: Float, val v: Float)
@Serializable class TransformOp(val op: String, val v: List<Float>)
@Serializable class TransformKey(val at: Float, val v: List<TransformOp>)

/** A CSS animation whose time is a share of the burst's: [duration] and [delay], the delay at most [delayCap] ms. */
@Serializable
class SymbolAnimation(
    val duration: Float,
    val easing: String,
    val opacity: List<NumberKey>,
    val transform: List<TransformKey>,
    val blur: List<NumberKey> = emptyList(),
    val delay: Float = 0f,
    val delayCap: Float? = null,
    val reverse: Boolean = false,
) {
    private val curve: Easing? = cssEasing(easing)

    /** Progress from 0 to 1 at [elapsedMs] of a burst of [burstMs]; the end values hold before and after (`both`). */
    fun progress(elapsedMs: Float, burstMs: Float): Float {
        val wait = (delay * burstMs).let { if (delayCap != null) minOf(it, delayCap) else it }
        val forward = ((elapsedMs - wait) / (duration * burstMs)).coerceIn(0f, 1f)
        return if (reverse) 1 - forward else forward
    }

    // A reversed animation runs its timing function backwards in each segment too, as the easing applies to directed progress.
    private fun <T> sample(keys: List<Pair<Float, T>>, progress: Float, base: T, mix: (T, T, Float) -> T): T {
        if (keys.isEmpty()) return base
        val full = ArrayList<Pair<Float, T>>(keys.size + 2)
        if (keys.first().first > 0f) full += 0f to base
        full += keys
        if (keys.last().first < 1f) full += 1f to base
        val next = full.indexOfFirst { it.first > progress }
        if (next == -1) return full.last().second
        val (from, a) = full[next - 1]
        val (to, b) = full[next]
        val curve = curve ?: return a // steps(1): hold until the next keyframe
        return mix(a, b, curve.transform((progress - from) / (to - from)))
    }

    fun opacityAt(progress: Float, base: Float): Float = sample(opacity.map { it.at to it.v }, progress, base) { a, b, t -> a + (b - a) * t }
    fun blurAt(progress: Float): Float = sample(blur.map { it.at to it.v }, progress, 0f) { a, b, t -> a + (b - a) * t }

    /** The transform matrix for a box of [width] by [height] px; [em] is the line's font size in px. */
    fun matrixAt(progress: Float, width: Float, height: Float, em: Float, direction: Int): Matrix3 =
        sample(transform.map { it.at to it.v }, progress, emptyList()) { a, b, t -> mixTransforms(a, b, t, width, height, em, direction) }
            .let { ops -> matrixOf(ops, width, height, em, direction) }
}

/** A symbol: one of the two pseudo-elements that make up a motion. */
@Serializable
class SymbolShape(
    /** Whether the theme's symbol is written in it; false for pure shapes. */
    val glyph: Boolean,
    val color: String,
    val size: Float,
    val weight: Int,
    val opacity: Float,
    val serif: Boolean = false,
    val width: Length? = null,
    val height: Length? = null,
    val borderBox: Boolean = false,
    val centred: Boolean = false,
    val radius: List<Length>? = null,
    val borders: List<BorderSide?>? = null,
    val layers: List<GradientLayer> = emptyList(),
    val shadows: List<BoxShadow> = emptyList(),
    val textShadows: List<BoxShadow> = emptyList(),
    val clip: List<List<Float>>? = null,
    val mask: GradientLayer? = null,
    val origin: List<Float> = listOf(0.5f, 0.5f),
    val shift: List<Float> = listOf(0f, 0f),
    val animation: SymbolAnimation? = null,
)

/** The element that holds both symbols, placed in the highlighted words' box. */
@Serializable
class SymbolBox(
    val x: Length,
    val y: Length,
    val width: Length,
    val height: Length,
    val scale: Float,
    val opacity: Float,
    val maxWidth: Float? = null,
    val shift: Float = 0f,
    val onTop: Boolean = false,
    val clip: Boolean = false,
    val mask: GradientLayer? = null,
    val glow: BoxShadow? = null,
    val animation: SymbolAnimation? = null,
)

@Serializable class SymbolMotion(val box: SymbolBox, val before: SymbolShape? = null, val after: SymbolShape? = null)

class MotionSheet(private val motions: Map<String, SymbolMotion>, private val letters: Map<String, LetterMotion> = emptyMap()) {
    val names: Set<String> get() = motions.keys
    val letterNames: Set<String> get() = letters.keys

    fun has(name: String?) = (name ?: DEFAULT) in motions

    /** The motion a theme names; a theme without one, or with one this version does not know, plays the default burst. */
    fun motion(name: String?): SymbolMotion = motions[name ?: DEFAULT] ?: motions.getValue(DEFAULT)

    /** The letter motion a theme names; null when its letters stay in place, or when this version does not know it. */
    fun letters(name: String?): LetterMotion? = name?.let(letters::get)

    companion object {
        private const val DEFAULT = "default"
    }
}

/** The motion sheet, read once per process off the main thread; null until it is ready. */
@Composable
fun rememberMotionSheet(): MotionSheet? {
    val context = LocalContext.current.applicationContext
    val sheet by produceState<MotionSheet?>(null) { value = withContext(Dispatchers.Default) { LyricEffects.load(context).sheet } }
    return sheet
}

/** A CSS timing function; null for `steps(1)`, which jumps. */
internal fun cssEasing(text: String): Easing? = when (text) {
    "linear" -> LinearEasing
    "ease" -> CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
    "ease-in" -> CubicBezierEasing(0.42f, 0f, 1f, 1f)
    "ease-out" -> CubicBezierEasing(0f, 0f, 0.58f, 1f)
    "ease-in-out" -> CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
    else -> if (text.startsWith("steps")) null else {
        val (a, b, c, d) = text.removePrefix("cubic-bezier(").removeSuffix(")").split(",").map { it.trim().toFloat() }
        CubicBezierEasing(a, b, c, d)
    }
}

/** A 3x3 projective matrix in row order, as `android.graphics.Matrix` keeps it. */
class Matrix3(val values: FloatArray) {
    operator fun times(other: Matrix3) = Matrix3(FloatArray(9) { i ->
        val row = i / 3 * 3
        val column = i % 3
        values[row] * other.values[column] + values[row + 1] * other.values[column + 3] + values[row + 2] * other.values[column + 6]
    })

    companion object {
        fun identity() = Matrix3(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f))
        fun translate(x: Float, y: Float) = Matrix3(floatArrayOf(1f, 0f, x, 0f, 1f, y, 0f, 0f, 1f))
        fun scale(x: Float, y: Float) = Matrix3(floatArrayOf(x, 0f, 0f, 0f, y, 0f, 0f, 0f, 1f))
        fun rotate(degrees: Float): Matrix3 {
            val c = cos(degrees * PI / 180).toFloat()
            val s = sin(degrees * PI / 180).toFloat()
            return Matrix3(floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f))
        }
        fun skew(x: Float, y: Float) = Matrix3(floatArrayOf(1f, tan(x * PI / 180).toFloat(), 0f, tan(y * PI / 180).toFloat(), 1f, 0f, 0f, 0f, 1f))
        /** Rotation about the vertical or horizontal axis seen from [perspective] px, flattened onto the screen. */
        fun turn(xDegrees: Float, yDegrees: Float, perspective: Float): Matrix3 {
            val cx = cos(xDegrees * PI / 180).toFloat()
            val sx = sin(xDegrees * PI / 180).toFloat()
            val cy = cos(yDegrees * PI / 180).toFloat()
            val sy = sin(yDegrees * PI / 180).toFloat()
            val depth = if (perspective > 0) 1 / perspective else 0f
            return Matrix3(floatArrayOf(cy, 0f, 0f, 0f, cx, 0f, sy * depth, -sx * depth, 1f))
        }
    }
}

private fun matrixOf(ops: List<TransformOp>, width: Float, height: Float, em: Float, direction: Int): Matrix3 {
    var result = Matrix3.identity()
    var perspective = 0f
    for ((op, v) in ops.map { it.op to it.v }) {
        result *= when (op) {
            "translate" -> Matrix3.translate(
                (v[0] + v[2] * direction) * width + (v[1] + v[3] * direction) * em,
                (v[4] + v[6] * direction) * height + (v[5] + v[7] * direction) * em,
            )
            "scale" -> Matrix3.scale(v[0], v[1])
            "rotate" -> Matrix3.rotate(v[0])
            "skewX" -> Matrix3.skew(v[0], 0f)
            "skewY" -> Matrix3.skew(0f, v[0])
            "rotateX" -> Matrix3.turn(v[0], 0f, perspective)
            "rotateY" -> Matrix3.turn(0f, v[0], perspective)
            "matrix" -> Matrix3(floatArrayOf(v[0], v[2], v[4], v[1], v[3], v[5], 0f, 0f, 1f))
            "perspective" -> { perspective = v[0] * em; Matrix3.identity() }
            else -> error("Unknown transform $op")
        }
    }
    return result
}

private fun neutral(op: TransformOp) = TransformOp(op.op, if (op.op == "scale") listOf(1f, 1f) else if (op.op == "perspective") op.v else op.v.map { 0f })

/** CSS transform interpolation: function by function while the lists agree, and as decomposed matrices from there on. */
private fun mixTransforms(a: List<TransformOp>, b: List<TransformOp>, t: Float, width: Float, height: Float, em: Float, direction: Int): List<TransformOp> {
    val shared = a.zip(b).takeWhile { (x, y) -> x.op == y.op }.size
    fun mix(x: TransformOp, y: TransformOp) = TransformOp(x.op, x.v.zip(y.v) { p, q -> p + (q - p) * t })
    val result = ArrayList<TransformOp>()
    for (i in 0 until shared) result += mix(a[i], b[i])
    if (shared == a.size || shared == b.size) {
        // The shorter list is padded with neutral functions.
        for (i in shared until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i) ?: neutral(b[i])
            result += mix(x, b.getOrNull(i) ?: neutral(a[i]))
        }
        return result
    }
    val from = Decomposed.of(matrixOf(a.drop(shared), width, height, em, direction))
    val to = Decomposed.of(matrixOf(b.drop(shared), width, height, em, direction))
    return result + from.mix(to, t)
}

/** A 2D matrix as translate, rotate, skew and scale. */
private class Decomposed(val x: Float, val y: Float, val angle: Float, val skew: Float, val scaleX: Float, val scaleY: Float) {
    fun mix(to: Decomposed, t: Float): List<TransformOp> {
        fun lerp(a: Float, b: Float) = a + (b - a) * t
        val rotation = lerp(angle, to.angle) * PI / 180
        val c = cos(rotation).toFloat()
        val s = sin(rotation).toFloat()
        val k = lerp(skew, to.skew)
        val sx = lerp(scaleX, to.scaleX)
        val sy = lerp(scaleY, to.scaleY)
        return listOf(TransformOp("matrix", listOf(c * sx, s * sx, (c * k - s) * sy, (s * k + c) * sy, lerp(x, to.x), lerp(y, to.y))))
    }

    companion object {
        fun of(matrix: Matrix3): Decomposed {
            val m = matrix.values
            val scaleX = hypot(m[0], m[3])
            val angle = atan2(m[3], m[0])
            val c = cos(angle)
            val s = sin(angle)
            val shear = c * m[1] + s * m[4]
            val scaleY = -s * m[1] + c * m[4]
            return Decomposed(m[2], m[5], (angle * 180 / PI).toFloat(), if (scaleY != 0f) shear / scaleY else 0f, scaleX, scaleY)
        }
    }
}

/** [symbol] as drawable text, forced to text presentation (U+FE0E) unless it chose one; null when empty. */
fun symbolGlyph(symbol: String): String? = when {
    symbol.isEmpty() -> null
    symbol.endsWith('\uFE0E') || symbol.endsWith('\uFE0F') -> symbol
    else -> symbol + '\uFE0E'
}
