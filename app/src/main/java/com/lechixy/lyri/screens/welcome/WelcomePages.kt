package com.lechixy.lyri.screens.welcome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.screens.nowplaying.lyricTextStyle

private val CardShape = RoundedCornerShape(20.dp)

/** Comes up into place shortly after the parts before it. */
@Composable
private fun Modifier.arrive(order: Int, motion: Boolean): Modifier {
    val shown = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(460, 120 + order * 90, FastOutSlowInEasing)) }
    return graphicsLayer {
        alpha = shown.value
        translationY = (1 - shown.value) * 20.dp.toPx()
    }
}

/** The words and choices of a page. */
@Composable
internal fun WelcomePage(step: WelcomeStep, state: WelcomeState, actions: WelcomeActions, asked: Boolean, centered: Boolean, onStep: (WelcomeStep) -> Unit) {
    val (title, body) = when (step) {
        WelcomeStep.Hello -> R.string.welcome_title to R.string.welcome_body
        WelcomeStep.Access -> R.string.welcome_access_title to R.string.welcome_access_body
        WelcomeStep.Look -> R.string.welcome_look_title to R.string.welcome_look_body
        WelcomeStep.Elsewhere -> R.string.welcome_elsewhere_title to R.string.welcome_elsewhere_body
        WelcomeStep.Ready -> if (state.hasAccess) R.string.welcome_done_title to R.string.welcome_done_body else R.string.welcome_almost_title to R.string.welcome_almost_body
    }
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Text(stringResource(title), Modifier.fillMaxWidth().arrive(0, state.motion).semantics { heading() }, style = lyricTextStyle(34.sp), textAlign = align)
            Text(stringResource(body), Modifier.fillMaxWidth().arrive(1, state.motion), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = align)
            when (step) {
                WelcomeStep.Hello -> BackupOffer(state, actions)
                WelcomeStep.Access -> AccessPage(state, actions, asked)
                WelcomeStep.Look -> LookPage(state, actions)
                WelcomeStep.Elsewhere -> ElsewherePage(state, actions)
                WelcomeStep.Ready -> ReadyPage(state, onStep)
            }
        }
    }
}

@Composable
private fun AccessPage(state: WelcomeState, actions: WelcomeActions, asked: Boolean) {
    AnimatedContent(state.hasAccess, transitionSpec = { fadeIn(tween(320, 120)) togetherWith fadeOut(tween(160)) }, label = "access") { granted ->
        if (granted) Notice(
            stringResource(R.string.welcome_access_done),
            state.song?.let { stringResource(R.string.welcome_access_hears, listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" · ")) } ?: stringResource(R.string.welcome_access_silent),
            Modifier.arrive(2, state.motion),
        ) else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Promise(R.drawable.ic_music_note, R.string.welcome_access_sees, Modifier.arrive(2, state.motion))
            Promise(R.drawable.ic_notifications, R.string.welcome_access_not, Modifier.arrive(3, state.motion))
            Promise(R.drawable.ic_reset, R.string.welcome_access_undo, Modifier.arrive(4, state.motion))
            // Only after a first visit to the system's page: before it, trouble is no topic.
            if (asked) Waiting(state.mayRestrict, actions.onAppInfo)
        }
    }
}

@Composable
private fun Promise(icon: Int, text: Int, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        IconSpot(icon)
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun IconSpot(icon: Int, lit: Boolean = true) {
    val color by animateColorAsState(if (lit) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f), label = "spot")
    Box(Modifier.size(40.dp).background(color.copy(alpha = 0.16f), CircleShape), Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(20.dp), color) }
}

@Composable
private fun Waiting(mayRestrict: Boolean, onAppInfo: () -> Unit) {
    var help by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(CardShape).background(Color.White.copy(alpha = 0.07f)).padding(16.dp), Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.welcome_access_waiting), style = MaterialTheme.typography.bodyMedium)
        if (mayRestrict) {
            AnimatedVisibility(!help) { TextButton({ help = true }) { Text(stringResource(R.string.welcome_access_grey)) } }
            AnimatedVisibility(help, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    Text(stringResource(R.string.welcome_access_grey_body), Modifier.padding(top = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onAppInfo) { Text(stringResource(R.string.welcome_access_app_info)) }
                }
            }
        }
    }
}

/** Something that is already done. */
@Composable
private fun Notice(title: String, body: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.clip(CardShape).background(color.copy(alpha = 0.12f)).border(1.dp, color.copy(alpha = 0.35f), CardShape).padding(16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        TickBadge(color, 32.dp)
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** For whoever was here before: brings back the backup that was found, or one the user picks. */
@Composable
private fun BackupOffer(state: WelcomeState, actions: WelcomeActions) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        if (state.backupFound) FileAction(R.drawable.ic_reset, R.string.welcome_backup_restore, state.backupReady, actions.onRestore, Modifier.arrive(2, state.motion))
        TextButton(actions.onPickBackup, Modifier.arrive(3, state.motion), state.backupReady) {
            Text(stringResource(if (state.backupFound) R.string.settings_backup_choose_file else R.string.welcome_backup_have))
        }
    }
}

@Composable
private fun FileAction(icon: Int, title: Int, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().clip(CardShape).background(Color.White.copy(alpha = 0.07f)).clickable(enabled, role = Role.Button, onClick = onClick).padding(16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        IconSpot(icon, enabled)
        Text(stringResource(title), Modifier.weight(1f), Color.White.copy(alpha = if (enabled) 1f else 0.5f), style = MaterialTheme.typography.titleMedium)
        Icon(painterResource(R.drawable.ic_arrow_forward), null, Modifier.size(18.dp), Color.White.copy(alpha = 0.4f))
    }
}

@Composable
private fun LookPage(state: WelcomeState, actions: WelcomeActions) {
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(10.dp)) {
        Choice(R.drawable.ic_nav_lyrics, R.string.welcome_look_list, R.string.welcome_look_list_body, WelcomeLook.List, state, actions, 2)
        Choice(R.drawable.ic_tunnel, R.string.welcome_look_words, R.string.welcome_look_words_body, WelcomeLook.Words, state, actions, 3)
        Choice(R.drawable.ic_tunnel, R.string.welcome_look_lines, R.string.welcome_look_lines_body, WelcomeLook.Lines, state, actions, 4)
    }
}

@Composable
private fun Choice(icon: Int, title: Int, body: Int, look: WelcomeLook, state: WelcomeState, actions: WelcomeActions, order: Int) {
    val chosen = state.look == look
    val primary = MaterialTheme.colorScheme.primary
    val fill by animateColorAsState(if (chosen) primary.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f), label = "fill")
    val edge by animateColorAsState(if (chosen) primary.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.1f), label = "edge")
    Row(
        Modifier.arrive(order, state.motion).fillMaxWidth().clip(CardShape).background(fill).border(1.5.dp, edge, CardShape)
            .selectable(chosen, role = Role.RadioButton, onClick = { actions.onLook(look) }).padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        IconSpot(icon, chosen)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(body), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.size(24.dp)) { androidx.compose.animation.AnimatedVisibility(chosen, enter = fadeIn(), exit = fadeOut()) { TickBadge(primary, 24.dp) } }
    }
}

@Composable
private fun ElsewherePage(state: WelcomeState, actions: WelcomeActions) {
    val floating = when {
        state.floating -> R.string.welcome_floating_on
        state.canFloat -> R.string.welcome_floating_ready
        else -> R.string.welcome_floating_ask
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SwitchCard(
            R.drawable.ic_notifications, R.string.welcome_notify_switch, if (state.notifies) R.string.welcome_notify_on else R.string.welcome_notify_ask,
            state.notifies, { actions.onNotify() }, Modifier.arrive(2, state.motion),
        )
        SwitchCard(R.drawable.ic_apps, R.string.welcome_floating_switch, floating, state.floating, actions.onFloating, Modifier.arrive(3, state.motion))
    }
}

@Composable
private fun SwitchCard(icon: Int, title: Int, body: Int, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().clip(CardShape).background(Color.White.copy(alpha = 0.07f)).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        IconSpot(icon, on)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            AnimatedContent(body, transitionSpec = { fadeIn(tween(220, 60)) togetherWith fadeOut(tween(120)) }, label = "switch") {
                Text(stringResource(it), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Switch(on, null)
    }
}

/** What is set up, with a way back to what is not. */
@Composable
private fun ReadyPage(state: WelcomeState, onStep: (WelcomeStep) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Summary(state.hasAccess, stringResource(if (state.hasAccess) R.string.welcome_sum_access_on else R.string.welcome_sum_access_off), { onStep(WelcomeStep.Access) }, Modifier.arrive(2, state.motion))
        Summary(state.notifies, stringResource(if (state.notifies) R.string.welcome_sum_notify_on else R.string.welcome_sum_notify_off), { onStep(WelcomeStep.Elsewhere) }, Modifier.arrive(3, state.motion))
        Summary(state.floating, stringResource(if (state.floating) R.string.welcome_sum_floating_on else R.string.welcome_sum_floating_off), { onStep(WelcomeStep.Elsewhere) }, Modifier.arrive(4, state.motion))
    }
}

@Composable
private fun Summary(done: Boolean, text: String, onOpen: () -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().clip(CardShape).clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (done) TickBadge(MaterialTheme.colorScheme.primary, 26.dp)
        else Box(Modifier.size(26.dp).border(2.dp, Color.White.copy(alpha = 0.4f), CircleShape))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(painterResource(R.drawable.ic_arrow_forward), null, Modifier.size(18.dp), Color.White.copy(alpha = 0.4f))
    }
}
