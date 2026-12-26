package com.lechixy.lyri.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lechixy.lyri.R
import com.lechixy.lyri.components.settings.SettingsCardSurface
import com.lechixy.lyri.components.settings.SettingsTopBar
import com.lechixy.lyri.data.emphasis.EmphasisSource
import com.lechixy.lyri.data.favorites.FavoriteLine
import com.lechixy.lyri.data.favorites.FavoriteLines
import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.screens.nowplaying.AlbumColors
import com.lechixy.lyri.screens.nowplaying.LyricCardContent
import com.lechixy.lyri.screens.nowplaying.LyricCardDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class FavoritesViewModel @Inject constructor(private val favorites: FavoriteLines, private val emphasis: EmphasisSource) : ViewModel() {
    /** Null until they are read. */
    val lines: StateFlow<List<FavoriteLine>?> = favorites.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggle(line: FavoriteLine) {
        viewModelScope.launch { favorites.toggle(line) }
    }

    /** The picture of [line], with the words that the library's themes have in it now. */
    internal suspend fun card(line: FavoriteLine): LyricCardContent {
        val rows = line.text.lines().map { emphasis.row(LyricRow.Line(LyricLine(it, 0, 1_000), 1_000)) }
        val themes = emphasis.styles(rows.flatMapTo(HashSet()) { row -> row.cues.map { it.theme } })
        return LyricCardContent(rows, themes, line.title, line.artist, AlbumColors(Color(line.primary), Color(line.secondary), Color(line.tertiary)))
    }
}

/** The lines the user likes, the newest first. */
@Composable
internal fun FavoritesPage(onBack: () -> Unit, viewModel: FavoritesViewModel = hiltViewModel()) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var card by remember { mutableStateOf<LyricCardContent?>(null) }
    FavoriteList(lines, onBack, viewModel::toggle) { line -> scope.launch { card = viewModel.card(line) } }
    card?.let { LyricCardDialog(it) { card = null } }
}

@Composable
internal fun FavoriteList(lines: List<FavoriteLine>?, onBack: () -> Unit, onToggle: (FavoriteLine) -> Unit, onShare: (FavoriteLine) -> Unit) {
    // One taken out stays in sight until the page closes, so a slip of the finger can be undone.
    val shown = remember { mutableStateListOf<FavoriteLine>() }
    LaunchedEffect(lines) { lines?.forEach { line -> if (shown.none { it.id == line.id }) shown.add(line) } }
    val kept = remember(lines) { lines.orEmpty().mapTo(HashSet()) { it.id } }
    Column(Modifier.fillMaxSize()) {
        SettingsTopBar(stringResource(R.string.favorites), onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (lines != null && lines.isEmpty() && shown.isEmpty()) item("empty") {
                Text(stringResource(R.string.favorites_empty), Modifier.widthIn(max = 808.dp).fillMaxWidth().padding(8.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(shown, key = { "${it.title}|${it.artist}|${it.text}" }) { line ->
                SettingsCardSurface(Modifier.widthIn(max = 808.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                            Text(line.text, style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).background(Color(line.primary), CircleShape))
                                Text(
                                    listOf(line.title, line.artist).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        val on = line.id in kept
                        IconButton({ onShare(line) }) { Icon(painterResource(R.drawable.ic_share), stringResource(R.string.action_share)) }
                        IconButton({ onToggle(line) }) {
                            Icon(
                                painterResource(if (on) R.drawable.ic_heart_filled else R.drawable.ic_heart),
                                stringResource(if (on) R.string.favorite_remove else R.string.favorite_add), tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
