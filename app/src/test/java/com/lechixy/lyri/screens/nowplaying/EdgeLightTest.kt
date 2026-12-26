package com.lechixy.lyri.screens.nowplaying

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.lechixy.lyri.components.settings.steppedPercent
import com.lechixy.lyri.data.settings.EdgeLightColor
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeLightTest {
    private val windows = listOf(Size(1_080f, 2_400f), Size(2_400f, 1_080f), Size(1_000f, 1_000f))

    /** The light starts on the edge or just outside, goes through every corner, and closes where the way around ends. */
    @Test fun lightRunsAlongTheEdges() {
        for (size in windows) {
            for (index in 0..1_000) {
                val point = edgePoint(index / 1_000f, size)
                val inside = minOf(point.x / size.width, point.y / size.height, 1 - point.x / size.width, 1 - point.y / size.height)
                assertTrue("$point", inside in -0.05f..0.0001f)
            }
            val corners = listOf(Offset(size.width, size.height), Offset(0f, size.height), Offset.Zero, Offset(size.width, 0f))
            for ((index, corner) in corners.withIndex()) assertEquals(0f, (edgePoint((1 + 2 * index) / 8f, size) - corner).getDistance(), 0.5f)
            assertEquals(0f, (edgePoint(0f, size) - edgePoint(1f, size)).getDistance(), 0.01f)
        }
    }

    @Test fun coloursGlideAroundWithoutASeam() {
        val colors = listOf(Color.Red, Color.Green, Color.Blue)
        assertEquals(Color.Red, edgeColor(colors, 0f))
        assertEquals(edgeColor(colors, 0f), edgeColor(colors, 1f))
        assertEquals(edgeColor(colors, 0.9f), edgeColor(colors, -0.1f))
        assertEquals(Color.White, edgeColor(listOf(Color.White), 0.7f))
    }

    @Test fun cornersAreBrightest() {
        for (size in windows) {
            assertEquals(1f, cornerShare(Offset(size.width, 0f), size), 1e-3f)
            assertTrue(cornerShare(Offset(size.width / 2, 0f), size) < 0.05f)
            assertTrue(cornerShare(Offset(0f, size.height / 2), size) < 0.05f)
        }
    }

    @Test fun theWaveClosesAndStaysInBounds() {
        for (flow in listOf(0.0, 1_700.0, 123_456.0)) {
            assertEquals(waveDepth(0f, flow), waveDepth(1f, flow), 1e-3f)
            for (index in 0..500) {
                val depth = waveDepth(index / 500f, flow)
                assertTrue("$depth", depth in -0.001f..1.001f)
                assertTrue(abs(waveDepth((index + 1) / 500f, flow) - depth) < 0.05f)
            }
        }
    }

    @Test fun aPhoneHasALittleLess() {
        assertEquals(0.6f, edgeShare(60, 800f), 1e-4f)
        assertEquals(0.48f, edgeShare(60, 400f), 1e-4f)
    }

    @Test fun slidersStopAtEveryFifth() {
        assertEquals(35, steppedPercent(36.9f, 10..100))
        assertEquals(10, steppedPercent(10f, 10..100))
        assertEquals(100, steppedPercent(99.2f, 10..100))
    }

    @Test fun whiteNeedsADarkPage() {
        val album = AlbumColors(Color.Red, Color.Green, Color.Blue)
        assertEquals(listOf(Color.White), edgeColors(EdgeLightColor.White, album, dark = true))
        assertEquals(album.list, edgeColors(EdgeLightColor.White, album, dark = false))
        assertEquals(album.list, edgeColors(EdgeLightColor.Album, album, dark = true))
    }
}
