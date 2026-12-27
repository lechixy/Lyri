package com.lechixy.lyri.screens.nowplaying.weather

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.Mood
import com.lechixy.lyri.screens.nowplaying.mixSrgb
import com.lechixy.lyri.screens.nowplaying.scattered
import com.lechixy.lyri.screens.nowplaying.tunnel.StarStreak
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Rain or snow that comes toward the reader in the tunnel, where its stars would be; an [amount] of 1 is the usual. [strength] is read on every frame. */
internal class FlyingWeather(val mood: Mood, val amount: Float, val strength: () -> Float)

/** How often the one with this [seed] is there when there is [amount] of them: not at all, once, or once more elsewhere. */
internal fun timesThere(seed: Int, amount: Float): Int = floor(amount + scattered(seed * 7 + 3) * 0.999f).toInt()

/** Paints what [mood] brings to the tunnel; null when that is nothing, and until its pictures are there. */
@Composable
internal fun rememberFlyingPainter(mood: Mood?, album: AlbumColors): FlyingPainter? {
    val sheet by produceState<Pair<Mood, Bitmap>?>(null, mood) {
        value = when (mood) {
            Mood.Rain -> withContext(Dispatchers.Default) { mood to rainSheet() }
            Mood.Snow -> withContext(Dispatchers.Default) { mood to snowSheet() }
            else -> null
        }
    }
    return remember(sheet, album) { sheet?.let { (kind, pictures) -> FlyingPainter(kind, pictures, album) } }
}

/** The most sprites there are: each star, and once more elsewhere. */
private const val FLYING = 1_600

private const val PITCHED = 330
private const val PITCHED_MAX = 2 * PITCHED

internal class FlyingPainter(val mood: Mood, sheet: Bitmap, album: AlbumColors) {
    private val sprites = SpriteBatch(sheet, FLYING)
    private val color = mixSrgb(Color.White, album.primary, if (mood == Mood.Snow) 0.12f else 0.35f).toArgb() and 0xFFFFFF

    /** Snow in the place of the stars' [streaks]. It all comes from [end], where the tunnel ends, in pixels; [share] of it is there. */
    fun DrawScope.drawSnow(streaks: List<StarStreak>, end: Offset, share: Float, amount: Float) {
        sprites.clear()
        for (streak in streaks) repeat(timesThere(streak.seed, amount)) { time ->
            val near = ((streak.width - 0.9f) / 1.25f).coerceIn(0f, 1f)
            // The second one is turned around the end, each by an angle of its own, so that no two are seen to belong together.
            val turn = if (time == 0) 0f else (120 + 120 * scattered(streak.seed * 7 + 4)) * PI.toFloat() / 180
            val fromX = streak.headX * density - end.x
            val fromY = streak.headY * density - end.y
            snow(streak, end.x + fromX * cos(turn) - fromY * sin(turn), end.y + fromX * sin(turn) + fromY * cos(turn), near, share)
        }
        sprites.draw(drawContext.canvas.nativeCanvas)
    }

    /** Rain that falls through the [window] and toward the reader, after [seconds] of it; the words are around [centre]. All in pixels. */
    fun DrawScope.drawRain(seconds: Double, window: Rect, centre: Offset, share: Float, amount: Float) {
        sprites.clear()
        val unit = weatherUnit(IntSize(window.width.toInt(), window.height.toInt()), density)
        val rain = PitchedRain(centre.x, centre.y, max(window.width, window.height))
        val force = rainForce(seconds)
        val slant = rainSlant(seconds)
        val first = rain.wayAt(window.top - 40 * unit)
        // A drop leaves when its tail does.
        val last = rain.wayAt(window.bottom + 0.12f * rain.focal)
        // Above the centre all of them are closer together, so they must reach farther to fill the corners.
        val reach = 1.08f / rain.grown(first)
        val all = PITCHED * (window.width * window.height / (unit * unit) / 600_000).coerceIn(0.35f, 1f) * amount
        repeat(all.roundToInt().coerceAtMost(PITCHED_MAX)) { index ->
            // The harder it rains the more of them there are.
            val there = ((force * all - index) / (0.12f * all)).coerceIn(0f, 1f)
            if (there <= 0) return@repeat
            // Most are far away: thin, short and slow. The nearest ones rush by.
            val near = scattered(index * 7 + 2).let { it * it * it }
            val distance = 1 - 0.72f * near
            val way = seconds / (1.15 * distance) + scattered(index * 7 + 1)
            val round = floor(way)
            val head = first + (last - first) * (way - round).toFloat()
            val tail = head - 0.03f / distance
            val at = window.left + scattered(index * 7 + 3 + round.toInt() * 131) * window.width
            val passes = centre.x + (at - centre.x) * reach
            val x = rain.x(head, passes, slant)
            val y = rain.y(head)
            val dx = x - rain.x(tail, passes, slant)
            val dy = y - rain.y(tail)
            val long = hypot(dx, dy)
            val wide = (0.6f + 1.2f * near) * rain.grown(head).coerceAtMost(1.7f) * unit
            sprites.add(Streak, x - dx / 2, y - dy / 2, wide, long / 2, tint(share * there * (0.2f + 0.3f * near), color), dy / long, -dx / long)
        }
        sprites.draw(drawContext.canvas.nativeCanvas)
    }

    private fun DrawScope.snow(streak: StarStreak, x: Float, y: Float, near: Float, share: Float) {
        val radius = (1.1f + 13f * near * near) * density
        // It turns as it comes, each its own way.
        val turn = streak.seed * 2.4f + near * (3 + streak.seed % 5) * if (streak.seed % 2 == 0) 1 else -1
        val alpha = streak.alpha * share * (0.55f + 0.4f * near)
        if (near < 0.32f) sprites.add(Dot, x, y, radius * 1.5f, radius * 1.5f, tint(alpha, color))
        else if (streak.seed % 3 == 0) sprites.add(flake(streak.seed % CRYSTALS, radius), x, y, radius * 1.5f, radius * 1.5f * abs(cos(turn * 1.3f)).coerceAtLeast(0.25f), tint(alpha, color), cos(turn), sin(turn))
        else sprites.add(flake(CRYSTALS + streak.seed % CLUMPS, radius), x, y, radius * 1.35f, radius * 1.15f, tint(alpha * 0.9f, color), cos(turn), sin(turn))
    }
}
