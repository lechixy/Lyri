package com.lechixy.lyri.screens.nowplaying.weather

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** A drop that has grown this much holds on no longer; each has a limit of its own in this range, in dp. */
private const val HOLDS_FROM = 6.6f
private const val HOLDS_TO = 12.5f
/** A running drop that has lost this much of itself stops again. */
private const val STOPS_AT = 4.6f
private const val DROPS_MAX = 900
internal const val TRAILS = 16
internal const val TRAIL_POINTS = 56
/** How far apart the points of a trail are, in dp, and how long it stays wet, in seconds. */
private const val TRAIL_STEP = 9f
internal const val TRAIL_DRIES = 5.5f

/** The wet way that a drop left behind, its newest point last. */
internal class WetTrail {
    val x = FloatArray(TRAIL_POINTS)
    val y = FloatArray(TRAIL_POINTS)
    val width = FloatArray(TRAIL_POINTS)
    val age = FloatArray(TRAIL_POINTS)
    var count = 0
    /** Whether its drop still runs. */
    var live = false

    private val lists = arrayOf(x, y, width, age)

    fun add(atX: Float, atY: Float, wide: Float) {
        if (count == TRAIL_POINTS) forget(1)
        x[count] = atX; y[count] = atY; width[count] = wide; age[count] = 0f
        count++
    }

    /** Lets the oldest [points] go. */
    private fun forget(points: Int) {
        for (list in lists) list.copyInto(list, 0, points, count)
        count -= points
    }

    fun dry(seconds: Float) {
        for (point in 0 until count) age[point] += seconds
        var gone = 0
        while (gone < count && age[gone] > TRAIL_DRIES) gone++
        if (gone > 0) forget(gone)
    }
}

/**
 * Rain on a window, in dp. Drops land, those that touch become one, and one that grows too heavy runs down in fits and
 * starts, taking in what is in its way and leaving small beads and a wet trail. Nothing is allocated while it runs.
 */
internal class RainGlass(width: Float, height: Float, seed: Int = Random.nextInt()) {
    private val random = Random(seed)
    var width = width; private set
    var height = height; private set
    var count = 0; private set
    val x = FloatArray(DROPS_MAX)
    val y = FloatArray(DROPS_MAX)
    /** What a drop holds, as the radius of a ball, and the radius that it shows, which follows. */
    val radius = FloatArray(DROPS_MAX)
    val shown = FloatArray(DROPS_MAX)
    val speed = FloatArray(DROPS_MAX)
    /** Seconds since a drop was last hit, which makes it wobble. */
    val still = FloatArray(DROPS_MAX)
    val shape = FloatArray(DROPS_MAX)
    private val hold = FloatArray(DROPS_MAX)
    private val wanted = FloatArray(DROPS_MAX)
    private val change = FloatArray(DROPS_MAX)
    private val untilBead = FloatArray(DROPS_MAX)
    private val trailOf = IntArray(DROPS_MAX)
    val trails = Array(TRAILS) { WetTrail() }
    private var due = 0f
    /** How hard it rains; 1 is the usual. */
    var amount = 1f
    /** How hard it rains just now, from 0 to 1. */
    var force = 1f

    /** As many drops as the window has room for. */
    val room get() = (amount * (width * height / 4_600).coerceAtLeast(26f)).toInt().coerceAtMost(DROPS_MAX)

    /** The window has another size now; what is on it moves along. */
    fun resize(toWidth: Float, toHeight: Float) {
        if (toWidth == width && toHeight == height || toWidth <= 0 || toHeight <= 0) return
        val across = toWidth / width
        val down = toHeight / height
        for (index in 0 until count) { x[index] *= across; y[index] *= down }
        for (trail in trails) for (point in 0 until trail.count) { trail.x[point] *= across; trail.y[point] *= down }
        width = toWidth
        height = toHeight
    }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, 0.05f)
        if (dt == 0f) return
        due += dt * force * room / 15f
        while (due >= 1) {
            due--
            val pick = random.nextFloat()
            land(
                random.nextFloat() * width, random.nextFloat() * height,
                if (pick < 0.5f) 2.2f + 1.4f * random.nextFloat() else if (pick < 0.86f) 3.6f + 2.4f * random.nextFloat() else 6f + 3.6f * random.nextFloat(),
            )
        }
        val follow = 1 - exp(-dt * 16)
        // Backwards, as the last drop takes the place of one that goes.
        var index = count - 1
        while (index >= 0) {
            // A drop that ran may have taken in some of the last ones.
            if (index >= count) { index = count - 1; continue }
            still[index] += dt
            shown[index] += (radius[index] - shown[index]) * follow
            if (wanted[index] > 0) run(index, dt)
            else {
                if (radius[index] > hold[index]) start(index)
                // What is small dries.
                else radius[index] -= dt * if (radius[index] < 2.4f) 0.13f else 0.035f
                speed[index] *= exp(-dt * 9)
            }
            if (index < count && (radius[index] < 1.7f || y[index] - 3 * radius[index] > height)) remove(index)
            index--
        }
        for (trail in trails) trail.dry(dt)
    }

    /** A drop of [size] lands, or joins the one that it hits. */
    fun land(atX: Float, atY: Float, size: Float) {
        for (index in 0 until count) if (touches(index, atX, atY, size)) return take(index, size)
        if (count >= room) return
        val index = count++
        x[index] = atX; y[index] = atY; radius[index] = size
        shown[index] = size * 0.35f
        speed[index] = 0f; wanted[index] = 0f; still[index] = 0f
        shape[index] = random.nextFloat()
        hold[index] = HOLDS_FROM + (HOLDS_TO - HOLDS_FROM) * random.nextFloat()
        trailOf[index] = -1
    }

    private fun touches(index: Int, atX: Float, atY: Float, size: Float): Boolean {
        val dx = x[index] - atX
        val dy = y[index] - atY
        val reach = (radius[index] + size) * 0.86f
        return dx * dx + dy * dy < reach * reach
    }

    /** [index] takes in a drop of [size]. */
    private fun take(index: Int, size: Float) {
        if (size > radius[index] * 0.3f) still[index] = 0f
        radius[index] = cbrt(cube(radius[index]) + cube(size))
    }

    private fun start(index: Int) {
        wanted[index] = 30f
        change[index] = 0.3f
        untilBead[index] = 6f
        var trail = trails.indexOfFirst { !it.live && it.count == 0 }
        // The driest one makes way.
        if (trail < 0) trail = trails.indices.filter { !trails[it].live }.maxByOrNull { trails[it].age[0] } ?: -1
        trailOf[index] = trail
        if (trail >= 0) trails[trail].run { live = true; count = 0 }
    }

    private fun stop(index: Int) {
        wanted[index] = 0f
        hold[index] = radius[index] + 1.6f + 3f * random.nextFloat()
        if (trailOf[index] >= 0) trails[trailOf[index]].live = false
        trailOf[index] = -1
    }

    private fun run(index: Int, dt: Float) {
        change[index] -= dt
        if (change[index] <= 0) {
            change[index] = 0.12f + 0.75f * random.nextFloat()
            // It sticks for a moment, or gives way at once.
            wanted[index] = if (random.nextFloat() < 0.3f) 5f + 14 * random.nextFloat() else (50 + 190 * random.nextFloat()) * radius[index] / 8
        }
        speed[index] += (wanted[index] - speed[index]) * (1 - exp(-dt * 7))
        val way = speed[index] * dt
        y[index] += way
        x[index] += way * 0.16f * sin(y[index] * 0.035f + shape[index] * 2 * PI.toFloat())
        val size = radius[index]
        val trail = trailOf[index].takeIf { it >= 0 }?.let { trails[it] }
        if (trail != null && (trail.count == 0 || y[index] - trail.y[trail.count - 1] > TRAIL_STEP)) trail.add(x[index], y[index], size * 0.72f)
        // The trail is made of it.
        var left = cube(size) - way * 0.35f
        untilBead[index] -= way
        if (untilBead[index] <= 0) {
            untilBead[index] = size * (3f + 7f * random.nextFloat())
            val bead = size * (0.2f + 0.16f * random.nextFloat())
            val at = count
            if (count < room) {
                left -= cube(bead)
                x[at] = x[index] + size * 0.5f * (random.nextFloat() - 0.5f); y[at] = y[index] - size * 1.5f
                radius[at] = bead; shown[at] = bead * 0.6f; speed[at] = 0f; wanted[at] = 0f; still[at] = 0.6f
                shape[at] = random.nextFloat(); hold[at] = HOLDS_FROM; trailOf[at] = -1
                count++
            }
        }
        radius[index] = cbrt(left.coerceAtLeast(0f))
        // What it runs into becomes part of it, but not the beads that it has just left.
        var self = index
        var other = count - 1
        while (other >= 0) {
            if (other != self && y[other] > y[self] - radius[self] * 0.4f && touches(other, x[self], y[self], radius[self])) {
                val gain = radius[other]
                x[self] += (x[other] - x[self]) * 0.25f * (gain / radius[self]).coerceAtMost(1f)
                take(self, gain)
                if (self == count - 1) self = other.also { remove(other) } else remove(other)
            }
            other--
        }
        if (radius[self] < STOPS_AT) stop(self)
    }

    /** The last drop takes the place of [index]. */
    private fun remove(index: Int) {
        if (trailOf[index] >= 0) trails[trailOf[index]].live = false
        val last = --count
        if (index == last) return
        for (list in lists) list[index] = list[last]
        trailOf[index] = trailOf[last]
    }

    private val lists = arrayOf(x, y, radius, shown, speed, still, shape, hold, wanted, change, untilBead)

    /** How much taller than wide drop [index] is now: longer as it runs, and it wobbles after a hit. */
    fun stretch(index: Int): Float = 1 + (speed[index] / 240).coerceAtMost(0.7f) + 0.14f * exp(-5 * still[index]) * sin(24 * still[index]) + 0.012f * radius[index]

    fun isRunning(index: Int) = wanted[index] > 0

    private fun cube(value: Float) = value * value * value
}

/** A window that it has begun to rain on. */
internal fun wetGlass(width: Float, height: Float, amount: Float = 1f, seed: Int = Random.nextInt()) = RainGlass(width, height, seed).also { glass ->
    glass.amount = amount
    repeat(200) { glass.step(0.04f) }
}

/** The slope of a drop's surface at [out], from its middle at 0 to its edge at 1, as the share of a right angle that it leans by. */
internal fun dropLean(out: Float): Float {
    // A little flatter in the middle than a ball, as its weight spreads it.
    val t = out.coerceIn(0f, 0.9995f).toDouble()
    val steep = 0.92 * t.pow(POWER - 1) * (1 - t.pow(POWER)).pow(1 / POWER - 1)
    return (atan(steep) / (PI / 2)).toFloat()
}

private const val POWER = 2.15

internal fun distance(x: Float, y: Float) = sqrt(x * x + y * y)
