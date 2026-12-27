package com.lechixy.lyri.screens.nowplaying.tunnel

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.settings.TunnelBackdrop
import com.lechixy.lyri.data.settings.TunnelWords
import com.lechixy.lyri.data.tunnel.TunnelUnit
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.EmphasisLevels
import com.lechixy.lyri.screens.nowplaying.EmphasisPalette
import com.lechixy.lyri.screens.nowplaying.LocalLyricScale
import com.lechixy.lyri.screens.nowplaying.UnsungGrey
import com.lechixy.lyri.screens.nowplaying.mixSrgb
import com.lechixy.lyri.screens.nowplaying.motion.BURST_TAIL_MS
import com.lechixy.lyri.screens.nowplaying.motion.LATE_START_MS
import com.lechixy.lyri.screens.nowplaying.motion.MINIMUM_BURST_MS
import com.lechixy.lyri.screens.nowplaying.motion.MotionSheet
import com.lechixy.lyri.screens.nowplaying.motion.SymbolPainter
import com.lechixy.lyri.screens.nowplaying.motion.blurRadius
import com.lechixy.lyri.screens.nowplaying.motion.burstDurationMs
import com.lechixy.lyri.screens.nowplaying.motion.onsetMs
import com.lechixy.lyri.screens.nowplaying.motion.rememberMotionSheet
import com.lechixy.lyri.screens.nowplaying.palette
import com.lechixy.lyri.screens.nowplaying.sung.RunningBurst
import com.lechixy.lyri.screens.nowplaying.sung.SungColors
import com.lechixy.lyri.screens.nowplaying.sung.SungFrame
import com.lechixy.lyri.screens.nowplaying.sung.SungLayout
import com.lechixy.lyri.screens.nowplaying.sung.SungModel
import com.lechixy.lyri.screens.nowplaying.sung.SungPainter
import com.lechixy.lyri.screens.nowplaying.sung.SungType
import com.lechixy.lyri.screens.nowplaying.Mood
import com.lechixy.lyri.screens.nowplaying.weather.FlyingWeather
import com.lechixy.lyri.screens.nowplaying.weather.rememberFlyingPainter
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val Night = Color(0xFF05060B)
private val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** CSS `saturate(1.2) brightness(0.55)`. */
private val CoverFilter = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToSaturation(1.2f)
    timesAssign(ColorMatrix().apply { setToScale(0.55f, 0.55f, 0.55f, 1f) })
})

/** The themes, colours and symbols that units are drawn with. */
private class TunnelLook(val themes: Map<String, ThemeStyle>, sheet: MotionSheet?, val motion: Boolean, val particles: Boolean) {
    /** Follows the album's accent, which glides from one song's to the next. */
    var colors = SungColors(Color.White, UnsungGrey, UnsungGrey, Color.White)
    val symbols = sheet?.let(::SymbolPainter)
}

/** One unit ready to draw: its text laid out, and the layer that holds its last drawing. */
private class TunnelItem(val unit: TunnelUnit, val layout: SungLayout, val palettes: List<EmphasisPalette?>, val layer: GraphicsLayer) {
    val levels = EmphasisLevels(1)
    /** What the layer shows: 0 before the unit is sung, 1 while it changes, 2 after it settled; -1 nothing yet. */
    var phase = -1
    private var burstAtMs = 0L
    private var burstMs = 0f

    fun burst(nowMs: Long, durationMs: Float) {
        burstAtMs = nowMs
        burstMs = durationMs
    }

    /** What runs on the unit; it plays to its end, also when the next unit is sung. */
    fun running(nowMs: Long): RunningBurst? =
        if (burstMs > 0 && nowMs - burstAtMs < burstMs + BURST_TAIL_MS) RunningBurst(0, (nowMs - burstAtMs).toFloat(), burstMs) else null
}

/** Everything drawn on the stage, kept from frame to frame. */
private class TunnelScene(private val units: List<TunnelUnit>, private val look: TunnelLook, private val graphics: GraphicsContext, val flight: TunnelFlight) {
    private val items = HashMap<Int, TunnelItem>()
    private val painter = SungPainter(look.symbols)
    private var type = SungType(1f, 720, -0.025f, 1.15f)
    private var density = 0f
    /** How much larger the words are drawn than they were laid out. */
    private var zoom = 1f
    private var position = 0L
    private var clockMs = 0L
    private var shownUnit = -1

    fun advance(positionMs: Long, timeMs: Double, dtMs: Double, size: IntSize, density: Float, scale: Float) {
        val width = size.width / density
        val height = size.height / density
        if (width <= 0 || height <= 0) return
        // While the stage changes its size, as on the way to full screen, the words laid out before are drawn larger or
        // smaller; laying all of them out again on every frame would make it stutter.
        val sizePx = tunnelFontSize(width.toDouble(), height.toDouble()).toFloat() * scale * density
        zoom = sizePx / type.sizePx
        if (this.density != density || zoom !in 0.5f..2f) {
            release()
            this.density = density
            type = type.copy(sizePx = sizePx)
            zoom = 1f
        }
        position = positionMs
        clockMs = SystemClock.uptimeMillis()
        flight.frame(positionMs, timeMs, dtMs, width.toDouble(), height.toDouble(), !look.motion) { index ->
            val layout = item(index).layout
            UnitSize(layout.textWidth * zoom / density.toDouble(), layout.height * zoom / density.toDouble(), width.toDouble())
        }
        val kept = flight.kept
        items.entries.removeAll { (index, item) -> (index !in kept).also { gone -> if (gone) graphics.releaseGraphicsLayer(item.layer) } }
        showCue()
    }

    private fun item(index: Int): TunnelItem = items.getOrPut(index) {
        val unit = units[index]
        val cues = listOfNotNull(unit.cue)
        val model = SungModel(LyricLine(unit.text, unit.startMs, unit.endMs, unit.words), cues, styles = look.themes, accents = unit.accents)
        val unitType = if (unit.backing) type.copy(sizePx = type.sizePx * 0.58f) else type
        TunnelItem(unit, SungLayout(model, unitType, 0f, wrap = false), cues.map { look.themes[it.theme]?.palette() }, graphics.createGraphicsLayer())
    }

    /** Themes light up and burst while their phrase is sung, as in the list. */
    private fun showCue() {
        val cue = units.getOrNull(flight.active)?.cue?.takeIf { it.automatic && it.startMs <= position && position < it.endMs }
        val index = if (cue != null) flight.active else -1
        if (index == shownUnit) return
        shownUnit = index
        if (cue == null || !look.motion || !look.particles) return
        val remaining = cue.endMs - position
        val item = item(index)
        if (look.themes[cue.theme]?.motion == "connector") item.burst(clockMs, onsetMs(remaining) * 1.9f)
        else if (cue.particles && remaining >= MINIMUM_BURST_MS && position - cue.startMs < LATE_START_MS) item.burst(clockMs, burstDurationMs(remaining).toFloat())
    }

    fun DrawScope.drawUnits() {
        for (placement in flight.placements) {
            val item = items[placement.index] ?: continue
            val unit = item.unit
            val lit = placement.index == shownUnit
            item.levels.update(if (lit) 0 else null, (unit.cue?.endMs ?: 0) - position, clockMs)
            val burst = item.running(clockMs)
            val phase = if (burst != null) 1 else if (position < unit.startMs) 0 else if (position <= unit.endMs + SETTLE_MS) 1 else 2
            val pad = 1.6f * item.layout.em
            if (phase == 1 || item.phase != phase) {
                item.phase = phase
                val size = IntSize((item.layout.textWidth + 2 * pad).toInt() + 1, (item.layout.height + 2 * pad).toInt() + 1)
                val frame = SungFrame(look.colors, active = true, positionMs = position, level = { item.levels[0] }, bursts = listOfNotNull(burst), motion = look.motion)
                item.layer.record(this, layoutDirection, size) {
                    translate(pad, pad) { painter.run { draw(item.layout, frame, item.palettes) } }
                }
            }
            val layer = item.layer
            layer.alpha = placement.alpha.toFloat().coerceIn(0f, 1f)
            // Without blur each draw takes the alpha itself, so symbols flying past the layer's edge are not cut.
            val blurPx = blurRadius((placement.blur * density).toFloat())
            val blurred = blurSupported && blurPx > 0.1f
            layer.compositingStrategy = if (blurred) CompositingStrategy.Offscreen else CompositingStrategy.ModulateAlpha
            layer.renderEffect = if (blurred) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
            layer.pivotOffset = Offset(pad + item.layout.textWidth / 2, pad + item.layout.height / 2)
            layer.scaleX = placement.scale.toFloat() * zoom
            layer.scaleY = layer.scaleX
            layer.rotationZ = placement.turn.toFloat()
            layer.translationX = (placement.x * density).toFloat() - layer.pivotOffset.x
            layer.translationY = (placement.y * density).toFloat() - layer.pivotOffset.y
            drawLayer(layer)
        }
    }

    fun release() {
        items.values.forEach { graphics.releaseGraphicsLayer(it.layer) }
        items.clear()
    }
}

/**
 * What the words of the tunnel and the sky behind them share: the camera, and where the words' [stage] is in the window.
 * It outlives a song, so the stars fly on while the next song's words arrive.
 */
@Stable
class TunnelSky {
    internal val stars = StarTunnel()
    internal var flight = TunnelFlight(emptyList())
        private set
    private var ridden = false
    /** The words' stage in the window, in pixels. */
    var stage by mutableStateOf(Rect.Zero)

    /** Starts the flight through a song's [units] from where the camera is. */
    internal fun board(units: List<TunnelUnit>, words: TunnelWords): TunnelFlight = (if (words == TunnelWords.Lines) LineFlight(units, flight) else TunnelFlight(units, flight)).also {
        flight = it
        ridden = true
    }

    internal fun leave(left: TunnelFlight) {
        if (flight !== left) return
        flight = TunnelFlight(emptyList(), left)
        ridden = false
    }

    /** Moves the stars, and the camera too while no words do. */
    internal fun frame(timeMs: Double, dtMs: Double, window: Size, density: Float, reduceMotion: Boolean, paused: Boolean) {
        val stage = if (stage.isEmpty) Rect(Offset.Zero, window) else stage
        if (window.width <= 0 || window.height <= 0) return
        val width = stage.width / density.toDouble()
        val height = stage.height / density.toDouble()
        if (!ridden) flight.frame(0, timeMs, dtMs, width, height, reduceMotion) { UnitSize(1.0, 1.0, width) }
        val left = -stage.left / density.toDouble()
        val top = -stage.top / density.toDouble()
        stars.frame(dtMs, flight, width, height, SkyBounds(left, top, left + window.width / density, top + window.height / density), reduceMotion, paused)
    }
}

/**
 * Lyrics flying toward the reader, or building up line by line, as the [units] were made for. They draw no background: [TunnelBackground] fills the window behind them.
 * [onSlow] is called once if the device cannot keep it smooth.
 */
@Composable
fun TunnelLyrics(
    units: List<TunnelUnit>,
    themes: Map<String, ThemeStyle>,
    positionProvider: () -> Long,
    sky: TunnelSky,
    accent: Color,
    motionAllowed: Boolean,
    particles: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    words: TunnelWords = TunnelWords.Flying,
    onSlow: (() -> Unit)? = null,
) {
    val sheet = rememberMotionSheet()
    val graphics = LocalGraphicsContext.current
    val density = LocalDensity.current.density
    val scale = LocalLyricScale.current
    val look = remember(themes, sheet, motionAllowed, particles) { TunnelLook(themes, sheet, motionAllowed, particles) }
    SideEffect { look.colors = SungColors(Color.White, UnsungGrey, UnsungGrey, accent) }
    val flight = remember(units, words, sky) { sky.board(units, words) }
    DisposableEffect(flight) { onDispose { sky.leave(flight) } }
    val scene = remember(flight, look, graphics) { TunnelScene(units, look, graphics, flight) }
    DisposableEffect(scene) { onDispose { scene.release() } }
    val position by rememberUpdatedState(positionProvider)
    val slow by rememberUpdatedState(onSlow)
    var frame by remember { mutableIntStateOf(0) }
    val size = remember { mutableStateOf(IntSize.Zero) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(scene, lifecycle, density, scale) {
        val probe = SpeedProbe()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previous = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                val gap = (now - previous) / 1e6
                previous = now
                if (slow != null && probe.add(gap)) slow?.invoke()
                scene.advance(position(), now / 1e6, gap, size.value, density, scale)
                frame++
            }
        }
    }
    Canvas(modifier.onSizeChanged { size.value = it }.semantics { contentDescription = description }) {
        frame
        scene.run { drawUnits() }
    }
}

/**
 * The tunnel around the words: the cover or its colours, darkening away from the light at its end, and the stars.
 * [share] is how far the tunnel has opened, 0 to 1; the stars grow from points into streaks with it. While the music is
 * [paused] they hardly move. In rain or snow the [weather] comes in their place.
 */
@Composable
internal fun TunnelBackground(
    sky: TunnelSky,
    album: AlbumColors,
    cover: ImageBitmap?,
    backdrop: TunnelBackdrop,
    motionAllowed: Boolean,
    share: () -> Float,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    weather: FlyingWeather? = null,
) {
    val still by rememberUpdatedState(paused)
    val density = LocalDensity.current.density
    var frame by remember { mutableIntStateOf(0) }
    val size = remember { mutableStateOf(IntSize.Zero) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(sky, lifecycle, density, motionAllowed) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previous = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                sky.frame(now / 1e6, (now - previous) / 1e6, size.value.toSize(), density, !motionAllowed, still)
                previous = now
                frame++
            }
        }
    }
    val black = backdrop == TunnelBackdrop.Amoled
    val streaks = remember(album) { StreakPainter(album) }
    val flying = rememberFlyingPainter(weather?.mood, album)
    Box(modifier.onSizeChanged { size.value = it }.clipToBounds()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = share() }.background(if (black) Color.Black else Night)) {
            Crossfade(if (backdrop == TunnelBackdrop.Album) cover else null, animationSpec = tween(700), label = "tunnel cover") { shown ->
                // The backdrop drifts against the camera; in the gaps the cover blurs further, so the focus moves to the stars.
                val drift = Modifier.fillMaxSize().graphicsLayer {
                    frame
                    translationX = (-sky.flight.viewX * 0.15 * density).toFloat()
                    translationY = (-sky.flight.viewY * 0.15 * density).toFloat()
                    scaleX = 1.15f
                    scaleY = 1.15f
                    if (shown != null && blurSupported) {
                        val radius = blurRadius((14 + sky.flight.warp * 18).roundToInt() * density)
                        renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    }
                }
                if (shown != null) Image(shown, null, drift, contentScale = ContentScale.Crop, colorFilter = CoverFilter)
                else if (!black) Canvas(drift) { drawTint(album) }
            }
            if (!black) Canvas(Modifier.fillMaxSize()) {
                val stage = if (sky.stage.isEmpty) Rect(Offset.Zero, this.size) else sky.stage
                val light = Offset((stage.left + stage.width / 2) / this.size.width, (stage.top + stage.height * 0.32f) / this.size.height)
                ellipse(light, this.size, 0f to Night.copy(alpha = 0f), 0.18f to Night.copy(alpha = 0f), 0.72f to Night.copy(alpha = 0.7f), 1f to Night)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            frame
            val stage = if (sky.stage.isEmpty) Rect(Offset.Zero, this.size) else sky.stage
            translate(stage.left, stage.top) {
                rotate(sky.flight.tilt.toFloat(), Offset(stage.width / 2, stage.height / 2)) {
                    val instead = weather?.strength?.invoke() ?: 0f
                    if (instead < 1) streaks.run { draw(sky.stars.streaks, share(), 1 - instead) }
                    if (instead > 0) flying?.run {
                        val amount = weather?.amount ?: 1f
                        if (mood == Mood.Rain) drawRain(sky.stars.rained, Rect(Offset(-stage.left, -stage.top), size.value.toSize()), Offset(stage.width / 2, stage.height * 0.4f), share() * instead, amount)
                        else drawSnow(sky.stars.streaks, Offset(stage.width / 2, stage.height * 0.32f), share() * instead, amount)
                    }
                }
            }
        }
    }
}

/** A dark wash of the album's colours, for tracks without a cover or when chosen. */
private fun DrawScope.drawTint(album: AlbumColors) {
    val outer = Size(size.width * 1.16f, size.height * 1.16f)
    translate(-size.width * 0.08f, -size.height * 0.08f) {
        fun wash(x: Float, y: Float, color: Color, alpha: Float, end: Float) =
            ellipse(Offset(x, y), outer, 0f to color.copy(alpha = alpha), end to color.copy(alpha = 0f))
        drawRect(Night, size = outer)
        wash(0.70f, 0.18f, album.tertiary, 0.14f, 0.55f)
        wash(0.76f, 0.78f, album.secondary, 0.22f, 0.64f)
        wash(0.28f, 0.22f, album.primary, 0.26f, 0.62f)
    }
}

/** CSS `radial-gradient(ellipse at …)`: reaching the farthest corner of [box]. */
private fun DrawScope.ellipse(at: Offset, box: Size, vararg stops: Pair<Float, Color>) {
    val centre = Offset(at.x * box.width, at.y * box.height)
    val radiusX = max(centre.x, box.width - centre.x) * sqrt(2f)
    val radiusY = max(centre.y, box.height - centre.y) * sqrt(2f)
    val squash = radiusY / radiusX
    withTransform({ scale(1f, squash, Offset.Zero) }) {
        drawRect(Brush.radialGradient(*stops, center = Offset(centre.x, centre.y / squash), radius = radiusX), size = Size(box.width, box.height / squash))
    }
}

/** Draws the streaks, each from one album colour at its tail into a brighter neighbour at its head. */
private class StreakPainter(album: AlbumColors) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val stops = album.list.mapIndexed { tint, color ->
        intArrayOf(album.list[(tint + 1) % 3].copy(alpha = 0f).toArgb(), color.copy(alpha = 0.8f).toArgb(), mixSrgb(color, Color.White, 0.45f).toArgb())
    }
    private val at = floatArrayOf(0f, 0.55f, 1f)

    /** [share] of each streak's length and brightness, which is also [strong]. */
    fun DrawScope.draw(streaks: List<StarStreak>, share: Float, strong: Float) = drawIntoCanvas { canvas ->
        for (streak in streaks) {
            val x2 = streak.headX * density + 0.01f
            val y2 = streak.headY * density
            val x1 = x2 + (streak.tailX * density - x2) * share
            val y1 = y2 + (streak.tailY * density - y2) * share
            paint.shader = LinearGradient(x1, y1, x2, y2, stops[streak.tint], at, Shader.TileMode.CLAMP)
            paint.alpha = (streak.alpha * share * strong * 255).toInt()
            paint.strokeWidth = streak.width * density
            canvas.nativeCanvas.drawLine(x1, y1, x2, y2, paint)
        }
    }
}
