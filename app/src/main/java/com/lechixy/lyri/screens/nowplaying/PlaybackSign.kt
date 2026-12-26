package com.lechixy.lyri.screens.nowplaying

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.components.rememberPlayPausePainter
import com.lechixy.lyri.data.playback.NowPlaying
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Players report a pause for a moment while they seek or load; only what lasts longer is a pause. */
private const val SETTLES_MS = 120L
private const val HOLD_MS = 640L

/** Tells the pauses and starts of one song from those between two songs. */
internal class PlaybackChanges {
    private var song: Any? = null
    private var playing = false
    private var sinceMs = 0L

    /** Whether the music was just paused or started again, by the user as far as one can tell. */
    fun changed(song: Any, playing: Boolean, nowMs: Long): Boolean {
        val next = song != this.song
        if (next) sinceMs = nowMs
        val changed = !next && playing != this.playing
        this.song = song
        this.playing = playing
        // A song that starts playing just after it came is one that had to load.
        return changed && !(playing && nowMs - sinceMs < LOADS_MS)
    }

    private companion object { const val LOADS_MS = 1_500L }
}

/** How wide the light of the sign is, with the rings at their widest. */
private val SignSize = 300.dp
private val GlyphSize = 108.dp
private const val RINGS = 3
private const val RINGS_MS = 900
/** How much later each ring sets out than the one before, as a share of the whole. */
private const val RING_LAG = 0.16f
/** The narrowest and the widest ring, as shares of half the sign. */
private const val RING_NEAR = 0.4f
private const val RING_FAR = 0.97f

/** A ring of the sign: its radius as a share of half the sign, and how strong it is. */
internal class SignRing(val reach: Float, val strength: Float)

/**
 * Ring [index] at [progress] (0 to 1) of the way. When the music goes on the rings run outwards like sound that sets out;
 * when it pauses they close in on the sign and come to rest there.
 */
internal fun signRing(index: Int, progress: Float, playing: Boolean): SignRing {
    val share = ((progress - index * RING_LAG) / (1 - (RINGS - 1) * RING_LAG)).coerceIn(0f, 1f)
    val gone = 1 - (1 - share) * (1 - share)
    val out = if (playing) gone else 1 - gone
    return SignRing(RING_NEAR + (RING_FAR - RING_NEAR) * out, sin(PI.toFloat() * share) * (1 - index * 0.22f))
}

/**
 * A large sign over the lyrics that comes and goes when the music pauses and when it goes on: a glyph of light in the
 * [album]'s colours, in a glow that has no edge. Touches go through it.
 */
@Composable
internal fun PlaybackSign(nowPlaying: NowPlaying, album: AlbumColors, motion: Boolean, modifier: Modifier = Modifier) {
    val song = nowPlaying.title to nowPlaying.artist
    val playing = nowPlaying.speed > 0f
    val changes = remember { PlaybackChanges() }
    var shown by remember { mutableStateOf<Boolean?>(null) }
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val rings = remember { Animatable(1f) }
    LaunchedEffect(song, playing) {
        delay(SETTLES_MS)
        if (changes.changed(song, playing, SystemClock.uptimeMillis())) {
            // A sign that is still there turns into the other one.
            if (shown == null) scale.snapTo(if (motion) 0.6f else 1f)
            shown = playing
            coroutineScope {
                launch { alpha.animateTo(1f, tween(180, easing = LinearOutSlowInEasing)) }
                if (motion) {
                    launch { scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
                    launch {
                        rings.snapTo(0f)
                        rings.animateTo(1f, tween(RINGS_MS, easing = LinearEasing))
                    }
                }
                delay(HOLD_MS)
            }
        }
        // Also after a change that came while the last sign was still there. It leaves the way its rings went.
        coroutineScope {
            launch { alpha.animateTo(0f, tween(360, easing = FastOutLinearInEasing)) }
            if (motion) launch { scale.animateTo(if (shown == false) 0.86f else 1.22f, tween(360, easing = FastOutLinearInEasing)) }
        }
        shown = null
    }
    val sign = shown ?: return
    val glyph = rememberPlayPausePainter(!sign)
    Spacer(
        modifier.testTag("playback sign").requiredSize(SignSize).graphicsLayer { this.alpha = alpha.value }.drawWithCache {
            val half = size.minDimension / 2
            // Deep enough for a pale glyph to stand out, whatever the cover.
            val deep = mixOklab(Night, album.primary, 0.55f)
            val glow = Brush.radialGradient(
                0f to deep.copy(alpha = 0.86f), 0.3f to deep.copy(alpha = 0.66f), 0.62f to mixOklab(Night, album.secondary, 0.55f).copy(alpha = 0.24f), 1f to Color.Transparent,
                center = size.center, radius = half,
            )
            val rim = Brush.sweepGradient(listOf(album.primary, album.tertiary, album.secondary, album.primary), size.center)
            val side = GlyphSize.toPx()
            val face = Brush.linearGradient(
                listOf(Color.White, tinted(album.primary, 0.42f), tinted(album.tertiary, 0.62f)),
                start = Offset.Zero, end = Offset(side, side),
            )
            val layer = obtainGraphicsLayer()
            onDrawBehind {
                // The glyph turns from one sign into the other, so it is drawn anew.
                layer.apply { compositingStrategy = CompositingStrategy.Offscreen }.record(size = IntSize(side.roundToInt(), side.roundToInt())) {
                    with(glyph) { draw(size) }
                    drawRect(face, blendMode = BlendMode.SrcIn)
                }
                scale(0.8f + 0.2f * scale.value) { drawCircle(glow, half) }
                if (rings.value < 1f) for (index in 0 until RINGS) {
                    val ring = signRing(index, rings.value, sign)
                    if (ring.strength > 0f) drawCircle(rim, half * ring.reach, alpha = 0.8f * ring.strength, style = Stroke((1.5f + 2.5f * ring.strength).dp.toPx()))
                }
                scale(scale.value) { translate(center.x - side / 2, center.y - side / 2) { drawLayer(layer) } }
            }
        },
    )
}
