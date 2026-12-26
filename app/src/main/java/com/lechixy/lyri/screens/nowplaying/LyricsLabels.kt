package com.lechixy.lyri.screens.nowplaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lechixy.lyri.R
import com.lechixy.lyri.data.lyrics.LyricsProviderId
import com.lechixy.lyri.data.lyrics.LyricsTiming

internal val LyricsTiming.label: Int get() = when (this) {
    LyricsTiming.Word -> R.string.lyrics_mode_word
    LyricsTiming.Mixed -> R.string.lyrics_mode_mixed
    LyricsTiming.Line -> R.string.lyrics_mode_line
    LyricsTiming.Plain -> R.string.lyrics_mode_plain
    LyricsTiming.Instrumental -> R.string.lyrics_instrumental
}

internal val LyricsTiming.icon: Int get() = when (this) {
    LyricsTiming.Word -> R.drawable.ic_timing_word
    LyricsTiming.Mixed -> R.drawable.ic_timing_mixed
    LyricsTiming.Line -> R.drawable.ic_timing_line
    LyricsTiming.Plain -> R.drawable.ic_timing_plain
    LyricsTiming.Instrumental -> R.drawable.ic_music_note
}

internal val LyricsProviderId.icon: Int get() = when (this) {
    LyricsProviderId.Unison -> R.drawable.ic_provider_unison
    LyricsProviderId.LrcRed -> R.drawable.ic_provider_lrcred
    LyricsProviderId.Lrclib -> R.drawable.ic_nav_library
}

/** A symbol and what it stands for. */
@Composable
internal fun IconLabel(icon: Int, text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier, size: Dp = 16.dp) =
    Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(size), color)
        Text(text, color = color, style = style, maxLines = 1)
    }

/** How the lyrics follow the song. */
@Composable
internal fun TimingLabel(timing: LyricsTiming, color: Color, style: TextStyle, modifier: Modifier = Modifier, size: Dp = 16.dp) =
    Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        TimingIcon(timing, color, size)
        Text(stringResource(timing.label), color = color, style = style, maxLines = 1)
    }
