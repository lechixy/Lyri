package com.lechixy.lyri.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lechixy.lyri.R
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LyriTopBarTest {
    @get:Rule val compose = createComposeRule()

    /** The app's name glides into the song's colours and back into the theme's. */
    @Test fun brandTakesTheSongsColours() {
        val green = Color(0xFF00FF00)
        var album by mutableStateOf<AlbumColors?>(AlbumColors(green, green, green))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme(darkColorScheme(primary = Color.Red, secondary = Color.Red, tertiary = Color.Red)) { LyriTopBar(Modifier.testTag("bar"), brand = album) }
        }
        fun has(red: Boolean) = compose.onNodeWithTag("bar").captureToImage().toPixelMap().let { map ->
            (0 until map.width).any { x -> (0 until map.height).any { y -> map[x, y].let { if (red) it.red > 0.9f && it.green < 0.1f else it.green > 0.9f && it.red < 0.1f } } }
        }
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(has(red = false) && !has(red = true))
        album = null
        compose.mainClock.advanceTimeBy(1_500)
        assertTrue(has(red = true) && !has(red = false))
    }

    /** The brand stays whether or not the open page brings actions. */
    @Test fun brandStaysWhileActionsComeAndGo() {
        var page by mutableStateOf(true)
        var brand = ""
        compose.setContent {
            brand = LocalContext.current.getString(R.string.app_name_debug)
            LyriTopBar(actions = if (page) ({ Text("action") }) else null)
        }
        compose.onNodeWithText("action").assertIsDisplayed()
        compose.onNodeWithText(brand).assertIsDisplayed()
        page = false
        compose.onNodeWithText("action").assertDoesNotExist()
        compose.onNodeWithText(brand).assertIsDisplayed()
    }
}
