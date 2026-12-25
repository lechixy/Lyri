package com.lechixy.lyri.screens.nowplaying.motion

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Symbols and motion play only when the user wants them and the system has not removed animations (scale 0). */
fun motionAllowed(particles: Boolean, animatorScale: Float): Boolean = particles && animatorScale != 0f

/** [motionAllowed] with the system's animator scale, read again each time the screen resumes. */
@Composable
fun rememberMotionAllowed(particles: Boolean): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun read() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    var scale by remember { mutableFloatStateOf(read()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scale = read() }
    return motionAllowed(particles, scale)
}
