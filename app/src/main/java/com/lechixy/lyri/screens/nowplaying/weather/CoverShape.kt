package com.lechixy.lyri.screens.nowplaying.weather

import kotlin.math.abs
import kotlin.math.sqrt

/** The outline of the cover around its middle: a square with round corners, a disc, or anything between them as one becomes the other. */
internal class CoverShape {
    var half = 1f; private set
    var corner = 0f; private set
    /** 0 for a picture, 1 for a record. */
    var round = 0f; private set

    fun set(half: Float, corner: Float, round: Float) {
        this.half = half
        this.corner = corner.coerceIn(0f, half)
        this.round = round
    }

    /** How far above and below the middle the outline is at [x]; less than 0 beside it. */
    fun reach(x: Float): Float {
        val out = abs(x) - (half - corner)
        if (out <= 0) return half
        if (out >= corner) return -1f
        return half - corner + sqrt(corner * corner - out * out)
    }
}
