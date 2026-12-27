package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.lechixy.lyri.R
import com.lechixy.lyri.data.settings.CoverStyle
import com.lechixy.lyri.screens.nowplaying.weather.CoverShape
import com.lechixy.lyri.screens.nowplaying.weather.CoverSnow
import com.lechixy.lyri.screens.nowplaying.weather.CoverSplashes
import com.lechixy.lyri.screens.nowplaying.weather.CoverWeather
import com.lechixy.lyri.screens.nowplaying.weather.coverRain
import com.lechixy.lyri.screens.nowplaying.weather.realWeatherSupported
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The cover as a picture or a record. Between the two it morphs: its corners grow round and it shrinks to the label, out
 * of which the grooves come. The needle stands where the song is, and the groove under it lights up with the words.
 * Measures are shares of the cover's side.
 */

private const val EDGE = 0.488f
private const val LABEL = 0.44f
/** Between which distances from the middle the needle plays. */
private const val FIRST_GROOVE = 0.462f
private const val LAST_GROOVE = 0.252f
/** Slower than a real one, so that the picture can still be made out. */
private const val TURN_MS = 5_400.0
/** Where the arm is held, how long it is, and how far from the middle its needle rests. */
private val ArmPivot = Offset(0.93f, 0.07f)
private const val ARM = 0.5f
private const val ARM_RESTS = 0.565f
/** Under this size there is no room for an arm. */
private val ArmFrom = 96.dp

/** How far a record has turned. It takes a moment to get up to speed and to come to rest. */
internal class RecordClock {
    private var last = 0L
    private var pace = 0.0
    /** In degrees, from -180 to 180, so that a cover that becomes a picture again turns back the short way. */
    var angle = 0f; private set

    fun advance(nowMs: Long, playing: Boolean) {
        val passed = if (last == 0L) 0.0 else (nowMs - last).coerceIn(0, 64).toDouble()
        last = nowMs
        pace += ((if (playing) 1.0 else 0.0) - pace) * (1 - exp(-passed / 600))
        angle = ((angle + 180 + passed * pace * 360 / TURN_MS) % 360 - 180).toFloat()
    }
}

/** How far from the middle the needle is after [progress] of the song, 0 to 1. */
internal fun needleReach(progress: Float): Float = lerp(FIRST_GROOVE, LAST_GROOVE, progress.coerceIn(0f, 1f))

/** Where the needle is, with the arm turned so that it stands [reach] from the middle. */
internal fun needleAt(reach: Float): Offset {
    val x = 0.5f - ArmPivot.x
    val y = 0.5f - ArmPivot.y
    val far = sqrt(x * x + y * y)
    val open = acos(((far * far + ARM * ARM - reach * reach) / (2 * far * ARM)).coerceIn(-1f, 1f))
    // From the line to the middle the arm opens towards the lower right.
    val turned = atan2(y, x) - open
    return ArmPivot + Offset(cos(turned), sin(turned)) * ARM
}

/** Everything the cover shows besides its picture; what moves is read while drawing. */
internal class CoverLook(
    val style: CoverStyle, val album: AlbumColors, val playing: Boolean, val motion: Boolean, val time: () -> Long, val pulse: () -> Float, val progress: () -> Float,
    private val disc: State<Float>, private val label: State<Float>, private val arm: State<Float>, val clock: RecordClock, val weather: CoverWeather?,
) {
    /** How much of a record it is, 0 to 1. */
    fun round() = disc.value.coerceIn(0f, 1f)
    /** The picture's share of the whole. */
    fun picture() = label.value
    /** 1 with the needle on the record, 0 with the arm at rest. */
    fun arm() = arm.value
}

@Composable
internal fun rememberCoverLook(
    style: CoverStyle, album: AlbumColors, playing: Boolean, motion: Boolean, time: () -> Long, pulse: () -> Float, weather: CoverWeather? = null, progress: () -> Float,
): CoverLook {
    val move = if (motion) spring<Float>(0.78f, 130f) else snap()
    val record = style != CoverStyle.Cover
    return CoverLook(
        style, album, playing, motion, time, pulse, progress,
        animateFloatAsState(if (record) 1f else 0f, move, label = "record"),
        animateFloatAsState(if (style == CoverStyle.Vinyl) LABEL else 1f, move, label = "label"),
        animateFloatAsState(if (record && playing) 1f else 0f, if (motion) spring(0.82f, 48f) else snap(), label = "arm"),
        remember { RecordClock() }, weather.takeIf { motion },
    )
}

/** The cover in its [look]; a tap asks [onStyle] for the next one. [radius] is that of the picture's corners. */
@Composable
internal fun Cover(image: ImageBitmap?, radius: Dp, look: CoverLook, modifier: Modifier, onStyle: ((CoverStyle) -> Unit)? = null) {
    val interactions = remember { MutableInteractionSource() }
    val description = stringResource(R.string.cover_description, stringResource(look.style.label))
    val touch = if (onStyle == null) Modifier else Modifier.yieldsTo(interactions, look.motion)
        .clickable(interactions, null, onClickLabel = stringResource(R.string.cover_change)) { onStyle(CoverStyle.entries[(look.style.ordinal + 1) % CoverStyle.entries.size]) }
    Box(modifier.then(touch).semantics { contentDescription = description }) {
        // Drops lie on all of it, and snow on its edge.
        Box(if (realWeatherSupported) Modifier.fillMaxSize().coverRain(look, radius) else Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) { if (look.round() > 0) recordBody(look, radius.toPx()) }
            Box(Modifier.fillMaxSize().graphicsLayer {
                val round = look.round()
                if (round > 0 && look.motion) look.clock.advance(look.time(), look.playing)
                val share = lerp(1f, EDGE * 2, round) * look.picture()
                scaleX = share
                scaleY = share
                rotationZ = look.clock.angle * round
                shape = RoundedCornerShape(lerp(radius.toPx(), size.minDimension / 2, round))
                clip = true
            }) { Artwork(image, 0.dp, Modifier.fillMaxSize()) }
            Canvas(Modifier.fillMaxSize()) { if (look.round() > 0) recordFace(look) }
        }
        CoverSnow(look, radius, image)
        CoverSplashes(look, radius)
    }
}

/** The outline of a cover that is [side] wide, with corners of [radius] as a picture, when it is [round] to this share. */
internal fun CoverShape.outline(round: Float, side: Float, radius: Float) {
    val half = side * lerp(0.5f, EDGE, round)
    set(half, lerp(radius, half, round), round)
}

private val Vinyl = Color(0xFF0B0A0D)

/** The black of the record under its label, with its grooves; those that have been played keep some of the album's colour. */
private fun DrawScope.recordBody(look: CoverLook, radius: Float) {
    val side = size.minDimension
    // Nothing of it may look out behind a picture that covers it all.
    val seen = ((1 - look.picture()) * 8).coerceIn(0f, 1f)
    if (seen == 0f) return
    val round = look.round()
    val edge = side * lerp(0.5f, EDGE, round)
    val corner = CornerRadius(lerp(radius, edge, round))
    val black = lerp(Vinyl, look.album.primary, 0.09f)
    drawRoundRect(
        Brush.radialGradient(listOf(lerp(black, Color.White, 0.07f), black), center, edge),
        center - Offset(edge, edge), Size(edge * 2, edge * 2), corner, alpha = seen,
    )
    // Without a picture the label is a plain one.
    drawCircle(lerp(black, look.album.primary, 0.55f), edge * look.picture().coerceAtMost(1f), alpha = round * seen)
    val needle = needleReach(look.progress()) * side
    val played = FIRST_GROOVE * side - needle
    if (played > 0) drawCircle(look.album.primary, needle + played / 2, alpha = 0.13f * round * seen, style = Stroke(played))
    grooves(look.picture() / 2 + 0.018f, 0.1f * round * seen)
}

/** Rings from [from] to the edge. Some are a little brighter, as between the songs of a record. */
private fun DrawScope.grooves(from: Float, alpha: Float) {
    val side = size.minDimension
    val step = 2.6.dp.toPx() / side
    val line = Stroke(0.7.dp.toPx())
    var index = 0
    var reach = FIRST_GROOVE
    while (reach > from) {
        drawCircle(Color.White, reach * side, alpha = alpha * (if (index % 7 == 6) 1.9f else 0.55f + 0.12f * (index * 5 % 4)), style = line)
        reach -= step
        index++
    }
}

/** What lies over the picture: light that stays while the record turns, the hole, the groove being played and the arm. */
private fun DrawScope.recordFace(look: CoverLook) {
    val side = size.minDimension
    val round = look.round()
    val edge = side * EDGE
    // A picture disc has its grooves in the picture.
    val printed = ((look.picture() - LABEL) / (1 - LABEL)).coerceIn(0f, 1f)
    if (printed > 0) grooves(0.09f, 0.13f * round * printed)
    val clear = Color.White.copy(alpha = 0f)
    val shine = Color.White.copy(alpha = 0.2f)
    drawCircle(
        Brush.sweepGradient(0f to clear, 0.05f to clear, 0.115f to shine, 0.18f to clear, 0.55f to clear, 0.615f to shine, 0.68f to clear, 1f to clear, center = center),
        edge, alpha = round,
    )
    drawCircle(Color.White, edge, alpha = 0.16f * round, style = Stroke(1.dp.toPx()))
    if (printed < 1) drawCircle(Color.Black, edge * look.picture(), alpha = 0.4f * round * (1 - printed), style = Stroke(1.5.dp.toPx()))
    val word = if (look.motion) look.pulse() else 0f
    val needle = needleReach(look.progress())
    drawCircle(look.album.primary, needle * side, alpha = round * (0.4f + 0.6f * word), style = Stroke((1.2f + 1.4f * word).dp.toPx()))
    val hole = (side * 0.017f).coerceAtLeast(1.6.dp.toPx())
    drawCircle(Color.White, hole * 1.7f, alpha = 0.75f * round)
    drawCircle(Vinyl, hole, alpha = round)
    if (side >= ArmFrom.toPx()) arm(needleAt(lerp(ARM_RESTS, needle, look.arm())) * side, look.arm(), round)
}

/** The arm from its pivot to [needle], and its shadow, which is further away while it is lifted. */
private fun DrawScope.arm(needle: Offset, down: Float, alpha: Float) {
    val side = size.minDimension
    val pivot = ArmPivot * side
    val along = (needle - pivot) / (needle - pivot).getDistance()
    val thick = side * 0.014f
    val head = needle - along * side * 0.07f
    val tail = pivot - along * side * 0.055f
    val shade = Offset(-1f, 1f) * side * lerp(0.03f, 0.012f, down.coerceIn(0f, 1f))
    drawLine(Color.Black, tail + shade, needle + shade, thick * 1.6f, StrokeCap.Round, alpha = 0.32f * alpha)
    val metal = Brush.linearGradient(listOf(Color(0xFFF4F1F7), Color(0xFFA9A4B3)), tail, needle)
    drawCircle(Color(0xFF2A2730), side * 0.048f, pivot, alpha)
    drawCircle(metal, side * 0.034f, pivot, alpha)
    drawLine(metal, tail, head, thick, StrokeCap.Round, alpha = alpha)
    drawLine(Color(0xFFB9B4C2), tail, tail + along * side * 0.012f, thick * 2.2f, StrokeCap.Round, alpha = alpha)
    drawLine(Color(0xFFF4F1F7), head, needle, thick * 2.1f, StrokeCap.Round, alpha = alpha)
}
