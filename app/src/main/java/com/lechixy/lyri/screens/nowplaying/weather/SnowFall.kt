package com.lechixy.lyri.screens.nowplaying.weather

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.mixSrgb
import com.lechixy.lyri.screens.nowplaying.scattered
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Snow as it is seen through a cold window: far specks, clumps of flakes, crystals that tumble and catch the light, a few
 * that are too near to be sharp, and frost that grows from the corners of the glass.
 */

private const val CELL = 128
private const val SHEET = 1_024
internal const val CRYSTALS = 5
internal const val CLUMPS = 3
/** The first row of the sheet is there again at half and at a quarter of its size, so that small flakes keep their shape. */
private val Flakes = List(CRYSTALS + CLUMPS) { index ->
    listOf(sprite(index, 0, CELL), sprite(index, 0, CELL / 2, 2 * CELL, CELL), sprite(index, 0, CELL / 4, 2 * CELL, CELL * 3 / 2))
}
internal val Dot = sprite(0, 1, CELL)
private val Blur = sprite(1, 1, CELL)

/** The picture of flake [kind] that is nearest to the size it is drawn at, with this [radius] in pixels. */
internal fun flake(kind: Int, radius: Float) = Flakes[kind][if (radius > 26) 0 else if (radius > 11) 1 else 2]

private const val FROST = SHEET / 2
private val Frosts = List(2) { sprite(it, 1, FROST) }

/** Snow that lies, cut into parts that go on in one another and around: its body, the rough crest over it, and nothing but white. */
internal const val BANK_PARTS = 40
private const val BANK_PART = 10
private const val BANK_TOP = 2 * CELL
private const val BANK_HIGH = 40
private const val CREST_HIGH = 14
private fun bankPart(index: Int, top: Int, high: Int) = Sprite((index + 1f) * BANK_PART, top + 0.5f, (index + 2f) * BANK_PART, top + high - 0.5f)
internal val Bank = List(BANK_PARTS) { bankPart(it, BANK_TOP, BANK_HIGH) }
internal val Crest = List(BANK_PARTS) { bankPart(it, BANK_TOP + BANK_HIGH, CREST_HIGH) }
internal val Plain = Sprite(30f, BANK_TOP + 10f, 31f, BANK_TOP + 11f)

private var held = WeakReference<Bitmap>(null)

/** All the pictures of snow; whoever shows some at the same time shares them. */
@Synchronized
internal fun snowSheet(): Bitmap = held.get() ?: drawSnowSheet().also { held = WeakReference(it) }

private fun drawSnowSheet(): Bitmap {
    val sheet = Bitmap.createBitmap(SHEET, SHEET, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    fun cell(column: Int, row: Int, side: Int, draw: (Float) -> Unit) {
        canvas.save()
        canvas.translate(column * side.toFloat(), row * side.toFloat())
        canvas.clipRect(1, 1, side - 1, side - 1)
        draw(side / 2f)
        canvas.restore()
    }
    repeat(CRYSTALS) { kind -> cell(kind, 0, CELL) { half -> canvas.translate(half, half); canvas.crystal(half * 0.86f, Random(kind * 31 + 5)) } }
    repeat(CLUMPS) { kind -> cell(kind + CRYSTALS, 0, CELL) { half -> canvas.translate(half, half); canvas.clump(half * 0.8f, Random(kind * 17 + 3)) } }
    fun disc(column: Int, vararg stops: Pair<Float, Float>) = cell(column, 1, CELL) { half ->
        canvas.drawCircle(half, half, half, Paint().apply {
            shader = RadialGradient(half, half, half - 1, stops.map { tint(it.second) }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
        })
    }
    disc(0, 0f to 1f, 0.35f to 0.82f, 0.7f to 0.25f, 1f to 0f)
    // Out of focus a point of light becomes a disc that is a little brighter at its edge.
    disc(1, 0f to 0.66f, 0.55f to 0.74f, 0.74f to 0.9f, 0.84f to 0.62f, 1f to 0f)
    var row = Bitmap.createBitmap(sheet, 0, 0, SHEET, CELL)
    for (top in intArrayOf(CELL, CELL * 3 / 2)) {
        row = Bitmap.createScaledBitmap(row, row.width / 2, row.height / 2, true)
        canvas.drawBitmap(row, 2f * CELL, top.toFloat(), null)
    }
    bank(sheet)
    repeat(Frosts.size) { kind -> cell(kind, 1, FROST) { canvas.frost(FROST.toFloat(), Random(kind * 53 + 11)) } }
    return sheet
}

private fun bank(sheet: Bitmap) {
    // A part more on each side, so that the first and the last one meet.
    val wide = (BANK_PARTS + 2) * BANK_PART
    val pixels = IntArray(wide * (BANK_HIGH + CREST_HIGH))
    for (x in 0 until wide) {
        val around = (x - BANK_PART).mod(BANK_PARTS * BANK_PART)
        fun wave(times: Int, from: Float) = sin(2 * PI.toFloat() * times * around / (BANK_PARTS * BANK_PART) + from)
        for (y in 0 until BANK_HIGH) {
            val grain = 0.93f + 0.05f * scattered(around * 57 + y * 131) + 0.02f * wave(9, y * 0.3f)
            pixels[y * wide + x] = argb(((BANK_HIGH - y) / 5f).coerceAtMost(1f), grain, grain, grain + 0.02f)
        }
        val high = 0.52f + 0.16f * wave(11, 0.4f) + 0.12f * wave(29, 2f) + 0.1f * wave(61, 1f)
        for (y in 0 until CREST_HIGH) {
            val solid = ((y + 0.5f) / CREST_HIGH - (1 - high)) / 0.3f + 0.35f * (scattered(around * 31 + y * 17) - 0.5f)
            pixels[(BANK_HIGH + y) * wide + x] = argb(if (y == CREST_HIGH - 1) 1f else solid.coerceIn(0f, 1f), 1f, 1f, 1f)
        }
    }
    sheet.setPixels(pixels, 0, wide, 0, BANK_TOP, wide, BANK_HIGH + CREST_HIGH)
}

private fun line(width: Float, alpha: Float, soft: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = width
    strokeCap = Paint.Cap.ROUND
    color = tint(alpha)
    if (soft > 0) maskFilter = BlurMaskFilter(soft, BlurMaskFilter.Blur.NORMAL)
}

/** Six arms alike, each with branches at 60 degrees that get shorter toward its tip, around a plate. */
private fun Canvas.crystal(size: Float, random: Random) {
    val branches = 3 + random.nextInt(3)
    val from = 0.2f + 0.14f * random.nextFloat()
    val long = 0.26f + 0.2f * random.nextFloat()
    val twigs = random.nextBoolean()
    val plate = 0.1f + 0.12f * random.nextFloat()
    // First a faint glow, then the ice.
    for (paint in listOf(line(size * 0.13f, 0.22f, size * 0.07f), line(size * 0.055f, 0.96f))) repeat(6) { arm ->
        save()
        rotate(arm * 60f)
        drawLine(0f, 0f, 0f, -size, paint)
        repeat(branches) { step ->
            val at = from + (0.92f - from) * step / branches
            val reach = size * long * (1 - 0.62f * step / branches) * if (step == 0) 0.75f else 1f
            for (side in intArrayOf(-1, 1)) {
                val dx = side * reach * SIN60
                val dy = -reach * 0.5f
                drawLine(0f, -size * at, dx, -size * at + dy, paint)
                if (twigs && step in 1..2) drawLine(dx * 0.55f, -size * at + dy * 0.55f, dx * 0.55f, -size * at + dy * 0.55f - reach * 0.32f, paint)
            }
        }
        // The plate in the middle, side by side from arm to arm.
        val edge = size * (plate + 0.1f)
        drawLine(0f, -edge, edge * SIN60, -edge * 0.5f, paint)
        restore()
    }
    drawCircle(0f, 0f, size * plate, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint(0.45f) })
}

private const val SIN60 = 0.8660254f

/** Many small flakes that hang together, which is what most of falling snow is. */
private fun Canvas.clump(size: Float, random: Random) {
    val soft = Paint(Paint.ANTI_ALIAS_FLAG)
    repeat(26) {
        val way = random.nextFloat().pow(0.7f) * size * 0.62f
        val turn = random.nextFloat() * 2 * PI.toFloat()
        val radius = size * (0.14f + 0.2f * random.nextFloat())
        soft.maskFilter = BlurMaskFilter(radius * 0.45f, BlurMaskFilter.Blur.NORMAL)
        soft.color = tint(0.28f + 0.35f * random.nextFloat())
        drawCircle(cos(turn) * way, sin(turn) * way * 0.82f, radius, soft)
    }
    val spike = line(size * 0.045f, 0.55f)
    repeat(16) {
        val turn = random.nextFloat() * 2 * PI.toFloat()
        val from = size * 0.3f * random.nextFloat()
        val to = size * (0.66f + 0.3f * random.nextFloat())
        drawLine(cos(turn) * from, sin(turn) * from, cos(turn) * to, sin(turn) * to * 0.85f, spike)
    }
}

/** Ice ferns that start at the two edges that meet in the top left corner and curl into the glass. */
private fun Canvas.frost(size: Float, random: Random) {
    drawRect(0f, 0f, size, size, Paint().apply {
        shader = RadialGradient(0f, 0f, size * 0.8f, intArrayOf(tint(0.34f), tint(0.12f), tint(0f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    })
    fun fern(x: Float, y: Float, turn: Float, length: Float, width: Float, alpha: Float, depth: Int) {
        val steps = (length / 7).toInt().coerceAtLeast(2)
        val curl = (random.nextFloat() - 0.5f) * 0.16f
        var atX = x
        var atY = y
        var heading = turn
        val paint = line(width, alpha)
        repeat(steps) { step ->
            val left = 1 - step / steps.toFloat()
            heading += curl + (random.nextFloat() - 0.5f) * 0.1f
            val nextX = atX + cos(heading) * length / steps
            val nextY = atY + sin(heading) * length / steps
            paint.strokeWidth = width * (0.35f + 0.65f * left)
            paint.color = tint(alpha * (0.35f + 0.65f * left))
            drawLine(atX, atY, nextX, nextY, paint)
            atX = nextX
            atY = nextY
            if (depth > 0) for (side in intArrayOf(-1, 1)) {
                if (random.nextFloat() < 0.24f) continue
                val reach = length * (0.1f + 0.3f * random.nextFloat()) * (0.25f + 0.75f * left)
                if (reach > 4) fern(atX, atY, heading + side * (0.6f + 0.55f * random.nextFloat()), reach, width * 0.62f, alpha * 0.72f, depth - 1)
            }
        }
    }
    repeat(15) { index ->
        val along = size * 0.9f * (index / 14f).pow(1.35f)
        val length = size * (0.42f - 0.3f * along / size) * (0.6f + 0.6f * random.nextFloat())
        val lean = 0.5f * (random.nextFloat() - 0.35f)
        if (index % 2 == 0) fern(along, 0f, PI.toFloat() / 2 - lean, length, 2.4f, 0.62f, 2) else fern(0f, along, lean, length, 2.4f, 0.62f, 2)
    }
    val speck = Paint(Paint.ANTI_ALIAS_FLAG)
    repeat(700) {
        val x = random.nextFloat().pow(1.8f) * size
        val y = random.nextFloat().pow(1.8f) * size
        val far = (distance(x, y) / size).coerceAtMost(1f)
        speck.color = tint((0.5f * random.nextFloat() * (1 - far)))
        drawCircle(x, y, 0.5f + 1.1f * random.nextFloat(), speck)
    }
}

/** Snow behind the lyrics, touched by the [album]'s light, with as much [frost] in the corners as is said, up to 1; an [amount] of 1 is the usual. [clock] gives the seconds that it has snowed for, read on every frame, as is how much of the snow is [falling]. */
@Composable
internal fun SnowFall(album: AlbumColors?, clock: () -> Double, modifier: Modifier = Modifier, amount: Float = 1f, frost: Float = 0.35f, falling: () -> Float = { 1f }) {
    val density = LocalDensity.current.density
    var size by remember { mutableStateOf(IntSize.Zero) }
    val started = size != IntSize.Zero
    val snow by produceState<Snow?>(null, started) {
        if (started) value = withContext(Dispatchers.Default) { weatherUnit(size, density).let { Snow(snowSheet(), SnowField(size.width / it, size.height / it)) } }
    }
    val light by rememberUpdatedState(album?.primary)
    Canvas(modifier.onSizeChanged { size = it }) {
        val color = (light?.let { mixSrgb(Color.White, it, 0.16f) } ?: Color.White).toArgb() and 0xFFFFFF
        val unit = weatherUnit(size, density)
        snow?.draw(clock(), size.width / unit, size.height / unit, unit, amount, frost, falling(), color, drawContext.canvas.nativeCanvas)
    }
}

/** How finely the frost is cut so that it can grow, on each side of a corner. */
private const val FROST_CUTS = 7
/** The most sprites there are. */
private const val SNOW_SPRITES = FLAKES_MAX + 4 * FROST_CUTS * FROST_CUTS

private class Snow(sheet: Bitmap, private val field: SnowField) {
    private val sprites = SpriteBatch(sheet, SNOW_SPRITES)
    private var last = Double.NaN

    fun draw(seconds: Double, width: Float, height: Float, density: Float, amount: Float, frost: Float, falling: Float, color: Int, canvas: Canvas) {
        field.amount = amount
        field.resize(width, height)
        if (!last.isNaN() && seconds > last) field.step((seconds - last).toFloat())
        last = seconds
        sprites.clear()
        if (frost > 0) frost(frostAt(seconds), frost, width * density, height * density, color)
        for (index in 0 until if (falling > 0) field.count else 0) {
            val near = field.near[index]
            val radius = field.radius[index] * density
            val x = field.x[index] * density
            val y = field.y[index] * density
            when (field.kind[index]) {
                Flake.Dot -> sprites.add(Dot, x, y, radius * 1.5f, radius * 1.5f, tint(falling * (0.34f + 1.1f * near), color))
                Flake.Clump -> {
                    val turn = field.turn[index]
                    val tipped = 0.72f + 0.28f * abs(cos(field.tip[index]))
                    sprites.add(flake(CRYSTALS + field.shape[index] % CLUMPS, radius), x, y, radius * 1.45f, radius * 1.45f * tipped, tint(falling * (0.5f + 0.4f * near), color), cos(turn), sin(turn))
                }
                Flake.Crystal -> {
                    val turn = field.turn[index]
                    val flat = cos(field.tip[index])
                    // A face that is turned the right way flashes.
                    val flash = abs(cos(field.tip[index] - 0.5f)).pow(18)
                    sprites.add(
                        flake(field.shape[index] % CRYSTALS, radius), x, y, radius * 1.5f, radius * 1.5f * abs(flat).coerceAtLeast(0.12f),
                        tint(falling * (0.42f + 0.16f * near + 0.42f * flash), if (flash > 0.5f) 0xFFFFFF else color), cos(turn), sin(turn),
                    )
                }
                Flake.Blur -> sprites.add(Blur, x, y, radius, radius, tint(falling * (0.055f + 0.05f * abs(cos(field.tip[index] * 0.5f))), color))
            }
        }
        sprites.draw(canvas)
    }

    /** Frost in the four corners, grown [far]; the less [much] there is, the smaller and the thinner it stays. */
    private fun frost(far: Float, much: Float, width: Float, height: Float, color: Int) {
        val side = min(width, height) * (0.14f + 0.32f * much)
        repeat(4) { corner ->
            val picture = Frosts[if (corner == 0 || corner == 3) 0 else 1]
            // The opposite corners take the same picture turned over, a little smaller above, where the title is.
            val reach = side * if (corner < 2) 0.8f else 1f
            val right = corner % 2 == 1
            val below = corner >= 2
            for (row in 0 until FROST_CUTS) for (column in 0 until FROST_CUTS) {
                val u0 = column / FROST_CUTS.toFloat()
                val u1 = (column + 1) / FROST_CUTS.toFloat()
                val v0 = row / FROST_CUTS.toFloat()
                val v1 = (row + 1) / FROST_CUTS.toFloat()
                fun strength(u: Float, v: Float) = tint((0.2f + 0.3f * much) * (much / 0.1f).coerceAtMost(1f) * ((far * 1.25f - distance(u, v)) / 0.4f).coerceIn(0f, 1f), color)
                fun atX(u: Float) = if (right) width - u * reach else u * reach
                fun atY(v: Float) = if (below) height - v * reach else v * reach
                val part = parts[if (picture === Frosts[0]) 0 else 1][row * FROST_CUTS + column]
                sprites.quad(part, atX(u0), atY(v0), atX(u1), atY(v0), atX(u1), atY(v1), atX(u0), atY(v1), strength(u0, v0), strength(u1, v0), strength(u1, v1), strength(u0, v1))
            }
        }
    }

    private val parts = Frosts.map { frost ->
        List(FROST_CUTS * FROST_CUTS) { index ->
            val wide = (frost.right - frost.left) / FROST_CUTS
            val left = frost.left + wide * (index % FROST_CUTS)
            val top = frost.top + wide * (index / FROST_CUTS)
            Sprite(left, top, left + wide, top + wide)
        }
    }
}
