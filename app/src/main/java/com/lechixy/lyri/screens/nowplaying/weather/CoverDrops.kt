package com.lechixy.lyri.screens.nowplaying.weather

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** The lens on the cover looks for them at each pixel, four at a time, so there are only a few. */
internal const val COVER_DROPS = 28
/** How far below the cover drops are seen to fall, in dp. */
internal const val DRIPS_FOR = 58f

/**
 * Rain on the cover, in dp around its middle. Drops land on it, run down its face, hang from its lower edge, where that is
 * not level creep to its lowest place, and drip. When the cover changes under them they lose their hold.
 */
internal class CoverDrops(seed: Int = Random.nextInt()) {
    enum class Way { None, Lies, Hangs, Falls }

    private val random = Random(seed)
    val way = Array(COVER_DROPS) { Way.None }
    val x = FloatArray(COVER_DROPS)
    val y = FloatArray(COVER_DROPS)
    val radius = FloatArray(COVER_DROPS)
    val speed = FloatArray(COVER_DROPS)
    private val hold = FloatArray(COVER_DROPS)
    private val wanted = FloatArray(COVER_DROPS)
    private val change = FloatArray(COVER_DROPS)
    private val phase = FloatArray(COVER_DROPS)
    private val untilBead = FloatArray(COVER_DROPS)
    private var due = 0f
    private var lastRound = -1f

    fun step(passed: Float, shape: CoverShape, amount: Float, spin: Float) {
        val dt = passed.coerceIn(0f, 0.05f)
        if (dt == 0f || shape.half <= 1) return
        val shaken = lastRound >= 0 && abs(shape.round - lastRound) / dt > 0.35f
        lastRound = shape.round
        // Fewer on a small cover.
        due += dt * 1.9f * amount * (shape.half / 150).coerceIn(0.4f, 1f)
        if (due >= 1) {
            due -= 1
            val atX = (random.nextFloat() * 1.84f - 0.92f) * shape.half
            // Most of it hits the upper part.
            val reach = shape.reach(atX) * 0.94f
            if (reach > 0) land(atX, -reach + 2 * reach * random.nextFloat().let { it * it }, 2.2f + 4.6f * random.nextFloat().let { it * it })
        }
        for (index in 0 until COVER_DROPS) when (way[index]) {
            Way.None -> Unit
            Way.Lies -> lie(index, dt, shape, spin, shaken)
            Way.Hangs -> hang(index, dt, shape, shaken)
            Way.Falls -> {
                speed[index] += 760 * dt
                y[index] += speed[index] * dt
                val below = y[index] - shape.half
                if (below > DRIPS_FOR * 0.45f) radius[index] -= dt * 26
                if (radius[index] < 0.7f || below > DRIPS_FOR) way[index] = Way.None
            }
        }
    }

    private fun land(atX: Float, atY: Float, size: Float) {
        var free = -1
        for (index in 0 until COVER_DROPS) {
            if (way[index] == Way.None) free = index
            else if (way[index] == Way.Lies && near(index, atX, atY, size)) return take(index, size)
        }
        // Some stay free for what drips.
        if (free < 0 || way.count { it == Way.None } <= 4) return
        way[free] = Way.Lies
        x[free] = atX; y[free] = atY; radius[free] = size
        speed[free] = 0f; wanted[free] = 0f; change[free] = 0f
        hold[free] = 5f + 3.4f * random.nextFloat()
        untilBead[free] = 10f
        phase[free] = random.nextFloat() * 6
    }

    private fun near(index: Int, atX: Float, atY: Float, size: Float): Boolean {
        val dx = x[index] - atX
        val dy = y[index] - atY
        val reach = (radius[index] + size) * 0.9f
        return dx * dx + dy * dy < reach * reach
    }

    private fun take(index: Int, size: Float) { radius[index] = cbrt(cube(radius[index]) + cube(size)).coerceAtMost(11f) }

    private fun lie(index: Int, dt: Float, shape: CoverShape, spin: Float, shaken: Boolean) {
        if (shaken) hold[index] = 0f
        if (radius[index] > hold[index] && wanted[index] == 0f) wanted[index] = 20f
        if (wanted[index] > 0) {
            change[index] -= dt
            if (change[index] <= 0) {
                change[index] = 0.15f + 0.8f * random.nextFloat()
                wanted[index] = if (random.nextFloat() < 0.3f) 6f else 30 + 90 * random.nextFloat()
            }
            speed[index] += (wanted[index] - speed[index]) * (1 - exp(-dt * 6))
            y[index] += speed[index] * dt
            x[index] += speed[index] * dt * 0.14f * sin(y[index] * 0.05f + phase[index])
            radius[index] -= dt * 0.09f
            // It leaves small beads on its way.
            untilBead[index] -= speed[index] * dt
            if (untilBead[index] <= 0) {
                untilBead[index] = 12f + 22f * random.nextFloat()
                land(x[index] + 1.5f * (random.nextFloat() - 0.5f), y[index] - radius[index] * 2.6f, 1.3f + 0.8f * random.nextFloat())
            }
            for (other in 0 until COVER_DROPS) if (other != index && way[other] == Way.Lies && near(other, x[index], y[index], radius[index])) {
                take(index, radius[other])
                way[other] = Way.None
            }
        } else radius[index] -= dt * 0.05f
        // The turning record drags it along.
        if (shape.round > 0.5f) {
            val pull = 0.05f * spin * dt * (radius[index] / 4)
            val fromX = x[index]
            x[index] -= y[index] * pull
            y[index] += fromX * pull
        }
        val reach = shape.reach(x[index])
        if (reach < 0) way[index] = Way.Falls
        else if (y[index] > reach - radius[index] * 0.2f) reachEdge(index)
        if (radius[index] < 1.2f) way[index] = Way.None
    }

    /** It hangs from the edge now, together with one that hung there. */
    private fun reachEdge(index: Int) {
        for (other in 0 until COVER_DROPS) if (way[other] == Way.Hangs && abs(x[other] - x[index]) < (radius[other] + radius[index]) * 0.9f) {
            take(other, radius[index])
            way[index] = Way.None
            return
        }
        way[index] = Way.Hangs
        speed[index] = 0f
        hold[index] = 5.4f + 2f * random.nextFloat()
    }

    private fun hang(index: Int, dt: Float, shape: CoverShape, shaken: Boolean) {
        // The wet edge feeds it.
        radius[index] += dt * 0.22f
        val here = shape.reach(x[index])
        val slope = if (here < 0) 0f else (shape.reach(x[index] + 0.5f).coerceAtLeast(0f) - shape.reach(x[index] - 0.5f).coerceAtLeast(0f))
        x[index] += slope.coerceIn(-1.5f, 1.5f) * 34 * dt
        if (here < 0 || shaken) return drip(index)
        y[index] = here + radius[index] * 0.42f
        for (other in 0 until COVER_DROPS) if (other != index && way[other] == Way.Hangs && abs(x[other] - x[index]) < (radius[other] + radius[index]) * 0.75f) {
            take(index, radius[other])
            way[other] = Way.None
        }
        if (radius[index] > hold[index]) drip(index)
    }

    private fun drip(index: Int) {
        val whole = radius[index]
        way[index] = Way.Falls
        speed[index] = 6f
        // A little of it stays where it was.
        val rest = way.indexOfFirst { it == Way.None }
        if (rest < 0 || whole < 3.5f) return
        way[rest] = Way.Hangs
        x[rest] = x[index]; y[rest] = y[index] - whole * 0.6f; radius[rest] = whole * 0.42f
        speed[rest] = 0f; wanted[rest] = 0f
        hold[rest] = 5.4f + 2f * random.nextFloat()
        phase[rest] = phase[index]
        radius[index] = whole * 0.94f
    }

    /** How much longer than wide drop [index] is. */
    fun stretch(index: Int): Float = when (way[index]) {
        Way.Hangs -> 1 + 0.55f * cube((radius[index] / hold[index]).coerceIn(0f, 1f))
        Way.Falls -> 1.3f + (speed[index] / 420).coerceAtMost(0.9f)
        else -> 1 + (speed[index] / 180).coerceAtMost(0.6f)
    }

    private fun cube(value: Float) = value * value * value
}
