package com.lechixy.lyri.screens.nowplaying.motion

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lechixy.lyri.data.emphasis.Cue
import com.lechixy.lyri.data.emphasis.activeCue
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.findLyricLine

/** A word that began longer ago than this, as after a seek, is no longer felt. */
private const val LATE_MS = 220L
/** The least time between the starts of two words that are felt. */
private const val APART_MS = 450L

/** How a themed word feels: [steps] alternate between a length in milliseconds and a strength from 0 to 255. */
internal enum class WordFeel(private vararg val steps: Int) {
    Tap(28, 90),
    Heartbeat(45, 170, 95, 0, 70, 255, 230, 0, 45, 120, 95, 0, 60, 190),
    Strike(90, 255, 35, 0, 45, 130, 50, 0, 30, 60),
    Crackle(12, 150, 45, 0, 8, 90, 30, 0, 16, 210, 70, 0, 8, 110, 25, 0, 12, 170, 55, 0, 8, 80),
    Patter(10, 70, 70, 0, 10, 110, 50, 0, 10, 60, 90, 0, 10, 100, 60, 0, 10, 70),
    Swell(70, 30, 70, 70, 80, 120, 80, 70, 80, 25),
    Tick(14, 160, 236, 0, 14, 110),
    Buzz(35, 200, 20, 0, 35, 140, 20, 0, 35, 220);

    val timings: LongArray get() = LongArray(steps.size / 2) { steps[it * 2].toLong() }
    val strengths: IntArray get() = IntArray(steps.size / 2) { steps[it * 2 + 1] }
}

internal val feelThemes: Map<WordFeel, Set<String>> = mapOf(
    WordFeel.Heartbeat to setOf("love", "heartbeat", "heartache", "lover", "romance", "longing", "yearning", "life", "rhythm", "pang"),
    WordFeel.Strike to setOf("thunder", "explosion", "impact", "fracture", "weapon", "landmine", "death", "battery", "brick", "failure", "danger", "breakup", "loud"),
    WordFeel.Crackle to setOf("fire", "spark", "hell", "heat", "smoke", "candle", "dust"),
    WordFeel.Patter to setOf("rain", "drizzle", "tears", "droplet", "water", "snow", "fallingSnow", "butterfly", "running", "footsteps"),
    WordFeel.Swell to setOf("wind", "breath", "sea", "depth", "sigh", "flood", "river", "howling", "sleep", "dream", "aurora", "swimming", "sailing"),
    WordFeel.Tick to setOf("time", "clockwork", "hourglass", "interval", "calendar", "now", "lastTime", "slowPace"),
    WordFeel.Buzz to setOf("electricity", "neon", "bass", "bee", "signalNoise", "call", "message", "restless", "chaos"),
)

private val feels = feelThemes.flatMap { (feel, themes) -> themes.map { it to feel } }.toMap()

/** How a word of [theme] feels; one light tap for themes with nothing of their own. */
internal fun wordFeel(theme: String): WordFeel = feels[theme] ?: WordFeel.Tap

/** Decides which words are felt: each once, as it begins, and never two at a time. */
internal class WordHapticTrigger {
    private var last: Cue? = null
    private var lastMs = Long.MIN_VALUE / 2

    fun next(rows: List<LyricRow>, starts: List<Long>, positionMs: Long, nowMs: Long): WordFeel? {
        val index = findLyricLine(starts, positionMs)
        val row = rows.getOrNull(index) as? LyricRow.Line
        val cue = row?.let { activeCue(it.cues, positionMs, it.endMs, rows.getOrNull(index + 1)?.startMs) }
        if (cue == last) return null
        last = cue
        if (cue == null || !cue.particles || positionMs - cue.startMs > LATE_MS || nowMs - lastMs < APART_MS) return null
        lastMs = nowMs
        return wordFeel(cue.theme)
    }
}

/** The motor of this device, or null where there is none, as on many tablets. */
internal fun Context.wordVibrator(): Vibrator? {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) getSystemService(VibratorManager::class.java)?.defaultVibrator
    else getSystemService(Vibrator::class.java)
    return vibrator?.takeIf { it.hasVibrator() }
}

private fun Vibrator.play(feel: WordFeel) {
    // Without control over its strength the motor would hum through a swell at full power.
    val shown = if (feel == WordFeel.Swell && !hasAmplitudeControl()) WordFeel.Tap else feel
    val effect = VibrationEffect.createWaveform(shown.timings, shown.strengths, -1)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
    else vibrate(effect)
}

/** Lets the themed words of [rows] be felt while the song plays and the page is open. [position] is read on every frame. */
@Composable
internal fun WordHaptics(rows: List<LyricRow>?, playing: Boolean, position: () -> Long) {
    val context = LocalContext.current
    val vibrator = remember(context) { context.wordVibrator() } ?: return
    WordHaptics(rows, playing, position) { vibrator.play(it) }
}

@Composable
internal fun WordHaptics(rows: List<LyricRow>?, playing: Boolean, position: () -> Long, play: (WordFeel) -> Unit) {
    if (rows == null || !playing) return
    val trigger = remember { WordHapticTrigger() }
    val latest by rememberUpdatedState(position)
    val latestPlay by rememberUpdatedState(play)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(rows, lifecycle) {
        val starts = rows.map { it.startMs }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) withFrameMillis { now -> trigger.next(rows, starts, latest(), now)?.let(latestPlay) }
        }
    }
}
