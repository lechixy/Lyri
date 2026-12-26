package com.lechixy.lyri.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.BuildConfig
import com.lechixy.lyri.R
import com.lechixy.lyri.screens.nowplaying.tinted
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.animatedAlbum

/** Height of [LyriTopBar] below the status bar; screens under it pad their content by this. */
val TopBarHeight = 64.dp

/** Insets for content drawn under the overlaid [LyriTopBar]. */
fun Modifier.belowTopBar(): Modifier = safeDrawingPadding().padding(top = TopBarHeight)

/**
 * The app's bar, as in Kicker: the glowing app name on the left, whatever page is open, and the page's round
 * actions on the right. It stays in place while the pages below it change.
 */
@Composable
fun LyriTopBar(modifier: Modifier = Modifier, brand: AlbumColors? = null, actions: (@Composable RowScope.() -> Unit)? = null) {
    // Actions fade out as they were when their page closes.
    var last by remember { mutableStateOf(actions) }
    SideEffect { if (actions != null) last = actions }
    Row(
        modifier.fillMaxWidth().statusBarsPadding().height(TopBarHeight).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The buttons take what they need; on a narrow screen the name is what gives way.
        ColoredAppText(Modifier.padding(start = 8.dp).weight(1f), colors = brand)
        AnimatedVisibility(actions != null, enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                (actions ?: last)?.invoke(this)
            }
        }
    }
}

/** How wide and high a [BarButton] is. */
val BarButtonSize = 44.dp

/** A round action in the top bar. [pressed] is null for one that is not a switch; a switch that is on takes the [accent]. */
@Composable
fun BarButton(icon: Int, label: String, onClick: () -> Unit, pressed: Boolean? = null, accent: Color = Color.Unspecified, enabled: Boolean = true) {
    val state = pressed?.let { stringResource(if (it) R.string.option_on else R.string.option_off) }
    val dark = LocalLyriChrome.current?.dark == true
    val content = if (dark) Color.White else MaterialTheme.colorScheme.onSurface
    // Beside a song all of them lean to its colour, those that are on the most.
    val on = pressed == true
    val face = if (accent.isSpecified) accent else content
    val container by animateColorAsState(face.copy(alpha = if (on) 0.26f else 0.12f), label = "container")
    val tint by animateColorAsState(if (on) face else if (dark && accent.isSpecified) tinted(accent) else content.copy(alpha = 0.86f), label = "icon")
    IconButton(
        onClick, Modifier.size(BarButtonSize).semantics { if (state != null) stateDescription = state }, enabled,
        colors = IconButtonDefaults.iconButtonColors(container, tint, content.copy(alpha = 0.06f), content.copy(alpha = 0.3f)),
    ) { Icon(painterResource(icon), label, Modifier.size(22.dp)) }
}

/**
 * The app name with a slow moving gradient and a breathing glow, as in Kicker: in [colors], or the theme's when null.
 * It glides from one set of colours to the next.
 */
@Composable
fun ColoredAppText(modifier: Modifier = Modifier, fontSize: TextUnit = 22.sp, colors: AlbumColors? = null) {
    val scheme = MaterialTheme.colorScheme
    val shown = animatedAlbum(colors ?: AlbumColors(scheme.primary, scheme.secondary, scheme.tertiary))
    Text(
        text = stringResource(if (BuildConfig.DEBUG) R.string.app_name_debug else R.string.app_name),
        modifier = modifier,
        color = shown.primary,
        fontWeight = FontWeight.Bold,
        style = animatedBrandStyle(shown),
        fontSize = fontSize,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun animatedBrandStyle(brand: AlbumColors): TextStyle {
    val size = with(LocalDensity.current) { 40.sp.toPx() }
    val transition = rememberInfiniteTransition(label = "brand")
    val offset by transition.animateFloat(
        initialValue = 0f,
        targetValue = size * 2,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "brand gradient",
    )
    val glow by transition.animateFloat(
        initialValue = 18f,
        targetValue = 42f,
        animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "brand glow",
    )
    return TextStyle(
        brush = Brush.linearGradient(
            colors = brand.list,
            start = Offset(offset, offset),
            end = Offset(offset + size, offset + size),
            tileMode = TileMode.Mirror,
        ),
        // Text shadows are cheap on API 31+; older devices keep the gradient without the glow.
        shadow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Shadow(brand.primary.copy(alpha = 0.75f), blurRadius = glow) else null,
    )
}
