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
    primary = LyriAqua,
    onPrimary = LyriDeep,
    primaryContainer = Color(0xFF0E4A52),
    onPrimaryContainer = Color(0xFFBFEBEC),
    secondary = Color(0xFFA9D3CF),
    onSecondary = Color(0xFF103734),
    secondaryContainer = Color(0xFF294E4B),
    onSecondaryContainer = Color(0xFFC5EFEB),
    tertiary = Color(0xFFA9C9F0),
    onTertiary = Color(0xFF0E3154),
    tertiaryContainer = Color(0xFF29486C),
    onTertiaryContainer = Color(0xFFD2E4FF),
    background = Color(0xFF0C1415),
    onBackground = Color(0xFFDCE4E4),
    surface = Color(0xFF0C1415),
    onSurface = Color(0xFFDCE4E4),
    surfaceVariant = Color(0xFF3C494A),
    onSurfaceVariant = Color(0xFFBBC9CA),
    outline = Color(0xFF869394),
    outlineVariant = Color(0xFF3C494A),
    surfaceTint = LyriAqua,
    surfaceBright = Color(0xFF323A3B),
    surfaceDim = Color(0xFF0C1415),
    surfaceContainerLowest = Color(0xFF070F10),
    surfaceContainerLow = Color(0xFF141D1E),
    surfaceContainer = Color(0xFF182122),
    surfaceContainerHigh = Color(0xFF232B2C),
    surfaceContainerHighest = Color(0xFF2D3637),
    inverseSurface = Color(0xFFDCE4E4),
    inverseOnSurface = Color(0xFF293233),
    inversePrimary = Color(0xFF0B6870),
)

private val LyriLightColorScheme = lightColorScheme(
    primary = Color(0xFF0B6870),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBFEBEC),
    onPrimaryContainer = Color(0xFF063F45),
    secondary = Color(0xFF40635F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC5E9E5),
    onSecondaryContainer = Color(0xFF284B48),
    tertiary = Color(0xFF3E6188),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD2E4FF),
    onTertiaryContainer = Color(0xFF26496F),
    background = Color(0xFFF4FBFB),
    onBackground = Color(0xFF161D1D),
    surface = Color(0xFFF4FBFB),
    onSurface = Color(0xFF161D1D),
    surfaceVariant = Color(0xFFD8E5E5),
    onSurfaceVariant = Color(0xFF3C494A),
    outline = Color(0xFF6C797A),
    outlineVariant = Color(0xFFBBC9CA),
    surfaceTint = Color(0xFF0B6870),
    surfaceBright = Color(0xFFF4FBFB),
    surfaceDim = Color(0xFFD4DCDC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF5F5),
    surfaceContainer = Color(0xFFE8F0F0),
    surfaceContainerHigh = Color(0xFFE2EAEA),
    surfaceContainerHighest = Color(0xFFDCE4E4),
    inverseSurface = Color(0xFF2B3232),
    inverseOnSurface = Color(0xFFEBF3F2),
    inversePrimary = Color(0xFF85CED1),
)

@Composable
fun LyriTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    dynamicColor: Boolean = false,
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
