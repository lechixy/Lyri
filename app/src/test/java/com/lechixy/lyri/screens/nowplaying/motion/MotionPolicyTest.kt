package com.lechixy.lyri.screens.nowplaying.motion

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionPolicyTest {
    /** Android's "Remove animations" sets the animator scale to 0; the site's prefers-reduced-motion. */
    @Test fun systemAnimationsOffStopsMotion() {
        assertEquals(false, motionAllowed(particles = true, animatorScale = 0f))
        assertEquals(true, motionAllowed(particles = true, animatorScale = 0.5f))
        assertEquals(false, motionAllowed(particles = false, animatorScale = 1f))
    }
}
