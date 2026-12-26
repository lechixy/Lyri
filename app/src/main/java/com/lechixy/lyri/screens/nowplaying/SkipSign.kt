package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The sign of the skip buttons, on a field of 24 by 24 and facing right; the one that goes back is its mirror image. Its bar
 * is a string: the arrow flies into it and is gone, the string swings and sounds, and the next arrow comes from behind.
 */

private const val ARROW_LEFT = 6f
private const val ARROW_TIP = 14.5f
private const val STRING_X = 17f
private const val TOP = 6f
private const val BOTTOM = 18f
/** How far an arrow flies in one skip. */
private const val FLIGHT = 14f
/** How far the arrow is drawn back under the finger. */
private const val DRAWN_BACK = 2.6f
/** When the arrow's tip meets the string. */
private const val MEETS_MS = 60L
private const val WAVES_MS = 720
private const val WAVES = 2

/** One ring of sound: its radius on the sign's field, and how strong it is. */
internal class SoundWave(val radius: Float, val strength: Float)

/** Wave [index] at [progress] (0 to 1) of the way out from the string. */
internal fun soundWave(index: Int, progress: Float): SoundWave {
    val share = ((progress - index * 0.24f) / (1 - (WAVES - 1) * 0.24f)).coerceIn(0f, 1f)
    return SoundWave(2.5f + 8.5f * share, if (share <= 0f || share >= 1f) 0f else (share * 5).coerceAtMost(1f) * (1 - share))
}

@Stable
internal class SkipMotion(private val scope: CoroutineScope, private val motion: Boolean) {
    private val at = Animatable(0f)
    private val string = Animatable(0f)
    private val waves = Animatable(1f)
    private var goal = 0f

    /** In skips; each brings the arrow one place further. */
    val flight get() = at.value
    /** How much the arrow is drawn out by its speed. */
    val stretch get() = (abs(at.velocity) * 0.08f).coerceAtMost(0.55f)
    /** How far the string is bent, on the sign's field. */
    val bend get() = string.value
    val sound get() = waves.value

    fun skip() {
        if (!motion) return
        goal++
        scope.launch { at.animateTo(goal, spring(0.66f, 130f, 0.001f)) }
        scope.launch {
            delay(MEETS_MS)
            launch { string.animateTo(0f, spring(0.1f, 2_000f, 0.01f), (string.velocity + 118f).coerceIn(80f, 150f)) }
            waves.snapTo(0f)
            waves.animateTo(1f, tween(WAVES_MS, easing = LinearOutSlowInEasing))
        }
    }
}

@Composable
internal fun rememberSkipMotion(motion: Boolean): SkipMotion {
    val scope = rememberCoroutineScope()
    return remember(motion) { SkipMotion(scope, motion) }
}

@Composable
internal fun SkipSign(label: String, forward: Boolean, pressed: Boolean, skips: SkipMotion, accent: Color, motion: Boolean, size: Dp) {
    val color = LocalContentColor.current
    val drawn by animateFloatAsState(if (pressed && motion) 1f else 0f, spring(0.7f, 700f), label = "drawn back")
    val arrow = remember { Path() }
    val corner = with(LocalDensity.current) { (size / 24).toPx() }
    val paint = remember(corner) { Paint().apply { pathEffect = PathEffect.cornerPathEffect(corner) } }
    Canvas(Modifier.size(size).semantics { contentDescription = label; role = Role.Image }) {
        scale(if (forward) 1f else -1f, 1f) {
            val unit = this.size.width / 24
            val (going, coming) = iconPlaces(skips.flight)
            val bend = skips.bend
            // What has reached the string is gone into it.
            clipRect(left = -this.size.width, right = (STRING_X + bend.coerceAtLeast(0f) * 0.7f) * unit, top = -this.size.height, bottom = this.size.height * 2) {
                arrow(arrow, paint, going * FLIGHT - drawn * DRAWN_BACK, 1f, skips.stretch, color, unit)
                // The next one grows as it comes near.
                val near = 1 + coming
                if (near > 0.02f) arrow(arrow, paint, coming * FLIGHT - drawn * DRAWN_BACK, near, skips.stretch, lerp(accent, color, near).copy(alpha = color.alpha * near), unit)
            }
            // The string is loudest where it swings most, and takes the album's colour while it does.
            val loud = (abs(bend) / 1.4f).coerceIn(0f, 1f)
            arrow.rewind()
            arrow.moveTo(STRING_X * unit, (TOP + 1) * unit)
            arrow.quadraticTo((STRING_X + bend * 2) * unit, 12 * unit, STRING_X * unit, (BOTTOM - 1) * unit)
            drawPath(arrow, lerp(color, accent.copy(alpha = color.alpha), loud), style = Stroke(2 * unit, cap = StrokeCap.Round))
            if (skips.sound < 1f) for (index in 0 until WAVES) {
                val wave = soundWave(index, skips.sound)
                if (wave.strength <= 0f) continue
                val radius = wave.radius * unit
                drawArc(
                    accent, -42f, 84f, false, Offset(STRING_X * unit - radius, 12 * unit - radius), Size(radius * 2, radius * 2),
                    alpha = wave.strength, style = Stroke(1.5f * unit, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/** An arrow with soft corners, moved by [x] and [scale] times its size; the [stretch] makes it longer and thinner. */
private fun DrawScope.arrow(path: Path, paint: Paint, x: Float, scale: Float, stretch: Float, color: Color, unit: Float) = withTransform({
    translate(x * unit, 0f)
    scale(scale * (1 + stretch), scale * (1 - stretch * 0.45f), Offset(ARROW_TIP * unit, 12 * unit))
}) {
    path.rewind()
    path.moveTo(ARROW_LEFT * unit, TOP * unit)
    path.lineTo(ARROW_TIP * unit, 12 * unit)
    path.lineTo(ARROW_LEFT * unit, BOTTOM * unit)
    path.close()
    drawIntoCanvas { canvas -> canvas.drawPath(path, paint.also { it.color = color }) }
}
