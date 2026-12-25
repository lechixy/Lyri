package com.lechixy.lyri

import com.lechixy.lyri.service.OverlayArea
import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayAreaTest {
    private val area = OverlayArea(1000, 2000, 10)

    @Test fun standsAtASide() {
        assertEquals(10 to 10, area.at(right = false, down = 0f, 300, 100))
        assertEquals(690 to 1890, area.at(right = true, down = 1f, 300, 100))
    }

    @Test fun goesToTheNearestSideAndStaysInHeight() {
        assertEquals(false to 0.5f, area.nearest(300, 950, 300, 100))
        assertEquals(true to 1f, area.nearest(400, 5_000, 300, 100))
    }

    /** After a turn of the screen the card must still be on it. */
    @Test fun aSmallerScreenKeepsItInside() {
        val (side, down) = area.nearest(690, 1890, 300, 100)
        assertEquals(1690 to 890, OverlayArea(2000, 1000, 10).at(side, down, 300, 100))
        assertEquals(0 to 10, OverlayArea(250, 80, 10).at(true, 0.7f, 300, 100))
    }
}
