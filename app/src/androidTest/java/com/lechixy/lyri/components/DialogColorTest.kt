package com.lechixy.lyri.components

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lechixy.lyri.theme.LyriTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DialogColorTest {
    @get:Rule val compose = createComposeRule()

    /** The middle of a dialog's surface and its left edge. */
    private fun colours(amoled: Boolean, dynamic: Boolean): Pair<Color, Color> {
        compose.setContent { LyriTheme(darkTheme = true, amoled, dynamic) { DialogSurface(Modifier.size(200.dp).testTag("dialog")) { } } }
        val pixels = compose.onNodeWithTag("dialog").captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height / 2] to pixels[0, pixels.height / 2]
    }

    @Test fun amoledDialogsAreBlackWithAnOutline() {
        val (middle, edge) = colours(amoled = true, dynamic = true)
        assertEquals(Color.Black, middle)
        assertNotEquals(Color.Black, edge)
    }

    @Test fun amoledDialogsAreBlackWithoutDynamicColours() = assertEquals(Color.Black, colours(amoled = true, dynamic = false).first)

    @Test fun darkDialogsKeepTheirColour() {
        val (middle, edge) = colours(amoled = false, dynamic = true)
        assertNotEquals(Color.Black, middle)
        assertEquals(middle, edge)
    }
}
