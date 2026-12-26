package com.lechixy.lyri.screens.welcome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TourOverAppTest {
    @get:Rule val compose = createComposeRule()

    /** A white window behind a dark app and a dark tour never shows, neither on the way in nor out. */
    @Test fun theWindowNeverShinesThrough() {
        var touring by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.size(80.dp).background(Color.White).testTag("window")) {
                TourOverApp(touring, { Box(Modifier.fillMaxSize().background(Color.Black)) }, { Box(Modifier.fillMaxSize().background(Color.Black)) })
            }
        }
        for (to in listOf(true, false)) {
            touring = to
            repeat(12) { turn ->
                repeat(3) { compose.mainClock.advanceTimeByFrame() }
                val pixels = compose.onNodeWithTag("window").captureToImage().toPixelMap()
                for ((x, y) in listOf(2 to 2, pixels.width / 2 to pixels.height / 2, pixels.width - 3 to pixels.height - 3)) {
                    val light = pixels[x, y].luminance()
                    assertTrue("$light at $x,$y, turn $turn, tour $to", light < 0.02f)
                }
            }
        }
    }
}
