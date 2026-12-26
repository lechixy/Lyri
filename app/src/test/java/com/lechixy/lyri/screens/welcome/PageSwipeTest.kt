package com.lechixy.lyri.screens.welcome

import org.junit.Assert.assertEquals
import org.junit.Test

class PageSwipeTest {
    private fun WelcomeStep.pulled(pull: Float, speed: Float = 0f) = afterPull(pull, speed, 400f)

    @Test fun aLongPullTurnsThePage() {
        assertEquals(WelcomeStep.Backup, WelcomeStep.Access.pulled(0.4f))
        assertEquals(WelcomeStep.Hello, WelcomeStep.Access.pulled(-0.4f))
    }

    @Test fun aShortPullDoesNot() = assertEquals(WelcomeStep.Access, WelcomeStep.Access.pulled(0.2f))

    @Test fun aFlickTurnsThePageWhateverTheDistance() {
        assertEquals(WelcomeStep.Backup, WelcomeStep.Access.pulled(0.05f, 900f))
        assertEquals(WelcomeStep.Hello, WelcomeStep.Access.pulled(-0.05f, -900f))
    }

    @Test fun aFlickBackLetsGo() = assertEquals(WelcomeStep.Access, WelcomeStep.Access.pulled(0.6f, -900f))

    @Test fun theEndsStay() {
        assertEquals(WelcomeStep.Hello, WelcomeStep.Hello.pulled(-1f, -900f))
        assertEquals(WelcomeStep.Ready, WelcomeStep.Ready.pulled(1f, 900f))
    }
}
