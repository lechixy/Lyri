package com.lechixy.lyri.service

/** The part of the screen the overlay may stand in, in pixels. */
data class OverlayArea(val width: Int, val height: Int, val margin: Int) {
    /** Where a card of [cardWidth] by [cardHeight] stands at a side, [down] of the free height from the top. */
    fun at(right: Boolean, down: Float, cardWidth: Int, cardHeight: Int): Pair<Int, Int> {
        val x = if (right) width - cardWidth - margin else margin
        val free = (height - cardHeight - 2 * margin).coerceAtLeast(0)
        return x.coerceAtLeast(0) to margin + (free * down.coerceIn(0f, 1f)).toInt()
    }

    /** The side nearest to a card left at [x], [y], and how far down that is. */
    fun nearest(x: Int, y: Int, cardWidth: Int, cardHeight: Int): Pair<Boolean, Float> {
        val free = height - cardHeight - 2 * margin
        return (x + cardWidth / 2 > width / 2) to if (free > 0) ((y - margin) / free.toFloat()).coerceIn(0f, 1f) else 0f
    }
}
