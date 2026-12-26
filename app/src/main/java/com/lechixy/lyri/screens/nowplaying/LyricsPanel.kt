package com.lechixy.lyri.screens.nowplaying

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.Stable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import com.lechixy.lyri.data.playback.PlaybackCommand
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Row
import com.lechixy.lyri.components.BarButton
import com.lechixy.lyri.components.BarButtonSize
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelSky
import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import androidx.activity.compose.BackHandler
import com.lechixy.lyri.data.favorites.FavoriteId
import com.lechixy.lyri.data.favorites.FavoriteLine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import androidx.compose.material3.LocalTextStyle
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.LyricsTiming
import com.lechixy.lyri.data.lyrics.timing
import com.lechixy.lyri.components.LocalLyriChrome
import com.lechixy.lyri.data.settings.EdgeLight
import com.lechixy.lyri.data.settings.EdgeLightLook
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.edgeLightLook
import com.lechixy.lyri.data.settings.TunnelBackdrop
import com.lechixy.lyri.screens.nowplaying.motion.SymbolPainter
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionAllowed
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionSheet
import com.lechixy.lyri.screens.nowplaying.sung.PREVIEW_MS
import com.lechixy.lyri.screens.nowplaying.sung.RunningPreview
import com.lechixy.lyri.screens.nowplaying.sung.SungFrame
import com.lechixy.lyri.screens.nowplaying.sung.SungModel
import com.lechixy.lyri.screens.nowplaying.sung.SungText
import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.screens.nowplaying.tunnel.TunnelLyrics
import kotlinx.coroutines.delay

/** How long the notice about the lyrics' timing stays after they load. */
private const val NOTICE_MS = 3_800L

/** What the controls of the page change. */
class LyricsActions(
    val onTunnel: (Boolean) -> Unit = {},
    val onTunnelSlow: () -> Unit = {},
    val onBackdrop: (TunnelBackdrop) -> Unit = {},
    val onStarSync: (Boolean) -> Unit = {},
    val onSongInfo: (Boolean) -> Unit = {},
    val onCommand: (PlaybackCommand) -> Unit = {},
    /** Moves the song to a position. */
    val onSeek: (Long) -> Unit = {},
    /** Shows the lyrics this much later than now. */
    val onOffset: (Long) -> Unit = {},
    val onOffsetReset: () -> Unit = {},
    /** Opens the search for other lyrics. */
    val onSearch: () -> Unit = {},
    /** The lines the user likes, and what adds one or takes it out. */
    val favorites: Flow<Set<FavoriteId>> = emptyFlow(),
    val onFavorite: (FavoriteLine) -> Unit = {},
    val onEdgeLight: (EdgeLightLook) -> Unit = {},
)

/**
 * Whether to open in the tunnel view when the user has not chosen: only on devices that look able to run it smoothly.
 * The tunnel also measures its own frame rate and falls back to the list if it stutters.
 */
fun tunnelByDefault(motion: Boolean, dataSaver: Boolean, cores: Int, memoryBytes: Long, slow: Boolean): Boolean =
    // A "4 GB" device reports a little less, as the system keeps some for itself.
    motion && !dataSaver && !slow && cores >= 6 && memoryBytes >= 3_500_000_000L

@Composable
private fun rememberTunnelByDefault(motion: Boolean, slow: Boolean): Boolean {
    val context = LocalContext.current
    return remember(context, motion, slow) {
        val memory = ActivityManager.MemoryInfo().also { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }
        val network = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val saver = network.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        tunnelByDefault(motion, saver, Runtime.getRuntime().availableProcessors(), memory.totalMem, slow)
    }
}

/** Whether lyrics show in the tunnel: the user's choice, or else what suits the device. */
@Composable
fun rememberTunnel(settings: LyriSettings, motion: Boolean): Boolean {
    val automatic = rememberTunnelByDefault(motion, settings.tunnelSlow)
    return settings.tunnel ?: automatic
}

/** Timed lyrics as a list or a tunnel. */
@Composable
fun TimedLyrics(
    lyrics: LyricsUiState.Timed,
    positionProvider: () -> Long,
    settings: LyriSettings,
    tunnel: Boolean,
    onTunnelSlow: () -> Unit,
    motion: Boolean,
    accent: Color,
    sky: TunnelSky,
    modifier: Modifier = Modifier,
    listWidth: Dp = Dp.Unspecified,
    onSeek: ((Long) -> Unit)? = null,
    /** What to offer for the lines that the user picked in the list. */
    picked: (@Composable (lines: List<LyricRow.Line>, onClose: () -> Unit) -> Unit)? = null,
) {
    val lines = remember(lyrics.rows) { lyrics.rows.filterIsInstance<LyricRow.Line>() }
    val description = stringResource(R.string.tunnel_description) + "\n" + remember(lines) { lines.joinToString("\n") { it.line.text } }
    val timing = remember(lines) { lines.map { it.line }.timing }
    val touches = remember { LyricsTouches() }
    val picks = remember(lyrics.rows) { LinePicks() }
    LaunchedEffect(tunnel, picks) { if (tunnel) picks.clear() }
    BackHandler(picks.open) { picks.clear() }
    Box(modifier.then(touches.modifier)) {
        Crossfade(tunnel && lyrics.tunnel.isNotEmpty(), animationSpec = tween(420), label = "view") { flying ->
            if (flying) Box {
                TunnelLyrics(
                    lyrics.tunnel, lyrics.themes, positionProvider, sky, accent, motion, settings.particles, description,
                    Modifier.fillMaxSize(), onSlow = if (settings.tunnel == null) onTunnelSlow else null,
                )
                // The last words have flown past by then.
                val position by rememberUpdatedState(positionProvider)
                val over by remember(lyrics.tunnel) { derivedStateOf { position() > lyrics.tunnel.maxOf { it.endMs } + CREDITS_AFTER_MS } }
                if (over) LyricsCredits(lyrics.writers, lyrics.origin, timing, accent, motion, Modifier.align(Alignment.Center).padding(24.dp), lyrics.translated.isNotEmpty())
            } else LyricsList(
                lyrics.rows, positionProvider, Modifier.fillMaxSize(), lyrics.themes, accent, motion, settings.particles, listWidth, onSeek, lyrics.romanized, lyrics.translated, picks.takeIf { picked != null },
            ) { LyricsCredits(lyrics.writers, lyrics.origin, timing, accent, motion, Modifier.padding(top = 40.dp), lyrics.translated.isNotEmpty()) }
        }
        Box(if (tunnel || !listWidth.isSpecified) Modifier.matchParentSize() else Modifier.width(listWidth).fillMaxHeight()) {
            if (picks.open) Box(Modifier.align(Alignment.BottomCenter)) { picked?.invoke(picks.lines(lyrics.rows), picks::clear) }
            else ModeNotice(timing, motion, accent, touches, Modifier.align(Alignment.BottomCenter))
        }
    }
}

private const val CREDITS_AFTER_MS = 900L

/** What [LyricsControls] show and change. [timed] is false for lyrics that have only one view. */
class LyricsControlsState(
    val timed: Boolean,
    val tunnel: Boolean,
    val fullscreen: Boolean,
    val settings: LyriSettings,
    val actions: LyricsActions,
    val accent: Color,
    val onFullscreen: (Boolean) -> Unit,
)

/**
 * The buttons in the top bar that change how the lyrics are shown. Each keeps its place whatever the view, so none moves
 * under the finger: the tunnel's switch is always last, beside it is what the open view offers, and full screen, which only
 * the tunnel has, comes and goes at the free end.
 */
@Composable
fun LyricsControls(state: LyricsControlsState) {
    val settings = state.settings
    Row(verticalAlignment = Alignment.CenterVertically) {
        FadingButton(state.tunnel) {
            BarButton(
                if (state.fullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen,
                stringResource(if (state.fullscreen) R.string.tunnel_fullscreen_exit else R.string.tunnel_fullscreen),
                { state.onFullscreen(!state.fullscreen) }, state.fullscreen, state.accent,
            )
        }
        Spacer(Modifier.width(BarGap))
        // In full screen there are no details to show, but the button keeps its place.
        BarButton(
            R.drawable.ic_song_info, stringResource(R.string.song_info), { state.actions.onSongInfo(!settings.songInfo) }, settings.songInfo, state.accent,
            enabled = !state.fullscreen,
        )
        Spacer(Modifier.width(BarGap))
        EdgeLightButton(state)
        // Lyrics with only one view have neither of these.
        AnimatedVisibility(
            state.timed || state.tunnel,
            enter = fadeIn(tween(BAR_FADE_MS)) + expandHorizontally(tween(260)), exit = fadeOut(tween(BAR_FADE_MS)) + shrinkHorizontally(tween(260)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Crossfade(state.tunnel, Modifier.padding(start = BarGap).size(BarButtonSize), tween(BAR_FADE_MS), label = "view's button") { tunnel ->
                    if (tunnel) BackdropButton(state)
                    else BarButton(R.drawable.ic_star_sync, stringResource(R.string.star_sync), { state.actions.onStarSync(!settings.starSync) }, settings.starSync, state.accent)
                }
                Spacer(Modifier.width(BarGap))
                BarButton(R.drawable.ic_tunnel, stringResource(R.string.tunnel_view), { state.actions.onTunnel(!state.tunnel) }, state.tunnel, state.accent)
            }
        }
    }
}

@Composable
private fun EdgeLightButton(state: LyricsControlsState) = BubbleButton(
    R.drawable.ic_edge_light, stringResource(R.string.settings_edge_light), state.settings.edgeLight != EdgeLight.Off, state.accent,
) { EdgeLightChoices(state.settings.edgeLightLook, state.actions.onEdgeLight, state.accent) }

@Composable
private fun BackdropButton(state: LyricsControlsState) {
    val backdrop = state.settings.tunnelBackdrop
    BubbleButton(backdrop.icon, stringResource(R.string.tunnel_backdrop, stringResource(backdrop.label)), null, state.accent) {
        BackdropChoices(backdrop, state.actions.onBackdrop, state.accent)
    }
}

/** A button of the top bar that opens a bubble with [choices]. */
@Composable
private fun BubbleButton(icon: Int, label: String, pressed: Boolean?, accent: Color, choices: @Composable () -> Unit) {
    val chrome = LocalLyriChrome.current
    var open by remember { mutableStateOf(false) }
    // The bar would leave full screen after a while, and take the bubble with it.
    if (open) DisposableEffect(chrome) {
        chrome?.holdsBar = true
        onDispose { chrome?.holdsBar = false }
    }
    Box {
        BarButton(icon, label, { open = true }, pressed, accent)
        CompositionLocalProvider(LocalContentColor provides if (chrome?.dark == true) Color.White else MaterialTheme.colorScheme.onSurface) {
            ControlBubble(open, accent, rememberMotionAllowed(particles = true), { open = false }, choices)
        }
    }
}

@Composable
private fun FadingButton(shown: Boolean, button: @Composable () -> Unit) =
    AnimatedVisibility(shown, enter = fadeIn(tween(BAR_FADE_MS)), exit = fadeOut(tween(BAR_FADE_MS))) { button() }

private const val BAR_FADE_MS = 220
private val BarGap = 8.dp

val TunnelBackdrop.label: Int get() = when (this) {
    TunnelBackdrop.Album -> R.string.tunnel_backdrop_album
    TunnelBackdrop.Tint -> R.string.tunnel_backdrop_tint
    TunnelBackdrop.Amoled -> R.string.tunnel_backdrop_amoled
}

internal val TunnelBackdrop.icon: Int get() = when (this) {
    TunnelBackdrop.Album -> R.drawable.ic_backdrop_album
    TunnelBackdrop.Tint -> R.drawable.ic_backdrop_tint
    TunnelBackdrop.Amoled -> R.drawable.ic_backdrop_amoled
}

/** Counts the touches of the lyrics, without taking them. */
@Stable
internal class LyricsTouches {
    /** One more as a finger comes and as the last one goes. */
    var count by mutableIntStateOf(0); private set
    var held = false; private set

    val modifier = Modifier.pointerInput(this) {
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                if (down != held) {
                    held = down
                    count++
                }
            }
        }
    }
}

/** Says how the lyrics are timed: for a few seconds once they are there, and again whenever they are touched or scrolled. */
@Composable
internal fun ModeNotice(timing: LyricsTiming, motion: Boolean, accent: Color, touches: LyricsTouches, modifier: Modifier = Modifier) {
    var shown by remember(timing) { mutableStateOf(false) }
    LaunchedEffect(timing, touches.count) {
        shown = true
        if (touches.held) return@LaunchedEffect
        delay(NOTICE_MS)
        shown = false
    }
    val shape = RoundedCornerShape(18.dp)
    AnimatedVisibility(
        shown, modifier,
        enter = fadeIn(tween(240)) + if (motion) slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it / 2 } + scaleIn(tween(320, easing = FastOutSlowInEasing), 0.9f) else EnterTransition.None,
        exit = fadeOut(tween(320)) + if (motion) slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { it / 3 } else ExitTransition.None,
        label = "how the lyrics are timed",
    ) {
        TimingLabel(
            timing, tinted(accent), LocalTextStyle.current.copy(fontSize = 13.sp, fontWeight = FontWeight.W600, lineHeight = 16.sp),
            Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }
                .border(1.dp, accent.copy(alpha = 0.28f), shape).background(mixOklab(Night, accent, 0.2f).copy(alpha = 0.94f), shape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            size = 18.dp,
        )
    }
}

/** Shining bars in place of lyrics that are still loading. */
@Composable
fun LyricsSkeleton(motion: Boolean, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.lyrics_loading)
    val transition = rememberInfiniteTransition(label = "skeleton")
    val shine by transition.animateFloat(1f, 0f, infiniteRepeatable(tween(1600, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)), RepeatMode.Restart), label = "shine")
    val color = LocalContentColor.current
    Column(
        modifier.semantics { contentDescription = label }.padding(start = 24.dp, end = 24.dp, top = 48.dp),
        verticalArrangement = Arrangement.spacedBy(13.6.dp),
    ) {
        for (width in listOf(0.78f, 0.92f, 0.62f, 0.84f, 0.70f)) {
            Spacer(Modifier.fillMaxWidth(width).height(22.dp).drawBehind {
                // A gradient 2.3 times as wide as the bar slides across it.
                val wide = size.width * 2.3f
                val left = -(wide - size.width) * if (motion) shine else 0.5f
                drawRoundRect(
                    Brush.linearGradient(
                        0.25f to color.copy(alpha = 0.08f), 0.45f to color.copy(alpha = 0.19f), 0.65f to color.copy(alpha = 0.08f),
                        start = Offset(left, 0f), end = Offset(left + wide, size.height),
                    ),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                )
            })
        }
    }
}

/** Lyrics without timing: themed words keep their colours, and replay their effect when tapped. */
@Composable
fun PlainLyrics(lyrics: LyricsUiState.Plain, accent: Color, motion: Boolean, particles: Boolean, modifier: Modifier = Modifier) {
    val content = LocalContentColor.current
    // Romanized or translated lyrics are cut into lines, as each has its own under it.
    val whole = lyrics.romanized.isEmpty() && lyrics.translated.isEmpty()
    val pieces = remember(lyrics.text, lyrics.emphasis, whole) {
        if (whole) return@remember listOf(plainPiece(lyrics, 0, lyrics.text.length))
        var start = 0
        lyrics.text.split('\n').map { line -> plainPiece(lyrics, start, start + line.length).also { start += line.length + 1 } }
    }
    val sheet = rememberMotionSheet()
    val symbols = remember(sheet, particles) { sheet?.takeIf { particles }?.let(::SymbolPainter) }
    val colors = sungColors(accent)
    val type = leadType()
    var preview by remember(lyrics.text) { mutableStateOf<Triple<Int, Int, Long>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(preview) {
        val (_, _, started) = preview ?: return@LaunchedEffect
        while (SystemClock.uptimeMillis() - started < PREVIEW_MS) withFrameNanos { tick++ }
        preview = null
    }
    val touches = remember { LyricsTouches() }
    Box(modifier.then(touches.modifier)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 48.dp, bottom = 56.dp)) {
            pieces.forEachIndexed { index, piece ->
                val palettes = remember(piece, content) { piece.cues.map { lyrics.themes[it.theme]?.palette()?.readableOn(content) } }
                SungText(
                    piece, type, palettes, symbols,
                    frame = {
                        tick // drawn again on every frame of a replay
                        val replay = preview?.takeIf { it.first == index }?.let { (_, effect, started) -> RunningPreview(effect, (SystemClock.uptimeMillis() - started).toFloat(), motion) }
                        SungFrame(colors, base = colors.sung, static = true, preview = replay, motion = motion)
                    },
                    Modifier.fillMaxWidth(),
                ) { preview = Triple(index, it, SystemClock.uptimeMillis()) }
                if (!whole) Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    UnderLine(piece.text, lyrics.romanized, type, Modifier.fillMaxWidth())
                    UnderLine(piece.text, lyrics.translated, type, Modifier.fillMaxWidth())
                }
            }
            LyricsCredits(lyrics.writers, lyrics.origin, LyricsTiming.Plain, accent, motion, Modifier.padding(top = 40.dp), lyrics.translated.isNotEmpty())
        }
        ModeNotice(LyricsTiming.Plain, motion, accent, touches, Modifier.align(Alignment.BottomCenter))
    }
}

/** The part of [lyrics] from [start] until [end] with its themed words. */
private fun plainPiece(lyrics: LyricsUiState.Plain, start: Int, end: Int): SungModel {
    val cues = lyrics.emphasis.filter { it.start >= start && it.end <= end }
        .map { Cue(it.start - start, it.end - start, it.theme, 0, Long.MAX_VALUE, automatic = false, particles = false) }
    val effects = lyrics.effects.filter { it.first >= start && it.last < end }.map { it.first - start..it.last - start }
    return SungModel(LyricLine(lyrics.text.substring(start, end), 0, Long.MAX_VALUE), cues, effects, lyrics.themes)
}
