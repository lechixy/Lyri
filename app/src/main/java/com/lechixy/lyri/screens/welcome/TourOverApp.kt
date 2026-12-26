package com.lechixy.lyri.screens.welcome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

private const val TOUR_MS = 460

/**
 * Shows the [tour] or the [app]. The app stays solid underneath while only the tour fades over it: were both to fade,
 * the window would shine through them.
 */
@Composable
internal fun TourOverApp(touring: Boolean, tour: @Composable () -> Unit, app: @Composable () -> Unit) {
    AnimatedContent(
        touring, Modifier.fillMaxSize(),
        transitionSpec = {
            // Larger than the window at the far end, so its edges never show.
            if (targetState) ContentTransform(
                fadeIn(tween(TOUR_MS)) + scaleIn(tween(TOUR_MS, easing = FastOutSlowInEasing), 1.06f), ExitTransition.KeepUntilTransitionsFinished, 1f, null,
            ) else ContentTransform(
                EnterTransition.None, fadeOut(tween(TOUR_MS)) + scaleOut(tween(TOUR_MS, easing = FastOutSlowInEasing), 1.06f), -1f, null,
            )
        },
        label = "welcome",
    ) { if (it) tour() else app() }
}
