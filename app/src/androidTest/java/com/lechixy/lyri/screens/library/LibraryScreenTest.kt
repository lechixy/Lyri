package com.lechixy.lyri.screens.library

import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.effects.LyricEffects
import com.lechixy.lyri.data.emphasis.DefaultEmphasisSource
import com.lechixy.lyri.data.library.BuiltinWord
import com.lechixy.lyri.data.library.LibraryRepository
import com.lechixy.lyri.data.library.ThemeChange
import com.lechixy.lyri.data.library.UserKeyword
import com.lechixy.lyri.data.library.WordKind
import com.lechixy.lyri.data.lyrics.LyriDatabase
import com.lechixy.lyri.testing.shoot
import com.lechixy.lyri.theme.LyriTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database = Room.inMemoryDatabaseBuilder(context, LyriDatabase::class.java).build()
    private val library = LibraryRepository(database.libraryDao(), Json { ignoreUnknownKeys = true })
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)
    private fun stored() = runBlocking { library.customization.first() }

    @After fun close() {
        scope.cancel()
        database.close()
    }

    private fun show(width: Int, height: Int = 760) {
        // The previews run without end, so the clock moves by hand.
        compose.mainClock.autoAdvance = false
        val catalog = LyricEffects.load(context).catalog
        val viewModel = LibraryViewModel({ catalog }, library, DefaultEmphasisSource({ catalog }, library, scope), context)
        compose.setContent { LyriTheme(darkTheme = true) { Surface { DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(width.dp, height.dp))) { LibraryScreen(viewModel) } } } }
        until { compose.onAllNodesWithText("Love").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun until(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!condition()) {
            if (System.currentTimeMillis() > end) {
                shoot("library-timeout")
                throw AssertionError("Timed out")
            }
            compose.mainClock.advanceTimeBy(100)
            Thread.sleep(20)
        }
        compose.mainClock.advanceTimeBy(600)
    }

    /** With the clock stopped, the scroll actions of the test library never come to rest. */
    private fun swipeTo(text: String) {
        repeat(12) {
            val node = compose.onAllNodesWithText(text).fetchSemanticsNodes().firstOrNull()
            val page = compose.onNode(hasScrollToNodeAction()).fetchSemanticsNode().boundsInRoot
            if (node != null && node.boundsInRoot.let { it.height > 0 && it.bottom < page.bottom - 40 }) return
            compose.onNode(hasScrollToNodeAction()).performTouchInput { swipe(Offset(centerX, height * 0.8f), Offset(centerX, height * 0.4f), 400) }
            compose.mainClock.advanceTimeBy(1_000)
        }
        throw AssertionError("Not found: $text")
    }

    private fun search(query: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(query)
        compose.mainClock.advanceTimeBy(600)
    }

    @Test fun aThemeIsFoundAndChanged() {
        show(400)
        shoot("library-phone")
        search("seviyorum")
        compose.onNodeWithText("Love").performClick()
        until { compose.onAllNodesWithText(text(R.string.library_enabled)).fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(1_200)
        shoot("library-theme")
        compose.onNodeWithText(text(R.string.library_enabled)).performClick()
        until { stored().changes == mapOf("love" to ThemeChange(disabled = true)) }
        swipeTo(text(R.string.library_add_word))
        compose.onNodeWithText(text(R.string.library_add_word)).performTextInput("çiçeğim")
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("çiçeğim").performImeAction()
        until { stored().keywords == listOf(UserKeyword("love", "çiçeğim")) }
        swipeTo("sweetheart")
        compose.onNodeWithText("sweetheart").performClick()
        until { stored().disabledWords == setOf(BuiltinWord("love", WordKind.Phrase, "sweetheart")) }
        shoot("library-words")
        compose.onNodeWithText(text(R.string.library_reset)).performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onAllNodesWithText(text(R.string.library_reset))[1].performClick()
        until { stored() == com.lechixy.lyri.data.library.Customization() }
    }

    /** The list says how much it shows; a motion plays in its dialog before it is kept. */
    @Test fun countsAndMotionPreviews() {
        show(400)
        val themes = LyricEffects.load(context).catalog.themes.size
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.library_themes, themes, themes), substring = true).assertIsDisplayed()
        search("seviyorum")
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.library_matching_words, 2, 2).substringAfter("2 "), substring = true).assertIsDisplayed()
        shoot("library-counts")
        compose.onNodeWithText("Love").performClick()
        until { compose.onAllNodesWithText(text(R.string.library_motion)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text(R.string.library_motion)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Heartbreak").performClick()
        compose.mainClock.advanceTimeBy(1_300)
        shoot("library-motion")
        assertEquals("only tried", emptyMap<String, ThemeChange>(), stored().changes)
        compose.onNodeWithText(text(R.string.lyrics_timing_done)).performClick()
        until { stored().changes["love"]?.style?.motion == "heartbreak" }
    }

    @Test fun aNewThemeOpensAndIsDeleted() {
        show(400)
        compose.onNodeWithText(text(R.string.library_new_theme)).performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onNode(hasSetTextAction() and hasText(text(R.string.library_name))).performTextInput("Deniz")
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText(text(R.string.lyrics_timing_done)).performClick()
        until { compose.onAllNodesWithText(text(R.string.library_delete)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Deniz", stored().themes.single().name)
        compose.onNodeWithContentDescription(text(R.string.library_colour_start)).performClick()
        compose.mainClock.advanceTimeBy(600)
        shoot("library-colour")
        compose.onNode(hasSetTextAction() and hasText("#efe4ff")).performTextReplacement("#00ff00")
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText(text(R.string.lyrics_timing_done)).performClick()
        until { stored().themes.single().style.colors.first() == "#00ff00" }
        compose.onNodeWithText(text(R.string.library_delete)).performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onAllNodesWithText(text(R.string.library_delete))[1].performClick()
        until { stored().themes.isEmpty() }
        compose.onNodeWithText(text(R.string.library_search)).assertIsDisplayed()
    }

    @Test fun aWideWindowTriesALineBesideTheThemes() {
        show(1100, 700)
        val field = compose.onNode(hasSetTextAction() and hasText(text(R.string.library_try_example)))
        field.performTextReplacement("I love you")
        // The keyboard would cover all of a window this low.
        compose.runOnUiThread { compose.activity.window.insetsController?.hide(android.view.WindowInsets.Type.ime()) }
        until { compose.onAllNodesWithText("I love you · Love").fetchSemanticsNodes().isNotEmpty() }
        shoot("library-wide")
        compose.onNodeWithText("I love you · Love").performClick()
        until { compose.onAllNodesWithText(text(R.string.library_enabled)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text(R.string.library_search)).assertIsDisplayed()
    }
}
