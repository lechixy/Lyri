package com.lechixy.lyri.screens.nowplaying.motion

/*
 * Port of `scatter` in lechixynext `src/components/activity/lyricWords.tsx`: what each letter of a word whose letters
 * move apart is given to go its own way by.
 */

/**
 * Letter [index] of [count]: a random way to fly ([x] and [y] in em, [spin] in degrees), a random number from 0 to 1
 * ([chance]), and its place in the word.
 */
data class Scatter(val x: Float, val y: Float, val spin: Float, val delayMs: Int, val chance: Float, val index: Int, val count: Int) {
    /** How many letters it is from the middle, with its sign. */
    val step get() = index - (count - 1) / 2f
    /** -1 at the word's start, 0 in its middle, 1 at its end. */
    val out get() = if (count > 1) 2 * step / (count - 1) else 0f
    val edge get() = kotlin.math.abs(out)
    val along get() = if (count > 1) index.toFloat() / (count - 1) else 0f
    /** 1 and -1 in turn. */
    val side get() = if (index % 2 == 0) 1f else -1f
}

/** A repeatable random number in [0, 1) for a seed, so a letter scatters the same way on every draw. */
private fun scatterRandom(seed: Long): Double {
    var t = (seed + 0x6d2b79f5L).toInt()
    t = (t xor (t ushr 15)) * (t or 1)
    t = t xor (t + (t xor (t ushr 7)) * (t or 61))
    return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
}

private fun hundredths(value: Double) = (Math.round(value * 100) / 100.0).toFloat()

/** Where letter [index] of [count] flies when its word bursts: outward from the middle, mostly up, at a random angle. */
fun scatter(seed: Long, index: Int, count: Int): Scatter {
    fun random(salt: Int) = scatterRandom(seed * 31 + index * 977 + salt)
    val outward = if (count > 1) (index - (count - 1) / 2.0) / (count - 1) else 0.0
    val chance = random(5)
    return Scatter(
        x = hundredths(outward * 1.5 + (random(1) - 0.5) * 1.1),
        y = hundredths(-0.25 - random(2) * 0.95 + if (random(3) < 0.3) 1.1 else 0.0),
        spin = Math.round((random(4) - 0.5) * 260).toFloat(),
        delayMs = Math.round(chance * 40).toInt(),
        chance = chance.toFloat(),
        index = index,
        count = count,
    )
}

/** The scatter seed of a text without word timing. */
fun shardSeed(text: String): Long {
    var seed = 0L
    var index = 0
    while (index < text.length) {
        val point = text.codePointAt(index)
        seed = (seed * 31 + point) and 0xffffffffL
        index += Character.charCount(point)
    }
    return seed
}
