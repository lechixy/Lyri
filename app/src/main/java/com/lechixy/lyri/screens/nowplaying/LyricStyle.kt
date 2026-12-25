package com.lechixy.lyri.screens.nowplaying

/*
 * Visual rules of the lyric list, ported from the site's SpotifyLyrics.module.scss so the app and the site look alike.
 * Kept free of Compose so the numbers are unit tested.
 */

/** Opacity of a row [distance] rows away from the current one; all rows stay readable while the user scrolls. */
fun rowAlpha(distance: Int, active: Boolean, following: Boolean): Float = when {
    active -> 1f
    !following -> 0.85f
    distance <= 1 -> 0.55f
    distance == 2 -> 0.44f
    else -> 0.34f
}

/** Blur radius in dp of a row [distance] rows away; none on the current row or while the user scrolls. */
fun rowBlurDp(distance: Int, active: Boolean, following: Boolean): Float = when {
    active || !following -> 0f
    distance <= 1 -> 0.55f
    distance == 2 -> 1.15f
    else -> 1.9f
}

/** Brightness of gap dot [step] (0 to 2) while the gap is [progress] through: the dots light one after another. */
fun dotLight(progress: Float, step: Int): Float = ((progress * 3 - step) * 1.25f).coerceIn(0f, 1f)
