package com.lechixy.lyri.data.reminder

import com.lechixy.lyri.util.TimeSource
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest

/** Music that has just begun may still be skipped or stopped. */
internal const val PASSENGER_AFTER_MS = 5_000L
/** A connection to the car that is lost for less than this is still the same drive. */
internal val NEW_DRIVE_AFTER = 10.minutes.inWholeMilliseconds

/**
 * Offers the large lyrics to the passenger once in a drive, as soon as music plays. [inCar] is whether the phone is connected to
 * a car and the user wants the offer; [open] is whether Lyri is open already, in which case the offer waits.
 */
class PassengerOffer(
    private val inCar: Flow<Boolean>,
    private val playing: Flow<Boolean>,
    private val open: Flow<Boolean>,
    private val time: TimeSource,
    private val show: () -> Unit,
    private val hide: () -> Unit,
) {
    private var offered = false
    private var leftAt: Long? = null

    /** Runs for as long as it is collected. */
    suspend fun run() = inCar.distinctUntilChanged().collectLatest { inCar ->
        if (!inCar) return@collectLatest
        leftAt?.let { if (time.elapsedRealtime() - it >= NEW_DRIVE_AFTER) offered = false }
        try {
            if (!offered) offer()
            awaitCancellation()
        } finally {
            leftAt = time.elapsedRealtime()
            hide()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun offer() {
        playing.distinctUntilChanged().mapLatest { if (it) delay(PASSENGER_AFTER_MS); it }.filter { it }.first()
        open.first { !it }
        offered = true
        show()
        open.first { it }
        hide()
    }
}
