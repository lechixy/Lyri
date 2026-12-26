package com.lechixy.lyri.screens.welcome

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign

/** How far a finger goes to turn a page completely. */
private val FullPull = 360.dp

/** From this share of [FullPull] on the page turns when the finger lifts, and from this speed on whatever the distance. */
private const val TURNS_AT = 0.3f
private val FlingSpeed = 400.dp

private const val SETTLE_MS = 220f

internal fun WelcomeStep.moved(by: Int) = WelcomeStep.entries[(ordinal + by).coerceIn(0, WelcomeStep.entries.lastIndex)]

/** Which page a finger that pulled by [pull] towards the next page (or, below 0, the previous one) leaves open. */
internal fun WelcomeStep.afterPull(pull: Float, speed: Float, flingSpeed: Float): WelcomeStep = when {
    // A flick back lets go of the page, however far it was pulled.
    abs(speed) >= flingSpeed -> if (pull == 0f || sign(speed) == sign(pull)) moved(sign(speed).toInt()) else this
    abs(pull) >= TURNS_AT -> moved(sign(pull).toInt())
    else -> this
}

internal class PageSwipe(val pages: Transition<WelcomeStep>, val modifier: Modifier)

/** The pages' transition to [step], which a sideways drag moves by hand. */
@Composable
internal fun rememberPageSwipe(step: WelcomeStep, onStep: (WelcomeStep) -> Unit): PageSwipe {
    val seek = remember { SeekableTransitionState(step) }
    val open by rememberUpdatedState(step)
    var pull by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(step, dragging) {
        // Also finishes a turn that a new touch interrupts.
        if (seek.currentState != step) seek.animateTo(step)
        if (dragging) snapshotFlow { pull }.collect { now ->
            val to = step.moved(sign(now).toInt())
            if (seek.targetState != step && seek.targetState != to) seek.snapTo(step)
            if (to != step) seek.seekTo(abs(now), to)
        } else if (seek.targetState != step) {
            val from = seek.fraction
            val start = withFrameMillis { it }
            do {
                val share = ((withFrameMillis { it } - start) / SETTLE_MS).coerceAtMost(1f)
                seek.seekTo(from * (1 - FastOutSlowInEasing.transform(share)))
            } while (share < 1f)
            seek.snapTo(step)
        }
    }
    val (full, fling) = with(LocalDensity.current) { FullPull.toPx() to FlingSpeed.toPx() }
    val drag = rememberDraggableState { pull = (pull - it / full).coerceIn(-1f, 1f) }
    return PageSwipe(
        rememberTransition(seek, "page"),
        Modifier.draggable(
            drag, Orientation.Horizontal,
            onDragStarted = {
                pull = 0f
                dragging = true
            },
            onDragStopped = { velocity ->
                onStep(open.afterPull(pull, -velocity, fling))
                dragging = false
            },
        ),
    )
}
