package com.lechixy.lyri.screens.nowplaying

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.lechixy.lyri.R
import com.lechixy.lyri.components.AppLoadingIndicator
import com.lechixy.lyri.components.DialogSurface
import com.lechixy.lyri.components.PredictiveDialog
import com.lechixy.lyri.data.lyrics.Lyrics
import com.lechixy.lyri.data.lyrics.LyricsCandidate
import com.lechixy.lyri.data.lyrics.LyricsSearchResult
import com.lechixy.lyri.data.lyrics.MAX_OWN_BYTES
import com.lechixy.lyri.data.lyrics.decodeLyrics
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lets the user pick other lyrics for a song from all their providers. [onChoose] gets null for the automatic ones; [onOwn] gets
 * the user's own as text and is false when there are no lyrics in it. [onTime], if there are lyrics, lets the user time them. */
@Composable
internal fun LyricsSearchDialog(state: LyricsSearchState, onSearch: (String) -> Unit, onChoose: (LyricsCandidate?) -> Unit, onDismiss: () -> Unit, onTime: (() -> Unit)? = null, onOwn: (String) -> Boolean = { false }) {
    var writing by rememberSaveable { mutableStateOf<String?>(null) }
    var unread by remember { mutableStateOf(false) }
    val use = { text: String -> unread = !onOwn(text) }
    PredictiveDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSurface(Modifier.safeDrawingPadding().imePadding().padding(24.dp).widthIn(max = 600.dp).fillMaxWidth().fillMaxHeight(0.86f)) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    Text(stringResource(R.string.lyrics_search), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        listOf(state.song.title, state.song.artist, formatTime(state.song.durationMs).takeIf { state.song.durationMs > 0 }).filterNot { it.isNullOrBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                writing?.let { text ->
                    OwnText(text, { writing = it; unread = false }, Modifier.weight(1f))
                    if (unread) Unread()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ writing = null; unread = false }) { Text(stringResource(R.string.action_cancel)) }
                        TextButton({ use(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.lyrics_own_use)) }
                    }
                    return@Column
                }
                SearchField(state.query, onSearch)
                OwnLyricsButtons(use, onUnread = { unread = true }, onTime) { writing = it; unread = false }
                if (unread) Unread()
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when (val result = state.result) {
                        null -> AppLoadingIndicator()
                        is LyricsSearchResult.Found ->
                            if (result.candidates.isEmpty()) Message(stringResource(R.string.lyrics_search_empty))
                            else LazyColumn(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(result.candidates, key = { it.id }) { Candidate(it, it.id == state.chosenId, it.id == state.loadingId, it.id == state.failedId) { onChoose(it) } }
                                if (result.silent.isNotEmpty()) item("silent") { Message(stringResource(R.string.lyrics_search_silent, result.silent.joinToString { it.label })) }
                            }
                        is LyricsSearchResult.RateLimited -> Message(stringResource(R.string.lyrics_rate_limited_search))
                        LyricsSearchResult.Failed -> Message(stringResource(R.string.lyrics_search_failed))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (state.chosenId != null) TextButton({ onChoose(null) }) { Text(stringResource(R.string.lyrics_search_automatic)) }
                    TextButton(onDismiss) { Text(stringResource(R.string.action_close)) }
                }
            }
        }
    }
}

/** The ways to bring lyrics of one's own: a file, whose text goes to [onText], or writing them, which begins with what was copied. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnLyricsButtons(onText: (String) -> Unit, onUnread: () -> Unit, onTime: (() -> Unit)?, onWrite: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { context.lyricsIn(uri)?.let(onText) ?: onUnread() }
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.lyrics_own), Modifier.padding(end = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        // Few apps know what kind of file .lrc is, so every kind can be picked.
        AssistChip({ file.launch(arrayOf("*/*")) }, { Text(stringResource(R.string.lyrics_own_file)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(18.dp)) })
        AssistChip(
            { scope.launch { onWrite(clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()) } },
            { Text(stringResource(R.string.lyrics_own_paste)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_nav_lyrics), null, Modifier.size(18.dp)) },
        )
        if (onTime != null) AssistChip(onTime, { Text(stringResource(R.string.studio)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_lyrics_timing), null, Modifier.size(18.dp)) })
    }
}

/** Null for a file that cannot be read or is too long for lyrics. */
private suspend fun Context.lyricsIn(uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        contentResolver.openInputStream(uri)?.use { input ->
            val bytes = ByteArray(MAX_OWN_BYTES + 1)
            var size = 0
            while (size < bytes.size) size += input.read(bytes, size, bytes.size - size).takeIf { it > 0 } ?: break
            if (size > MAX_OWN_BYTES) null else decodeLyrics(bytes.copyOf(size))
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

@Composable
private fun OwnText(text: String, onChange: (String) -> Unit, modifier: Modifier) = OutlinedTextField(
    text, { onChange(it.take(MAX_OWN_BYTES)) }, modifier.fillMaxWidth(), label = { Text(stringResource(R.string.lyrics_own)) },
    supportingText = { Text(stringResource(R.string.lyrics_own_hint)) },
)

@Composable
private fun Unread() = Text(
    stringResource(R.string.lyrics_own_unread), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
)

@Composable
private fun SearchField(query: String, onSearch: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(query) }
    // The search may go on with fewer words than it began with.
    LaunchedEffect(query) { text = query }
    val focus = LocalFocusManager.current
    fun go() {
        focus.clearFocus()
        onSearch(text)
    }
    OutlinedTextField(
        text, { text = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.lyrics_search_field)) },
        trailingIcon = { IconButton(::go) { Icon(painterResource(R.drawable.ic_search), stringResource(R.string.action_search)) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }),
    )
}

@Composable
private fun Message(text: String) = Text(text, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

/** One song's lyrics: whose they are, how long the song is, how they are timed, which provider has them and, once known, how they begin. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Candidate(candidate: LyricsCandidate, chosen: Boolean, loading: Boolean, failed: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick, Modifier.fillMaxWidth().semantics { selected = chosen }, shape = RoundedCornerShape(12.dp), color = Color.Transparent,
        contentColor = scheme.onSurface, border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) scheme.primary else scheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(candidate.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (candidate.durationMs > 0) Text(formatTime(candidate.durationMs), style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                listOfNotNull(candidate.artist.ifBlank { null }, candidate.album).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val label = MaterialTheme.typography.labelMedium
            FlowRow(Modifier.padding(top = 2.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(3.dp)) {
                TimingLabel(candidate.timing, scheme.primary, label)
                IconLabel(candidate.provider.icon, candidate.provider.label, scheme.onSurfaceVariant, label)
                if (chosen) IconLabel(R.drawable.ic_check, stringResource(R.string.lyrics_search_chosen), scheme.primary, label)
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            if (failed) Text(stringResource(R.string.lyrics_search_load_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, scheme.error, style = MaterialTheme.typography.bodySmall)
            candidate.lyrics?.beginning?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val Lyrics.beginning: String? get() = when (this) {
    is Lyrics.Timed -> lines.take(2).joinToString(" / ") { it.text.trim() }
    is Lyrics.Plain -> text.lineSequence().filter { it.isNotBlank() }.take(2).joinToString(" / ") { it.trim() }
    else -> null
}
