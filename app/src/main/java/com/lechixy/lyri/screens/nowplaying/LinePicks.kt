package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lechixy.lyri.R
import com.lechixy.lyri.data.lyrics.LyricRow

/** As many lines as fit on a card. */
internal const val MOST_PICKED = 4

/** The lines the user picks to share or keep. While there are any, the list stands still and a tap picks. */
@Stable
class LinePicks {
    var rows by mutableStateOf(emptySet<Int>()); private set
    val open get() = rows.isNotEmpty()

    /** Picks [row] or lets go of it; with [MOST_PICKED] already picked another one changes nothing. */
    fun toggle(row: Int) {
        rows = if (row in rows) rows - row else if (rows.size < MOST_PICKED) rows + row else rows
    }

    fun clear() {
        rows = emptySet()
    }

    /** The picked lines in the order they are sung. */
    fun lines(all: List<LyricRow>): List<LyricRow.Line> = rows.sorted().mapNotNull { all.getOrNull(it) as? LyricRow.Line }
}

/** What can be done with [count] picked lines. [onRecord] is null where the song cannot be moved to them. */
@Composable
internal fun PickedBar(count: Int, favorite: Boolean, accent: Color, onFavorite: () -> Unit, onShare: () -> Unit, onRecord: (() -> Unit)?, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(28.dp)
    val color = tinted(accent)
    Row(
        modifier.padding(bottom = 10.dp).border(1.dp, accent.copy(alpha = 0.28f), shape).background(mixOklab(Night, accent, 0.2f).copy(alpha = 0.96f), shape).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClose) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close), tint = color) }
        Text(pluralStringResource(R.plurals.lines_picked, count, count), Modifier.padding(horizontal = 6.dp), color, style = lyricTextStyle(15.sp, 620).copy(letterSpacing = 0.em))
        IconButton(onFavorite) {
            Icon(
                painterResource(if (favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart),
                stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add), tint = if (favorite) accent else color,
            )
        }
        IconButton(onShare) { Icon(painterResource(R.drawable.ic_share), stringResource(R.string.action_share), tint = color) }
        if (onRecord != null) IconButton(onRecord) { Icon(painterResource(R.drawable.ic_record_screen), stringResource(R.string.record_screen), tint = color) }
    }
}
