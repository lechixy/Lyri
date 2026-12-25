package com.lechixy.lyri.screens.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.lyrics.LyricsPreferences
import com.lechixy.lyri.data.lyrics.LyricsProviderId.Lrclib
import com.lechixy.lyri.data.lyrics.LyricsProviderId.LrcRed
import com.lechixy.lyri.data.lyrics.LyricsProviderId.Unison
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LyricsProviderListTest {
    @get:Rule val compose = createComposeRule()
    private var preferences by mutableStateOf(LyricsPreferences())

    private fun show() = compose.setContent { LyricsProviderList(preferences) { order, off -> preferences = preferences.copy(order = order, off = off) } }
    private fun handle(name: String) =
        compose.onNode(hasContentDescription(InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.settings_reorder, name)), useUnmergedTree = true)

    @Test fun draggingAHandleChangesTheOrder() {
        show()
        handle("LRCLIB").performTouchInput {
            down(center)
            repeat(30) { moveBy(Offset(0f, -height * 0.25f)) }
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(Lrclib, Unison, LrcRed), preferences.order)
    }

    @Test fun theLastProviderStays() {
        show()
        compose.onNodeWithText("Unison").performClick()
        compose.onNodeWithText("lrc.red").performClick()
        compose.waitForIdle()
        assertEquals(setOf(Unison, LrcRed), preferences.off)
        compose.onNodeWithText("LRCLIB").assertIsNotEnabled()
    }
}
