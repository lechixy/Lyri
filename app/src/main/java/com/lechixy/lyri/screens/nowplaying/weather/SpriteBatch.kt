package com.lechixy.lyri.screens.nowplaying.weather

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader

/** A picture on a sheet, by its edges in pixels. */
internal class Sprite(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** The square of [side] pixels in [column] and [row] of a grid that starts at ([left], [top]), less the pixels where its neighbours would show through. */
internal fun sprite(column: Int, row: Int, side: Int, left: Int = 0, top: Int = 0) =
    Sprite(left + column * side + 0.5f, top + row * side + 0.5f, left + (column + 1) * side - 0.5f, top + (row + 1) * side - 0.5f)

/** Up to [capacity] pictures of one [sheet], drawn in a single call. That and arrays that are used again keep hundreds of them cheap. */
internal class SpriteBatch(sheet: Bitmap, private val capacity: Int) {
    private val corners = FloatArray(capacity * 8)
    private val places = FloatArray(capacity * 8)
    private val colors = IntArray(capacity * 4)
    private val order = ShortArray(capacity * 6)
    private val paint = Paint().apply {
        isFilterBitmap = true
        shader = BitmapShader(sheet, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    private var count = 0

    init {
        require(capacity <= Short.MAX_VALUE / 4)
        for (index in 0 until capacity) for ((step, corner) in CORNERS.withIndex()) order[index * 6 + step] = (index * 4 + corner).toShort()
    }

    fun clear() { count = 0 }

    /** [picture] around ([x], [y]), turned by the angle of this [cos] and [sin]. */
    fun add(picture: Sprite, x: Float, y: Float, halfWidth: Float, halfHeight: Float, color: Int, cos: Float = 1f, sin: Float = 0f) {
        val ax = halfWidth * cos
        val ay = halfWidth * sin
        val bx = -halfHeight * sin
        val by = halfHeight * cos
        quad(picture, x - ax - bx, y - ay - by, x + ax - bx, y + ay - by, x + ax + bx, y + ay + by, x - ax + bx, y - ay + by, color, color, color, color)
    }

    /** [picture] stretched between four corners, clockwise from the one of its own top left. */
    fun quad(
        picture: Sprite, x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float,
        color0: Int, color1: Int, color2: Int, color3: Int,
    ) {
        if (count == capacity) return
        val at = count * 8
        corners[at] = x0; corners[at + 1] = y0; corners[at + 2] = x1; corners[at + 3] = y1
        corners[at + 4] = x2; corners[at + 5] = y2; corners[at + 6] = x3; corners[at + 7] = y3
        places[at] = picture.left; places[at + 1] = picture.top; places[at + 2] = picture.right; places[at + 3] = picture.top
        places[at + 4] = picture.right; places[at + 5] = picture.bottom; places[at + 6] = picture.left; places[at + 7] = picture.bottom
        val first = count * 4
        colors[first] = color0; colors[first + 1] = color1; colors[first + 2] = color2; colors[first + 3] = color3
        count++
    }

    fun draw(canvas: Canvas) {
        if (count > 0) canvas.drawVertices(Canvas.VertexMode.TRIANGLES, count * 8, corners, 0, places, 0, colors, 0, order, 0, count * 6, paint)
    }

    private companion object {
        val CORNERS = intArrayOf(0, 1, 2, 0, 2, 3)
    }
}

/** [rgb] that is [alpha] solid. */
internal fun tint(alpha: Float, rgb: Int = 0xFFFFFF) = ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24) or rgb
