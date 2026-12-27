package com.lechixy.lyri.screens.nowplaying.weather

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lechixy.lyri.data.settings.LyriSettings
import com.lechixy.lyri.data.settings.WeatherLook
import com.lechixy.lyri.screens.nowplaying.WeatherState
import com.lechixy.lyri.screens.nowplaying.tunnel.SpeedProbe

/** The drops are drawn by a shader, which apps can bring since Android 13. */
@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
internal val realWeatherSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/**
 * Whether the weather is realistic when the user has not chosen: only on devices that look able to run it smoothly, and not
 * while they save power. It also measures its own frame rate, and stays simple once it was [slow].
 */
internal fun realWeatherByDefault(cores: Int, memoryBytes: Long, savesPower: Boolean, slow: Boolean): Boolean =
    // A "6 GB" device reports a little less, as the system keeps some for itself.
    !savesPower && !slow && cores >= 8 && memoryBytes >= 5_200_000_000L

/** Rain and snow as the user wants them; [onSlow] is called when the device chose the realistic ones and cannot keep them smooth. */
@Composable
internal fun rememberWeather(settings: LyriSettings, onSlow: (() -> Unit)? = null): WeatherState = WeatherState(
    rememberRealWeather(settings), settings.weatherAmount / 100f, settings.weatherCover, settings.weatherFrost / 100f, settings.weatherLightning, onSlow.takeIf { settings.weatherLook == WeatherLook.Automatic },
)

/** Whether rain and snow are realistic: the user's choice, or else what suits the device. */
@Composable
internal fun rememberRealWeather(settings: LyriSettings): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var saves by remember { mutableStateOf(power.isPowerSaveMode) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { saves = power.isPowerSaveMode }
    val memory = remember(context) {
        ActivityManager.MemoryInfo().also { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }.totalMem
    }
    return realWeatherSupported && when (settings.weatherLook) {
        WeatherLook.Automatic -> realWeatherByDefault(Runtime.getRuntime().availableProcessors(), memory, saves, settings.weatherSlow)
        WeatherLook.Realistic -> true
        WeatherLook.Simple -> false
    }
}

/** The typical frame and nine in ten of them take no longer than this where the weather is smooth, in milliseconds. */
private const val SMOOTH_MS = 21.0
private const val SMOOTH_MOST_MS = 36.0

/** Measures the frames while it is there and calls [onSlow] once when the device cannot keep up. */
@Composable
internal fun WeatherProbe(onSlow: () -> Unit) {
    val slow by rememberUpdatedState(onSlow)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        val probe = SpeedProbe(SMOOTH_MS, SMOOTH_MOST_MS)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previous = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                if (probe.add((now - previous) / 1e6)) slow()
                previous = now
            }
        }
    }
}
