package com.lechixy.lyri.screens.nowplaying.sung

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.lechixy.lyri.screens.nowplaying.motion.blurRadius
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A letter's blurred shape: it reaches [margin] px to the left of the letter and [above] px above its baseline. */
internal class LetterGlow(val bitmap: Bitmap, val bounds: RectF, val margin: Float, val above: Float)

/**
 * The glows behind held and exploding letters. Blurring a letter anew for each angle and size it passes through takes
 * several frames' time, so every glow is blurred once, upright, and drawn as a picture that turns and grows with its letter.
 */
internal class LetterGlows {
    private data class Key(val text: String, val sizePx: Float, val rtl: Boolean, val step: Int)

    private val cache = object : LruCache<Key, LetterGlow>(MAX_BYTES) {
        override fun sizeOf(key: Key, value: LetterGlow) = value.bitmap.byteCount
    }
    private val paint = Paint()

    /** The glow of [run], blurred by [sigma] px to the nearest step. */
    fun of(layout: SungLayout, run: Run, sigma: Float): LetterGlow {
        val step = (sigma / layout.em * STEPS_PER_EM).roundToInt().coerceAtLeast(1)
        val key = Key(layout.model.text.substring(run.start, run.end), layout.paint.textSize, run.rtl, step)
        return cache[key] ?: render(layout, run, step * layout.em / STEPS_PER_EM).also { cache.put(key, it) }
    }

    private fun render(layout: SungLayout, run: Run, sigma: Float): LetterGlow {
        val metrics = layout.paint.fontMetrics
        val margin = 3 * sigma
        val above = margin - metrics.ascent
        val width = ceil((run.width + 2 * margin) * SCALE).toInt().coerceAtLeast(1)
        val height = ceil((above + metrics.descent + margin) * SCALE).toInt().coerceAtLeast(1)
        val bitmap = createBitmap(width, height, Bitmap.Config.ALPHA_8)
        paint.set(layout.paint)
        paint.shader = null
        paint.color = OPAQUE
        // A mask filter follows the canvas's scale, so the radius stays in full-size pixels.
        paint.maskFilter = blurRadius(sigma).takeIf { it > 0 }?.let { BlurMaskFilter(it, BlurMaskFilter.Blur.NORMAL) }
        val from = layout.contextStart(run.start)
        Canvas(bitmap).apply {
            scale(SCALE, SCALE)
            drawTextRun(layout.chars, run.start, run.end - run.start, from, layout.contextEnd(run.end) - from, margin, above, run.rtl, paint)
        }
        return LetterGlow(bitmap, RectF(0f, 0f, width / SCALE, height / SCALE), margin, above)
    }

    private companion object {
        /** A blur has no fine detail, so half size is enough. */
        const val SCALE = 0.5f
        const val STEPS_PER_EM = 32
        const val MAX_BYTES = 4 shl 20
        const val OPAQUE = -0x1000000
    }
}
