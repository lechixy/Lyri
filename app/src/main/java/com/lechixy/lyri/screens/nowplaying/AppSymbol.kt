package com.lechixy.lyri.screens.nowplaying

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.createBitmap
import kotlin.math.max
import kotlin.math.sqrt

/*
 * An app's sign in one colour, to stand in a line of text: the layer the app gives for themed icons, or else what lies on
 * the background of its icon.
 */

private const val SYMBOL_PX = 144

/** The sign of the app [packageName], opaque where it is to be painted, or null if its icon has none that can be told from its background. */
internal fun PackageManager.appSymbol(packageName: String): Bitmap? = runCatching {
    val icon = getApplicationIcon(packageName) as? AdaptiveIconDrawable ?: return null
    val themed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) icon.monochrome else null
    themed?.let { it.symbol(oneColour = true) } ?: icon.foreground?.symbol(oneColour = false)
}.getOrNull()

private fun Drawable.symbol(oneColour: Boolean): Bitmap? {
    val drawn = createBitmap(SYMBOL_PX, SYMBOL_PX)
    setBounds(0, 0, SYMBOL_PX, SYMBOL_PX)
    draw(Canvas(drawn))
    val pixels = IntArray(SYMBOL_PX * SYMBOL_PX).also { drawn.getPixels(it, 0, SYMBOL_PX, 0, 0, SYMBOL_PX, SYMBOL_PX) }
    val cut = cutSymbol(pixels, SYMBOL_PX, oneColour) ?: return null
    return Bitmap.createBitmap(cut.pixels, cut.side, cut.side, Bitmap.Config.ARGB_8888)
}

internal class CutSymbol(val pixels: IntArray, val side: Int)

/**
 * Cuts the sign out of a picture [side] pixels wide and centres it in the smallest square around it. In a picture with
 * more than [oneColour] the most common colour is the sign, and what is drawn on that in another one becomes a hole.
 */
internal fun cutSymbol(pixels: IntArray, side: Int, oneColour: Boolean): CutSymbol? {
    val main = if (oneColour) 0 else pixels.filter { alphaOf(it) > 200 }.groupingBy { it and 0xE0E0E0 }.eachCount().maxByOrNull { it.value }?.key ?: return null
    val opacity = IntArray(pixels.size) { index ->
        val pixel = pixels[index]
        if (oneColour) alphaOf(pixel)
        else {
            val away = distance(pixel, main or 0x101010)
            (alphaOf(pixel) * (1 - ((away - 0.25f) / 0.25f).coerceIn(0f, 1f))).toInt()
        }
    }
    var left = side
    var top = side
    var right = -1
    var bottom = -1
    for (index in opacity.indices) if (opacity[index] > 40) {
        val x = index % side
        val y = index / side
        if (x < left) left = x
        if (x > right) right = x
        if (y < top) top = y
        if (y > bottom) bottom = y
    }
    if (right < 0) return null
    val wide = right - left + 1
    val high = bottom - top + 1
    // A picture that fills its layer is a background, not a sign.
    if (wide >= side * 0.94f && high >= side * 0.94f) return null
    val square = max(wide, high)
    val fromX = left - (square - wide) / 2
    val fromY = top - (square - high) / 2
    return CutSymbol(IntArray(square * square) { index ->
        val x = fromX + index % square
        val y = fromY + index / square
        if (x !in 0 until side || y !in 0 until side) 0 else opacity[y * side + x] shl 24 or 0xFFFFFF
    }, square)
}

private fun alphaOf(color: Int) = color ushr 24

/** How different two colours are, 0 to 1. */
private fun distance(a: Int, b: Int): Float {
    val red = ((a shr 16 and 255) - (b shr 16 and 255)) / 255f
    val green = ((a shr 8 and 255) - (b shr 8 and 255)) / 255f
    val blue = ((a and 255) - (b and 255)) / 255f
    return sqrt((red * red + green * green + blue * blue) / 3)
}
