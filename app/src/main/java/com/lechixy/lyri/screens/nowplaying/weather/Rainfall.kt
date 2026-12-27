package com.lechixy.lyri.screens.nowplaying.weather

import com.lechixy.lyri.screens.nowplaying.scattered
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/** How hard it rains after [seconds], from 0 to 1: it begins as a drizzle, and then it pours and eases in waves. */
internal fun rainForce(seconds: Double): Float {
    val begins = 1 - exp(-(seconds + 2) / 7)
    val waves = 0.72 + 0.2 * sin(seconds / 6.3 - 0.6) + 0.08 * sin(seconds / 2.4)
    return (begins * waves).coerceIn(0.0, 1.0).toFloat()
}

/** How far the rain is blown to the side for each step down, at [seconds]: more while it pours. */
internal fun rainSlant(seconds: Double): Float = (-(0.05 + 0.11 * rainForce(seconds)) - 0.035 * sin(seconds / 2.7 + 1)).toFloat()

/** Lightning comes at most once in this many seconds. */
private const val STORM = 24.0

/** How bright the sky is from lightning far away at [seconds], from 0 to 1: a flash and a longer one after it. */
internal fun lightning(seconds: Double): Float {
    val storm = floor(seconds / STORM).toInt()
    val since = seconds - storm * STORM - 7 - 12 * scattered(storm * 7 + 5)
    if (since < 0 || scattered(storm * 7 + 6) < 0.2f) return 0f
    fun flash(at: Double, dims: Double) = if (at < 0) 0.0 else (at / 0.05).coerceAtMost(1.0) * exp(-at / dims)
    return maxOf(0.6 * flash(since, 0.1), flash(since - 0.4, 0.42)).toFloat()
}

/** Where along the sky lightning is at [seconds], from 0 to 1. */
internal fun lightningAt(seconds: Double): Float = 0.12f + 0.76f * scattered(floor(seconds / STORM).toInt() * 7 + 8)

/**
 * Rain as it is seen by who looks straight ahead while it falls toward them at 45 degrees: every drop comes down from one
 * point high above the page, [focal] over the [centreY], and grows as it comes near. How far a drop is on its way is given as
 * a share of the distance at which it passes the height of the centre: negative above that, and 1 where it would hit the eye.
 */
internal class PitchedRain(val centreX: Float, val centreY: Float, val focal: Float) {
    /** How much nearer, and so larger, a drop is than when it passes the centre. */
    fun grown(way: Float): Float = 1 / (1 - way)
    fun y(way: Float): Float = centreY + focal * way * grown(way)
    /** [passes] is where it passes the height of the centre, and [slant] how far the wind blows it for each step down. */
    fun x(way: Float, passes: Float, slant: Float): Float = centreX + (passes - centreX + focal * slant * way) * grown(way)
    /** How far a drop is on its way when it is seen at [y]. */
    fun wayAt(y: Float): Float = ((y - centreY) / focal).let { it / (1 + it) }
}

private const val DROPLETS = 240

/** Rain that hits something, in dp: droplets jump up and fall back, and on water a ring grows. Nothing is allocated while it runs. */
internal class Splashes(seed: Int = Random.nextInt()) {
    private val random = Random(seed)
    var count = 0; private set
    val x = FloatArray(DROPLETS)
    val y = FloatArray(DROPLETS)
    val size = FloatArray(DROPLETS)
    /** What is left of its life, from 1 to 0. */
    val life = FloatArray(DROPLETS)
    val ring = BooleanArray(DROPLETS)
    private val speedX = FloatArray(DROPLETS)
    private val speedY = FloatArray(DROPLETS)
    private val fades = FloatArray(DROPLETS)
    private var due = 0f

    /** Whether another drop hits something now, when [often] of them do in a second. */
    fun hits(dt: Float, often: Float): Int {
        due += dt * often
        return due.toInt().also { due -= it }
    }

    fun next() = random.nextFloat()

    /** A drop hits at ([atX], [atY]) and splashes as large as [scale] says, away from the surface that [leans] to a side. */
    fun hit(atX: Float, atY: Float, scale: Float, water: Boolean, leans: Float = 0f) {
        if (water) add(atX, atY, 0f, 0f, 15f * scale * (0.7f + 0.6f * next()), 1.6f, true)
        repeat(if (water) 2 else 3 + random.nextInt(3)) {
            val turn = (next() - 0.5f) * 0.8f * PI.toFloat() + leans
            val speed = scale * (55 + 85 * next())
            add(atX, atY - 0.5f, sin(turn) * speed, -cos(turn) * speed, scale * (0.7f + 0.8f * next()), 2.4f + 1.6f * next(), false)
        }
    }

    private fun add(atX: Float, atY: Float, toX: Float, toY: Float, wide: Float, fade: Float, isRing: Boolean) {
        if (count == DROPLETS) return
        val index = count++
        x[index] = atX; y[index] = atY; speedX[index] = toX; speedY[index] = toY
        size[index] = wide; fades[index] = fade; ring[index] = isRing; life[index] = 1f
    }

    fun step(passed: Float) {
        val dt = passed.coerceIn(0f, 0.05f)
        var index = count - 1
        while (index >= 0) {
            life[index] -= dt * fades[index]
            if (!ring[index]) {
                speedY[index] += 430 * dt
                x[index] += speedX[index] * dt
                y[index] += speedY[index] * dt
            }
            if (life[index] <= 0) {
                val last = --count
                for (list in lists) list[index] = list[last]
                ring[index] = ring[last]
            }
            index--
        }
    }

    private val lists = arrayOf(x, y, size, life, speedX, speedY, fades)
}
