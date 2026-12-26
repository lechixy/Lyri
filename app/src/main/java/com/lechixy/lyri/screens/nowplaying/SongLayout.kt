package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.screens.nowplaying.sung.SungLayout
import com.lechixy.lyri.screens.nowplaying.sung.SungType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The room between the song and the lines of a list, on top of the song's own margin: the light around the cover must not reach the words. */
internal val ListGap = 24.dp

/** Where the song and the lyrics are on a wide page, in pixels. The song may lie partly or wholly off its place. */
internal data class SongPlaces(val songLeft: Float, val stageLeft: Float, val stageWidth: Float)

/**
 * Places a song [songWidth] wide beside its lyrics on a page [width] wide. [shown] is how much of the song shows, 0 to 1.
 * As a list, whose lines take [listWidth], both stand in the middle with [gap] between them; the tunnel ([tunnel] 1) takes
 * all the room it can get, that of the gap as well.
 */
internal fun songPlaces(width: Float, songWidth: Float, listWidth: Float, gap: Float, shown: Float, tunnel: Float): SongPlaces {
    val list = min(listWidth, width - songWidth - gap)
    val margin = max(0f, (width - (songWidth + gap) * shown - list) / 2) * (1 - tunnel)
    return SongPlaces(margin - songWidth * (1 - shown), margin + (songWidth + gap * (1 - tunnel)) * shown, width - lerp(songWidth + gap, songWidth * shown, tunnel))
}

/** Whether a drag that ends at [shown] with [speed] (in song widths a second) leaves the song showing. */
internal fun showsAfterDrag(shown: Float, speed: Float): Boolean = if (abs(speed) > 1.2f) speed > 0 else shown > 0.5f

/** How much of the song's details show. A finger moves it directly; let go, it swings the rest of the way. */
@Stable
internal class SongReveal(shown: Boolean) {
    val share = Animatable(if (shown) 1f else 0f)
    /** How far a finger drags the song from shown to hidden, in pixels. */
    var travel = 1f
    /** How much the details show only for a moment, as the next song starts; they stay hidden otherwise. */
    val peek = Animatable(0f)
    /** Counts the touches of the details. */
    var touches = 0
}

internal val RevealSpring = spring<Float>(Spring.DampingRatioNoBouncy, stiffness = 260f, visibilityThreshold = 0.001f)

@Composable
internal fun rememberSongReveal(shown: Boolean, motion: Boolean): SongReveal {
    val reveal = remember { SongReveal(shown) }
    LaunchedEffect(reveal, shown) {
        val target = if (shown) 1f else 0f
        if (motion) reveal.share.animateTo(target, RevealSpring) else reveal.share.snapTo(target)
    }
    return reveal
}

/** Lets a sideways drag anywhere on the page push the song's details out to the left and pull them back. */
@Composable
internal fun Modifier.dragsSong(reveal: SongReveal, enabled: Boolean, onShown: (Boolean) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val report by rememberUpdatedState(onShown)
    val state = rememberDraggableState { delta ->
        scope.launch { reveal.share.snapTo((reveal.share.value + delta / reveal.travel).coerceIn(0f, 1f)) }
    }
    return draggable(state, Orientation.Horizontal, enabled, onDragStarted = {
        // Details that show for a moment move with the finger from where they are.
        val shown = max(reveal.share.value, reveal.peek.value)
        reveal.peek.snapTo(0f)
        reveal.share.snapTo(shown)
    }, onDragStopped = { velocity ->
        val speed = velocity / reveal.travel
        val shown = showsAfterDrag(reveal.share.value, speed)
        report(shown)
        reveal.share.animateTo(if (shown) 1f else 0f, RevealSpring, speed)
    })
}

/**
 * The song and its lyrics. Everything that moves is read while placing, so a drag, full screen and the change between list
 * and tunnel all run without composing again. [shown] and [tunnel] go from 0 to 1; [down] is how far the song hangs under its place.
 */
@Composable
internal fun SongLayout(
    wide: Boolean,
    reveal: SongReveal,
    shown: () -> Float,
    tunnel: () -> Float,
    listWidth: () -> Dp,
    down: () -> Dp,
    song: @Composable () -> Unit,
    progress: @Composable () -> Unit,
    lyrics: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) = Layout(listOf(song, progress, lyrics), modifier) { (songs, progresses, stages), constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val share = shown()
    if (wide) {
        val pane = songs.first().measure(Constraints(maxWidth = width, minHeight = height, maxHeight = height))
        reveal.travel = pane.width.toFloat()
        val places = songPlaces(width.toFloat(), pane.width.toFloat(), listWidth().toPx(), ListGap.toPx(), share, tunnel())
        val stage = stages.first().measure(Constraints.fixed(places.stageWidth.roundToInt().coerceAtLeast(0), height))
        layout(width, height) {
            stage.place(places.stageLeft.roundToInt(), 0)
            // Over the lyrics: words that fly past must not cover the song.
            if (share > 0) pane.placeWithLayer(0, 0, zIndex = 1f) { translationX = places.songLeft; translationY = down().toPx(); fade(share) }
        }
    } else {
        val room = Constraints(minWidth = width, maxWidth = width, maxHeight = height)
        val header = songs.first().measure(room)
        val footer = progresses.firstOrNull()?.measure(room)
        reveal.travel = width.toFloat()
        val top = (header.height * share).roundToInt()
        val bottom = ((footer?.height ?: 0) * share).roundToInt()
        val stage = stages.first().measure(Constraints.fixed(width, (height - top - bottom).coerceAtLeast(0)))
        layout(width, height) {
            stage.place(0, top)
            if (share > 0) {
                header.placeWithLayer(0, 0, zIndex = 1f) { translationX = -width * (1 - share); translationY = down().toPx(); fade(share) }
                footer?.placeWithLayer(0, height - bottom, zIndex = 1f) { translationX = -width * (1 - share); fade(share) }
            }
        }
    }
}

/** Without a buffer of its own, which would cut off the light around the cover at the edges of the song's place. */
private fun GraphicsLayerScope.fade(share: Float) {
    alpha = share
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** The [share] of [insets], and the [topShare] of [top] more. */
@Stable
internal class ShrinkingInsets(private val insets: WindowInsets, private val top: Dp, private val topShare: () -> Float, private val share: () -> Float) : WindowInsets {
    override fun getLeft(density: Density, layoutDirection: LayoutDirection) = (insets.getLeft(density, layoutDirection) * share()).roundToInt()
    override fun getTop(density: Density) = (insets.getTop(density) * share() + with(density) { top.toPx() } * topShare()).roundToInt()
    override fun getRight(density: Density, layoutDirection: LayoutDirection) = (insets.getRight(density, layoutDirection) * share()).roundToInt()
    override fun getBottom(density: Density) = (insets.getBottom(density) * share()).roundToInt()
}

/** The width of the longest line, in pixels, if none of them wraps. */
internal fun longestLine(lyrics: LyricsUiState, type: SungType): Float {
    fun width(text: String, type: SungType) = SungLayout.paint(type).measureText(text)
    return when (lyrics) {
        is LyricsUiState.Timed -> lyrics.rows.filterIsInstance<LyricRow.Line>().maxOfOrNull { row ->
            max(row.lead?.let { width(it.line.text, type) } ?: 0f, row.backing?.let { width(it.line.text, type.backing()) } ?: 0f)
        }?.let { if (lyrics.rows.isDuet()) it / DUET_WIDTH else it } ?: 0f
        is LyricsUiState.Plain -> lyrics.text.lines().maxOf { width(it, type) }
        else -> 0f
    }
}
