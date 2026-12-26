package com.lechixy.lyri.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LyriDarkColorScheme = darkColorScheme(
    primary = LyriLilac,
    onPrimary = LyriPlum,
    secondary = LyriRose,
    onSecondary = Color(0xFF3E0021),
)

private val LyriLightColorScheme = lightColorScheme(
    primary = Color(0xFF6B4FA8),
    onPrimary = Color.White,
    secondary = Color(0xFF9C3D6B),
    onSecondary = Color.White,
)

@Composable
fun LyriTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> LyriDarkColorScheme
        else -> LyriLightColorScheme
    }
    val colorScheme = if (darkTheme && amoled) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainer = Color.Black,
            // Dialogs.
            surfaceContainerHigh = Color.Black,
            surfaceContainerLow = Color.Black,
            surfaceContainerLowest = Color.Black,
        )
    } else base
    MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
