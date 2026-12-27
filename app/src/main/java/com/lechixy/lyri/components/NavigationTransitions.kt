package com.lechixy.lyri.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut

/*
 * Kicker's page change, the same one between all pages: the new page fades in while it grows a little into place.
 */

internal fun navigationEnter(): EnterTransition =
    fadeIn(tween(240, delayMillis = 60)) + scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.98f)

internal fun navigationExit(): ExitTransition = fadeOut(tween(150, easing = FastOutSlowInEasing))

internal fun navigationPopEnter(): EnterTransition =
    fadeIn(tween(300)) + scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.98f)

internal fun navigationPopExit(): ExitTransition =
    fadeOut(tween(300)) + scaleOut(tween(300, easing = FastOutSlowInEasing), targetScale = 0.98f)

/** With the back gesture the pages move themselves, see [BackPage]; the host only keeps both until they are done. */
internal fun backEnter(): EnterTransition = EnterTransition.None
internal fun backExit(): ExitTransition = fadeOut(tween(BACK_MS), targetAlpha = 1f)
