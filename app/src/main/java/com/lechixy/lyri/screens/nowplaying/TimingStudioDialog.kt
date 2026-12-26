package com.lechixy.lyri.screens.nowplaying

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.lechixy.lyri.R
import com.lechixy.lyri.components.DialogSurface
import com.lechixy.lyri.components.PredictiveAlertDialog
import com.lechixy.lyri.components.PredictiveDialog
import com.lechixy.lyri.data.playback.NowPlaying
import com.lechixy.lyri.data.playback.PlaybackCommand
import com.lechixy.lyri.data.playback.isSameTrack
import com.lechixy.lyri.data.playback.positionAt
import com.lechixy.lyri.data.playback.track
import com.lechixy.lyri.data.timing.canBePublished
import kotlinx.coroutines.delay

/** What the studio's buttons do; the times are positions in the song. */
internal class TimingActions(
    val onLine: (Long) -> Unit = {},
    val onPause: (Long) -> Unit = {},
    val onRetime: (Long) -> Unit = {},
    val onUndo: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onPublish: () -> Unit = {},
    val onCommand: (PlaybackCommand) -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onClose: () -> Unit = {},
)

/** The user taps as each line begins. [playing] is the song of the moment, which may have become another one. */
@Composable
internal fun TimingStudioDialog(state: TimingState, playing: NowPlaying?, actions: TimingActions) {
    val song by rememberUpdatedState(playing?.takeIf { it.isSameTrack(state.song) })
    fun position() = song?.positionAt(SystemClock.elapsedRealtime()) ?: 0
    var shownPosition by remember { mutableLongStateOf(position()) }
    LaunchedEffect(Unit) {
        while (true) {
            shownPosition = position()
            delay(100)
        }
    }
    val draft = state.draft
    PredictiveDialog(actions.onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSurface(Modifier.safeDrawingPadding().padding(16.dp).widthIn(max = 640.dp).fillMaxWidth().fillMaxHeight(0.94f)) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.studio), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            listOf(state.song.title, formatTime(shownPosition)).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(actions.onClose) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close)) }
                }
                StudioLines(state, Modifier.weight(1f).fillMaxWidth())
                when {
                    draft.finished -> Finished(state, actions)
                    song == null -> Text(stringResource(R.string.studio_other_song), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    draft.isBehind(shownPosition) -> OutlinedButton({ actions.onRetime(position()) }, Modifier.fillMaxWidth().heightIn(min = 72.dp)) {
                        Text(stringResource(R.string.studio_retime), textAlign = TextAlign.Center)
                    }
                    else -> Button({ actions.onLine(position()) }, Modifier.fillMaxWidth().heightIn(min = 72.dp), shape = RoundedCornerShape(24.dp)) {
                        Text(stringResource(R.string.studio_tap), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    TextButton(actions.onUndo, enabled = draft.marks.isNotEmpty()) { Text(stringResource(R.string.studio_undo)) }
                    if (!draft.finished) TextButton({ actions.onPause(position()) }, enabled = song != null && draft.marks.lastOrNull()?.isLine == true && !draft.isBehind(shownPosition)) {
                        Text(stringResource(R.string.studio_pause))
                    }
                    Row(Modifier.weight(1f), Arrangement.End) {
                        val moving = (song?.speed ?: 0f) > 0f
                        if (song?.controls?.seek == true) TextButton({ actions.onSeek((position() - 5_000).coerceAtLeast(0)) }) { Text(stringResource(R.string.studio_back)) }
                        if (song?.controls?.playPause == true) IconButton({ actions.onCommand(if (moving) PlaybackCommand.Pause else PlaybackCommand.Play) }) {
                            Icon(painterResource(if (moving) R.drawable.ic_pause else R.drawable.ic_play), stringResource(if (moving) R.string.control_pause else R.string.control_play))
                        }
                    }
                }
            }
        }
    }
}

/** The lines with the times they have; the next one is lit and stays in sight. */
@Composable
private fun StudioLines(state: TimingState, modifier: Modifier) {
    val draft = state.draft
    val list = rememberLazyListState((draft.next - 2).coerceAtLeast(0))
    LaunchedEffect(draft.next) { list.animateScrollToItem((draft.next - 2).coerceAtLeast(0)) }
    LazyColumn(modifier, list) {
        itemsIndexed(draft.lines) { index, line ->
            val next = index == draft.next
            val start = draft.startOf(index)
            val scheme = MaterialTheme.colorScheme
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { selected = next }
                    .background(if (next) scheme.primaryContainer else Color.Transparent, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Text(
                    line, Modifier.weight(1f), if (next) scheme.onPrimaryContainer else if (start != null) scheme.onSurfaceVariant else scheme.onSurface,
                    style = if (next) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                )
                if (start != null) Text(formatTime(start), color = scheme.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** All lines have their time: keep them here, and after that, if the user wants, give them to everyone. */
@Composable
private fun Finished(state: TimingState, actions: TimingActions) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        if (!state.saved) {
            Button(actions.onSave, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.studio_save)) }
            return@Column
        }
        val sendable = state.song.track().canBePublished()
        Text(
            stringResource(
                when {
                    state.sending == Sending.Working -> R.string.studio_sending
                    state.sending == Sending.Sent -> R.string.studio_sent
                    state.sending == Sending.Failed -> R.string.studio_send_failed
                    sendable -> R.string.studio_saved
                    else -> R.string.studio_saved_only
                },
            ),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (state.sending == Sending.Working) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (state.sending != Sending.Sent && sendable) OutlinedButton({ asking = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.studio_send)) }
    }
    if (asking) PredictiveAlertDialog(
        { asking = false },
        confirmButton = {
            TextButton({
                asking = false
                actions.onPublish()
            }) { Text(stringResource(R.string.studio_send_confirm)) }
        },
        title = { Text(stringResource(R.string.studio_send)) },
        text = {
            val song = state.song
            Text(stringResource(R.string.studio_send_summary, listOf(song.title, song.artist, song.album.orEmpty(), formatTime(song.durationMs)).joinToString(" · ")))
        },
        dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}
