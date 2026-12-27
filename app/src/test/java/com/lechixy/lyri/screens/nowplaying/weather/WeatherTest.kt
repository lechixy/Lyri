package com.lechixy.lyri.screens.nowplaying.weather

import com.lechixy.lyri.screens.nowplaying.Mood
import com.lechixy.lyri.screens.nowplaying.WeatherState
import com.lechixy.lyri.screens.nowplaying.outline
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    private val frame = 1 / 60f

    private fun RainGlass.water() = (0 until count).sumOf { radius[it].toDouble().pow(3) }

    @Test fun theGlassFillsAndStaysWithinItsRoom() {
        val glass = wetGlass(400f, 800f, seed = 3)
        assertTrue("${glass.count}", glass.count > glass.room / 3)
        repeat(60 * 60) {
            glass.step(frame)
            assertTrue(glass.count <= glass.room)
        }
        for (index in 0 until glass.count) assertTrue(glass.radius[index].isFinite() && glass.x[index].isFinite() && glass.radius[index] < 40)
    }

    @Test fun moreRainMakesMoreDrops() {
        assertTrue(wetGlass(400f, 800f, 2f, 3).count > 1.5 * wetGlass(400f, 800f, 0.5f, 3).count)
    }

    @Test fun dropsThatTouchBecomeOneOfAllTheirWater() {
        val glass = RainGlass(400f, 800f, 1)
        glass.land(100f, 100f, 4f)
        glass.land(104f, 100f, 3f)
        assertEquals(1, glass.count)
        assertEquals(64.0 + 27, glass.water(), 0.01)
    }

    @Test fun aHeavyDropRunsDownAndLeavesATrail() {
        val glass = RainGlass(400f, 800f, 1)
        glass.land(100f, 100f, 14f)
        repeat(60) { glass.step(frame) }
        assertTrue(glass.trails.any { it.count > 1 })
        assertTrue((0 until glass.count).any { glass.y[it] > 110 && glass.isRunning(it) })
    }

    @Test fun theGlassFollowsItsWindow() {
        val glass = RainGlass(400f, 800f, 1)
        glass.land(100f, 200f, 3f)
        glass.resize(800f, 400f)
        assertEquals(200f, glass.x[0], 0.01f)
        assertEquals(100f, glass.y[0], 0.01f)
    }

    @Test fun flakesStayInTheWindow() {
        val snow = SnowField(400f, 800f, 5)
        repeat(60 * 60) { snow.step(frame) }
        for (index in 0 until snow.count) {
            val edge = snow.radius[index] * 1.5f + 1
            assertTrue(snow.x[index] in -edge..400 + edge && snow.y[index] in -edge..800 + edge)
        }
        val usual = snow.count
        snow.amount = 2f
        assertTrue(snow.count > usual)
        snow.resize(4_000f, 4_000f)
        assertEquals(FLAKES_MAX, snow.count)
    }

    @Test fun frostGrowsAndNeverLeavesItsPicture() {
        assertTrue(frostAt(0.0) < frostAt(20.0) && frostAt(20.0) < frostAt(200.0))
        assertTrue(frostAt(1e6) <= 1f)
    }

    private fun cover(round: Float, side: Float = 300f) = CoverShape().apply { outline(round, side, 18f) }

    @Test fun theOutlineGoesFromAPictureToADisc() {
        val picture = cover(0f)
        assertEquals(150f, picture.reach(0f), 0.01f)
        assertEquals(150f, picture.reach(131f), 0.01f)
        assertTrue(picture.reach(149f) < 140)
        assertTrue(picture.reach(151f) < 0)
        val disc = cover(1f)
        assertEquals(disc.half, disc.reach(0f), 0.01f)
        assertEquals(disc.half * 0.8f, disc.reach(disc.half * 0.6f), 0.1f)
    }

    private fun SnowPile.lies() = depth.sum()

    private fun snowed(shape: CoverShape, seconds: Int, amount: Float = 1f) = SnowPile(7).also { pile -> repeat(seconds * 60) { pile.step(frame, shape, amount, 0f) } }

    @Test fun snowSettlesOnTheCover() {
        val few = snowed(cover(0f), 5).lies()
        val more = snowed(cover(0f), 20).lies()
        assertTrue("$few $more", few > 0 && more > 2 * few)
        assertTrue(snowed(cover(0f), 5, 2f).lies() > few)
    }

    @Test fun aRecordCarriesLessThanAPictureAndNothingAtItsSides() {
        val picture = snowed(cover(0f), 25)
        val disc = snowed(cover(1f), 25)
        assertTrue(disc.lies() > 0 && disc.lies() < picture.lies() * 0.9f)
        assertTrue("${disc.depth[2]}", disc.depth[2] < disc.depth[PILE_CUTS / 2] / 3)
    }

    @Test fun tooMuchSnowBreaksOffAndFalls() {
        val shape = cover(0f)
        val pile = SnowPile(7)
        var most = 0f
        var lost = 0f
        var fell = 0
        repeat(180 * 60) {
            val before = pile.lies()
            pile.step(frame, shape, 1.5f, 0f)
            most = maxOf(most, pile.depth.max())
            lost = maxOf(lost, before - pile.lies())
            fell = maxOf(fell, pile.pieces)
        }
        assertTrue("$most", most < 24)
        assertTrue("$fell $lost", fell > 20 && lost > 0)
    }

    @Test fun snowIsShakenOffWhileThePictureBecomesARecord() {
        val pile = snowed(cover(0f), 25)
        val before = pile.lies()
        repeat(30) { pile.step(frame, cover(it / 30f), 1f, 0f) }
        repeat(60) { pile.step(frame, cover(1f), 1f, 0f) }
        assertTrue("$before ${pile.lies()}", pile.lies() < before * 0.5f)
        repeat(4 * 60) { pile.step(frame, cover(1f), 0f, 0f) }
        assertEquals(0, pile.pieces)
    }

    @Test fun rainRunsOffTheCoverAndDrips() {
        for (round in listOf(0f, 1f)) {
            val shape = cover(round)
            val drops = CoverDrops(4)
            val seen = HashSet<CoverDrops.Way>()
            repeat(60 * 60) {
                drops.step(frame, shape, 1f, round)
                seen += drops.way
                for (index in 0 until COVER_DROPS) if (drops.way[index] != CoverDrops.Way.None) {
                    assertTrue(drops.radius[index] in 0f..12f)
                    // None goes on beyond the room that it is drawn in.
                    assertTrue(abs(drops.x[index]) < shape.half + 12 && drops.y[index] < shape.half + DRIPS_FOR + 1)
                    assertTrue(drops.stretch(index).isFinite())
                }
            }
            assertEquals(CoverDrops.Way.entries.toSet(), seen)
        }
    }

    @Test fun withoutRainTheCoverDries() {
        val drops = CoverDrops(4)
        repeat(20 * 60) { drops.step(frame, cover(0f), 1f, 0f) }
        repeat(180 * 60) { drops.step(frame, cover(0f), 0f, 0f) }
        assertTrue(drops.way.count { it == CoverDrops.Way.Lies } == 0)
    }

    @Test fun rainBeginsAsADrizzleAndComesInWaves() {
        assertTrue(rainForce(0.0) < 0.25f)
        val later = (30 * 4..180 * 4).map { rainForce(it / 4.0) }
        assertTrue(later.min() > 0.35f && later.max() > 0.9f && later.max() <= 1f)
    }

    @Test fun lightningIsRareAndNeverFlickers() {
        val sky = (0 until 600 * 100).map { lightning(it / 100.0) }
        assertTrue(sky.max() in 0.5f..1f)
        val flashes = sky.indices.filter { it > 0 && sky[it] > 0.3f && sky[it - 1] <= 0.3f }
        assertTrue("${flashes.size}", flashes.size in 10..50)
        // No more than two in any second.
        for (index in 2 until flashes.size) assertTrue(flashes[index] - flashes[index - 2] > 100)
    }

    @Test fun splashesJumpAndAreGoneSoon() {
        val splashes = Splashes(2)
        repeat(200) { splashes.hit(10f, 0f, 1f, it % 2 == 0) }
        repeat(6) { splashes.step(frame) }
        assertTrue(splashes.count > 0 && (0 until splashes.count).any { splashes.y[it] < -3 })
        repeat(90) { splashes.step(frame) }
        assertEquals(0, splashes.count)
    }

    @Test fun asMuchFliesThroughTheTunnelAsWasChosen() {
        fun many(amount: Float) = (0 until 700).sumOf { timesThere(it, amount) }
        assertTrue((0 until 700).all { timesThere(it, 1f) == 1 && timesThere(it, 2f) == 2 })
        assertTrue("${many(0.25f)}", many(0.25f) in 130..220)
        assertTrue("${many(1.5f)}", many(1.5f) in 980..1_120)
    }

    @Test fun inTheTunnelRainFallsDownAndComesNearer() {
        val rain = PitchedRain(700f, 400f, 1_480f)
        for (y in listOf(-60f, 100f, 400f, 900f)) assertEquals(y, rain.y(rain.wayAt(y)), 0.1f)
        val ways = (0..20).map { rain.wayAt(-60f) + (rain.wayAt(980f) - rain.wayAt(-60f)) * it / 20 }
        for ((before, after) in ways.zipWithNext()) {
            assertTrue(rain.y(after) > rain.y(before) && rain.grown(after) > rain.grown(before))
            // To the sides it spreads, but it always falls more than it spreads.
            for (passes in listOf(0f, 1_400f)) assertTrue(abs(rain.x(after, passes, 0f) - rain.x(before, passes, 0f)) < 0.6f * (rain.y(after) - rain.y(before)))
        }
        assertEquals(700f, rain.x(ways.last(), 700f, 0f), 0.01f)
    }

    @Test fun theDeviceDecidesUntilTheUserDoes() {
        assertTrue(realWeatherByDefault(8, 5_600_000_000, savesPower = false, slow = false))
        assertFalse(realWeatherByDefault(8, 5_600_000_000, savesPower = true, slow = false))
        assertFalse(realWeatherByDefault(8, 5_600_000_000, savesPower = false, slow = true))
        assertFalse(realWeatherByDefault(6, 5_600_000_000, savesPower = false, slow = false))
        assertFalse(realWeatherByDefault(8, 3_700_000_000, savesPower = false, slow = false))
    }

    @Test fun onlyRainAndSnowComeToTheCoverAndOnlyWhenWanted() {
        val real = WeatherState(realistic = true, amount = 1.5f)
        assertEquals(CoverWeather(Mood.Snow, 1.5f), real.cover(Mood.Snow))
        assertEquals(CoverWeather(Mood.Rain, 1.5f), real.cover(Mood.Rain))
        assertNull(real.cover(Mood.Sparks))
        assertNull(real.cover(null))
        assertNull(WeatherState(realistic = true, onCover = false).cover(Mood.Snow))
        assertNull(WeatherState(realistic = false).cover(Mood.Snow))
    }
}
