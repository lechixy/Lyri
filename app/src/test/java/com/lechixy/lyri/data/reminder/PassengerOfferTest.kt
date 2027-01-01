package com.lechixy.lyri.data.reminder

import com.lechixy.lyri.util.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PassengerOfferTest {
    private val inCar = MutableStateFlow(false)
    private val playing = MutableStateFlow(false)
    private val open = MutableStateFlow(false)
    private var shown = 0
    private var visible = false

    private fun TestScope.begin() {
        val time = object : TimeSource {
            override fun elapsedRealtime() = currentTime
            override fun currentTimeMillis() = currentTime
        }
        val offer = PassengerOffer(inCar, playing, open, time, { shown++; visible = true }, { visible = false })
        backgroundScope.launch { offer.run() }
        runCurrent()
    }

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test fun musicAloneOrTheCarAloneIsNotEnough() = runTest {
        begin()
        playing.value = true
        wait(60_000)
        playing.value = false
        inCar.value = true
        wait(60_000)
        assertEquals(0, shown)
        playing.value = true
        wait(PASSENGER_AFTER_MS - 1)
        // Stopped again at once.
        playing.value = false
        wait(60_000)
        assertEquals(0, shown)
        playing.value = true
        wait(PASSENGER_AFTER_MS)
        assertTrue(visible)
    }

    @Test fun onceInADrive() = runTest {
        begin()
        playing.value = true
        inCar.value = true
        wait(PASSENGER_AFTER_MS)
        assertTrue(visible)
        // Opening it takes the offer away for the rest of the drive.
        open.value = true
        runCurrent()
        assertFalse(visible)
        open.value = false
        wait(NEW_DRIVE_AFTER * 3)
        // A connection that is lost for a moment begins no new drive.
        inCar.value = false
        wait(NEW_DRIVE_AFTER - 1)
        inCar.value = true
        wait(60_000)
        assertEquals(1, shown)
        inCar.value = false
        wait(NEW_DRIVE_AFTER)
        inCar.value = true
        wait(PASSENGER_AFTER_MS)
        assertEquals(2, shown)
        inCar.value = false
        runCurrent()
        assertFalse(visible)
    }

    @Test fun itWaitsWhileLyriIsOpen() = runTest {
        open.value = true
        begin()
        playing.value = true
        inCar.value = true
        wait(60_000)
        assertEquals(0, shown)
        open.value = false
        runCurrent()
        assertTrue(visible)
    }
}
