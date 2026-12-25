package com.lechixy.lyri.screens.nowplaying.tunnel

import com.lechixy.lyri.data.tunnel.TunnelUnit
import com.lechixy.lyri.data.tunnel.seeded
import com.lechixy.lyri.screens.nowplaying.PAUSED_STARS
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Port of the frame loop in lechixynext `src/components/activity/TunnelLyrics.tsx`. Every word sits at a depth set by how
 * far away its time is, z = (start - now) * speed: upcoming words wait small and faint near the vanishing point, the sung
 * word is at the focus plane (z = 0), and finished words fly past the camera. Lengths are in stage pixels where noted and
 * in dp for the constants, so the caller passes the stage size in dp.
 */

private const val FOCAL = 520.0
/** Depth travelled per millisecond of song time. */
private const val SPEED = 0.55
/** How long after a unit ends its letters may still settle. */
const val SETTLE_MS = 1_000L
private const val FAR_Z = 2_600.0
private const val STAR_FAR_Z = 2_400.0
/** How long a finished word takes to fly past and fade, in depth units. */
private const val FLY_PAST_Z = 300.0
/** A sung word drifts this far forward at most while it is held. */
private const val HOLD_DRIFT_Z = 60.0
/** The vanishing point sits this far above the centre (fraction of the height), so new words rise from the top. */
private const val HORIZON_LIFT = 0.22
private const val WARP_GAP_MS = 1_400.0
/** How quickly the camera follows its aim. */
private const val CAMERA_SMOOTH_MS = 240.0

/** One step of a critically damped spring toward [target]: the new value and velocity. */
internal fun springTo(value: Double, velocity: Double, target: Double, dt: Double): Pair<Double, Double> {
    val omega = 2 / CAMERA_SMOOTH_MS
    val x = omega * dt
    val decay = 1 / (1 + x + 0.48 * x * x + 0.235 * x * x * x)
    val change = value - target
    val temp = (velocity + omega * change) * dt
    return target + (change + temp) * decay to (velocity - omega * temp) * decay
}

internal fun smoothstep(edge0: Double, edge1: Double, value: Double): Double {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}

/** The font size (dp) for a stage of [width] by [height] dp: full screen gets big type. */
fun tunnelFontSize(width: Double, height: Double): Double = min(170.0, max(22.0, min(height * 0.16, width * 0.125)))

/** A unit's size at scale 1 and how much it shrinks to fit the stage at the focus plane. */
class UnitSize(val width: Double, val height: Double, stageWidth: Double) {
    val fit: Double = min(1.0, stageWidth * 0.82 / max(1.0, width))
}

private class Box(var x: Double, var y: Double, var width: Double, var height: Double)

/** Where one unit is drawn this frame: its centre, scale, turn in degrees, opacity and blur radius. */
class Placement internal constructor(val index: Int, internal val unit: TunnelUnit) {
    internal var z = 0.0
    internal var pointScale = 0.0
    internal var fit = 1.0
    private var box = Box(0.0, 0.0, 0.0, 0.0)
    internal var size: UnitSize? = null
    var scale = 0.0; internal set
    var turn = 0.0; internal set
    var alpha = 0.0; internal set
    var blur = 0.0; internal set
    val x get() = box.x
    val y get() = box.y
    val width get() = box.width
    val height get() = box.height

    internal fun place(x: Double, y: Double, width: Double, height: Double) {
        box.x = x
        box.y = y
        box.width = width
        box.height = height
    }
}

/** A streak of light: from its tail to its head, with the album colour it starts from. */
class StarStreak(val tailX: Float, val tailY: Float, val headX: Float, val headY: Float, val alpha: Float, val width: Float, val tint: Int)

/**
 * The state of one flight through a song's [units]. Call [frame] once per drawn frame, then read the results.
 * It takes over the camera of the flight [from] before it, so a new song starts without a jump.
 */
class TunnelFlight(private val units: List<TunnelUnit>, from: TunnelFlight? = null) {
    private class Group(val lead: Placement, val members: ArrayList<Placement> = ArrayList()) {
        var box = Box(0.0, 0.0, 0.0, 0.0)
        var solid = false
        val all get() = listOf(lead) + members
    }

    private var camX: Double = from?.camX ?: 0.0
    private var camY: Double = from?.camY ?: 0.0
    private var lastWidth: Double = from?.lastWidth ?: 0.0
    private var lastHeight: Double = from?.lastHeight ?: 0.0
    private var camVelocityX: Double = from?.camVelocityX ?: 0.0
    private var camVelocityY: Double = from?.camVelocityY ?: 0.0
    private val visibility = HashMap<Int, Double>()

    /** How far the stars have sped up into a warp, 0 to 1; the cover blurs with it. */
    var warp: Double = from?.warp ?: 0.0; private set
    var viewX: Double = from?.viewX ?: 0.0; private set
    var viewY: Double = from?.viewY ?: 0.0; private set
    /** The stage's slow roll, in degrees. */
    var tilt: Double = from?.tilt ?: 0.0; private set
    /** The unit being sung, or -1. */
    var active = -1; private set
    /** This frame's units, farthest first. */
    var placements = emptyList<Placement>(); private set

    /**
     * Advances the flight by [dtMs] to song time [now]. [timeMs] is a running clock for the sway. [sizeOf] measures a unit;
     * [width] and [height] are the stage's size in dp.
     */
    fun frame(now: Long, timeMs: Double, dtMs: Double, width: Double, height: Double, reduceMotion: Boolean, sizeOf: (Int) -> UnitSize) {
        val dt = min(64.0, dtMs)
        // The word being sung, or else the next one coming.
        active = -1
        var upcoming = -1
        for (index in units.indices) {
            if (units[index].startMs > now) {
                upcoming = index
                break
            }
            if (now < units[index].endMs) active = index
        }
        moveCamera(now, timeMs, dt, width, height, upcoming, reduceMotion)
        val placed = placeUnits(now, width, height, upcoming, reduceMotion, sizeOf)
        settle(placed, dt, now)
        placements = placed.values.sortedWith(compareBy({ (5000 - it.z).roundToInt() }, { it.index }))
        visibility.keys.retainAll(placed.keys)
    }

    /** The camera stays on the sung word, or on the last one in a gap, and glides so it reaches the next as that is due. */
    private fun moveCamera(now: Long, timeMs: Double, dt: Double, width: Double, height: Double, upcoming: Int, reduceMotion: Boolean) {
        val from = units.getOrNull(active) ?: units.getOrNull(upcoming - 1) ?: units.getOrNull(upcoming)
        val to = units.getOrNull(if (active >= 0) active + 1 else upcoming)
        var glide = 0.0
        if (from != null && to != null && from !== to) {
            val window = min(1600.0, max(450.0, (to.startMs - from.endMs + 450).toDouble()))
            glide = smoothstep(to.startMs - window, to.startMs.toDouble(), now.toDouble())
        }
        val aimX = if (from != null) from.x + ((to?.x ?: from.x) - from.x) * glide else 0.0
        val aimY = if (from != null) from.y + ((to?.y ?: from.y) - from.y) * glide else 0.0
        // Instrumental gaps speed the stars up into warp streaks and pull focus away from the cover.
        val waiting = if (active < 0) units.getOrNull(upcoming)?.let { (it.startMs - now).toDouble() } ?: (WARP_GAP_MS * 2) else 0.0
        val target = if (reduceMotion) 0.0 else smoothstep(WARP_GAP_MS * 0.6, WARP_GAP_MS * 1.6, waiting)
        warp += (target - warp) * (1 - exp(-dt / 450))
        // On a stage of another size the camera looks at the same place at once.
        if (lastWidth > 0) camX *= width / lastWidth
        if (lastHeight > 0) camY *= height / lastHeight
        lastWidth = width
        lastHeight = height
        springTo(camX, camVelocityX, aimX * width * 0.85, dt).let { camX = it.first; camVelocityX = it.second }
        springTo(camY, camVelocityY, aimY * height * 0.85, dt).let { camY = it.first; camVelocityY = it.second }
        val sway = if (reduceMotion) 0.0 else 1.0
        viewX = camX + sin(timeMs / 3200) * width * 0.025 * sway
        viewY = camY + cos(timeMs / 4100) * height * 0.02 * sway
        tilt = sin(timeMs / 5300) * 1.4 * sway
    }

    internal fun projectX(x: Double, scale: Double, parallax: Double, width: Double) = (x - viewX * parallax) * scale + width / 2
    internal fun projectY(y: Double, scale: Double, parallax: Double, height: Double) =
        (y - viewY * parallax) * scale + height / 2 - (1 - min(1.0, scale)) * height * HORIZON_LIFT

    private fun placeUnits(now: Long, width: Double, height: Double, upcoming: Int, reduceMotion: Boolean, sizeOf: (Int) -> UnitSize): Map<Int, Placement> {
        val placed = LinkedHashMap<Int, Placement>()
        // Past the last word nothing is upcoming; the units that just ended still fly out.
        val current = if (active >= 0) active else if (upcoming >= 0) upcoming else units.size
        for (index in max(0, current - 6) until units.size) {
            val unit = units[index]
            val sinceEnd = max(0.0, (now - unit.endMs).toDouble())
            val z: Double
            if (now < unit.startMs) {
                z = (unit.startMs - now) * SPEED
                if (z > FAR_Z) break
            } else {
                // A backing vocal holds still under its lead instead of drifting closer.
                val held = if (unit.backing) 0.0 else min((min(now, unit.endMs) - unit.startMs) * SPEED * 0.08, HOLD_DRIFT_Z)
                z = -held - sinceEnd * SPEED * 1.4
                if (z < -HOLD_DRIFT_Z - FLY_PAST_Z) continue
            }
            if (FOCAL + z < 40) continue

            val alpha: Double
            val blur: Double
            var past = 0.0
            if (z > 0) {
                // Upcoming words stay in the background so the sung word stands out.
                alpha = (0.2 + 0.35 * (1 - smoothstep(0.0, 900.0, z))) * (1 - smoothstep(FAR_Z * 0.75, FAR_Z, z))
                blur = min(4.0, z / 350)
            } else {
                // Only the flight after the word ends counts, so a long-held word stays sharp while it is sung.
                past = min(1.0, sinceEnd * SPEED * 1.4 / FLY_PAST_Z)
                alpha = 1 - smoothstep(0.0, 0.6, past)
                blur = 12 * past.pow(1.6)
            }
            if (alpha <= 0.01) continue

            val size = sizeOf(index)
            // It swings in from its side of the tunnel and leaves drifting and turning its own way.
            val far = if (reduceMotion || z <= 0) 0.0 else min(1.0, z / FAR_Z)
            val swing = far * far
            val away = if (reduceMotion) 0.0 else past * past
            val route = unit.route
            val pointScale = FOCAL / (FOCAL + z)
            val scale = pointScale * size.fit
            placed[index] = Placement(index, unit).also {
                it.z = z
                it.size = size
                it.pointScale = pointScale
                it.fit = size.fit
                it.scale = scale
                it.turn = tilt + route.spin * away
                it.alpha = if (unit.backing) alpha * 0.8 else alpha
                it.blur = if (blur > 0.25) blur else 0.0
                it.place(
                    projectX((unit.x + route.curveX * swing + route.exitX * away) * width, pointScale, 1.0, width),
                    projectY((unit.y + route.curveY * swing + route.exitY * away) * height, pointScale, 1.0, height),
                    size.width * scale, size.height * scale,
                )
            }
        }
        return placed
    }

    /** Glues each backing vocal under its lead, then dims words that pass behind a more prominent one. */
    private fun settle(placed: Map<Int, Placement>, dt: Double, now: Long) {
        val groups = LinkedHashMap<Int, Group>()
        for (placement in placed.values) {
            val lead = placement.unit.partner?.let(placed::get) ?: placement
            val group = groups.getOrPut(lead.index) { Group(lead) }
            if (placement !== lead) group.members += placement
        }
        for (group in groups.values) {
            glue(group)
            group.box = union(group.all)
            group.solid = group.all.any { it.z <= 0 && it.alpha > 0.15 }
        }

        // Most prominent first: the sung group, others being sung, departing ones (newest first), incoming ones (nearest first).
        val activeLead = placed[active]?.let { it.unit.partner?.takeIf(placed::containsKey) ?: it.index } ?: -1
        fun rank(group: Group) = when {
            group.lead.index == activeLead -> 0
            !group.solid -> 3
            group.all.any { it.unit.startMs <= now && now < it.unit.endMs } -> 1
            else -> 2
        }
        val ordered = groups.values.map { it to rank(it) }
            .sortedWith(compareBy({ it.second }, { if (it.second == 3) it.first.lead.z else -it.first.lead.index.toDouble() }))
        val fadeIn = 1 - exp(-dt / 160)
        val fadeOut = 1 - exp(-dt / 60)
        val taken = ArrayList<Box>()
        for ((group, _) in ordered) {
            var clear = 1.0
            if (group.lead.index != activeLead) {
                for (other in taken) clear = min(clear, 1 - 0.75 * min(1.0, covered(group.box, other) * 1.5))
            }
            val previous = visibility[group.lead.index] ?: clear
            val shown = previous + (clear - previous) * if (clear < previous) fadeOut else fadeIn
            visibility[group.lead.index] = shown
            group.all.forEach { it.alpha *= shown }
            // A word too faint to read does not hide the ones behind it.
            if (group.all.maxOf { it.alpha } > 0.12) taken += group.box
        }
    }

    /** Backing vocals sit right under the lead as drawn, at its depth, side by side when there are several. */
    private fun glue(group: Group) {
        if (group.members.isEmpty()) return
        val lead = group.lead
        for (member in group.members) {
            val size = member.size!!
            member.scale = lead.pointScale * member.fit
            member.place(0.0, 0.0, size.width * member.scale, size.height * member.scale)
        }
        val spacing = lead.height * 0.25
        var left = lead.x - (group.members.sumOf { it.width } + spacing * (group.members.size - 1)) / 2
        val y = lead.y + lead.height / 2 + lead.height * 0.1 + group.members.maxOf { it.height } / 2
        for (member in group.members) {
            member.place(left + member.width / 2, y, member.width, member.height)
            member.turn = lead.turn
            left += member.width + spacing
        }
    }

    private fun union(items: List<Placement>): Box {
        val left = items.minOf { it.x - it.width / 2 }
        val right = items.maxOf { it.x + it.width / 2 }
        val top = items.minOf { it.y - it.height / 2 }
        val bottom = items.maxOf { it.y + it.height / 2 }
        return Box((left + right) / 2, (top + bottom) / 2, right - left, bottom - top)
    }

    /** How much of [box] lies under [other], with a little breathing room. */
    private fun covered(box: Box, other: Box): Double {
        val x = (box.width + other.width) / 2 + 6 - abs(box.x - other.x)
        val y = (box.height + other.height) / 2 + 4 - abs(box.y - other.y)
        return if (x <= 0 || y <= 0) 0.0 else min(1.0, x * y / max(1.0, box.width * box.height))
    }
}

/** The part of the window the stars fill, in the coordinates of the words' stage (dp): the stage itself starts at 0, 0. */
class SkyBounds(val left: Double, val top: Double, val right: Double, val bottom: Double)

/**
 * The stars of the tunnel. They fill the whole window around the stage, share the words' camera, and fly on when a song
 * ends and the next one starts.
 */
class StarTunnel {
    private class Star(var x: Double, var y: Double, var z: Double, var tint: Int)

    private val random = seeded(4242)
    private val stars = ArrayList<Star>()
    private var speed = 1.0
    private var reachX = 0.0
    private var reachY = 0.0
    var streaks = emptyList<StarStreak>(); private set

    private fun spawn(star: Star, far: Boolean) {
        star.x = (random() * 2 - 1) * reachX * 1.3
        star.y = (random() * 2 - 1) * reachY * 1.3
        star.z = if (far) STAR_FAR_Z * (0.85 + random() * 0.15) else 40 + random() * STAR_FAR_Z
        star.tint = floor(random() * 3).toInt()
    }

    /** A steady flight that speeds up into warp in the gaps between lines and all but stops while the music is [paused]. [width] and [height] are the stage's size. */
    fun frame(dtMs: Double, flight: TunnelFlight, width: Double, height: Double, sky: SkyBounds, reduceMotion: Boolean, paused: Boolean = false) {
        val dt = min(64.0, dtMs)
        // The tunnel's middle is the stage's, so the stars must reach as far as the window's farther side.
        reachX = 2 * max(width / 2 - sky.left, sky.right - width / 2)
        reachY = 2 * max(height / 2 - sky.top, sky.bottom - height / 2)
        val seen = max(1.0, (sky.right - sky.left) * (sky.bottom - sky.top))
        val count = (min(400.0, max(80.0, seen / 2600)) * min(1.8, reachX * reachY / seen)).roundToInt()
        while (stars.size > count) stars.removeAt(stars.lastIndex)
        while (stars.size < count) stars += Star(0.0, 0.0, 0.0, 0).also { spawn(it, far = false) }

        val target = if (paused) PAUSED_STARS else if (reduceMotion) 0.25 else 1 + flight.warp * 2.4
        speed += (target - speed) * (1 - exp(-dt / 700))
        val velocity = SPEED * speed
        val visible = ArrayList<StarStreak>(stars.size)
        for (star in stars) {
            star.z -= velocity * dt
            if (star.z <= 12) spawn(star, far = true)
            val scale = FOCAL / (FOCAL + star.z)
            val headX = flight.projectX(star.x, scale, 0.6, width)
            val headY = flight.projectY(star.y, scale, 0.6, height)
            // Stars fade in from the distance and fade out as they reach the camera, instead of popping in and out.
            val alpha = (1 - smoothstep(STAR_FAR_Z * 0.55, STAR_FAR_Z, star.z)) * smoothstep(12.0, 260.0, star.z) * 0.95
            if (alpha <= 0.02 || headX < sky.left - 40 || headX > sky.right + 40 || headY < sky.top - 40 || headY > sky.bottom + 40) continue
            // The tail is where the star was a few frames ago, so faster stars draw longer streaks.
            val tailScale = FOCAL / (FOCAL + star.z + velocity * 80)
            visible += StarStreak(
                flight.projectX(star.x, tailScale, 0.6, width).toFloat(), flight.projectY(star.y, tailScale, 0.6, height).toFloat(),
                headX.toFloat(), headY.toFloat(), alpha.toFloat(), min(4.0, 0.9 + scale * 2).toFloat(), star.tint,
            )
        }
        streaks = visible
    }
}

/** Judges whether the device keeps the tunnel smooth, from the frame times while it is shown. */
class SpeedProbe {
    private val gaps = ArrayList<Double>()
    private var seen = 0

    /** Adds one frame time; true once, when enough frames show the tunnel runs too slowly. */
    fun add(gapMs: Double): Boolean {
        if (gaps.size >= FRAMES) return false
        // A long gap is a pause (the app was in the background), not a slow frame.
        if (++seen <= SKIP_FRAMES || gapMs > 250) return false
        gaps += gapMs
        if (gaps.size < FRAMES) return false
        val sorted = gaps.sorted()
        return sorted[sorted.size / 2] > SLOW_MEDIAN_MS || sorted[(sorted.size * 0.9).toInt()] > SLOW_P90_MS
    }

    private companion object {
        /** Frames measured before judging speed, after skipping the first ones (fonts and layout settling). */
        const val SKIP_FRAMES = 30
        const val FRAMES = 120
        /** Slower than about 35 fps in the typical frame, or with frequent long frames, counts as too slow. */
        const val SLOW_MEDIAN_MS = 1000.0 / 35
        const val SLOW_P90_MS = 50.0
    }
}
