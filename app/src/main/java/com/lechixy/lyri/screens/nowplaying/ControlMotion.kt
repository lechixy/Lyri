package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.floor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A movement that goes one step further each time, also when the last step is still on its way. */
@Stable
internal class StepMotion(private val scope: CoroutineScope, private val motion: Boolean, private val damping: Float, private val stiffness: Float) {
    private val at = Animatable(0f)
    private var goal = 0f
    val value get() = at.value

    fun step(by: Float) {
        goal += by
        scope.launch { if (motion) at.animateTo(goal, spring(damping, stiffness, 0.001f)) else at.snapTo(goal) }
    }

    /** Pushes away with [speed], to swing back to where it stands. */
    fun push(speed: Float) {
        if (motion) scope.launch { at.animateTo(goal, spring(damping, stiffness, 0.001f), speed) }
    }
}

@Composable
internal fun rememberStepMotion(motion: Boolean, damping: Float = 0.8f, stiffness: Float = 380f): StepMotion {
    val scope = rememberCoroutineScope()
    return remember(motion) { StepMotion(scope, motion, damping, stiffness) }
}

/** Where the two copies of an icon stand, in places, after it was sent on [steps] times (negative: back). */
internal fun iconPlaces(steps: Float): Pair<Float, Float> {
    val part = steps - floor(steps)
    return part to part - 1
}

/** Gives way under the finger and springs back. */
@Composable
internal fun Modifier.yieldsTo(interactions: InteractionSource, motion: Boolean): Modifier {
    val pressed by interactions.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed && motion) 0.84f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
