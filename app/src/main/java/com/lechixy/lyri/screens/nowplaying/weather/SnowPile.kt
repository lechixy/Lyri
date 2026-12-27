package com.lechixy.lyri.screens.nowplaying.weather

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

internal const val PILE_CUTS = 80
private const val PIECES = 260
/** Snow that lies steeper than this slides. */
private const val STEEP = 0.8f
/** How deep it can get at the most, and how fast it falls, in dp and dp a second. */
private const val DEEPEST = 24f
private const val FALLS = 0.32f
/** So much snow has to gather at an edge until a lump of it falls. */
private const val LUMP = 26f

/**
 * Snow that settles on the cover, in dp around its middle. It lies as steep as snow can and slides where the cover's edge is
 * steeper, so a record carries less than a picture and one that turns takes it along. When too much has gathered, or the
 * cover changes under it, it breaks off and falls. Nothing is allocated while it runs.
 */
internal class SnowPile(seed: Int = Random.nextInt()) {
    private val random = Random(seed)
    /** How deep the snow is at each cut, from the left edge of the cover to the right one. */
    val depth = FloatArray(PILE_CUTS + 1)
    /** Seconds until a cut breaks off, once it is going to. */
    private val breaks = FloatArray(PILE_CUTS + 1) { -1f }
    private var side = 0f
    private var limit = 15f
    private var lastRound = -1f
    private var waiting = 0f
    private var lost = FloatArray(2)
    private var seconds = random.nextFloat() * 90.0

    /** Falling lumps and powder. */
    var pieces = 0; private set
    val x = FloatArray(PIECES)
    val y = FloatArray(PIECES)
    val size = FloatArray(PIECES)
    val turn = FloatArray(PIECES)
    /** What is left of its life, from 1 to 0. */
    val life = FloatArray(PIECES)
    val powder = BooleanArray(PIECES)
    private val speedX = FloatArray(PIECES)
    private val speedY = FloatArray(PIECES)
    private val fades = FloatArray(PIECES)
    private val turns = FloatArray(PIECES)
    private val heavy = FloatArray(PIECES)
    /** What broke off but still hangs on what breaks off next. */
    private var loose = 0f

    /** Where cut [index] is on a cover of this [shape]. */
    fun place(shape: CoverShape, index: Int) = (index * 2f / PILE_CUTS - 1) * shape.half

    /** [amount] is how hard it snows, and [spin] whether the record under it turns, 0 to 1. */
    fun step(passed: Float, shape: CoverShape, amount: Float, spin: Float) {
        val dt = passed.coerceIn(0f, 0.05f)
        if (dt == 0f || shape.half <= 1) return
        seconds += dt
        waiting -= dt
        if (side != shape.half) {
            // Another size of the same cover carries as much as its size.
            if (side > 0 && lastRound == shape.round) for (index in depth.indices) depth[index] *= (shape.half / side).coerceIn(0.5f, 1.5f)
            side = shape.half
        }
        // While a picture becomes a record, or the other way round, most of it is shaken off.
        if (lastRound >= 0 && abs(shape.round - lastRound) / dt > 0.35f) shake()
        lastRound = shape.round

        val cut = 2 * shape.half / PILE_CUTS
        val wide = shape.half / 180
        var most = 0f
        for (index in depth.indices) {
            if (shape.reach(place(shape, index)) < 0) {
                fall(shape, index, depth[index])
                depth[index] = 0f
                continue
            }
            // It drifts into low hills that wander.
            val at = index / PILE_CUTS.toFloat()
            val drift = 1 + 0.45f * sin(at * 9 + (seconds * 0.05).toFloat()) + 0.3f * sin(at * 23 - (seconds * 0.031).toFloat())
            depth[index] += dt * FALLS * amount * drift * sqrt((1 - depth[index] / DEEPEST).coerceAtLeast(0f))
            most = maxOf(most, depth[index])
            if (breaks[index] >= 0) {
                breaks[index] -= dt
                if (breaks[index] < 0) {
                    breaks[index] = -1f
                    // A thin layer holds on.
                    val gone = depth[index] * (0.72f + 0.2f * random.nextFloat())
                    depth[index] -= gone
                    loose += gone * cut / 5
                    // Neighbours come off together, in lumps of all sizes.
                    if (random.nextFloat() < 0.42f || loose > 26) {
                        fall(shape, index, loose)
                        loose = 0f
                    }
                }
            }
        }
        settle(shape, cut, dt, spin)
        if (most > limit * wide.coerceIn(0.6f, 1.2f) && waiting <= 0) avalanche()
        move(dt, shape)
    }

    /** Moves snow from cuts that stand too high to the ones beside them, and off the ends. */
    private fun settle(shape: CoverShape, cut: Float, dt: Float, spin: Float) {
        val flow = 1 - exp(-dt * 14)
        fun top(index: Int): Float {
            val reach = shape.reach(place(shape, index).coerceIn(-shape.half * 0.998f, shape.half * 0.998f))
            return reach + depth[index]
        }
        fun give(index: Int, to: Int) {
            val over = top(index) - (if (to in depth.indices) top(to) else top(index) - 3 * cut) - STEEP * cut
            if (over <= 0 || depth[index] <= 0) return
            val moved = min(depth[index], over * 0.5f) * flow
            depth[index] -= moved
            if (to in depth.indices) depth[to] += moved else lose(shape, if (to < 0) 0 else 1, moved * cut)
        }
        for (index in 0 until PILE_CUTS / 2 + 1) {
            give(PILE_CUTS / 2 - index, PILE_CUTS / 2 - index - 1)
            give(PILE_CUTS / 2 + index, PILE_CUTS / 2 + index + 1)
        }
        // A turning record takes it along, clockwise.
        val taken = (0.35f * dt * spin * shape.round * PILE_CUTS / 10).coerceAtMost(0.4f)
        if (taken > 0) for (index in PILE_CUTS downTo 1) {
            val moved = depth[index - 1] * taken * 0.5f
            depth[index - 1] -= moved
            depth[index] += moved
        }
    }

    /** Snow that went over the left or right [end] gathers until it is a lump. */
    private fun lose(shape: CoverShape, end: Int, much: Float) {
        lost[end] += much
        if (lost[end] < LUMP) return
        fall(shape, if (end == 0) 1 else PILE_CUTS - 1, lost[end] / 8)
        lost[end] = 0f
    }

    /** All of it comes off, from a place in the middle outwards. */
    fun shake() {
        if (waiting > 0) return
        waiting = 0.9f
        crack(0, PILE_CUTS, 0.008f)
    }

    private fun avalanche() {
        waiting = 2.5f
        limit = 12f + 8f * random.nextFloat()
        val long = (PILE_CUTS * (0.35f + 0.4f * random.nextFloat())).toInt()
        val from = random.nextInt(PILE_CUTS - long)
        crack(from, from + long, 0.017f)
    }

    private fun crack(from: Int, to: Int, pace: Float) {
        val start = from + (to - from) / 4 + random.nextInt((to - from) / 2 + 1)
        for (index in from..to) if (depth[index] > 0.8f) breaks[index] = abs(index - start) * pace + 0.05f * random.nextFloat()
    }

    /** [much] snow falls off at cut [index], as a lump with some powder. */
    private fun fall(shape: CoverShape, index: Int, much: Float) {
        if (much < 0.35f) return
        val atX = place(shape, index)
        val atY = -shape.reach(atX.coerceIn(-shape.half * 0.99f, shape.half * 0.99f))
        val wide = (1.4f + 1.9f * sqrt(much)).coerceAtMost(10.5f)
        val high = wide.coerceAtMost(8f)
        add(atX, atY - high * random.nextFloat(), wide * (0.8f + 0.2f * random.nextFloat()), false)
        // Crumbs and powder come along.
        repeat((much / 4).toInt().coerceAtMost(3)) {
            add(atX + 3 * wide * (random.nextFloat() - 0.5f), atY - high * 1.4f * random.nextFloat(), wide * (0.2f + 0.35f * random.nextFloat()), false)
        }
        repeat(if (much > 2) 3 else 1) { add(atX + 2.4f * wide * (random.nextFloat() - 0.5f), atY - high * 1.5f * random.nextFloat(), 1f + 2.4f * random.nextFloat(), true) }
    }

    private fun add(atX: Float, atY: Float, wide: Float, dust: Boolean) {
        if (pieces == PIECES) return
        val index = pieces++
        x[index] = atX; y[index] = atY; size[index] = wide; powder[index] = dust
        speedX[index] = (random.nextFloat() - 0.5f) * (if (dust) 34f else 30f) + atX / side.coerceAtLeast(1f) * 12
        speedY[index] = if (dust) -8f * random.nextFloat() else 34f * random.nextFloat()
        // Air holds small lumps back more than large ones.
        heavy[index] = if (dust) 1f else (0.45f + 0.075f * wide) * (0.85f + 0.3f * random.nextFloat())
        turn[index] = random.nextFloat() * 2 * PI.toFloat()
        turns[index] = (random.nextFloat() - 0.5f) * 5
        life[index] = 1f
        fades[index] = if (dust) 0.7f + 0.5f * random.nextFloat() else 0.75f + 0.3f * random.nextFloat()
    }

    private fun move(dt: Float, shape: CoverShape) {
        var index = pieces - 1
        while (index >= 0) {
            // Powder hangs in the air, lumps do not.
            val pull = (if (powder[index]) 60f else 400f) * heavy[index]
            val drag = if (powder[index]) 1.7f else 0.35f
            speedY[index] += (pull - drag * speedY[index]) * dt
            speedX[index] *= exp(-drag * dt)
            x[index] += speedX[index] * dt
            y[index] += speedY[index] * dt
            turn[index] += turns[index] * dt
            // A lump goes to pieces on its way and is gone soon after the cover.
            if (powder[index] || y[index] > shape.half * 0.55f) life[index] -= dt * fades[index] * if (powder[index]) 1f else 2.6f
            if (!powder[index] && random.nextFloat() < dt * 9) add(x[index], y[index], 0.9f + 1.4f * random.nextFloat(), true)
            if (life[index] <= 0) {
                val last = --pieces
                for (list in arrays) list[index] = list[last]
                powder[index] = powder[last]
            }
            index--
        }
    }

    private val arrays = arrayOf(x, y, size, turn, life, speedX, speedY, fades, turns, heavy)
}
