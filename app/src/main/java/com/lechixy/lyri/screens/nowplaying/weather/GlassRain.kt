package com.lechixy.lyri.screens.nowplaying.weather

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.DefaultAlbumColors
import com.lechixy.lyri.screens.nowplaying.mixSrgb
import com.lechixy.lyri.screens.nowplaying.scattered
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Rain, as a scene: it falls in waves behind the lyrics, splashes on the ground, lights up now and then, and a few large
 * drops lie on the window. Those are first drawn as a map: red and green say which way the water leans, blue how high it
 * is, and alpha how much of it there is, so that drops that come close flow together. The lens then turns the map into
 * clear water: the page is seen through it, and only its edge, its shine and the light that it gathers are drawn.
 */

private const val LENS = """
uniform shader drops;
uniform float3 glow;

half4 main(float2 at) {
    half4 map = drops.eval(at);
    if (map.a < 0.02) return half4(0.0);
    float3 water = float3(map.rgb / map.a);
    float2 lean = water.rg * 2.0 - 1.0;
    float amount = min(length(lean), 1.0);
    float2 way = lean / max(length(lean), 0.001);
    float sine = sin(amount * 1.5708);
    float cosine = cos(amount * 1.5708);

    // Toward its edge water leads the light away, and a little of it at the top, under the bright sky.
    float dark = 0.66 * pow(1.0 - cosine, 2.4) + 0.2 * amount * max(-way.y, 0.0);
    // The light above, on the near side, and gathered by the drop on the far side, where its colours part.
    float shine = 0.92 * smoothstep(0.952, 0.985, dot(float3(way * sine, cosine), float3(-0.31, -0.58, 0.753)));
    float far = max(dot(way, float2(0.35, 0.937)), 0.0);
    float3 ring = 1.0 - smoothstep(0.0, 0.2, abs(float3(sine) - float3(0.72, 0.77, 0.82)));
    float3 light = float3(shine) + ring * far * far * 0.4 + glow * (0.05 + 0.3 * far * smoothstep(0.1, 0.8, amount));
    light = clamp(light, 0.0, 1.0);
    half4 wet = half4(half3(light), half(clamp(dark + max(light.r, max(light.g, light.b)), 0.0, 1.0)));

    // The edge is one pixel wide, however large the drop is.
    float slope = abs(float(drops.eval(at + float2(1.0, 0.0)).a - map.a)) + abs(float(drops.eval(at + float2(0.0, 1.0)).a - map.a));
    half solid = half(clamp((float(map.a) - 0.5) / max(slope, 0.02) + 0.5, 0.0, 1.0));
    // Next to a drop the glass is in its shadow; where one ran it is wet.
    half isDrop = half(smoothstep(0.2, 0.45, water.b));
    half4 dry = mix(half4(half3(glow * 0.2), 0.2) * map.a, half4(0.0, 0.0, 0.0, map.a * 0.36), isDrop);
    return mix(dry, wet, solid);
}
"""

private const val CELL = 128
private const val SHAPES = 8
/** The first ones lie still; then come one that hangs and one that runs. */
private const val LYING = 6
private val Shapes = List(SHAPES) { sprite(it, 0, CELL) }
private val Film = sprite(0, 1, CELL)
internal val Streak = sprite(1, 1, CELL)
private val Ring = sprite(2, 1, CELL)
private val Droplet = sprite(3, 1, CELL)
/** A drop's picture reaches this much further than the drop. */
private const val HALO = 1.28f

private var held = WeakReference<Bitmap>(null)

/** All the pictures of rain; whoever shows some at the same time shares them. */
@Synchronized
internal fun rainSheet(): Bitmap = held.get() ?: drawRainSheet().also { held = WeakReference(it) }

/** Drops of several shapes as the lens reads them, then the wet way behind one, a falling streak, a ring on water and a droplet. */
private fun drawRainSheet(): Bitmap {
    val pixels = IntArray(CELL * SHAPES * CELL * 2)
    fun put(column: Int, row: Int, color: (x: Float, y: Float) -> Int) {
        for (y in 0 until CELL) for (x in 0 until CELL) {
            pixels[(row * CELL + y) * CELL * SHAPES + column * CELL + x] = color((x + 0.5f) / CELL * 2 - 1, (y + 0.5f) / CELL * 2 - 1)
        }
    }
    for (shape in 0 until SHAPES) put(shape, 0) { px, py ->
        val x = px * HALO
        val y = py * HALO
        val turn = atan2(y, x)
        // Water that lies still is never quite round; the one that runs has a narrow back.
        val round = when (shape) {
            0 -> 0.965f + 0.03f * sin(2 * turn + 0.7f) + 0.02f * sin(3 * turn + 2)
            1 -> 0.95f + 0.045f * sin(2 * turn + 2.4f) + 0.025f * sin(5 * turn)
            2 -> 0.89f + 0.09f * sin(2 * turn + 1.1f) + 0.05f * sin(3 * turn + 0.4f)
            3 -> 0.88f + 0.07f * sin(3 * turn + 2.6f) + 0.06f * sin(2 * turn + 4) + 0.03f * sin(5 * turn + 1)
            4 -> 0.89f + 0.1f * sin(2 * turn + 3.6f) + 0.03f * sin(4 * turn)
            5 -> 0.91f + 0.05f * sin(turn + 1) + 0.06f * sin(3 * turn)
            LYING -> 0.95f + 0.05f * sin(turn)
            else -> 1 - 0.30f * max(0f, -sin(turn)).let { it * it }
        }
        val out = distance(x, y) / round
        val lean = dropLean(out)
        val length = distance(x, y).coerceAtLeast(1e-4f)
        val high = 0.55f + 0.45f * sqrt((1 - out * out).coerceAtLeast(0f))
        argb(((HALO - out) / (2 * (HALO - 1))).coerceIn(0f, 1f), 0.5f + 0.5f * lean * x / length, 0.5f + 0.5f * lean * y / length, high)
    }
    put(0, 1) { x, _ -> argb((1 - x * x).coerceAtLeast(0f), 0.5f + 0.1f * x, 0.5f, 0f) }
    // Faint at its tail, brightest shortly before its head.
    put(1, 1) { x, y ->
        val along = (y + 1) / 2
        argb((1 - abs(x)).let { it * it } * along * along * ((1 - along) / 0.08f).coerceAtMost(1f), 1f, 1f, 1f)
    }
    put(2, 1) { x, y ->
        val out = distance(x, y)
        val rim = (1 - abs(out - 0.84f) / 0.12f).coerceAtLeast(0f)
        val inner = 0.4f * (1 - abs(out - 0.5f) / 0.1f).coerceAtLeast(0f)
        argb(max(rim, inner), 1f, 1f, 1f)
    }
    put(3, 1) { x, y -> argb((1.25f * (1 - distance(x, y))).coerceIn(0f, 1f), 1f, 1f, 1f) }
    return Bitmap.createBitmap(pixels, CELL * SHAPES, CELL * 2, Bitmap.Config.ARGB_8888)
}

internal fun argb(alpha: Float, red: Float, green: Float, blue: Float): Int {
    fun part(value: Float) = (value.coerceIn(0f, 1f) * 255).roundToInt()
    return (part(alpha) shl 24) or (part(red) shl 16) or (part(green) shl 8) or part(blue)
}

/** The lens draws at most this many pixels; on a larger screen its picture is stretched, which water does not show. */
private const val LENS_PIXELS = 3_200_000f

internal fun lensScale(width: Int, height: Int): Float = min(1f, sqrt(LENS_PIXELS / (width.toFloat() * height).coerceAtLeast(1f)))

/** What the sizes of drops and flakes are counted in, in pixels: a dp on a phone, and more on a large window, which is seen from farther away. */
internal fun weatherUnit(size: IntSize, density: Float): Float = density * sqrt(min(size.width, size.height) / density / 440).coerceIn(1f, 1.6f)

/** The light that water gathers on a page with these [album] colours. */
internal fun rainLight(album: AlbumColors?): Color = mixSrgb((album ?: DefaultAlbumColors).primary, Color.White, 0.5f)

/**
 * Rain behind the lyrics and on the window, in the light of the [album]; an [amount] of 1 is the usual. [clock] gives the
 * seconds that it has rained for, read on every frame, as is how much of the rain is [falling].
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun GlassRain(album: AlbumColors?, clock: () -> Double, modifier: Modifier = Modifier, amount: Float = 1f, storm: Boolean = true, falling: () -> Float = { 1f }) {
    val density = LocalDensity.current.density
    var size by remember { mutableStateOf(IntSize.Zero) }
    val started = size != IntSize.Zero
    val rain by produceState<Rain?>(null, started) {
        if (started) value = withContext(Dispatchers.Default) { Rain(rainSheet(), weatherUnit(size, density).let { wetGlass(size.width / it, size.height / it, amount) }) }
    }
    val light = rainLight(album)
    val lens = remember(light) {
        val shader = RuntimeShader(LENS).apply { setFloatUniform("glow", light.red, light.green, light.blue) }
        RenderEffect.createRuntimeShaderEffect(shader, "drops").asComposeRenderEffect()
    }
    Box(modifier.onSizeChanged { size = it }) {
        val scene = rain ?: return@Box
        Canvas(Modifier.matchParentSize()) {
            val seconds = clock()
            if (storm) sky(seconds, light)
            scene.drawFall(seconds, this.size, weatherUnit(size, density), amount, falling(), light.toArgb() and 0xFFFFFF, drawContext.canvas.nativeCanvas)
        }
        val scale = lensScale(size.width, size.height)
        Canvas(
            Modifier.matchParentSize().layout { measurable, constraints ->
                val less = measurable.measure(Constraints.fixed(ceil(constraints.maxWidth * scale).toInt(), ceil(constraints.maxHeight * scale).toInt()))
                layout(constraints.maxWidth, constraints.maxHeight) { less.place(0, 0) }
            }.graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = 1 / scale
                scaleY = 1 / scale
                clip = true
                renderEffect = lens
            },
        ) {
            val unit = weatherUnit(size, density)
            scene.drawDrops(clock(), size.width / unit, size.height / unit, unit * scale, amount, drawContext.canvas.nativeCanvas)
        }
    }
}

/** Lightning behind the clouds: a soft light from above, never a white screen. */
private fun DrawScope.sky(seconds: Double, light: Color) {
    val flash = lightning(seconds)
    if (flash < 0.01f) return
    val color = mixSrgb(light, Color.White, 0.5f)
    drawRect(
        Brush.radialGradient(
            listOf(color.copy(alpha = 0.36f * flash), color.copy(alpha = 0.12f * flash), Color.Transparent),
            Offset(size.width * lightningAt(seconds), -size.height * 0.1f), size.maxDimension * 0.75f,
        ),
    )
}

private const val STREAKS = 230
private const val STREAKS_MAX = 2 * STREAKS
private const val DROP_SPRITES = 900 + TRAILS * TRAIL_POINTS

/** The rain of one window: what falls behind it and what is on it. */
private class Rain(sheet: Bitmap, private val glass: RainGlass) {
    private val drops = SpriteBatch(sheet, DROP_SPRITES)
    private val fall = SpriteBatch(sheet, STREAKS_MAX + 240)
    private val splashes = Splashes()
    private var last = Double.NaN
    private var lastFall = Double.NaN

    fun drawFall(seconds: Double, size: Size, unit: Float, amount: Float, falling: Float, color: Int, canvas: Canvas) {
        fall.clear()
        val width = size.width
        val height = size.height
        val share = (width * height / (unit * unit) / 600_000).coerceIn(0.35f, 1f) * amount
        val force = rainForce(seconds)
        val slant = rainSlant(seconds)
        val long = sqrt(1 + slant * slant)
        val all = STREAKS * share
        if (falling > 0) repeat(all.roundToInt().coerceAtMost(STREAKS_MAX)) { index ->
            // The harder it rains the more of them there are.
            val there = ((force * all - index) / (0.12f * all)).coerceIn(0f, 1f)
            if (there <= 0) return@repeat
            // Most are far away: short, slow and dim. The nearest ones rush by.
            val near = scattered(index * 7 + 2).let { it * it * it }
            val period = 1.05 - 0.6 * near
            val way = seconds / period + scattered(index * 7 + 1)
            val round = floor(way)
            val length = (24 + 150 * near) * unit
            val y = (way - round).toFloat() * (height + 2 * length) - length
            val x = scattered(index * 7 + 3 + round.toInt() * 131) * width * 1.3f - width * 0.15f + (y - height / 2) * slant
            fall.add(Streak, x, y, (0.75f + 1.3f * near) * unit, length / 2, tint(falling * there * (0.2f + 0.3f * near), color), 1 / long, -slant / long)
        }
        ground(seconds, width / unit, height / unit, force * share, unit, color)
        fall.draw(canvas)
    }

    /** The wet ground at the foot of the page: farther up is farther away. */
    private fun ground(seconds: Double, width: Float, height: Float, often: Float, unit: Float, color: Int) {
        val dt = if (lastFall.isNaN() || seconds <= lastFall) 0f else (seconds - lastFall).toFloat().coerceAtMost(0.05f)
        lastFall = seconds
        repeat(splashes.hits(dt, 46 * often)) {
            val near = splashes.next()
            splashes.hit(splashes.next() * width, height * (0.86f + 0.13f * near), 0.55f + 0.75f * near, true)
        }
        splashes.step(dt)
        fall.splashes(splashes, 0f, 0f, unit, color, 0.42f)
    }

    fun drawDrops(seconds: Double, width: Float, height: Float, scale: Float, amount: Float, canvas: Canvas) {
        glass.amount = amount
        glass.force = rainForce(seconds)
        glass.resize(width, height)
        if (!last.isNaN() && seconds > last) glass.step((seconds - last).toFloat())
        last = seconds
        drops.clear()
        for (trail in glass.trails) for (point in 1 until trail.count) {
            val from = trail.wet(point - 1)
            val to = trail.wet(point)
            val slim = trail.width[point - 1] * scale * (0.6f + 0.4f * from)
            val wide = trail.width[point] * scale * (0.6f + 0.4f * to)
            val x0 = trail.x[point - 1] * scale
            val y0 = trail.y[point - 1] * scale
            val x1 = trail.x[point] * scale
            val y1 = trail.y[point] * scale
            drops.quad(Film, x0 - slim, y0, x0 + slim, y0, x1 + wide, y1, x1 - wide, y1, tint(0.36f * from), tint(0.36f * from), tint(0.36f * to), tint(0.36f * to))
        }
        for (index in 0 until glass.count) {
            val size = glass.shown[index] * scale * HALO
            val stretch = sqrt(glass.stretch(index))
            val shape = if (glass.speed[index] > 45) LYING + 1 else if (glass.radius[index] > 7.5f) LYING else (glass.shape[index] * LYING).toInt().coerceAtMost(LYING - 1)
            drops.add(Shapes[shape], glass.x[index] * scale, glass.y[index] * scale, size / stretch, size * stretch, tint(1f))
        }
        drops.draw(canvas)
    }

    /** How wet the trail still is at [point]. */
    private fun WetTrail.wet(point: Int) = (1 - age[point] / TRAIL_DRIES).coerceIn(0f, 1f)
}

/** Draws [all] with their origin at ([left], [top]) in pixels. */
internal fun SpriteBatch.splashes(all: Splashes, left: Float, top: Float, unit: Float, color: Int, alpha: Float) {
    for (index in 0 until all.count) {
        val x = left + all.x[index] * unit
        val y = top + all.y[index] * unit
        val life = all.life[index]
        if (all.ring[index]) {
            val wide = all.size[index] * unit * (0.15f + 0.85f * sqrt(1 - life))
            add(Ring, x, y, wide, wide * 0.3f, tint(alpha * life, color))
        } else {
            val wide = all.size[index] * unit
            add(Droplet, x, y, wide, wide * 1.25f, tint(1.7f * alpha * life.coerceAtMost(0.6f) / 0.6f, color))
        }
    }
}
