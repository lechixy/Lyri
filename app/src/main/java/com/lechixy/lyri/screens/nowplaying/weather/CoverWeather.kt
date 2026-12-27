package com.lechixy.lyri.screens.nowplaying.weather

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.screens.nowplaying.AuraClock
import com.lechixy.lyri.screens.nowplaying.CoverLook
import com.lechixy.lyri.screens.nowplaying.Mood
import com.lechixy.lyri.screens.nowplaying.mixSrgb
import com.lechixy.lyri.screens.nowplaying.moodStrength
import com.lechixy.lyri.screens.nowplaying.outline
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The weather on the cover itself: snow settles on it and slides off, rain runs down its face and drips from its edge.
 */

/** What falls on the cover, and how hard: 1 is the usual. */
internal data class CoverWeather(val mood: Mood, val amount: Float)

/** Under this size there is no room for weather. */
private val WeatherFrom = 56.dp
/** What is drawn is counted in this: a dp on a cover as it is on a phone, more on a larger one. */
private fun coverUnit(side: Float, density: Float) = density * sqrt(side / density / 300).coerceIn(0.75f, 1.35f)

/** The picture of a lump of snow. */
private fun clump(index: Int, size: Float) = flake(CRYSTALS + index % CLUMPS, size)

/** The seconds that the weather of a cover has lasted for; they stand still with the music. */
@Composable
private fun rememberSeconds(look: CoverLook): () -> Double {
    val latest by rememberUpdatedState(look)
    return remember {
        val clock = AuraClock();
        { clock.advance(latest.time(), latest.playing); clock.flow / 1_000 }
    }
}

/** Whether a record turns under the weather, 0 to 1. */
private val CoverLook.spin get() = if (playing) round() else 0f

/** Snow on the cover in its [look], over it. [picture] is what the cover shows; with another one the snow is shaken off. */
@Composable
internal fun CoverSnow(look: CoverLook, radius: Dp, picture: Any?) {
    val falling = look.weather?.takeIf { it.mood == Mood.Snow }
    val strength = moodStrength(falling?.mood)
    val gone by remember(strength) { derivedStateOf { strength.value <= 0f } }
    if (falling == null && gone) return
    val sheet by produceState<android.graphics.Bitmap?>(null) { value = withContext(Dispatchers.Default) { snowSheet() } }
    val pile = remember { SnowPile() }
    var shown by remember { mutableStateOf(picture) }
    LaunchedEffect(picture, falling == null) {
        if (picture != shown || falling == null) pile.shake()
        shown = picture
    }
    val seconds = rememberSeconds(look)
    val snow = remember(sheet) { sheet?.let { CoverSnowPicture(it, pile) } } ?: return
    Canvas(Modifier.fillMaxSize().graphicsLayer {
        alpha = strength.value
        // It reaches over the edges, where a layer of its own would end.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }) {
        if (size.minDimension < WeatherFrom.toPx()) return@Canvas
        val color = mixSrgb(Color.White, look.album.primary, 0.08f).toArgb() and 0xFFFFFF
        val shade = mixSrgb(Color(0xFFB4C6E2), look.album.primary, 0.22f).toArgb() and 0xFFFFFF
        snow.draw(seconds(), look, size.minDimension, coverUnit(size.minDimension, density), radius.toPx(), falling?.amount ?: 0f, color, shade, drawContext.canvas.nativeCanvas)
    }
}

/** How far the snow hangs over the edge that it lies on, at the most. */
private const val OVERHANG = 3.4f
private const val PILE_SPRITES = 260 + 3 * PILE_CUTS

private class CoverSnowPicture(sheet: android.graphics.Bitmap, private val pile: SnowPile) {
    private val sprites = SpriteBatch(sheet, PILE_SPRITES)
    private val shape = CoverShape()
    private var last = Double.NaN

    fun draw(seconds: Double, look: CoverLook, side: Float, unit: Float, radius: Float, amount: Float, color: Int, shade: Int, canvas: android.graphics.Canvas) {
        shape.outline(look.round(), side / unit, radius / unit)
        if (!last.isNaN() && seconds > last) pile.step((seconds - last).toFloat(), shape, amount, look.spin)
        last = seconds
        sprites.clear()
        val middle = side / 2
        fun atX(x: Float) = middle + x * unit
        fun atY(y: Float) = middle + y * unit
        for (index in 0 until PILE_CUTS) {
            val left = pile.depth[index]
            val right = pile.depth[index + 1]
            if (left < 0.35f && right < 0.35f) continue
            val x0 = pile.place(shape, index)
            val x1 = pile.place(shape, index + 1)
            val base0 = -shape.reach(x0.coerceIn(-shape.half * 0.995f, shape.half * 0.995f))
            val base1 = -shape.reach(x1.coerceIn(-shape.half * 0.995f, shape.half * 0.995f))
            val low0 = base0 + hang(index, left)
            val low1 = base1 + hang(index + 1, right)
            val solid0 = ((left - 0.35f) / 1.4f).coerceIn(0f, 1f)
            val solid1 = ((right - 0.35f) / 1.4f).coerceIn(0f, 1f)
            // Its shadow on the cover.
            sprites.quad(
                Plain, atX(x0), atY(low0 - 1), atX(x1), atY(low1 - 1), atX(x1), atY(low1 + SHADOW), atX(x0), atY(low0 + SHADOW),
                tint(0.34f * solid0, 0), tint(0.34f * solid1, 0), 0, 0,
            )
            // Its body gets bluer toward its foot; the crest over it is soft and rough.
            sprites.quad(
                Bank[index % BANK_PARTS], atX(x0), atY(base0 - left), atX(x1), atY(base1 - right), atX(x1), atY(low1), atX(x0), atY(low0),
                tint(solid0, color), tint(solid1, color), tint(solid1 * 0.96f, shade), tint(solid0 * 0.96f, shade),
            )
            sprites.quad(
                Crest[index % BANK_PARTS], atX(x0), atY(base0 - left - CREST), atX(x1), atY(base1 - right - CREST), atX(x1), atY(base1 - right + CREST * 0.3f), atX(x0), atY(base0 - left + CREST * 0.3f),
                tint(solid0, color), tint(solid1, color), tint(solid1, color), tint(solid0, color),
            )
        }
        for (index in 0 until pile.pieces) {
            val size = pile.size[index] * unit
            val turn = pile.turn[index]
            val x = middle + pile.x[index] * unit
            val y = middle + pile.y[index] * unit
            if (pile.powder[index]) sprites.add(Dot, x, y, size, size, tint(0.6f * pile.life[index], color))
            else sprites.add(clump(index, size), x, y, size * 1.4f, size * 1.2f, tint(pile.life[index].coerceAtMost(0.95f), color), cos(turn), sin(turn))
        }
        sprites.draw(canvas)
    }

    /** How far cut [index] hangs over the edge, more here and less there. */
    private fun hang(index: Int, depth: Float): Float {
        val wave = 0.5f + 0.32f * sin(index * 0.41f) + 0.18f * sin(index * 1.13f + 2)
        return (depth * 0.3f).coerceAtMost(OVERHANG) * wave
    }
}

private const val CREST = 2.2f
private const val SHADOW = 4f

/** Rain that bursts on the upper edge of the cover in its [look]. */
@Composable
internal fun CoverSplashes(look: CoverLook, radius: Dp) {
    val falling = look.weather?.takeIf { it.mood == Mood.Rain } ?: return
    val sheet by produceState<android.graphics.Bitmap?>(null) { value = withContext(Dispatchers.Default) { rainSheet() } }
    val seconds = rememberSeconds(look)
    val rain = remember(sheet) { sheet?.let { CoverSplashPicture(it) } } ?: return
    val color = rainLight(look.album).toArgb() and 0xFFFFFF
    Canvas(Modifier.fillMaxSize()) {
        if (size.minDimension < WeatherFrom.toPx()) return@Canvas
        rain.draw(seconds(), look, size.minDimension, coverUnit(size.minDimension, density), radius.toPx(), falling.amount, color, drawContext.canvas.nativeCanvas)
    }
}

private class CoverSplashPicture(sheet: android.graphics.Bitmap) {
    private val sprites = SpriteBatch(sheet, 240)
    private val shape = CoverShape()
    private val splashes = Splashes()
    private var last = Double.NaN

    fun draw(seconds: Double, look: CoverLook, side: Float, unit: Float, radius: Float, amount: Float, color: Int, canvas: android.graphics.Canvas) {
        shape.outline(look.round(), side / unit, radius / unit)
        val dt = if (last.isNaN() || seconds <= last) 0f else (seconds - last).toFloat().coerceAtMost(0.05f)
        last = seconds
        repeat(splashes.hits(dt, 26 * amount * rainForce(seconds) * (shape.half / 150).coerceIn(0.3f, 1.2f))) {
            val x = (splashes.next() * 1.9f - 0.95f) * shape.half
            val reach = shape.reach(x)
            // Off a slope it jumps to the side.
            if (reach > shape.half * 0.3f) splashes.hit(x, -reach, (shape.half / 150).coerceIn(0.5f, 1f) * (0.9f + 0.6f * splashes.next()), false, shape.round * 0.8f * x / shape.half)
        }
        splashes.step(dt)
        sprites.clear()
        sprites.splashes(splashes, side / 2, side / 2, unit, color, 0.7f)
        sprites.draw(canvas)
    }
}

private const val FACE_LENS = """
uniform shader cover;
uniform float4 drops[$COVER_DROPS];
uniform int count;
uniform float4 across[${COVER_DROPS / 4}];
uniform float4 down[${COVER_DROPS / 4}];
uniform float4 room[${COVER_DROPS / 4}];
uniform float2 middle;
uniform float inside;
uniform float strength;

float bend(float sine, float cosine, float index) {
    float within = sine / index;
    float along = sqrt(1.0 - within * within);
    return (sine * along - cosine * within) / (cosine * along + sine * within);
}

// What is under the water at a place, and beside the cover, where a hanging drop shows it on its head, the cover.
half4 under(float2 at, float2 from) {
    half4 seen = cover.eval(at);
    if (seen.a > 0.9) return seen;
    half4 above = cover.eval(middle + clamp(from + (from - at) * 1.5 - middle, -inside, inside));
    return mix(half4(above.rgb * 0.72 + 0.2 * above.a, above.a), seen, seen.a);
}

half4 main(float2 at) {
    half4 plain = cover.eval(at);
    // Most of the cover is far from any drop.
    float close = 0.0;
    for (int i = 0; i < ${COVER_DROPS / 4}; i++) close += dot(step(abs(at.x - across[i]), room[i]), step(abs(at.y - down[i]), room[i]));
    if (close < 0.5) return plain;
    float sum = 0.0;
    float size = 0.0;
    float2 rise = float2(0.0);
    for (int i = 0; i < $COVER_DROPS; i++) {
        if (i >= count) break;
        float4 drop = drops[i];
        float2 off = at - drop.xy;
        // It is longer the faster it is, and narrower at its back.
        off.y /= drop.w;
        off.x *= off.y < 0.0 ? 1.0 + 0.34 * (drop.w - 1.0) * -off.y / drop.z : 1.0;
        float reach = drop.z * 1.6;
        float left = 1.0 - dot(off, off) / (reach * reach);
        if (left <= 0.0) continue;
        sum += left * left;
        size += left * left * drop.z;
        rise += -4.0 * left * float2(off.x, off.y / drop.w) / (reach * reach);
    }
    // Fields add up, so drops that touch flow together. One alone ends where its field has this strength.
    const float ends = 0.3714;
    float steep = length(rise);
    if (sum <= ends * 0.45 || steep <= 0.0) return plain;
    size /= sum;
    float solid = clamp((sum - ends) / max(steep, 0.0001) + 0.5, 0.0, 1.0) * strength;
    float outward = sqrt(clamp(1.0 - (sum - ends) / (1.0 - ends), 0.0, 1.0));
    float sine = min(outward, 0.992);
    float cosine = sqrt(1.0 - sine * sine);
    float2 way = -rise / steep;

    // It lies on the picture and enlarges it; the colours part toward its edge.
    float depth = size * 1.25;
    float2 through = at - way * bend(sine, cosine, 1.335) * depth;
    half4 green = under(through, at);
    half3 light = green.rgb;
    float2 apart = way * outward * outward * depth * 0.09;
    half4 red = cover.eval(through + apart);
    half4 blue = cover.eval(through - apart);
    light.r = mix(light.r, red.r, red.a);
    light.b = mix(light.b, blue.b, blue.a);
    light *= half(1.0 - 0.62 * pow(1.0 - cosine, 2.6));
    float shine = max(dot(float3(way * sine, cosine), float3(-0.31, -0.58, 0.753)), 0.0);
    light += half(0.92 * smoothstep(0.952, 0.985, shine));
    float far = max(dot(way, float2(0.35, 0.937)), 0.0);
    float3 ring = 1.0 - smoothstep(0.0, 0.2, abs(float3(sine) - float3(0.72, 0.77, 0.82)));
    light += half3(ring * far * far * 0.38);

    // The shadow falls a little below it.
    float shade = clamp((sum - ends * 0.45) / (ends * 0.55), 0.0, 1.0) * 0.34 * strength * step(0.5, float(plain.a));
    half4 dark = half4(plain.rgb * half(1.0 - shade), plain.a);
    return mix(dark, half4(clamp(light, 0.0, 1.0), 1.0) * max(green.a, plain.a), half(solid));
}
"""

/** Rain on the cover in its [look]: what this modifies is seen through the drops on it. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun Modifier.coverRain(look: CoverLook, radius: Dp): Modifier {
    val falling = look.weather?.takeIf { it.mood == Mood.Rain }
    val strength = moodStrength(falling?.mood)
    val gone by remember(strength) { derivedStateOf { strength.value <= 0f } }
    if (falling == null && gone) return this
    val amount = falling?.amount ?: 0f
    val seconds = rememberSeconds(look)
    val rain = remember { CoverRainPicture() }
    // Drops that fall need room under the cover to be drawn in.
    val beside = 12.dp
    val below = DRIPS_FOR.dp * 1.4f
    return layout { measurable, constraints ->
        val side = beside.roundToPx()
        val all = measurable.measure(Constraints.fixed(constraints.maxWidth + 2 * side, constraints.maxHeight + below.roundToPx()))
        layout(constraints.maxWidth, constraints.maxHeight) { all.place(-side, 0) }
    }.graphicsLayer {
        val wide = size.width - 2 * beside.toPx()
        renderEffect = if (wide < WeatherFrom.toPx()) null
        else rain.over(seconds(), look, wide, coverUnit(wide, density), radius.toPx(), beside.toPx(), amount, strength.value)?.asComposeRenderEffect()
    }.padding(start = beside, end = beside, bottom = below)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class CoverRainPicture {
    private val drops = CoverDrops()
    private val shape = CoverShape()
    private val lens = RuntimeShader(FACE_LENS)
    private val places = FloatArray(COVER_DROPS * 4)
    private val across = FloatArray(COVER_DROPS)
    private val down = FloatArray(COVER_DROPS)
    private val room = FloatArray(COVER_DROPS)
    private var last = Double.NaN

    fun over(seconds: Double, look: CoverLook, side: Float, unit: Float, radius: Float, left: Float, amount: Float, strength: Float): RenderEffect? {
        shape.outline(look.round(), side / unit, radius / unit)
        if (!last.isNaN() && seconds > last) drops.step((seconds - last).toFloat(), shape, amount, look.spin)
        last = seconds
        var count = 0
        for (index in 0 until COVER_DROPS) if (drops.way[index] != CoverDrops.Way.None) {
            places[count * 4] = left + side / 2 + drops.x[index] * unit
            places[count * 4 + 1] = side / 2 + drops.y[index] * unit
            places[count * 4 + 2] = drops.radius[index] * unit
            places[count * 4 + 3] = drops.stretch(index)
            across[count] = places[count * 4]
            down[count] = places[count * 4 + 1]
            room[count] = places[count * 4 + 2] * 1.6f * places[count * 4 + 3]
            count++
        }
        if (count == 0) return null
        room.fill(-1f, count)
        lens.setFloatUniform("across", across)
        lens.setFloatUniform("down", down)
        lens.setFloatUniform("room", room)
        lens.setIntUniform("count", count)
        lens.setFloatUniform("drops", places)
        lens.setFloatUniform("middle", left + side / 2, side / 2)
        // Not at its edge, where a record is black and a picture has round corners.
        lens.setFloatUniform("inside", shape.half * unit * 0.8f)
        lens.setFloatUniform("strength", strength)
        return RenderEffect.createRuntimeShaderEffect(lens, "cover")
    }
}
