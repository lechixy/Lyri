package com.lechixy.lyri.screens.nowplaying

import androidx.compose.ui.unit.em
import kotlinx.coroutines.flow.collectLatest
import com.lechixy.lyri.data.romanize.timed
import com.lechixy.lyri.data.romanize.Romanized
import com.lechixy.lyri.data.lyrics.WordAccents
import com.lechixy.lyri.data.lyrics.LyricLine
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.key
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.ui.text.style.TextAlign
import android.text.TextDirectionHeuristics
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.semantics.onClick
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.max
import androidx.compose.ui.zIndex
import com.lechixy.lyri.R
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.VocalLayer
import com.lechixy.lyri.data.lyrics.findLyricLine
import com.lechixy.lyri.data.lyrics.lyricDisplayEnd
import com.lechixy.lyri.screens.nowplaying.motion.HighlightDirector
import com.lechixy.lyri.screens.nowplaying.motion.SymbolPainter
import com.lechixy.lyri.screens.nowplaying.motion.blurRadius
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionSheet
import com.lechixy.lyri.screens.nowplaying.motion.shadowRadius
import com.lechixy.lyri.screens.nowplaying.sung.EaseOut
import com.lechixy.lyri.screens.nowplaying.sung.PREVIEW_MS
import com.lechixy.lyri.screens.nowplaying.sung.RunningBurst
import com.lechixy.lyri.screens.nowplaying.sung.RunningPreview
import com.lechixy.lyri.screens.nowplaying.sung.SETTLE_LETTER_MS
import com.lechixy.lyri.screens.nowplaying.sung.SungColors
import com.lechixy.lyri.screens.nowplaying.sung.SungFrame
import com.lechixy.lyri.screens.nowplaying.sung.SungModel
import com.lechixy.lyri.screens.nowplaying.sung.SungText
import com.lechixy.lyri.screens.nowplaying.sung.SungType
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** Row shown as current at [positionMs], or -1 before the first row and after the last one ends. */
fun activeRowIndex(rows: List<LyricRow>, positionMs: Long): Int {
    val index = findLyricLine(rows.map { it.startMs }, positionMs)
    if (index < 0) return -1
    return if (positionMs < lyricDisplayEnd(rows[index], rows.getOrNull(index + 1))) index else -1
}

private const val STYLE_TRANSITION_MS = 250
private const val COLOR_TRANSITION_MS = 240f
/** How long after a manual scroll the list follows the song again. */
private const val RESUME_FOLLOW_MS = 4_000L
/** A position this far from where it was a frame ago is a seek, not playback. */
private const val SEEK_MS = 750L
/** How long a tapped line may take to become the current one. */
private const val SEEK_SHOWS_MS = 1_500L

/** The site's scroll spring: stiffness 170, damping 23 (as a ratio of critical damping, 2·√170). */
private val ScrollSpring = spring(stiffness = 170f, dampingRatio = 23f / (2f * sqrt(170f)), visibilityThreshold = 0.5f)

/** How much larger than usual the user wants the lyrics; see [com.lechixy.lyri.data.settings.LyricTextSize]. */
internal val LocalLyricScale = staticCompositionLocalOf { 1f }

/** Whether a romanization fills with the words as they are sung. */
internal val LocalRomanizedFill = staticCompositionLocalOf { true }

/** The site's lyric type: heavy, slightly tight, 1.25 line height; backing vocals smaller under the lead. */
@Composable
fun leadType(): SungType {
    val base = MaterialTheme.typography.headlineMedium.fontSize.value
    val window = LocalWindowInfo.current.containerSize.width
    return SungType(with(LocalDensity.current) { (lyricSizeSp(base, window.toDp().value) * LocalLyricScale.current).sp.toPx() }, 720, -0.025f, 1.25f)
}

/** The lyric size for a window: [base] on phones, larger on wide windows, where the lyrics are read from further away. */
internal fun lyricSizeSp(base: Float, windowDp: Float): Float = (windowDp * 0.025f).coerceIn(base, 44f)

internal fun SungType.backing() = copy(sizePx = sizePx * 0.66f, weight = 650, spacing = -0.01f)

/** The lyric colours for the current content colour: the site's on dark backdrops, readable ones on light. */
@Composable
fun sungColors(accent: Color): SungColors {
    val content = LocalContentColor.current
    return remember(content, accent) {
        if (content.luminance() > 0.5f) SungColors(content, UnsungGrey, Color(0xFFC4C7D4), accent)
        else SungColors(content, content.copy(alpha = 0.45f), content, accent)
    }
}

/** A tapped word: the voice it is in (0 lead, 1 backing), its index there, and when it was tapped. */
private data class Preview(val row: Int, val layer: Int, val effect: Int, val startedMs: Long)

/** What every row shares. */
private class ListScene(
    val themes: Map<String, ThemeStyle>,
    val palettes: Map<String, EmphasisPalette>,
    val colors: SungColors,
    val type: SungType,
    val symbols: SymbolPainter?,
    val director: HighlightDirector,
    val position: () -> Long,
    /** Whether the system allows animations, and whether the user also wants symbols. */
    val motion: Boolean,
    val particles: Boolean,
    /** Moves the song to a line; null where the player does not allow it. */
    val onLine: ((index: Int) -> Unit)?,
    /** How lines in other scripts are read, by their text. */
    val romanized: Map<String, Romanized> = emptyMap(),
    val translated: Map<String, String> = emptyMap(),
    /** Whether two singers share the song, so that lines leave room at the other's side. */
    val duet: Boolean = false,
    /** Null where no lines can be picked. */
    val picks: LinePicks? = null,
    val romanizedFill: Boolean = false,
)

/** The share of the width that a line may take in a duet. */
internal const val DUET_WIDTH = 0.86f

/** Whether someone else sings some of the lines. */
internal fun List<LyricRow>.isDuet() = any { it is LyricRow.Line && it.line.second }

@Composable
fun LyricsList(
    rows: List<LyricRow>,
    positionProvider: () -> Long,
    modifier: Modifier = Modifier,
    themes: Map<String, ThemeStyle> = emptyMap(),
    accent: Color = MaterialTheme.colorScheme.primary,
    motionAllowed: Boolean = false,
    particles: Boolean = motionAllowed,
    /** The width the lines may take; effects still reach past it. */
    contentWidth: Dp = Dp.Unspecified,
    /** Moves the song to a time of the lyrics; with it a tap on a line plays the song from there. */
    onSeek: ((Long) -> Unit)? = null,
    romanized: Map<String, Romanized> = emptyMap(),
    translated: Map<String, String> = emptyMap(),
    /** With it a long press on a line starts picking lines. */
    picks: LinePicks? = null,
    /** Shown under the last line. */
    footer: (@Composable () -> Unit)? = null,
) {
    val content = LocalContentColor.current
    val palettes = remember(themes, content) {
        themes.mapNotNull { (id, style) -> style.palette()?.let { id to it.readableOn(content) } }.toMap()
    }
    // Opened in the middle of a song, the list must not show its first lines for a moment.
    val listState = rememberLazyListState(remember { findLyricLine(rows.map { it.startMs }, positionProvider()).coerceAtLeast(0) })
    // A pause or seek passes a new provider for the same rows; read the latest one.
    val currentPosition by rememberUpdatedState(positionProvider)
    val active by remember(rows) { derivedStateOf { activeRowIndex(rows, currentPosition()) } }
    // Distances are measured from the row last reached, also while no row is current.
    val focus by remember(rows) { derivedStateOf { findLyricLine(rows.map { it.startMs }, currentPosition()).coerceAtLeast(0) } }
    var following by remember(rows) { mutableStateOf(true) }
    val lag = remember(rows) { RowLag() }
    var lagFrame by remember { mutableIntStateOf(0) }
    var lagging by remember(rows) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val director = remember(rows) { HighlightDirector() }
    var preview by remember(rows) { mutableStateOf<Preview?>(null) }
    val sheet = rememberMotionSheet()
    val symbols = remember(sheet) { sheet?.let(::SymbolPainter) }
    // The line last tapped, until the song has got there.
    var tapped by remember(rows) { mutableStateOf<Int?>(null) }
    val glide = remember(rows) { GlideTo() }
    val onLine = onSeek?.let { seek ->
        { index: Int ->
            tapped = index
            glide.row = index
            seek(rows[index].startMs)
        }
    }
    val scene = ListScene(themes, palettes, sungColors(accent), leadType(), symbols, director, positionProvider, motionAllowed, particles, onLine, romanized, translated, remember(rows) { rows.isDuet() }, picks, LocalRomanizedFill.current)
    // How many scrolls of our own are running; any other scroll is the user's.
    var ownScrolls by remember { mutableIntStateOf(0) }

    // Off a line (a gap, a seek before the first line) no highlight is shown: the next one is a new one.
    LaunchedEffect(active, rows) { if (rows.getOrNull(active) !is LyricRow.Line) director.clear() }
    LaunchedEffect(preview) {
        if (preview == null) return@LaunchedEffect
        delay(PREVIEW_MS)
        preview = null
    }

    suspend fun align(index: Int, immediate: Boolean) {
        ownScrolls++
        try {
            if (listState.layoutInfo.viewportSize.height == 0) withFrameNanos {}
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                listState.scrollToItem(index)
                withFrameNanos {} // let the list lay the row out before measuring how far it is
            }
            val distance = listState.distanceToThird(index) ?: return
            if (immediate || !motionAllowed || abs(distance) < 2) {
                lag.reset()
                lagFrame++
                listState.scroll { scrollBy(distance) }
                return
            }
            listState.scroll {
                var previous = 0f
                // A soft spring for the list, while each row trails it a little (RowLag), lower rows the most.
                animate(0f, distance, animationSpec = ScrollSpring) { value, _ ->
                    val moved = scrollBy(value - previous)
                    previous = value
                    val info = listState.layoutInfo
                    lag.drag(info.viewportSize.height, info.visibleItemsInfo.map { it.index to it.offset - info.viewportStartOffset }, moved)
                    lagging = !lag.resting
                    lagFrame++
                }
            }
        } finally {
            ownScrolls--
        }
    }

    LaunchedEffect(rows, motionAllowed) {
        var aligned = -1
        var last: Long? = null
        var running: Job? = null
        snapshotFlow { currentPosition() to following }.collect { (position, follow) ->
            val previous = last
            last = position
            val jumped = previous == null || position < previous - SEEK_MS / 3 || position - previous > SEEK_MS
            if (!follow) {
                running?.cancel()
                aligned = -1
                return@collect
            }
            if (aligned == focus && !jumped) return@collect
            // A line the user tapped is in sight, so the list glides to it.
            val immediate = (jumped || aligned == -1) && glide.row != focus
            glide.row = -1
            aligned = focus
            running?.cancel()
            running = launch { align(aligned, immediate) }
        }
    }
    // A rotation or a resized window lays the list out anew: put the current line back in its place at once.
    LaunchedEffect(rows) {
        snapshotFlow { listState.layoutInfo.viewportSize }.filter { it.height > 0 }.drop(1).collect {
            if (following) launch { align(focus, immediate = true) }
        }
    }
    // So does a romanization or a translation that comes after the lyrics, which makes the lines above taller.
    val currentNotes by rememberUpdatedState(romanized to translated)
    LaunchedEffect(rows) {
        snapshotFlow { currentNotes }.drop(1).collectLatest {
            val began = withFrameNanos { it }
            if (!motionAllowed) {
                if (following) align(focus, immediate = true)
                return@collectLatest
            }
            // The lines above grow for a while, and the current one stays where it is meanwhile.
            while (withFrameNanos { it } - began < NOTES_SETTLE_MS * 1_000_000L) {
                if (following && !listState.isScrollInProgress) listState.distanceToThird(focus)?.let { listState.dispatchRawDelta(it * 0.5f) }
            }
            if (following) align(focus, immediate = false)
        }
    }
    LaunchedEffect(lagging) {
        if (!lagging) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (!lag.resting) withFrameNanos { now ->
            lag.step((now - previous) / 1e6f)
            previous = now
            lagFrame++
        }
        lagging = false
    }
    LaunchedEffect(tapped, rows) {
        val target = tapped ?: return@LaunchedEffect
        // Following any sooner would take the list back to the line that is being left.
        withTimeoutOrNull(SEEK_SHOWS_MS) { snapshotFlow { focus }.first { it == target } }
        following = true
        tapped = null
    }
    // A scroll by hand hands the list to the user until they tap "Follow lyrics" or leave it alone for a while.
    val touched by remember { derivedStateOf { listState.isScrollInProgress && ownScrolls == 0 } }
    val picking = picks?.open == true
    LaunchedEffect(touched, picking, rows) {
        if (touched || picking) following = false
        else if (!following && tapped == null) {
            delay(RESUME_FOLLOW_MS)
            following = true
        }
    }

    val pickLabel = stringResource(R.string.lyrics_pick)
    val jumpLabel = stringResource(R.string.lyrics_jump)
    BoxWithConstraints(modifier) {
        val viewHeight = maxHeight
        val viewWidth = maxWidth
        LazyColumn(
            Modifier.fillMaxSize()
                // Rows fade out at the top 13% and bottom 17%, like the site's mask-image.
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.13f to Color.Black, 0.83f to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                },
            state = listState,
            contentPadding = PaddingValues(start = 24.dp, end = if (contentWidth.isSpecified) max(24.dp, viewWidth - contentWidth + 24.dp) else 24.dp, top = viewHeight * 0.3f, bottom = viewHeight * 0.68f),
            verticalArrangement = Arrangement.spacedBy(11.2.dp),
        ) {
            itemsIndexed(rows, key = { index, _ -> index }) { index, row ->
                val isActive = index == active
                val replaying = preview?.takeIf { it.row == index }
                val distance = abs(index - focus)
                val shownAlpha by animateFloatAsState(if (picking) (if (picks.rows.contains(index)) 1f else 0.5f) else rowAlpha(distance, isActive, following), tween(STYLE_TRANSITION_MS), label = "row alpha")
                val picked = picks != null && index in picks.rows
                val mark = animateFloatAsState(if (picked) 1f else 0f, if (motionAllowed) spring(0.86f, 420f) else snap(), label = "picked")
                // A line that is over stays sharp until its last effect has played out.
                var trailing by remember(rows) { mutableStateOf(false) }
                LaunchedEffect(isActive, rows) {
                    if (!isActive && trailing) delay(director.remainingMs(index, SystemClock.uptimeMillis()))
                    trailing = isActive
                }
                val blurDp by animateFloatAsState(if (trailing) 0f else rowBlurDp(distance, isActive, following), tween(STYLE_TRANSITION_MS), label = "row blur")
                val blurPx = blurRadius(with(LocalDensity.current) { blurDp.dp.toPx() })
                val sharp = isActive || trailing || replaying != null
                val rowModifier = Modifier.fillMaxWidth()
                    .zIndex(if (sharp) 1f else 0f)
                    // Outside the layer below, which would cut the mark at the row's edges while it fades or is blurred.
                    .drawBehind {
                        val shown = mark.value.coerceIn(0f, 1f)
                        if (shown == 0f) return@drawBehind
                        lagFrame
                        val out = Offset(10.dp.toPx(), 3.dp.toPx())
                        drawRoundRect(accent.copy(alpha = 0.22f * shown), Offset(-out.x, lag.offset(index) - out.y), Size(size.width + 2 * out.x, size.height + 2 * out.y), CornerRadius(14.dp.toPx()))
                    }
                    .graphicsLayer {
                        lagFrame // moved again on every step of the lag
                        translationY = lag.offset(index)
                        alpha = if (replaying != null) 1f else shownAlpha
                        // These rows draw symbols past their own box; an offscreen layer (fading alpha or blur) would
                        // clip them, so alpha applies per draw and the last bit of blur is dropped.
                        if (sharp) compositingStrategy = CompositingStrategy.ModulateAlpha
                        renderEffect = if (!sharp && blurSupported && blurPx > 0.1f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
                    }
                    .semantics(mergeDescendants = true) {
                        selected = if (picking) picked else isActive
                        if (picks != null && row is LyricRow.Line) {
                            onLongClick(pickLabel) { picks.toggle(index); true }
                            if (picking) onClick(pickLabel) { picks.toggle(index); true }
                        }
                        if (!picking && onLine != null && row is LyricRow.Line) onClick(jumpLabel) { onLine(index); true }
                    }
                when (row) {
                    is LyricRow.Line -> LyricLineRow(
                        row, index, isActive, rows.getOrNull(index + 1)?.startMs, scene, replaying, preview != null, rowModifier, distance,
                    ) { layer, effect -> preview = Preview(index, layer, effect, SystemClock.uptimeMillis()) }
                    is LyricRow.Gap -> GapDots(row, isActive, positionProvider, accent, motionAllowed, rowModifier, with(LocalDensity.current) { (scene.type.sizePx * 0.33f).toDp() })
                }
            }
            if (footer != null) item(key = "footer") { footer() }
        }
        AnimatedVisibility(!following && !picking, Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 8.dp), enter = fadeIn(), exit = fadeOut()) {
            FilledTonalButton(onClick = {
                // The button stays tappable while it fades out.
                following = true
                scope.launch { align(focus, immediate = true) }
            }) { Text(stringResource(R.string.lyrics_follow)) }
        }
    }
}

/** The row a tap sends the song to; read and written only where the list is scrolled. */
private class GlideTo { var row = -1 }

/** How far to scroll so row [index]'s centre sits a third of the way down; null when it is not laid out. */
private fun LazyListState.distanceToThird(index: Int): Float? {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
    // Offsets count from below the top content padding; subtracting viewportStartOffset (minus that padding) measures from the list's top edge.
    return item.offset - layoutInfo.viewportStartOffset + item.size / 2f - layoutInfo.viewportSize.height * 0.33f
}

/** The bursts of one voice, whose highlights are [cues] of the line's, numbered as the voice does. */
private fun List<RunningBurst>.of(cues: IntRange) =
    if (isEmpty()) this else filter { it.cue in cues }.map { RunningBurst(it.cue - cues.first, it.elapsedMs, it.durationMs) }

/** When a row stopped being current, so its words can settle from where they were. */
private class RowRest {
    var positionMs = 0L
    var endedMs = -1L
    var wasActive = false
}

/**
 * One line on its own, for the small windows and the library's previews. It is drawn as the current line while
 * [isActive], with the effects of its words when the user wants [particles].
 */
@Composable
internal fun LoneLyricLine(
    row: LyricRow.Line,
    isActive: Boolean,
    nextStartMs: Long?,
    position: () -> Long,
    themes: Map<String, ThemeStyle>,
    type: SungType,
    accent: Color,
    motion: Boolean,
    particles: Boolean,
    modifier: Modifier = Modifier,
) {
    val content = LocalContentColor.current
    val palettes = remember(themes, content) { themes.mapNotNull { (id, style) -> style.palette()?.let { id to it.readableOn(content) } }.toMap() }
    val sheet = rememberMotionSheet()
    val symbols = remember(sheet) { sheet?.let(::SymbolPainter) }
    val director = remember(row, themes) { HighlightDirector() }
    val scene = ListScene(themes, palettes, sungColors(accent), type, symbols, director, position, motion, particles, onLine = null)
    LyricLineRow(row, 0, isActive, nextStartMs, scene, preview = null, previewing = false, modifier) { _, _ -> }
}

/** A line: the lead vocal and, smaller under it, the backing vocals. */
@Composable
private fun LyricLineRow(
    row: LyricRow.Line,
    index: Int,
    isActive: Boolean,
    nextStartMs: Long?,
    scene: ListScene,
    preview: Preview?,
    previewing: Boolean,
    modifier: Modifier,
    /** How many lines it is away from the current one. */
    distance: Int = 0,
    onEffect: (layer: Int, effect: Int) -> Unit,
) {
    val rest = remember(row) { RowRest() }
    val levels = remember(row, nextStartMs) { CueLevels(row.cues, row.endMs, nextStartMs) }
    val leadCues = row.lead?.cues?.size ?: 0

    fun frame(layer: Int): SungFrame {
        val now = SystemClock.uptimeMillis()
        val first = if (layer == 0) 0 else leadCues
        val cues = first until first + (if (layer == 0) leadCues else row.cues.size - leadCues)
        val replay = preview?.takeIf { it.layer == layer }?.let { RunningPreview(it.effect, (now - it.startedMs).toFloat(), scene.motion) }
        if (!isActive) {
            if (rest.wasActive) {
                rest.wasActive = false
                rest.endedMs = now
            }
            val since = if (rest.endedMs >= 0) (now - rest.endedMs).toFloat() else -1f
            val settling = scene.motion && since >= 0 && since < SETTLE_LETTER_MS + 100
            val bursts = if (previewing) emptyList() else scene.director.running(index, now)
            if (settling || bursts.isNotEmpty() || replay != null) scene.position() // read so the next frame draws again
            if (settling) levels.advance(rest.positionMs, now, suspended = true)
            val base = if (settling) mixSrgb(scene.colors.sung, scene.colors.resting, EaseOut.transform(min(1f, since / COLOR_TRANSITION_MS))) else scene.colors.resting
            return SungFrame(
                scene.colors, positionMs = rest.positionMs, settlingMs = if (settling) since else -1f, base = base,
                level = { if (settling) levels[first + it] else 0f }, bursts = bursts.of(cues), preview = replay, motion = scene.motion,
            )
        }
        val position = scene.position()
        rest.wasActive = true
        rest.positionMs = position
        levels.advance(position, now, suspended = previewing)
        val bursts = scene.director.frame(
            index, row.cues, scene.themes, row.endMs, nextStartMs, position, now, scene.motion && scene.particles, suspended = previewing,
        )
        return SungFrame(
            scene.colors, active = true, positionMs = position, level = { levels[first + it] },
            bursts = bursts.of(cues), preview = replay, motion = scene.motion,
        )
    }

    /**
     * A frame of what stands under a voice, which only fills and does nothing else. The voice above it is drawn first.
     * Pass it on in a lambda: references to it are equal whatever it captured, so the line would not learn that it is current.
     */
    fun noteFrame(colors: SungColors): SungFrame {
        if (isActive) return SungFrame(colors, active = true, positionMs = scene.position(), motion = false)
        val since = SystemClock.uptimeMillis() - rest.endedMs
        val settling = scene.motion && rest.endedMs >= 0 && since < COLOR_TRANSITION_MS
        if (settling) scene.position() // read so the next frame draws again
        return SungFrame(colors, base = if (settling) lerp(colors.sung, colors.resting, EaseOut.transform(since / COLOR_TRANSITION_MS)) else colors.resting, motion = false)
    }

    // On the line being sung a themed word replays its effect; any other tap plays the song from the tapped line.
    val picks = scene.picks
    fun tap(layer: Int): ((Int) -> Unit)? = if (picks?.open == true) ({ picks.toggle(index) }) else scene.onLine?.let { play ->
        { effect -> if (isActive && effect >= 0) onEffect(layer, effect) else play(index) }
    }
    val haptics = LocalHapticFeedback.current
    val hold = picks?.let {
        {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            it.toggle(index)
        }
    }
    // A second singer's lines stand at the other side, as in a conversation.
    val leadType = remember(scene.type, row) { scene.type.copy(atEnd = row.line.second) }
    val width = Modifier.fillMaxWidth(if (scene.duet) DUET_WIDTH else 1f)
    Column(modifier, horizontalAlignment = if (row.line.second) Alignment.End else Alignment.Start) {
        row.lead?.let { layer ->
            Voice(layer, scene, leadType, { frame(0) }, width, onTap = tap(0), hold) { onEffect(0, it) }
            Reading(layer.line, scene, leadType, width, distance) { noteFrame(it) }
            UnderLine(layer.line.text, scene.translated[layer.line.text], leadType, width, scene.motion, distance)
        }
        row.backing?.let { layer ->
            val type = remember(leadType) { leadType.backing() }
            val gap = if (row.lead == null) 0.dp else with(LocalDensity.current) { (type.sizePx * 0.2f).toDp() }
            Voice(
                layer, scene, type, { frame(1) },
                width.padding(top = gap).graphicsLayer {
                    alpha = 0.78f
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
                tap(1), hold,
            ) { onEffect(1, it) }
            Reading(layer.line, scene, type, width, distance) { noteFrame(it) }
            UnderLine(layer.line.text, scene.translated[layer.line.text], type, width, scene.motion, distance)
        }
    }
}

private const val NOTE_MS = 420
/** Notes come one line after another, from the current one outwards. */
private const val NOTE_STAGGER_MS = 45
private const val NOTES_STAGGERED = 6
/** How long it takes until the last note is there. */
private const val NOTES_SETTLE_MS = NOTE_MS + NOTE_STAGGER_MS * NOTES_STAGGERED + 80
/** The size and the strength of a note next to its line. */
private const val NOTE_SIZE = 0.54f
private const val NOTE_ALPHA = 0.62f
private const val NOTE_UNSUNG_ALPHA = 0.42f

/**
 * Makes room for a [note] under its line [text] and lets it in, or out again. One that is there when the line is first
 * shown is simply there, unless it is [arriving].
 */
@Composable
internal fun <T : Any> NoteRoom(text: String, note: T?, motion: Boolean, modifier: Modifier = Modifier, distance: Int = 0, arriving: Boolean = false, content: @Composable (T) -> Unit) = key(text) {
    val state = remember { MutableTransitionState(note != null && !arriving) }
    state.targetState = note != null
    // What goes away is shown until it is gone.
    var last by remember { mutableStateOf(note) }
    if (note != null && note != last) last = note
    val wait = min(distance, NOTES_STAGGERED) * NOTE_STAGGER_MS
    AnimatedVisibility(
        state, modifier,
        enter = if (!motion) EnterTransition.None else expandVertically(tween(NOTE_MS, wait, FastOutSlowInEasing), Alignment.Top) +
            fadeIn(tween(NOTE_MS, wait)) + slideInVertically(tween(NOTE_MS, wait, FastOutSlowInEasing)) { -it / 3 },
        exit = if (!motion) ExitTransition.None else shrinkVertically(tween(260, easing = FastOutSlowInEasing), Alignment.Top) + fadeOut(tween(180)),
        label = "note",
    ) { last?.let { content(it) } }
}

/** A [note] about [text], small under it and at the same side; nothing for a text that has none. */
@Composable
internal fun UnderLine(text: String, note: String?, type: SungType, modifier: Modifier = Modifier, motion: Boolean = false, distance: Int = 0, arriving: Boolean = false) =
    NoteRoom(text, note, motion, modifier, distance, arriving) { NoteText(text, it, type) }

@Composable
private fun NoteText(text: String, note: String, type: SungType) {
    val size = with(LocalDensity.current) { (type.sizePx * NOTE_SIZE).toSp() }
    Text(
        note, Modifier.fillMaxWidth().padding(top = noteGap(type)),
        color = LocalContentColor.current.copy(alpha = NOTE_ALPHA), textAlign = if (noteAtEnd(text, type)) TextAlign.Right else TextAlign.Left,
        style = lyricTextStyle(size, 560).copy(letterSpacing = 0.em, lineHeight = 1.25.em),
    )
}

@Composable
private fun noteGap(type: SungType) = with(LocalDensity.current) { (type.sizePx * 0.06f).toDp() }

/** Whether a note about [text] stands at the right, as that text does. */
@Composable
private fun noteAtEnd(text: String, type: SungType) = type.atEnd != remember(text) { TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(text, 0, text.length) }

/** How [line] is read. It fills with the words of the line when the user wants that. */
@Composable
private fun Reading(line: LyricLine, scene: ListScene, type: SungType, modifier: Modifier, distance: Int, frame: (SungColors) -> SungFrame) =
    NoteRoom(line.text, scene.romanized[line.text], scene.motion, modifier, distance) { reading ->
        if (!scene.romanizedFill) return@NoteRoom NoteText(line.text, reading.text, type)
        val atEnd = noteAtEnd(line.text, type)
        val small = remember(type, atEnd) { type.copy(sizePx = type.sizePx * NOTE_SIZE, weight = 560, spacing = 0f, lineHeight = 1.25f, atEnd = atEnd) }
        val model = remember(line, reading) { SungModel(LyricLine(reading.text, line.startMs, line.endMs, reading.timed(line.words)), accents = NoAccents) }
        val content = LocalContentColor.current
        val colors = remember(content, scene.colors) { SungColors(scene.colors.sung, content.copy(alpha = NOTE_UNSUNG_ALPHA), content.copy(alpha = NOTE_ALPHA), scene.colors.accent) }
        SungText(model, small, emptyList(), null, { frame(colors) }, Modifier.fillMaxWidth().padding(top = noteGap(type)))
    }

/** No word is held in a note, which would move its letters. */
private val NoAccents = WordAccents(Double.POSITIVE_INFINITY, null)

@Composable
private fun Voice(layer: VocalLayer, scene: ListScene, type: SungType, frame: () -> SungFrame, modifier: Modifier = Modifier, onTap: ((Int) -> Unit)?, onHold: (() -> Unit)?, onEffect: (Int) -> Unit) {
    val model = remember(layer, scene.themes) { SungModel(layer.line, layer.cues, layer.effects, scene.themes) }
    val palettes = remember(layer, scene.palettes) { layer.cues.map { scene.palettes[it.theme] } }
    SungText(model, type, palettes, scene.symbols, frame, modifier, onTap, onHold, onEffect)
}

private val DotsIn = CubicBezierEasing(0.18f, 1.35f, 0.32f, 1f)
private val DotsOut = CubicBezierEasing(0.45f, 0f, 0.7f, 0.45f)
private val DotIn = CubicBezierEasing(0.19f, 1.35f, 0.28f, 1f)
private const val DOT_STAGGER_MS = 65L

/**
 * Three dots that light up one after another through an instrumental gap, hidden between gaps. They breathe while they
 * wait and drop into the next line as it starts; see [gapPose]. [size] is that of one dot.
 */
@Composable
internal fun GapDots(row: LyricRow.Gap, isActive: Boolean, positionProvider: () -> Long, accent: Color, motion: Boolean, modifier: Modifier, size: Dp = 9.1.dp) {
    val shown = remember { Animatable(0f) }
    val place = remember { Animatable(0f) }
    val dots = remember { List(3) { Animatable(0f) } }
    LaunchedEffect(isActive, motion) {
        val target = if (isActive) 1f else 0f
        if (!motion) {
            shown.snapTo(target)
            place.snapTo(target)
            dots.forEach { it.snapTo(target) }
            return@LaunchedEffect
        }
        launch { shown.animateTo(target, tween(if (isActive) 220 else 240, easing = LinearOutSlowInEasing)) }
        launch { place.animateTo(target, if (isActive) tween(390, easing = DotsIn) else tween(320, easing = DotsOut)) }
        if (isActive) dots.forEachIndexed { step, dot ->
            launch {
                dot.snapTo(0f)
                delay(step * DOT_STAGGER_MS)
                dot.animateTo(1f, tween(440, easing = DotIn))
            }
        }
    }
    // Where the song was while this gap was current: the dots leave from how they stood.
    val at = remember(row) { longArrayOf(row.startMs) }
    val color = LocalContentColor.current
    Canvas(
        modifier.height(size * 3.25f).graphicsLayer {
            alpha = shown.value
            compositingStrategy = CompositingStrategy.ModulateAlpha
            val scale = 0.64f + 0.36f * place.value
            scaleX = scale
            scaleY = scale
            translationY = 1.9.dp.toPx() * (1 - place.value)
            transformOrigin = TransformOrigin(0f, 0.5f)
        },
    ) {
        if (shown.value <= 0f) return@Canvas
        if (isActive) at[0] = positionProvider()
        val elapsed = (at[0] - row.startMs).coerceAtLeast(0)
        val duration = (row.endMs - row.startMs).coerceAtLeast(1)
        val progress = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
        val pose = if (motion) gapPose(elapsed, duration) else GapPose(1f, 0f, 1f)
        if (pose.alpha <= 0f) return@Canvas
        val dotSize = size.toPx()
        val pitch = dotSize * 1.97f
        dots.forEachIndexed { step, dot ->
            val light = dotLight(progress, step)
            val pop = dot.value
            val radius = dotSize / 2 * (if (motion) 0.92f + 0.18f * light else 1f) * (0.36f + 0.64f * pop) * pose.scale
            // A lit dot rides a small wave, the one after it a little later.
            val wave = if (motion) sin((elapsed / 1_500f - step * 0.16f) * 2 * PI.toFloat()) * 0.13f * light * (1 - pose.gather) else 0f
            val centre = Offset(
                dotSize / 2 + pitch + (step - 1) * pitch * pose.scale * (1 - pose.gather),
                center.y + 4.8.dp.toPx() * (1 - pop) + dotSize * (wave + 1.7f * pose.gather * pose.gather),
            )
            val fade = pop.coerceIn(0f, 1f) * pose.alpha
            // Two soft glows in the album's colour, drawn as the falloff of a blurred disc.
            for (blur in listOf(6.4.dp.toPx(), 15.2.dp.toPx())) {
                val reach = radius + shadowRadius(blur * light)
                if (light > 0.02f) drawCircle(
                    Brush.radialGradient(
                        0f to accent.copy(alpha = 0.75f * light * fade), (radius / reach * 0.8f) to accent.copy(alpha = 0.45f * light * fade),
                        1f to accent.copy(alpha = 0f), center = centre, radius = reach,
                    ),
                    reach, centre,
                )
            }
            drawCircle(
                Brush.radialGradient(
                    listOf(color.copy(alpha = (0.33f + 0.67f * light) * fade), color.copy(alpha = (0.16f + 0.74f * light) * fade)),
                    center = centre + Offset(-0.24f * radius, -0.34f * radius), radius = radius * 1.8f,
                ),
                radius, centre,
            )
        }
    }
}
