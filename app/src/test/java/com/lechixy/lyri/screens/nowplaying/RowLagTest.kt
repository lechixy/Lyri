package com.lechixy.lyri.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RowLagTest {
    private val rows = listOf(0 to 0, 1 to 500, 2 to 1_000)

    /** Scrolling down, the top row keeps its place and lower rows trail more, up to 90% of the step. */
    @Test fun lowerRowsTrailMore() {
        val lag = RowLag()
        lag.drag(1_000, rows, 100f)
        assertEquals(listOf(0f, 45f, 90f), rows.map { lag.offset(it.first) })
    }

    @Test fun scrollingUpReverses() {
        val lag = RowLag()
        lag.drag(1_000, rows, -100f)
        assertEquals(listOf(-90f, -45f, 0f), rows.map { lag.offset(it.first) })
    }

    @Test fun trailIsLimited() {
        val lag = RowLag()
        repeat(20) { lag.drag(1_000, rows, 100f) }
        assertEquals(280f, lag.offset(2), 0.01f)
    }

    /** Every row comes back, the bottom one last. */
    @Test fun rowsSettleTopFirst() {
        val lag = RowLag()
        lag.drag(1_000, rows, 100f)
        repeat(12) { lag.step(16f) }
        assertTrue(lag.offset(1) / 45f < lag.offset(2) / 90f)
        repeat(200) { lag.step(16f) }
        assertTrue(lag.resting)
        assertEquals(0f, lag.offset(2), 0f)
    }
}
