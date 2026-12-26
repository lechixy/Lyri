package com.lechixy.lyri.screens.nowplaying

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** [color] made dark enough to be read on white, and to carry white text. */
internal fun inkOf(color: Color): Color {
    var ink = color
    var step = 0
    while (ink.luminance() > 0.17f && step++ < 20) ink = mixOklab(color, Night, step / 20f)
    return ink
}

/** What is written on [color]. */
internal fun onColor(color: Color): Color = if (color.luminance() > 0.2f) mixOklab(Night, color, 0.12f) else Color.White

/** A white that leans towards the album's [accent], for signs and buttons beside it. */
internal fun tinted(accent: Color, share: Float = 0.3f): Color = mixOklab(Color.White, accent, share)

/** [base] with the [album]'s colours in place of the theme's; its surfaces stay, so black ones stay black. */
internal fun albumScheme(base: ColorScheme, album: AlbumColors): ColorScheme {
    val dark = base.surface.luminance() < 0.5f
    fun main(color: Color) = if (dark) color else inkOf(color)
    fun container(color: Color) = mixOklab(if (dark) Night else Color.White, color, if (dark) 0.36f else 0.3f)
    fun onContainer(color: Color) = if (dark) mixOklab(color, Color.White, 0.55f) else mixOklab(inkOf(color), Night, 0.3f)
    val quiet = mixOklab(base.onSurface, main(album.primary), 0.35f)
    return base.copy(
        primary = main(album.primary), onPrimary = onColor(main(album.primary)),
        primaryContainer = container(album.primary), onPrimaryContainer = onContainer(album.primary),
        secondary = main(album.secondary), onSecondary = onColor(main(album.secondary)),
        // Tonal buttons and the like: the album's main colour, as beside the lyrics everything takes that.
        secondaryContainer = container(album.primary), onSecondaryContainer = onContainer(album.primary),
        tertiary = main(album.tertiary), onTertiary = onColor(main(album.tertiary)),
        tertiaryContainer = container(album.tertiary), onTertiaryContainer = onContainer(album.tertiary),
        surfaceTint = main(album.primary), onSurfaceVariant = quiet,
        outline = mixOklab(base.surface, quiet, 0.6f), outlineVariant = mixOklab(base.surface, quiet, 0.28f),
    )
}

/** Gives Material's components the [album]'s colours. [onBackdrop] is for what lies on the dark backdrop, whatever the app's theme. */
@Composable
internal fun AlbumTheme(album: AlbumColors?, onBackdrop: Boolean = false, content: @Composable () -> Unit) {
    val theme = MaterialTheme.colorScheme
    val base = if (onBackdrop && theme.surface.luminance() >= 0.5f) remember { darkColorScheme() } else theme
    val scheme = if (album == null) theme else remember(base, album) { albumScheme(base, album) }
    MaterialTheme(colorScheme = scheme, content = content)
}
