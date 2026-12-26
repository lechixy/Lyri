package com.lechixy.lyri.screens.nowplaying

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.components.settings.PercentSlider
import com.lechixy.lyri.data.settings.EDGE_LIGHT_RANGE
import com.lechixy.lyri.data.settings.EdgeLight
import com.lechixy.lyri.data.settings.EdgeLightColor
import com.lechixy.lyri.data.settings.EdgeLightLook
import com.lechixy.lyri.data.settings.TunnelBackdrop

internal val EdgeLight.label: Int get() = when (this) {
    EdgeLight.Blurred -> R.string.edge_light_blurred
    EdgeLight.Stripe -> R.string.edge_light_stripe
    EdgeLight.Wave -> R.string.edge_light_wave
    EdgeLight.Off -> R.string.option_off
}

internal val EdgeLightColor.label: Int get() = when (this) {
    EdgeLightColor.Album -> R.string.edge_light_album
    EdgeLightColor.White -> R.string.edge_light_white
}

/** Everything about the edge light; the page shows each change at once. */
@Composable
internal fun EdgeLightChoices(look: EdgeLightLook, onLook: (EdgeLightLook) -> Unit, accent: Color) {
    val content = LocalContentColor.current
    val on = look.style != EdgeLight.Off
    BubbleColumn(R.string.settings_edge_light) {
        Choices { EdgeLight.entries.forEach { Choice(stringResource(it.label), it == look.style, accent) { onLook(look.copy(style = it)) } } }
        Choices(on) { EdgeLightColor.entries.forEach { Choice(stringResource(it.label), it == look.color, accent, on) { onLook(look.copy(color = it)) } } }
        Column(Modifier.padding(horizontal = 8.dp)) {
            val style = lyricTextStyle(13.sp, 600)
            PercentSlider(stringResource(R.string.settings_edge_light_strength), look.strength, EDGE_LIGHT_RANGE, { onLook(look.copy(strength = it)) }, on, accent, content, style)
            PercentSlider(stringResource(R.string.settings_edge_light_size), look.size, EDGE_LIGHT_RANGE, { onLook(look.copy(size = it)) }, on, accent, content, style)
        }
    }
}

/** What fills the tunnel behind the words. */
@Composable
internal fun BackdropChoices(backdrop: TunnelBackdrop, onBackdrop: (TunnelBackdrop) -> Unit, accent: Color) = BubbleColumn(R.string.settings_tunnel_backdrop) {
    Choices { TunnelBackdrop.entries.forEach { Choice(stringResource(it.label), it == backdrop, accent, icon = it.icon) { onBackdrop(it) } } }
}

@Composable
private fun BubbleColumn(title: Int, content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), Modifier.padding(start = 8.dp), LocalContentColor.current.copy(alpha = 0.8f), style = lyricTextStyle(14.sp, 640), maxLines = 1)
        content()
    }

@Composable
private fun Choices(enabled: Boolean = true, choices: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f).background(LocalContentColor.current.copy(alpha = 0.07f), RoundedCornerShape(14.dp)).padding(3.dp).selectableGroup(),
    content = choices,
)

/** With an [icon] the label stands under it and may take two lines. */
@Composable
private fun RowScope.Choice(label: String, chosen: Boolean, accent: Color, enabled: Boolean = true, icon: Int? = null, onChoose: () -> Unit) {
    val content = LocalContentColor.current.copy(alpha = if (chosen) 1f else 0.7f)
    val face by animateColorAsState(accent.copy(alpha = if (chosen) 0.3f else 0f), label = "face")
    Column(
        Modifier.weight(1f).height(if (icon == null) 42.dp else 84.dp).clip(RoundedCornerShape(11.dp)).background(face)
            .selectable(chosen, enabled, Role.RadioButton, onClick = onChoose).padding(horizontal = 4.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(24.dp), if (chosen) accent else content)
        Text(label, color = content, style = lyricTextStyle(12.5.sp, 640), textAlign = TextAlign.Center, maxLines = if (icon == null) 1 else 2, overflow = TextOverflow.Ellipsis)
    }
}
