package com.lechixy.lyri.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AllowedAppsTest {
    private val every = setOf("a", "b", "c")

    @Test fun turningOneOffFromAllKeepsTheOthers() = assertEquals(setOf("b", "c"), toggleAllowed(null, every, "a", false))

    @Test fun turningLastMissingOnMeansAll() = assertNull(toggleAllowed(setOf("b", "c"), every, "a", true))

    @Test fun turningEveryAppOffMeansAll() = assertNull(toggleAllowed(setOf("a"), every, "a", false))

    @Test fun turningOneOnAddsIt() = assertEquals(setOf("a", "b"), toggleAllowed(setOf("a"), every, "b", true))
}
