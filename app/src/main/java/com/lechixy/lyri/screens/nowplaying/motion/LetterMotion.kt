package com.lechixy.lyri.screens.nowplaying.motion

import androidx.compose.animation.core.Easing
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

/*
 * The site's letter motions as data: what the letters of a themed word do while it bursts. They are written in
 * lechixynext `_lyricLetters.scss` and measured by its scripts/build-lyrics-effects.cjs.
 */

/** A value that depends on the letter: [base] plus each of the letter's own values (see [Scatter]) times its factor. */
@Serializable
class LetterTerms(
    val base: Float = 0f,
    val out: Float = 0f,
    val step: Float = 0f,
    val edge: Float = 0f,
    val along: Float = 0f,
    val side: Float = 0f,
    val chance: Float = 0f,
    val x: Float = 0f,
    val y: Float = 0f,
    val spin: Float = 0f,
) {
    fun of(letter: Scatter): Float = base + out * letter.out + step * letter.step + edge * letter.edge + along * letter.along +
        side * letter.side + chance * letter.chance + x * letter.x + y * letter.y + spin * letter.spin
}

/** Most values are the same for every letter and are written as a plain number. */
internal object LetterValue : JsonTransformingSerializer<LetterTerms>(LetterTerms.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonPrimitive) JsonObject(mapOf("base" to element)) else element
}

private val One = LetterTerms(base = 1f)
private val Zero = LetterTerms()

/** A pose at [at] of the way through: offsets in em, angles in degrees, and how much of its glow shows. */
@Serializable
class LetterKey(
    val at: Float,
    val ease: String,
    @Serializable(LetterValue::class) val x: LetterTerms = Zero,
    @Serializable(LetterValue::class) val y: LetterTerms = Zero,
    @Serializable(LetterValue::class) val turn: LetterTerms = Zero,
    @Serializable(LetterValue::class) val skew: LetterTerms = Zero,
    @Serializable(LetterValue::class) val sx: LetterTerms = One,
    @Serializable(LetterValue::class) val sy: LetterTerms = One,
    @Serializable(LetterValue::class) val alpha: LetterTerms = One,
    @Serializable(LetterValue::class) val glow: LetterTerms = Zero,
)

/** A letter motion lasts [share] of the burst and [extra] ms more, from [delay] ms on. [origin] is a share of the letter's box. */
@Serializable
class LetterMotion(
    val share: Float,
    val extra: Float,
    @Serializable(LetterValue::class) val delay: LetterTerms = Zero,
    val origin: List<Float> = listOf(0.5f, 0.85f),
    val keys: List<LetterKey>,
) {
    internal val eases: List<Easing?> = keys.map { cssEasing(it.ease) }

    init {
        require(keys.size >= 2 && origin.size == 2 && keys.zipWithNext().all { (a, b) -> a.at < b.at }) { "Broken letter motion" }
    }
}

/** One moment of a moving letter. Reused from frame to frame. */
class LetterPose {
    var x = 0f; var y = 0f
    var turn = 0f; var skew = 0f
    var scaleX = 1f; var scaleY = 1f
    var alpha = 1f; var glow = 0f
    /** How much of the glow the letter has at rest still shows: all of it as the motion starts and ends, none between. */
    var rest = 0f
}

/** [motion] worked out for one letter, so that a frame only interpolates. */
class LetterFlight(val motion: LetterMotion, letter: Scatter) {
    private val delayMs = motion.delay.of(letter)
    private val values = FloatArray(motion.keys.size * FIELDS).also { values ->
        motion.keys.forEachIndexed { index, key ->
            listOf(key.x, key.y, key.turn, key.skew, key.sx, key.sy, key.alpha, key.glow)
                .forEachIndexed { field, terms -> values[index * FIELDS + field] = terms.of(letter) }
        }
    }

    /** Sets [pose] to where the letter is [elapsedMs] into a burst of [burstMs]; false while it is at rest. */
    fun pose(elapsedMs: Float, burstMs: Float, extraMs: Float, pose: LetterPose): Boolean {
        val progress = (elapsedMs - delayMs) / (burstMs * motion.share + extraMs)
        if (!(progress > 0f && progress < 1f)) return false
        val keys = motion.keys
        var next = 1
        while (next < keys.size - 1 && keys[next].at <= progress) next++
        val from = keys[next - 1].at
        val ease = motion.eases[next - 1]
        val t = ease?.transform(((progress - from) / (keys[next].at - from)).coerceIn(0f, 1f)) ?: 0f
        fun value(field: Int): Float {
            val a = values[(next - 1) * FIELDS + field]
            return a + (values[next * FIELDS + field] - a) * t
        }
        pose.x = value(0); pose.y = value(1)
        pose.turn = value(2); pose.skew = value(3)
        pose.scaleX = value(4); pose.scaleY = value(5)
        // The first and last key leave the glow to the word, as the site's keyframes do.
        val left = if (next == 1) 1f else 0f
        val back = if (next == keys.size - 1) 1f else 0f
        pose.rest = (left + (back - left) * t).coerceIn(0f, 1f)
        pose.alpha = value(6).coerceIn(0f, 1f); pose.glow = value(7).coerceIn(0f, 1f)
        return true
    }

    private companion object {
        const val FIELDS = 8
    }
}
