package com.lechixy.lyri.screens.nowplaying.sung

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.withSave
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.lechixy.lyri.screens.nowplaying.EmphasisPalette
import com.lechixy.lyri.screens.nowplaying.litPalette
import com.lechixy.lyri.screens.nowplaying.mixOklab
import com.lechixy.lyri.screens.nowplaying.mixSrgb
import com.lechixy.lyri.screens.nowplaying.motion.LetterPose
import com.lechixy.lyri.screens.nowplaying.motion.SymbolPainter
import com.lechixy.lyri.screens.nowplaying.motion.blurRadius
import com.lechixy.lyri.screens.nowplaying.motion.shadowRadius
import com.lechixy.lyri.screens.nowplaying.unsungEmphasis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/** The colours lyrics are drawn in: sung, not sung yet, on lines that are not current, and the album's accent for glows. */
data class SungColors(val sung: Color, val unsung: Color, val resting: Color, val accent: Color)

/** How long a tapped word replays its effect. */
const val PREVIEW_MS = 700L

/** Its letters set off one after another, so each takes this much less than the replay and the last is back in time. */
const val PREVIEW_EXTRA_MS = -260f

/** A highlight's symbols and motion running now: [elapsedMs] into a burst of [durationMs]. */
class RunningBurst(val cue: Int, val elapsedMs: Float, val durationMs: Float)

/** A tapped word [effect], [elapsedMs] into its replay. [motion] is off when the system has removed animations. */
class RunningPreview(val effect: Int, val elapsedMs: Float, val motion: Boolean)

/** One frame of a layer of lyrics. */
class SungFrame(
    val colors: SungColors,
    /** Whether this is the current line; if not, it is drawn in [SungColors.resting], or in [base]. */
    val active: Boolean = false,
    val positionMs: Long = 0,
    /** Time since the line stopped being current at [positionMs], while its words still settle; negative when at rest. */
    val settlingMs: Float = -1f,
    val base: Color = colors.resting,
    /** Highlights always in their theme's colours, for lyrics without any timing. */
    val static: Boolean = false,
    /** How much of its theme each highlight shows; a line that is over still lets go of it. */
    val level: (Int) -> Float = { 0f },
    /** What runs now, the newest last. */
    val bursts: List<RunningBurst> = emptyList(),
    val preview: RunningPreview? = null,
    val motion: Boolean = true,
)

private val SLANT = 112 * PI / 180

/** Draws a [SungLayout] a frame at a time. One painter serves one layer; it keeps paints between frames. */
class SungPainter(private val symbols: SymbolPainter?) {
    private val paint = Paint()
    private val glowPaint = Paint()
    private var blurred = -1f
    private var blurFilter: BlurMaskFilter? = null
    private val glows = LetterGlows()
    private val pose = LetterPose()

    fun DrawScope.draw(layout: SungLayout, frame: SungFrame, palettes: List<EmphasisPalette?>) {
        paint.set(layout.paint)
        glowPaint.set(layout.paint)
        blurred = -1f
        drawIntoCanvas { canvas -> Pass(this, canvas.nativeCanvas, layout, frame, palettes).run() }
    }

    private inner class Pass(
        private val scope: DrawScope,
        private val canvas: Canvas,
        private val layout: SungLayout,
        private val frame: SungFrame,
        private val palettes: List<EmphasisPalette?>,
    ) {
        private val model = layout.model
        private val em = layout.em
        private val previewEffect = frame.preview?.effect ?: -1
        private val previewCue = model.effects.getOrNull(previewEffect)?.cue ?: -1
        private val previewShare = frame.preview?.let { it.elapsedMs / PREVIEW_MS } ?: 0f
        private val previewLevel = frame.preview?.let { if (it.motion) previewLevel(previewShare) else 1f } ?: 0f
        private val front = if (frame.active) layout.sweep?.front(frame.positionMs) ?: 0f else 0f

        fun run() {
            val bursts = if (frame.motion) frame.bursts else emptyList()
            var before = -1
            for (placed in layout.parts) {
                // The symbols of a highlight lie under its own words but over the words before it.
                val cue = placed.part.cue
                if (cue >= 0 && cue != before) bursts.forEach { if (it.cue == cue && !onTop(cue)) drawBurst(it) }
                before = cue
                drawPart(placed)
            }
            bursts.forEach { if (onTop(it.cue)) drawBurst(it) }
            val preview = frame.preview
            if (preview != null && preview.motion && previewCue >= 0) {
                val effect = model.effects[previewEffect]
                drawSymbols(previewCue, layout.box(effect.start, effect.end), preview.elapsedMs, PREVIEW_MS.toFloat())
            }
        }

        private fun drawBurst(burst: RunningBurst) = drawSymbols(burst.cue, cueBox(burst.cue), burst.elapsedMs, burst.durationMs)
        private fun cueBox(cue: Int): Rect = model.cues[cue].let { layout.box(it.start, it.end) }
        private fun onTop(cue: Int) = model.style(cue)?.let { symbols?.motion(it)?.box?.onTop } == true

        private fun drawSymbols(cue: Int, box: Rect, elapsedMs: Float, durationMs: Float) {
            val style = model.style(cue) ?: return
            val palette = palettes.getOrNull(cue) ?: return
            symbols?.run { scope.drawSymbols(style, palette, box, em, elapsedMs, durationMs) }
        }

        private fun drawPart(placed: PlacedPart) {
            val part = placed.part
            val previewed = part.effect >= 0 && part.effect == previewEffect
            val rise = part.word?.takeIf { frame.motion }?.let { word ->
                when {
                    frame.active -> wordRise(word, frame.positionMs)
                    frame.settlingMs in 0f..SETTLE_WORD_MS ->
                        wordRise(word, frame.positionMs) * (1 - SettleWord.transform(frame.settlingMs / SETTLE_WORD_MS))
                    else -> 0f
                }
            } ?: 0f
            val saved = if (rise > 0f) canvas.save().also { canvas.translate(0f, -0.07f * em * rise) } else -1
            val letters = placed.letters
            if (letters != null && lettered(part, previewed)) letters.forEach { drawLetter(placed, it, previewed) }
            else drawWhole(placed, previewed)
            if (saved >= 0) canvas.restoreToCount(saved)
        }

        /** Whether the letters of [part] look or move differently from each other now; at rest the word is drawn whole. */
        private fun lettered(part: SungPart, previewed: Boolean) =
            frame.active || previewed || frame.static || frame.settlingMs in 0f..SETTLE_LETTER_MS || burstOf(part) != null

        private fun burstOf(part: SungPart) = if (frame.motion && part.cue >= 0) frame.bursts.lastOrNull { it.cue == part.cue } else null

        private fun drawWhole(placed: PlacedPart, previewed: Boolean) {
            val part = placed.part
            val palette = palettes.getOrNull(part.cue)
            when {
                previewed && palette != null -> {
                    // Words carry the gradient each; text without timing carries it as a whole.
                    slanted(placed, previewPalette(palette), mirage(part, previewed))
                }
                part.word != null && frame.active -> fill(placed, palette)
                part.word == null && part.effect >= 0 && palette != null && (frame.active || frame.static) -> {
                    val level = if (frame.static) 1f else frame.level(part.cue)
                    slanted(placed, litPalette(palette, level, frame.colors.sung), mirage(part, false))
                }
                !frame.active && palette != null && frame.level(part.cue) > 0f ->
                    slanted(placed, litPalette(palette, frame.level(part.cue), frame.base), mirage(part, false))
                else -> {
                    paint.shader = null
                    paint.color = (if (frame.active) frame.colors.sung else frame.base).toArgb()
                    if (frame.active && part.word == null) {
                        // The current line glows in the album's colour (0.75em, 40%) where it has no word fill.
                        glowPaint.color = frame.colors.accent.copy(alpha = 0.4f).toArgb()
                        glowPaint.maskFilter = blur(shadowRadius(0.75f * em))
                        placed.runs.forEach { text(it, glowPaint) }
                    }
                    placed.runs.forEach { text(it, paint) }
                }
            }
        }

        private fun previewPalette(palette: EmphasisPalette) = litPalette(palette, previewLevel, frame.colors.accent)

        /** How far a mirage has slid its colours, as a share of the box's width. */
        private fun mirage(part: SungPart, previewed: Boolean): Float {
            if (!frame.motion || model.style(part.cue)?.motion != "mirage") return 0f
            val t = if (previewed) (if (frame.preview!!.motion) previewShare else return 0f) else burstOf(part)?.let { it.elapsedMs / it.durationMs } ?: return 0f
            return -0.12f * mirageShift(t)
        }

        /** The karaoke fill: lit up to a soft edge behind the front, unsung after it. */
        private fun fill(placed: PlacedPart, palette: EmphasisPalette?) {
            val sweep = layout.sweep ?: return
            val reach = sweep.reach(placed.target, front)
            val colours = fillColours(placed.part, palette)
            val slide = mirage(placed.part, false)
            var before = 0f
            for (run in placed.runs) {
                paint.shader = fillShader(if (run.rtl) run.right + before else run.left - before, placed.width, run.rtl, reach, colours, slide)
                text(run, paint)
                before += run.width
            }
            paint.shader = null
        }

        private fun fillColours(part: SungPart, palette: EmphasisPalette?): IntArray {
            if (palette == null) return frame.colors.sung.toArgb().let { intArrayOf(it, it, it, frame.colors.unsung.toArgb()) }
            val level = frame.level(part.cue)
            val lit = litPalette(palette, level, frame.colors.sung)
            return intArrayOf(lit.start.toArgb(), lit.middle.toArgb(), lit.end.toArgb(), unsungEmphasis(palette, level, frame.colors.unsung).toArgb())
        }

        /** [origin] is the edge the fill starts from; positions are clamped the way CSS orders its colour stops. */
        private fun fillShader(origin: Float, width: Float, rtl: Boolean, reach: Float, colours: IntArray, slide: Float): Shader? {
            val lit = reach - layout.sweepSoft
            if (reach <= 0f) {
                paint.color = colours[3]
                return null
            }
            if (lit >= width && colours[0] == colours[2] && colours[0] == colours[1]) {
                paint.color = colours[0]
                return null
            }
            paint.color = OPAQUE
            val sign = if (rtl) -1 else 1
            val start = origin + slide * width
            val end = max(0f, lit) / reach
            return LinearGradient(start, 0f, start + sign * reach, 0f, colours, floatArrayOf(0f, end * 0.5f, end, 1f), Shader.TileMode.CLAMP)
        }

        /** The 112 degree gradient over the whole part, one shader for each line it spans. */
        private fun slanted(placed: PlacedPart, colours: EmphasisPalette, slide: Float) {
            var before = 0f
            for (run in placed.runs) {
                paint.color = OPAQUE
                val left = if (run.rtl) run.left - (placed.width - before - run.width) else run.left - before
                paint.shader = slantedShader(left, run.baseline + layout.paint.fontMetrics.ascent, placed.width, colours, slide)
                text(run, paint)
                before += run.width
            }
            paint.shader = null
        }

        private fun slantedShader(left: Float, top: Float, width: Float, colours: EmphasisPalette, slide: Float): Shader {
            val metrics = layout.paint.fontMetrics
            val height = metrics.descent - metrics.ascent
            val wide = if (slide != 0f) width * 1.12f else width
            val dx = sin(SLANT).toFloat()
            val dy = -cos(SLANT).toFloat()
            val half = (abs(wide * dx) + abs(height * dy)) / 2
            val x = left + slide * width + wide / 2
            val y = top + height / 2
            return LinearGradient(
                x - dx * half, y - dy * half, x + dx * half, y + dy * half,
                intArrayOf(colours.start.toArgb(), colours.middle.toArgb(), colours.end.toArgb()), floatArrayOf(0.1f, 0.51f, 0.92f), Shader.TileMode.CLAMP,
            )
        }

        private fun drawLetter(placed: PlacedPart, letter: PlacedLetter, previewed: Boolean) {
            val part = placed.part
            val run = letter.run
            if (chars(run).isBlank()) return
            val word = part.word
            val palette = palettes.getOrNull(part.cue)
            val level = if (palette == null) 0f else if (frame.static) 1f else frame.level(part.cue)

            canvas.withSave {
                var swell = 0f
                var glow = 0f
                if (word != null && frame.motion) {
                    swell = letterSwell(word, letter.letter.index, letter.letter.count, frame.positionMs)
                    glow = letterGlow(word, frame.positionMs)
                    if (!frame.active) {
                        val since = frame.settlingMs
                        swell *= if (since in 0f..SETTLE_LETTER_MS) 1 - SettleLetter.transform(since / SETTLE_LETTER_MS) else 0f
                        glow *= if (since in 0f..SETTLE_GLOW_MS) 1 - EaseOut.transform(since / SETTLE_GLOW_MS) else 0f
                    }
                }
                val centreX = run.left + run.width / 2
                val top = layout.lineTop(run.line)
                val pivotY = top + 0.85f * layout.lineHeight
                var alpha = 1f
                // A held letter keeps its swell while its theme moves it; without that it would shrink and grow again in one frame.
                if (swell > 0f) canvas.scale(1 + swell, 1 + swell, centreX, pivotY)
                val pose = pose.takeIf { move(part, letter.letter, previewed) }
                if (pose != null) {
                    val origin = letterMotion(part)!!.origin
                    val originX = run.left + run.width * origin[0]
                    val originY = top + layout.lineHeight * origin[1]
                    canvas.translate(originX + pose.x * em, originY + pose.y * em)
                    canvas.rotate(pose.turn)
                    if (pose.skew != 0f) canvas.skew(tan(pose.skew * PI / 180).toFloat(), 0f)
                    canvas.scale(pose.scaleX, pose.scaleY)
                    canvas.translate(-originX, -originY)
                    alpha = pose.alpha
                }

                var strength = 0f
                var colour = Color.Transparent
                var sigma = 0f
                if (!previewed && word != null && (frame.active || glow > 0f || level > 0f)) {
                    strength = min(1f, glow * 2.6f + if (palette != null) level * 0.7f else 0f)
                    colour = if (palette != null) mixOklab(frame.colors.accent, palette.end, level) else mixSrgb(Color.White, frame.colors.accent, 0.6f)
                    sigma = max(4 * scope.density, 0.16f * em) + if (palette != null) level * 0.28f * em else 0f
                }
                if (pose != null && palette != null) {
                    // The word's glow gives way to the motion's and comes back as the letter does, never in one frame.
                    val rest = if (strength > 0f) pose.rest else 0f
                    strength = min(1f, palette.end.alpha * pose.glow + strength * rest) * alpha
                    colour = if (rest > 0f) mixOklab(palette.end, colour, rest) else palette.end
                    sigma = 0.35f * em + (sigma - 0.35f * em) * rest
                }
                if (strength > 0.01f) shadow(run, colour.copy(alpha = strength), sigma)

                when {
                    previewed && palette != null ->
                        letterGradient(run, previewPalette(palette))
                    word != null && frame.active -> {
                        val reach = (layout.sweep?.reach(placed.target, front) ?: 0f) - letter.along
                        paint.shader = fillShader(if (run.rtl) run.right else run.left, run.width, run.rtl, reach, fillColours(part, palette), mirage(part, false))
                    }
                    word == null && palette != null && (frame.active || frame.static) -> letterGradient(run, litPalette(palette, level, frame.colors.sung))
                    palette != null && level > 0f -> letterGradient(run, litPalette(palette, level, frame.base))
                    else -> {
                        paint.shader = null
                        paint.color = frame.base.toArgb()
                    }
                }
                if (alpha < 1f) paint.alpha = (paint.alpha * alpha).toInt()
                text(run, paint)
                paint.shader = null
            }
        }

        private fun letterMotion(part: SungPart) = model.style(part.cue)?.let { symbols?.letters(it) }

        /** Sets [pose] to where [letter] is in its theme's letter motion; false when it is in its place. */
        private fun move(part: SungPart, letter: LetterPart, previewed: Boolean): Boolean {
            val motion = letterMotion(part) ?: return false
            val flight = letter.flight(motion) ?: return false
            val preview = frame.preview
            // A tapped word's letters are done when its replay is; in a sung line they may take a little longer.
            if (previewed && preview != null) return preview.motion && flight.pose(preview.elapsedMs, PREVIEW_MS.toFloat(), PREVIEW_EXTRA_MS, pose)
            val burst = burstOf(part)?.takeIf { preview == null } ?: return false
            return flight.pose(burst.elapsedMs, burst.durationMs, motion.extra, pose)
        }

        private fun letterGradient(run: Run, colours: EmphasisPalette) {
            paint.color = OPAQUE
            paint.shader = slantedShader(run.left, run.baseline + layout.paint.fontMetrics.ascent, run.width, colours, 0f)
        }

        /** The CSS `drop-shadow` of a letter: [sigma] is the blur's standard deviation. */
        private fun shadow(run: Run, colour: Color, sigma: Float) {
            val glow = glows.of(layout, run, sigma)
            glowPaint.color = colour.toArgb()
            glowPaint.maskFilter = null
            glowPaint.isFilterBitmap = true
            canvas.drawBitmap(glow.bitmap, null, glow.bounds.apply { offsetTo(run.left - glow.margin, run.baseline - glow.above) }, glowPaint)
        }

        private fun blur(radius: Float): BlurMaskFilter? {
            val rounded = (radius * 4).toInt() / 4f
            if (rounded != blurred) {
                blurred = rounded
                blurFilter = if (rounded > 0) BlurMaskFilter(rounded, BlurMaskFilter.Blur.NORMAL) else null
            }
            return blurFilter
        }

        private fun chars(run: Run) = model.text.subSequence(run.start, run.end)

        private fun text(run: Run, paint: Paint) {
            val from = layout.contextStart(run.start)
            canvas.drawTextRun(layout.chars, run.start, run.end - run.start, from, layout.contextEnd(run.end) - from, run.left, run.baseline, run.rtl, paint)
        }
    }

    private companion object {
        const val OPAQUE = -0x1000000
    }
}
