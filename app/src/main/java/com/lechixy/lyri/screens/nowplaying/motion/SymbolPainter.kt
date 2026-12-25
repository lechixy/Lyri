package com.lechixy.lyri.screens.nowplaying.motion

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.screens.nowplaying.EmphasisPalette
import com.lechixy.lyri.screens.nowplaying.mixOklab
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Android's blur radius for a Gaussian of [sigma] px (Skia's sigma = 0.57735 radius + 0.5). */
fun blurRadius(sigma: Float): Float = max(0f, (sigma - 0.5f) / 0.57735f)

/** Android's blur radius for a CSS `text-shadow` or `box-shadow` of [blur] px, whose sigma is half of it. */
fun shadowRadius(blur: Float): Float = blurRadius(blur / 2)

/**
 * Draws the symbols of a highlight as the site's CSS does. Shaders and paths are built once for each motion, theme, text
 * size and word box, and kept for the next frames.
 */
class SymbolPainter(private val sheet: MotionSheet) {
    private data class Key(val style: ThemeStyle, val palette: EmphasisPalette, val em: Float, val width: Float, val height: Float)

    private val prepared = object : LinkedHashMap<Key, PreparedMotion>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, PreparedMotion>) = size > 12
    }

    fun motion(style: ThemeStyle): SymbolMotion = sheet.motion(style.motion)
    fun letters(style: ThemeStyle): LetterMotion? = sheet.letters(style.letters)

    /** Draws the burst that began [elapsedMs] ago and lasts [burstMs] on the words in [box]; [em] is their font size in px. */
    fun DrawScope.drawSymbols(style: ThemeStyle, palette: EmphasisPalette, box: Rect, em: Float, elapsedMs: Float, burstMs: Float) {
        val motion = prepared.getOrPut(Key(style, palette, em, box.width, box.height)) {
            PreparedMotion(motion(style), style, palette, em, density, box.width, box.height)
        }
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val saved = native.save()
            native.translate(box.left, box.top)
            motion.draw(native, elapsedMs, burstMs)
            native.restoreToCount(saved)
        }
    }
}

private class Palette(val palette: EmphasisPalette) {
    fun argb(name: String): Int = color(name).toArgb()

    private fun color(name: String): Color = when {
        name.startsWith("#") -> Color(name.drop(1).toLong(16))
        "*" in name -> name.split("*").let { (base, alpha) -> color(base).let { it.copy(alpha = it.alpha * alpha.toFloat()) } }
        "~" in name -> name.split("~").let { (base, other, share) -> mixOklab(Color(0xFF000000 or other.toLong(16)), color(base), share.toFloat()) }
        name == "s" -> palette.start
        name == "m" -> palette.middle
        else -> palette.end
    }
}

/** One motion laid out for one highlight. */
private class PreparedMotion(motion: SymbolMotion, style: ThemeStyle, palette: EmphasisPalette, private val em: Float, private val density: Float, boxWidth: Float, boxHeight: Float) {
    private val colors = Palette(palette)
    private val direction = style.direction
    private val box = motion.box
    private val available = length(box.width, boxWidth)
    private val width = min(available, (box.maxWidth ?: Float.MAX_VALUE) * em)
    private val height = length(box.height, boxHeight)
    private val left = length(box.x, boxWidth) + (available - width) / 2 + box.shift * width
    private val top = length(box.y, boxHeight)
    private val symbols = listOfNotNull(
        motion.before?.let { PreparedSymbol(it, symbolGlyph(style.symbols.getOrNull(0).orEmpty())) },
        motion.after?.let { PreparedSymbol(it, symbolGlyph(style.symbols.getOrNull(1).orEmpty())) },
    )
    private val maskPaint = box.mask?.let { mask(it, width, height) }
    private val glowPaint = box.glow?.let { glow ->
        // `filter: drop-shadow` takes the sigma itself.
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.argb(glow.color); maskFilter = blur(blurRadius(glow.blur * em)) }
    }
    private val matrix = Matrix()

    private fun length(value: Length, whole: Float) = value[0] * whole + value[1] * em + value[2] * density
    private fun blur(radius: Float) = if (radius > 0) BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL) else null

    fun draw(canvas: Canvas, elapsedMs: Float, burstMs: Float) {
        val progress = box.animation?.progress(elapsedMs, burstMs) ?: 0f
        val opacity = box.animation?.opacityAt(progress, box.opacity) ?: box.opacity
        if (opacity <= 0.002f) return
        canvas.translate(left, top)
        canvas.scale(box.scale, box.scale, width / 2, height / 2)
        box.animation?.let { apply(canvas, it.matrixAt(progress, width, height, em, direction), width / 2, height / 2) }
        val margin = if (box.clip) 0f else 0.6f * em
        val layer = if (opacity < 0.998f || maskPaint != null) {
            canvas.saveLayerAlpha(-margin, -margin - if (box.clip) 0f else height, width + margin, height + margin, (opacity * 255).toInt())
        } else canvas.save()
        if (box.clip) canvas.clipRect(0f, 0f, width, height)
        glowPaint?.let { canvas.drawRoundRect(0f, 0f, width, height, 0.0864f * em, 0.0864f * em, it) }
        symbols.forEach { it.draw(canvas, elapsedMs, burstMs) }
        maskPaint?.let { canvas.drawRect(0f, 0f, width, height, it) }
        canvas.restoreToCount(layer)
    }

    private fun apply(canvas: Canvas, transform: Matrix3, originX: Float, originY: Float) {
        matrix.setValues(transform.values)
        matrix.preTranslate(-originX, -originY)
        matrix.postTranslate(originX, originY)
        canvas.concat(matrix)
    }

    private fun mask(layer: GradientLayer, w: Float, h: Float) = Paint().apply {
        shader = shader(layer, w, h)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    /** A gradient over a box of [w] by [h], with the box's corner at the origin. */
    private fun shader(layer: GradientLayer, w: Float, h: Float): Shader {
        val centreX = layer.at[0] * w
        val centreY = layer.at[1] * h
        return when (layer.type) {
            "linear" -> {
                // `to top right` runs across the diagonal between the other two corners.
                val angle = when (layer.corner) {
                    "right" -> kotlin.math.atan2(h, w)
                    "left" -> -kotlin.math.atan2(h, w)
                    else -> (layer.angle * PI / 180).toFloat()
                }
                val dx = sin(angle)
                val dy = -cos(angle)
                val line = abs(w * dx) + abs(h * dy)
                val (colours, at) = stops(layer, line)
                val from = at.first()
                val to = if (layer.repeating) at.last() else max(at.last(), from + 1e-4f)
                val startX = w / 2 - dx * line / 2
                val startY = h / 2 - dy * line / 2
                LinearGradient(
                    startX + dx * line * from, startY + dy * line * from, startX + dx * line * to, startY + dy * line * to,
                    colours, FloatArray(at.size) { (at[it] - from) / (to - from) }, if (layer.repeating) Shader.TileMode.REPEAT else Shader.TileMode.CLAMP,
                )
            }
            "radial" -> {
                val farX = max(centreX, w - centreX)
                val farY = max(centreY, h - centreY)
                var radiusX = if (layer.closestSide) min(centreX, w - centreX) else farX * SQRT2
                var radiusY = if (layer.closestSide) min(centreY, h - centreY) else farY * SQRT2
                if (layer.circle) {
                    radiusX = hypot(farX, farY)
                    radiusY = radiusX
                }
                val (colours, at) = stops(layer, radiusX)
                RadialGradient(0f, 0f, 1f, colours, at, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setScale(radiusX, radiusY); postTranslate(centreX, centreY) })
                }
            }
            else -> {
                val (colours, at) = stops(layer, 1f)
                SweepGradient(centreX, centreY, colours, at).apply {
                    setLocalMatrix(Matrix().apply { setRotate(layer.angle - 90, centreX, centreY) })
                }
            }
        }
    }

    /** Colours and positions of a gradient line of [line] px, with unplaced stops spread evenly and never going back. */
    private fun stops(layer: GradientLayer, line: Float): Pair<IntArray, FloatArray> {
        val at = arrayOfNulls<Float>(layer.stops.size)
        layer.stops.forEachIndexed { index, stop -> at[index] = stop.at?.let { length(it, line) / line } }
        if (at.first() == null) at[0] = 0f
        if (at.last() == null) at[at.lastIndex] = 1f
        var placed = 0
        for (index in 1..at.lastIndex) {
            val here = at[index] ?: continue
            for (between in placed + 1 until index) at[between] = at[placed]!! + (here - at[placed]!!) * (between - placed) / (index - placed)
            at[index] = max(here, at[placed]!!)
            placed = index
        }
        return IntArray(at.size) { colors.argb(layer.stops[it].color) } to FloatArray(at.size) { at[it]!! }
    }

    private inner class PreparedSymbol(private val shape: SymbolShape, glyph: String?) {
        private val fontSize = shape.size * em
        private val text = glyph?.takeIf { shape.glyph }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = fontSize
            typeface = Typeface.create(if (shape.serif) Typeface.SERIF else Typeface.DEFAULT, shape.weight, false)
            ink(colors.argb(shape.color))
        }
        private val shadowPaints = shape.textShadows.map { shadow ->
            Paint(textPaint).apply { ink(colors.argb(shadow.color)); maskFilter = blur(shadowRadius(shadow.blur * em)) }
        }

        /** Also colours glyphs that the phone's font only has as an emoji with colours of its own, as `font-variant-emoji: text` does. */
        private fun Paint.ink(argb: Int) {
            color = argb
            colorFilter = PorterDuffColorFilter(argb or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN)
        }
        private val textWidth = text?.let(textPaint::measureText) ?: 0f
        private val sides = shape.borders?.map { it?.let { side -> length(side.width, 0f) } ?: 0f } ?: listOf(0f, 0f, 0f, 0f)
        private val outside = if (shape.borderBox) 0f else 1f
        private val w = (shape.width?.let { length(it, this@PreparedMotion.width) } ?: textWidth) + outside * (sides[1] + sides[3])
        private val h = (shape.height?.let { length(it, this@PreparedMotion.height) } ?: if (text != null) fontSize else 0f) + outside * (sides[0] + sides[2])
        private val radii = FloatArray(8) { corner -> shape.radius?.get(corner / 2)?.let { length(it, if (corner % 2 == 0) w else h) } ?: 0f }
        private val outline = Path().apply { addRoundRect(RectF(0f, 0f, w, h), radii, Path.Direction.CW) }
        private val fills = shape.layers.asReversed().flatMap(::fill)
        private val borders = shape.borders?.let(::borderPaths).orEmpty()
        private val shadows = shape.shadows.map { shadow ->
            val spread = shadow.spread * em
            val path = Path()
            if (w + 2 * spread > 0 && h + 2 * spread > 0) {
                val grown = FloatArray(8) { if (radii[it] > 0) max(0f, radii[it] + spread) else 0f }
                path.addRoundRect(RectF(-spread, -spread, w + spread, h + spread), grown, Path.Direction.CW)
                path.offset(shadow.x * em, shadow.y * em)
            }
            path to Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.argb(shadow.color); maskFilter = blur(shadowRadius(shadow.blur * em)) }
        }
        private val clip = shape.clip?.let { points ->
            Path().apply {
                points.forEachIndexed { index, (x, y) -> if (index == 0) moveTo(x * w, y * h) else lineTo(x * w, y * h) }
                close()
            }
        }
        private val mask = shape.mask?.let { mask(it, w, h) }
        /** How far the blurs reach outside the box. */
        private val margin = max(shape.shadows.maxOfOrNull { (it.blur + it.spread + max(abs(it.x), abs(it.y))) * em } ?: 0f,
            if (text != null) (shape.textShadows.maxOfOrNull { it.blur } ?: 0f) * em * 1.5f + fontSize * 0.5f else 0f) + density

        private fun fill(layer: GradientLayer): List<Pair<RectF?, Paint>> {
            if (layer.type == "solid") return listOf(null to Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.argb(layer.stops[0].color) })
            // Backgrounds are laid out in the padding box, inside the border.
            val innerW = w - sides[1] - sides[3]
            val innerH = h - sides[0] - sides[2]
            val size = layer.size
            if (size == null) {
                val shader = shader(layer, innerW, innerH).moved(sides[3], sides[0])
                return listOf(null to Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
            }
            val tileW = length(size[0], innerW)
            val tileH = length(size[1], innerH)
            val x = sides[3] + (innerW - tileW) * layer.place[0]
            val y = sides[0] + (innerH - tileH) * layer.place[1]
            val count = if (layer.tileX) kotlin.math.ceil(innerW / tileW).toInt() else 1
            return List(count) { index ->
                val tileX = x + index * tileW
                val shader = shader(layer, tileW, tileH).moved(tileX, y)
                RectF(tileX, y, tileX + tileW, y + tileH) to Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
            }
        }

        private fun Shader.moved(x: Float, y: Float): Shader = apply {
            val local = Matrix()
            getLocalMatrix(local)
            local.postTranslate(x, y)
            setLocalMatrix(local)
        }

        /** The border as filled shapes: the ring between the outer and inner edges, cut at the corners where sides differ. */
        private fun borderPaths(borders: List<BorderSide?>): List<Pair<Path, Paint>> {
            val (t, r, b, l) = sides
            val inner = Path().apply {
                val cut = floatArrayOf(l, t, r, t, r, b, l, b)
                addRoundRect(RectF(l, t, w - r, h - b), FloatArray(8) { max(0f, radii[it] - cut[it]) }, Path.Direction.CW)
            }
            val ring = Path(outline).apply { op(inner, Path.Op.DIFFERENCE) }
            val drawn = borders.withIndex().filter { (index, side) -> side != null && sides[index] > 0 }
            fun paint(side: BorderSide) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.argb(side.color)
                if (side.dashed) {
                    style = Paint.Style.STROKE
                    val width = length(side.width, 0f)
                    strokeWidth = width * 2
                    pathEffect = DashPathEffect(floatArrayOf(width * 3, width * 3), 0f)
                }
            }
            if (drawn.map { it.value!!.color }.distinct().size == 1) {
                val side = drawn.first().value!!
                // A dashed line is stroked along the outer edge and clipped to the ring when drawn.
                return listOf((if (side.dashed) outline else ring) to paint(side)).also { if (side.dashed) dashedRing = ring }
            }
            val corners = listOf(0f to 0f, w to 0f, w to h, 0f to h)
            return drawn.map { (index, side) ->
                val (x1, y1) = corners[index]
                val (x2, y2) = corners[(index + 1) % 4]
                val wedge = Path().apply { moveTo(x1, y1); lineTo(x2, y2); lineTo(w / 2, h / 2); close() }
                Path(ring).apply { op(wedge, Path.Op.INTERSECT) } to paint(side!!)
            }.filter { (_, paint) -> paint.alpha > 0 }
        }

        private var dashedRing: Path? = null

        fun draw(canvas: Canvas, elapsedMs: Float, burstMs: Float) {
            if (w <= 0 || h <= 0) return
            val animation = shape.animation
            val progress = animation?.progress(elapsedMs, burstMs) ?: 0f
            val opacity = animation?.opacityAt(progress, shape.opacity) ?: shape.opacity
            if (opacity <= 0.002f) return
            val saved = canvas.save()
            canvas.translate(shape.shift[0] * w, shape.shift[1] * h)
            animation?.let { apply(canvas, it.matrixAt(progress, w, h, em, direction), shape.origin[0] * w, shape.origin[1] * h) }
            if (opacity < 0.998f || mask != null) canvas.saveLayerAlpha(-margin, -margin, w + margin, h + margin, (opacity * 255).toInt())
            clip?.let(canvas::clipPath)
            if (shadows.isNotEmpty()) {
                canvas.save()
                canvas.clipOutPath(outline)
                shadows.forEach { (path, paint) -> canvas.drawPath(path, paint) }
                canvas.restore()
            }
            for ((tile, paint) in fills) {
                if (tile == null) canvas.drawPath(outline, paint) else {
                    canvas.save()
                    canvas.clipPath(outline)
                    canvas.drawRect(tile, paint)
                    canvas.restore()
                }
            }
            for ((path, paint) in borders) {
                val ring = dashedRing
                if (ring == null) canvas.drawPath(path, paint) else {
                    canvas.save()
                    canvas.clipPath(ring)
                    canvas.drawPath(path, paint)
                    canvas.restore()
                }
            }
            if (text != null) drawGlyph(canvas, text, animation?.blurAt(progress) ?: 0f)
            mask?.let { canvas.drawRect(-margin, -margin, w + margin, h + margin, it) }
            canvas.restoreToCount(saved)
        }

        private fun drawGlyph(canvas: Canvas, text: String, blurDp: Float) {
            // A line box one font size high: the glyph's ascent and descent are centred in it, as with `line-height: 1`.
            val metrics = textPaint.fontMetrics
            val lineTop = if (shape.centred) (h - fontSize) / 2 else sides[0]
            val x = if (shape.centred) (w - textWidth) / 2 else sides[3]
            val y = lineTop + (fontSize - (metrics.descent - metrics.ascent)) / 2 - metrics.ascent
            shadowPaints.asReversed().forEach { canvas.drawText(text, x, y, it) }
            textPaint.maskFilter = blur(blurRadius(blurDp * density))
            canvas.drawText(text, x, y, textPaint)
        }
    }

    private companion object {
        const val SQRT2 = 1.41421356f
    }
}
