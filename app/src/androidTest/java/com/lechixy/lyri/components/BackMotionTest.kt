package com.lechixy.lyri.components

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class BackMotionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var nav: NavHostController
    private var held by mutableStateOf(false)
    private val back get() = rule.activity.onBackPressedDispatcher

    @Before fun openTheSecondPage() {
        rule.setContent {
            MaterialTheme {
                nav = rememberNavController()
                PageBackMotion(nav) {
                    NavHost(nav, "one", predictivePopEnterTransition = { _ -> backEnter() }, predictivePopExitTransition = { _ -> backExit() }) {
                        composable("one") { BackPage { Text("one", Modifier.fillMaxSize().testTag("one")) } }
                        composable("two") {
                            BackPage {
                                BackHandler(held) { held = false }
                                Text("two", Modifier.fillMaxSize().testTag("two"))
                            }
                        }
                    }
                }
            }
        }
        rule.runOnIdle { nav.navigate("two") }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun swipe(progress: Float) = rule.runOnUiThread {
        back.dispatchOnBackStarted(BackEventCompat(0f, 500f, 0f, BackEventCompat.EDGE_LEFT))
        back.dispatchOnBackProgressed(BackEventCompat(300f, 500f, progress, BackEventCompat.EDGE_LEFT))
    }

    private fun page(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun route() = rule.runOnUiThread { nav.currentDestination?.route }
    private fun settle() {
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
    }

    @Test fun thePageGivesWayWhileHeldAndComesBackWhenCancelled() {
        val full = page("two")
        swipe(1f)
        rule.mainClock.advanceTimeBy(1_000)
        // A card at nine tenths, however long it is held, with the page before it behind.
        assertEquals(0.9f, page("two").width / full.width, 0.02f)
        assertTrue(page("two").center.x > full.center.x)
        assertTrue(page("one").width < full.width)
        rule.runOnUiThread { back.dispatchOnBackCancelled() }
        settle()
        assertEquals("two", route())
        assertEquals(full, page("two"))
    }

    @Test fun aQuickSwipeIsStillOneMovement() {
        val full = page("two")
        swipe(0.8f)
        rule.runOnUiThread { back.onBackPressed() }
        var last = full.width
        // It is let go before a single frame, and yet no frame jumps.
        repeat(12) {
            rule.mainClock.advanceTimeByFrame()
            val now = runCatching { page("two").width }.getOrNull() ?: return@repeat
            assertTrue("jumped from $last to $now", last - now < full.width * 0.05f)
            last = now
        }
        settle()
        assertEquals("one", route())
        assertEquals(full, page("one"))
    }

    @Test fun aHeldSwipeGoesOnFromWhereItIs() {
        val full = page("two")
        swipe(1f)
        rule.mainClock.advanceTimeBy(1_000)
        val before = page("two").left
        rule.runOnUiThread { back.onBackPressed() }
        rule.mainClock.advanceTimeBy(80)
        assertTrue(page("two").left > before)
        settle()
        assertEquals("one", route())
        assertEquals(full, page("one"))
    }

    @Test fun theButtonAndTheHandlersOfThePageStillWork() {
        rule.runOnUiThread { held = true }
        rule.mainClock.advanceTimeBy(100)
        rule.runOnUiThread { back.onBackPressed() }
        settle()
        assertEquals("two", route())
        rule.runOnUiThread { back.onBackPressed() }
        settle()
        assertEquals("one", route())
    }
}
