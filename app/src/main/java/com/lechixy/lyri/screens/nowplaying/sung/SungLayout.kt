package com.lechixy.lyri.screens.nowplaying.sung

import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.compose.ui.geometry.Rect
import com.lechixy.lyri.screens.nowplaying.LyricSweep
import com.lechixy.lyri.screens.nowplaying.SOFT_EDGE_EM
import com.lechixy.lyri.data.lyrics.LyricWord
import kotlin.math.max
import kotlin.math.min

/** Type of a run of lyrics: [sizePx] on the screen, spacing in em. [atEnd] sets it against the side its lines end at, for a second singer; [centred] in the middle. */
data class SungType(val sizePx: Float, val weight: Int, val spacing: Float, val lineHeight: Float, val atEnd: Boolean = false, val centred: Boolean = false)

/** Text of one direction on one visual line, at [left] and [baseline]. */
class Run(val start: Int, val end: Int, val left: Float, val width: Float, val baseline: Float, val line: Int, val rtl: Boolean) {
    val right get() = left + width
}

/** One part of the model, placed: its [runs] in reading order, and its [letters] with their distance into the word. */
class PlacedPart(val part: SungPart, val runs: List<Run>, val letters: List<PlacedLetter>?, val target: Int) {
    val width: Float = runs.fold(0f) { sum, run -> sum + run.width }
}

class PlacedLetter(val letter: LetterPart, val run: Run, val along: Float)

/** A [model] broken into lines [width] px wide, with everything measured that a frame needs. */
class SungLayout(val model: SungModel, val type: SungType, val width: Float, wrap: Boolean = true) {
    companion object {
        fun paint(type: SungType) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = type.sizePx
            typeface = Typeface.create(Typeface.DEFAULT, type.weight, false)
            letterSpacing = type.spacing
        }
    }

    val paint = paint(type)
    val em: Float get() = type.sizePx
    /** Width of the soft edge of the karaoke fill. */
    val sweepSoft: Float get() = SOFT_EDGE_EM * em
    val lineHeight = type.lineHeight * type.sizePx
    private val metrics = paint.fontMetrics
    val chars = model.text.toCharArray()
    private val layout: StaticLayout = StaticLayout.Builder
        .obtain(model.text, 0, model.text.length, paint, layoutWidth(wrap))
        .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
        .setAlignment(if (type.centred) Layout.Alignment.ALIGN_CENTER else if (type.atEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
        .setIncludePad(false)
        .build()
    private val shift = if (wrap || model.text.isEmpty()) 0f else layout.getLineLeft(0)
    val height = layout.lineCount * lineHeight
    /** The width the text takes, for one that does not wrap. */
    val textWidth: Float = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: 0f
    val parts: List<PlacedPart>
    /** The karaoke fill over this layer's words; null without word timing. */
    val sweep: LyricSweep?

    init {
        val words = ArrayList<LyricWord>()
        val widths = ArrayList<Float>()
        parts = model.parts.map { part ->
            val runs = runs(part.start, part.end)
            val origin = runs.firstOrNull()
            val letters = part.letters?.flatMap { letter ->
                runs(letter.start, letter.end).take(1).map { run ->
                    // Letters on a wrapped line continue after the ones before them.
                    val before = runs.takeWhile { it.line < run.line }.fold(0f) { sum, r -> sum + r.width }
                    val first = runs.firstOrNull { it.line == run.line } ?: origin!!
                    PlacedLetter(letter, run, before + if (run.rtl) first.right - run.right else run.left - first.left)
                }
            }
            val placed = PlacedPart(part, runs, letters, if (part.word != null) words.size else -1)
            if (part.word != null) {
                words += part.word
                widths += placed.width
            }
            placed
        }
        sweep = if (words.isEmpty()) null else LyricSweep(words, widths.toFloatArray(), SOFT_EDGE_EM * em)
    }

    /** The given width, or for text that must not wrap a little more than it needs. */
    private fun layoutWidth(wrap: Boolean) = max(1, if (wrap) width.toInt() else Layout.getDesiredWidth(model.text, paint).toInt() + 8)

    fun lineTop(line: Int) = line * lineHeight
    private fun baseline(line: Int) = lineTop(line) + (lineHeight - (metrics.descent - metrics.ascent)) / 2 - metrics.ascent

    /** The parts of [start] until [end] on each line and in each direction. */
    private fun runs(start: Int, end: Int): List<Run> {
        if (start >= end) return emptyList()
        val result = ArrayList<Run>(1)
        var from = start
        while (from < end) {
            val line = layout.getLineForOffset(from)
            val rtl = layout.isRtlCharAt(from)
            var to = from + 1
            val lineEnd = min(end, layout.getLineEnd(line))
            while (to < lineEnd && layout.isRtlCharAt(to) == rtl) to++
            // A line break has no glyph to draw.
            val shown = if (chars[to - 1] == '\n') to - 1 else to
            if (shown == from) {
                from = to
                continue
            }
            val width = paint.getRunAdvance(chars, from, shown, contextStart(from), contextEnd(shown), rtl, shown)
            val paragraphRtl = layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT
            val before = if (from > layout.getLineStart(line)) layout.isRtlCharAt(from - 1) else paragraphRtl
            // At a change of direction one offset has two places; this picks the one this run starts from.
            val x = (if (before != rtl && rtl != paragraphRtl) layout.getSecondaryHorizontal(from) else layout.getPrimaryHorizontal(from)) - shift
            result += Run(from, shown, if (rtl) x - width else x, width, baseline(line), line, rtl)
            from = to
        }
        return result
    }

    // Joined scripts shape a letter by its neighbours, so a run is measured and drawn with the word around it.
    fun contextStart(from: Int): Int {
        var at = from
        while (at > 0 && !chars[at - 1].isWhitespace()) at--
        return at
    }

    fun contextEnd(to: Int): Int {
        var at = to
        while (at < chars.size && !chars[at].isWhitespace()) at++
        return at
    }

    /** The box CSS gives an inline element over [start] until [end]: from its first line's start to its last line's end. */
    fun box(start: Int, end: Int): Rect {
        val inside = parts.flatMap { it.runs }.filter { it.start < end && it.end > start }
        if (inside.isEmpty()) return Rect.Zero
        val runs = runs(start, end)
        val top = runs.first().baseline + metrics.ascent
        val bottom = runs.last().baseline + metrics.descent
        if (runs.first().line == runs.last().line) return Rect(runs.minOf { it.left }, top, runs.maxOf { it.right }, bottom)
        val left = if (runs.first().rtl) runs.last().left else runs.first().left
        val right = if (runs.first().rtl) runs.first().right else runs.last().right
        return if (right > left) Rect(left, top, right, bottom) else Rect(runs.minOf { it.left }, top, runs.maxOf { it.right }, bottom)
    }

    /** The room that [start] until [end] takes on each line. */
    fun boxes(start: Int, end: Int): List<Rect> = runs(start, end).groupBy { it.line }.map { (line, runs) -> Rect(runs.minOf { it.left }, lineTop(line), runs.maxOf { it.right }, lineTop(line) + lineHeight) }

    /** The tappable word at a point, or -1. */
    fun effectAt(x: Float, y: Float): Int {
        val slack = 0.12f * em
        return model.effects.indexOfFirst { effect ->
            runs(effect.start, effect.end).any { run ->
                x >= run.left - slack && x <= run.right + slack && y >= lineTop(run.line) && y <= lineTop(run.line) + lineHeight
            }
        }
    }
}
