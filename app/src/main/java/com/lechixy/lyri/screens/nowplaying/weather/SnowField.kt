package com.lechixy.lyri.screens.nowplaying.weather

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

internal const val FLAKES_MAX = 1_000
private const val TURN = 2 * PI.toFloat()

/** What a flake looks like, from the farthest to the nearest. */
internal enum class Flake { Dot, Clump, Crystal, Blur }

/**
 * Falling snow, in dp. Each flake has a distance of its own that sets its size and pace. It swings and tumbles as it falls,
 * slower while it lies flat, and gusts of wind carry the near ones the farthest. Nothing is allocated while it runs.
 */
internal class SnowField(width: Float, height: Float, seed: Int = Random.nextInt()) {
    private val random = Random(seed)
    var width = width; private set
    var height = height; private set
    val x = FloatArray(FLAKES_MAX) { random.nextFloat() * width }
    val y = FloatArray(FLAKES_MAX) { random.nextFloat() * height }
    val kind = Array(FLAKES_MAX) { index ->
        // The first ones are there in a small window as well, so all kinds are among them.
        when (index % 30) {
            0 -> if (index % 60 == 0) Flake.Blur else Flake.Crystal
            in 1..4 -> Flake.Crystal
            in 5..11 -> Flake.Clump
            else -> Flake.Dot
        }
    }
    /** From 0 for the farthest to 1. */
    val near = FloatArray(FLAKES_MAX) { index ->
        val pick = random.nextFloat()
        when (kind[index]) {
            Flake.Dot -> 0.32f * pick
            Flake.Clump -> 0.3f + 0.4f * pick
            Flake.Crystal -> 0.52f + 0.4f * pick
            Flake.Blur -> 0.94f + 0.06f * pick
        }
    }
    val radius = FloatArray(FLAKES_MAX) { index -> if (kind[index] == Flake.Blur) 10f + 20f * random.nextFloat() else 0.65f + 7.4f * near[index].pow(1.8f) }
    /** How it is turned, and how far it is tipped away from the reader. */
    val turn = FloatArray(FLAKES_MAX) { random.nextFloat() * TURN }
    val tip = FloatArray(FLAKES_MAX) { random.nextFloat() * TURN }
    val shape = IntArray(FLAKES_MAX) { random.nextInt(1 shl 16) }
    private val turning = FloatArray(FLAKES_MAX) { (random.nextFloat() - 0.5f) * 1.5f }
    private val tipping = FloatArray(FLAKES_MAX) { 0.35f + 1.1f * random.nextFloat() }
    private val swing = FloatArray(FLAKES_MAX) { random.nextFloat() * TURN }
    private val pace = FloatArray(FLAKES_MAX) { 0.55f + 0.75f * random.nextFloat() }
    private var seconds = random.nextFloat() * 60.0

    /** How hard it snows; 1 is the usual. */
    var amount = 1f
    /** As many flakes as the window has room for. */
    val count get() = (amount * (width * height / 1_500).coerceAtLeast(120f)).toInt().coerceAtMost(FLAKES_MAX)

    fun resize(toWidth: Float, toHeight: Float) {
        if (toWidth == width && toHeight == height || toWidth <= 0 || toHeight <= 0) return
        for (index in x.indices) { x[index] *= toWidth / width; y[index] *= toHeight / height }
        width = toWidth
        height = toHeight
    }

    /** How fast the air moves to the side, in dp a second: it breathes, and now and then there is a gust. */
    internal fun wind(at: Double): Float {
        val gust = sin(at / 5.3 + 0.8).coerceAtLeast(0.0).pow(5)
        return (9 * sin(at / 7.7) + 5 * sin(at / 3.1 + 1.3) + 46 * gust * sin(at / 23 + 0.4)).toFloat()
    }

    fun step(passed: Float) {
        val dt = passed.coerceIn(0f, 0.05f)
        seconds += dt
        val wind = wind(seconds)
        for (index in 0 until count) {
            val near = near[index]
            swing[index] += dt * (0.9f + 0.9f * pace[index])
            turn[index] += dt * turning[index]
            tip[index] += dt * tipping[index]
            // Edge on, the air lets it through faster.
            val flat = cos(tip[index]).let { it * it }
            val fall = (15 + 66 * near) * pace[index] * (1.18f - 0.36f * flat)
            // The air eddies: neighbours are pushed much the same way.
            val eddy = sin(y[index] * 0.011f + (seconds * 0.6).toFloat()) * cos(x[index] * 0.008f - (seconds * 0.35).toFloat())
            x[index] += dt * (wind * (0.3f + 0.9f * near) + (7 + 19 * near) * sin(swing[index]) + 13 * eddy)
            y[index] += dt * fall
            val edge = radius[index] * 1.5f
            if (y[index] > height + edge) {
                y[index] = -edge
                x[index] = random.nextFloat() * width
            }
            if (x[index] > width + edge) x[index] = -edge else if (x[index] < -edge) x[index] = width + edge
        }
    }
}

/** How far the frost has grown from the corners after [seconds] of snow, from 0 to 1: at first quickly, then ever slower. */
internal fun frostAt(seconds: Double): Float = (0.28 + 0.72 * (1 - exp(-seconds / 55))).toFloat()
