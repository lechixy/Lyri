package com.lechixy.lyri.components

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithContent
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/*
 * The back gesture, the same one everywhere: the page becomes a card that gives way under the finger, with the page
 * before it waiting behind. Holding plays only the first part; letting go plays the rest from there, so even the
 * quickest swipe is seen as one movement.
 */

/** The share of the movement that belongs to the finger. */
internal const val BACK_PREVIEW = 0.35f

/** The whole movement; after a swipe that was held to the end, what is left of it takes two thirds of this. */
internal const val BACK_MS = 420

/** Leaves at the pace of a finger and comes to rest softly. */
private val BackSettle = CubicBezierEasing(0.2f, 0.6f, 0.2f, 1f)

/** How far the part under the finger is, and the part after it, each 0 to 1. */
internal fun backHeld(motion: Float) = (motion / BACK_PREVIEW).coerceIn(0f, 1f)
internal fun backReleased(motion: Float) = ((motion - BACK_PREVIEW) / (1f - BACK_PREVIEW)).coerceIn(0f, 1f)

/**
 * Hands on the gesture's progress through a spring: the system reports a quick swipe in a few large steps.
 * Returns when the gesture is completed and throws when it is cancelled, like the flow itself.
 */
internal suspend fun Flow<BackEventCompat>.follow(onStart: (BackEventCompat) -> Unit = {}, onProgress: CoroutineScope.(Float) -> Unit) = coroutineScope {
    val shown = Animatable(0f, visibilityThreshold = 0.001f)
    var chase: Job? = null
    collect { event ->
        if (chase == null) onStart(event)
        chase = launch {
            shown.animateTo(event.progress.coerceIn(0f, 1f), spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = 0.001f)) { onProgress(value) }
        }
    }
    chase?.cancel()
}

/** What the pages of one host know about the gesture. */
private class PageBack(val outer: NavigationEventDispatcherOwner?) {
    /** While a gesture moves the pages, and until they have come to rest. */
    var moving by mutableStateOf(false)
    var direction by mutableFloatStateOf(1f)
}

private val LocalPageBack = staticCompositionLocalOf<PageBack?> { null }

/**
 * Stands between the system and the NavHost in [content], which would follow the finger step by step and leave
 * nothing to play on release. Its predictive transitions are [backEnter] and [backExit], its pages are [BackPage]s.
 */
@Composable
internal fun PageBackMotion(nav: NavHostController, content: @Composable () -> Unit) {
    val outer = LocalNavigationEventDispatcherOwner.current
    val back = remember(outer) { PageBack(outer) }
    val input = remember { DirectNavigationEventInput() }
    val inner = remember {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(input) }
        }
    }
    DisposableEffect(inner) { onDispose { inner.navigationEventDispatcher.dispose() } }
    val scope = rememberCoroutineScope()
    var rest by remember { mutableStateOf<Job?>(null) }
    val entry by nav.currentBackStackEntryAsState()
    PredictiveBackHandler(entry != null && nav.previousBackStackEntry != null) { events ->
        var edge = NavigationEvent.EDGE_NONE
        fun comeToRest() {
            rest?.cancel()
            rest = scope.launch {
                delay(BACK_MS + 100L)
                back.moving = false
            }
        }
        try {
            events.follow(onStart = {
                rest?.cancel()
                edge = it.swipeEdge
                back.direction = if (edge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                back.moving = true
                input.backStarted(NavigationEvent(edge, 0f))
            }) { input.backProgressed(NavigationEvent(edge, it * BACK_PREVIEW)) }
            input.backCompleted()
            comeToRest()
        } catch (cancelled: CancellationException) {
            input.backCancelled()
            comeToRest()
            throw cancelled
        }
    }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides inner, LocalPageBack provides back, content = content)
}

/** A page of a host inside [PageBackMotion]. */
@Composable
internal fun AnimatedVisibilityScope.BackPage(content: @Composable () -> Unit) {
    val back = LocalPageBack.current ?: return content()
    // -1 to 0 for the page that comes back, 0 to 1 for the one that leaves; even, as the easing is in the drawing.
    val motion by transition.animateFloat({ if (back.moving) tween(BACK_MS, easing = LinearEasing) else snap() }, label = "back") {
        when (it) {
            EnterExitState.PreEnter -> -1f
            EnterExitState.Visible -> 0f
            EnterExitState.PostExit -> 1f
        }
    }
    val page = MaterialTheme.colorScheme.background
    val rim = MaterialTheme.colorScheme.outlineVariant
    val outer = back.outer
    val body: @Composable () -> Unit = {
        Box(
            Modifier
                .graphicsLayer { if (back.moving) backTransform(motion, back.direction) }
                // The pages have no ground of their own, and two of them would show through each other.
                .drawBehind { if (back.moving && motion > 0f) drawRect(page) }
                // Tells the card from the page behind it where both are nearly black.
                .drawWithContent {
                    drawContent()
                    val corner = backCorner(motion)
                    if (back.moving && corner > 0f) drawRoundRect(
                        rim, alpha = corner, cornerRadius = CornerRadius((CARD_CORNER * corner).toPx()), style = Stroke(2.dp.toPx()),
                    )
                },
            propagateMinConstraints = true,
        ) { content() }
    }
    // The page's own back handlers answer to the system, before this host does.
    if (outer != null) CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides outer, content = body) else body()
}

private val CARD_CORNER = 28.dp

/** The corners are round early on; 0 while the page lies flat. */
private fun backCorner(motion: Float) = (backHeld(motion) * 3f).coerceAtMost(1f)

private fun GraphicsLayerScope.backTransform(motion: Float, direction: Float) {
    if (motion > 0f) {
        val held = backHeld(motion)
        val released = backReleased(motion)
        val gone = BackSettle.transform(released)
        scaleX = 1f - 0.1f * held - 0.04f * gone
        scaleY = scaleX
        // Out of the way instead of fading over the other page, whose words would mix with its own.
        translationX = direction * size.width * (0.045f * held + 0.95f * gone)
        alpha = 1f - ((released - 0.4f) / 0.5f).coerceIn(0f, 1f)
        shape = RoundedCornerShape(CARD_CORNER * backCorner(motion))
        clip = true
    } else if (motion < 0f) {
        val here = 1f + motion
        val held = backHeld(here)
        val arrived = BackSettle.transform(backReleased(here))
        scaleX = lerp(0.94f + 0.02f * held, 1f, arrived)
        scaleY = scaleX
        alpha = lerp(0.5f + 0.2f * held, 1f, arrived)
    }
}
