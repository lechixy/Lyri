package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.lechixy.lyri.R
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.delay

private const val TIMING_STEP_MS = 100L
private const val HOLD_AFTER_MS = 450L
private const val HOLD_STEP_MS = 90L

private val BubbleWidth = 268.dp
private val BubbleCorner = 24.dp
/** Where the tail is, from the bubble's left edge: clear of the rounded corner. */
private val TailStart = 42.dp
private val TailHeight = 10.dp
private val TailWidth = 22.dp
/** Room around the bubble for its shadow and for its swing as it opens. */
private val BubbleRoom = 20.dp
private val BubbleGap = 2.dp
/** How far apart the marks of the ruler are; each is one step. */
private val RulerStep = 11.dp

/** Where the bubble stands for a button at [anchor]: its corner, the middle of its tail from its left edge, and whether it is above the button. */
internal class BubblePlace(val corner: IntOffset, val tail: Int, val above: Boolean)

/**
 * Under the button if there is room for it, or else above. Its tail is [lead] from its left edge as far as the
 * [window] allows, whose sides it keeps [margin] away from.
 */
internal fun placeBubble(anchor: IntRect, window: IntSize, bubble: IntSize, lead: Int, gap: Int, margin: Int): BubblePlace {
    val left = (anchor.center.x - lead).coerceAtMost(window.width - bubble.width - margin).coerceAtLeast(margin)
    val under = anchor.bottom + gap
    val above = under + bubble.height > window.height && anchor.top - gap - bubble.height >= margin
    val top = if (above) anchor.top - gap - bubble.height else under
    return BubblePlace(IntOffset(left, top), anchor.center.x - left, above)
}

/** Places the bubble, and remembers where its tail is to be drawn. */
@Stable
private class BubblePosition(private val density: Density) : PopupPositionProvider {
    var tail by mutableFloatStateOf(0f); private set
    var above by mutableStateOf(false); private set

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = with(density) {
        val room = BubbleRoom.roundToPx()
        val place = placeBubble(anchorBounds, windowSize, IntSize(popupContentSize.width - 2 * room, popupContentSize.height - 2 * room), TailStart.roundToPx(), BubbleGap.roundToPx(), 8.dp.roundToPx())
        tail = place.tail.toFloat()
        above = place.above
        IntOffset(place.corner.x - room, place.corner.y - room)
    }
}

/** A rounded card with a tail that points at the button. The card leaves room for a tail on both sides, so it stays when the tail changes sides. */
private class BubbleShape(private val tail: Float, private val above: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val high = TailHeight.toPx()
        val half = TailWidth.toPx() / 2
        val corner = BubbleCorner.toPx()
        val top = if (above) 0f else high
        val bottom = if (above) size.height - high else size.height
        val card = Path().apply { addRoundRect(RoundRect(0f, top, size.width, bottom, CornerRadius(corner))) }
        // Beside the very last button the tail reaches into the round corner, so it goes on a little under the card's edge.
        val x = tail.coerceIn(corner / 2 + half, size.width - corner / 2 - half)
        val under = if (above) -4.dp.toPx() else 4.dp.toPx()
        val base = if (above) bottom - 1 else top + 1
        val tip = if (above) size.height else 0f
        val point = Path().apply {
            moveTo(x - half, base)
            quadraticTo(x - half * 0.35f, base, x - half * 0.14f, tip + (base - tip) * 0.16f)
            quadraticTo(x, tip, x + half * 0.14f, tip + (base - tip) * 0.16f)
            quadraticTo(x + half * 0.35f, base, x + half, base)
            lineTo(x + half, base + under)
            lineTo(x - half, base + under)
            close()
        }
        Outline.Generic(Path.combine(PathOperation.Union, card, point))
    }
}

/** Sets how much later than now the lyrics show. */
@Composable
internal fun TimingBubble(open: Boolean, offsetMs: Long, actions: LyricsActions, accent: Color, motion: Boolean, onClose: () -> Unit) =
    ControlBubble(open, accent, motion, onClose) { TimingSetting(offsetMs, actions, accent, motion) }

/**
 * Settings in a bubble that comes out of the button around which this stands. The page keeps its place under it. A tap
 * beside it closes it.
 */
@Composable
internal fun ControlBubble(open: Boolean, accent: Color, motion: Boolean, onClose: () -> Unit, content: @Composable () -> Unit) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = open
    if (!visible.currentState && !visible.targetState && visible.isIdle) return
    val density = LocalDensity.current
    val position = remember(density) { BubblePosition(density) }
    // The room for the shadow may reach out of the screen. Clipped, the system would push the bubble back, and its tail off the button.
    Popup(position, onClose, PopupProperties(focusable = true, clippingEnabled = false)) {
        AnimatedVisibility(visible, enter = fadeIn(tween(140)), exit = fadeOut(tween(170)), label = "bubble") {
            val grown = transition.animateFloat({ if (targetState == EnterExitState.Visible) spring(0.68f, 460f) else tween(200, easing = FastOutSlowInEasing) }, label = "size") {
                if (!motion || it == EnterExitState.Visible) 1f else if (it == EnterExitState.PreEnter) 0.3f else 0.5f
            }
            val dark = LocalContentColor.current.luminance() > 0.5f
            val card = if (dark) mixOklab(Night, accent, 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh
            val shape = remember(position.tail, position.above) { BubbleShape(position.tail, position.above) }
            Box(
                Modifier.graphicsLayer {
                    // Out of the tip of the tail. Its place is known only once the bubble is laid out, so it is read as this is drawn.
                    val room = BubbleRoom.toPx()
                    transformOrigin = TransformOrigin((position.tail + room) / size.width, (if (position.above) size.height - room else room) / size.height)
                    scaleX = grown.value
                    scaleY = grown.value
                }.padding(BubbleRoom).testTag("bubble").width(BubbleWidth).shadow(8.dp, shape).background(card, shape).border(1.dp, accent.copy(alpha = 0.26f), shape)
                    .padding(top = if (position.above) 0.dp else TailHeight, bottom = if (position.above) TailHeight else 0.dp),
            ) { content() }
        }
    }
}

@Composable
private fun TimingSetting(offsetMs: Long, actions: LyricsActions, accent: Color, motion: Boolean) {
    val content = LocalContentColor.current
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(stringResource(R.string.lyrics_timing), style = lyricTextStyle(14.sp, 640), color = content.copy(alpha = 0.8f), maxLines = 1)
            val turns = rememberStepMotion(motion, damping = 0.7f, stiffness = 140f)
            // There only while there is something to take back; it still turns as it goes.
            AnimatedVisibility(offsetMs != 0L, enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut(tween(260, delayMillis = 120)) + scaleOut(tween(380), 0.6f), label = "reset") {
                ControlButton(
                    R.drawable.ic_reset, stringResource(R.string.lyrics_timing_reset), { turns.step(-360f); actions.onOffsetReset() }, motion,
                    modifier = Modifier.graphicsLayer { rotationZ = turns.value },
                )
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            StepButton(R.drawable.ic_remove, stringResource(R.string.lyrics_timing_earlier), -1f, accent, motion) { actions.onOffset(-TIMING_STEP_MS) }
            Column(Modifier.width(132.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                TimingValue(offsetMs, motion)
                val hint = when {
                    offsetMs > 0 -> R.string.lyrics_timing_is_later
                    offsetMs < 0 -> R.string.lyrics_timing_is_earlier
                    else -> R.string.lyrics_timing_in_step
                }
                Text(stringResource(hint), style = lyricTextStyle(12.sp, 560), color = if (offsetMs == 0L) content.copy(alpha = 0.62f) else accent, maxLines = 1)
            }
            StepButton(R.drawable.ic_add, stringResource(R.string.lyrics_timing_later), 1f, accent, motion) { actions.onOffset(TIMING_STEP_MS) }
        }
        Spacer(Modifier.height(8.dp))
        TimingRuler(offsetMs, accent, motion)
    }
}

/** A ruler that slides under a needle as the lyrics are moved; the longest mark is where they are in step with the song. */
@Composable
private fun TimingRuler(offsetMs: Long, accent: Color, motion: Boolean) {
    val content = LocalContentColor.current
    val at = animateFloatAsState(offsetMs / TIMING_STEP_MS.toFloat(), if (motion) spring(0.62f, 320f) else snap(), label = "ruler")
    Spacer(Modifier.fillMaxWidth().height(26.dp).clipToBounds().drawBehind {
        val step = RulerStep.toPx()
        val middle = size.width / 2
        val reach = middle / step
        for (mark in ceil(at.value - reach).toInt()..floor(at.value + reach).toInt()) {
            val x = middle + (mark - at.value) * step
            // The marks fade towards the ends.
            val near = 1 - abs(x - middle) / middle
            val high = size.height * if (mark == 0) 0.8f else if (mark % 10 == 0) 0.62f else if (mark % 5 == 0) 0.46f else 0.28f
            drawLine(if (mark == 0) accent else content, Offset(x, size.height - 2.dp.toPx()), Offset(x, size.height - high), 2.dp.toPx(), StrokeCap.Round, alpha = (near * 1.6f).coerceIn(0f, 1f) * if (mark == 0) 0.9f else 0.42f)
        }
        drawLine(accent, Offset(middle, 2.dp.toPx()), Offset(middle, size.height - 2.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
    })
}

/** The number rolls up as the lyrics come later and down as they come earlier. */
@Composable
private fun TimingValue(offsetMs: Long, motion: Boolean) {
    val style = lyricTextStyle(30.sp, 720).copy(fontFeatureSettings = "tnum")
    AnimatedContent(
        offsetMs, Modifier.fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center, label = "timing value",
        transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            val spec = tween<IntOffset>(if (motion) 150 else 0, easing = FastOutSlowInEasing)
            ((slideInVertically(spec) { it * way } + fadeIn(tween(120))) togetherWith (slideOutVertically(spec) { -it * way } + fadeOut(tween(100)))).using(null)
        },
    ) { shown -> Text(stringResource(R.string.lyrics_timing_value, timingText(shown)), Modifier.fillMaxWidth(), style = style, maxLines = 1, textAlign = TextAlign.Center) }
}

/** "+0.3", "−1.2" or "0.0", in the user's language. */
internal fun timingText(offsetMs: Long): String = if (offsetMs == 0L) "%.1f".format(0.0) else "%+.1f".format(offsetMs / 1000.0)

/** Steps once when tapped and goes on while it is held; each step pushes the icon the way the lyrics go. */
@Composable
private fun StepButton(drawable: Int, label: String, direction: Float, accent: Color, motion: Boolean, onStep: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val nudge = rememberStepMotion(motion, damping = 0.45f, stiffness = 500f)
    val step by rememberUpdatedState { nudge.push(direction * 260f); onStep() }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        held = false
        delay(HOLD_AFTER_MS)
        held = true
        while (true) {
            step()
            delay(HOLD_STEP_MS)
        }
    }
    // Letting go after holding is a click too, but not one more step.
    Box(Modifier.size(52.dp).background(accent.copy(alpha = 0.18f), CircleShape), Alignment.Center) {
        ControlButton(
            drawable, label, { if (held) held = false else step() }, motion, icon = 26.dp, interactions = interactions,
            modifier = Modifier.graphicsLayer { translationX = nudge.value.dp.toPx() },
        )
    }
}
