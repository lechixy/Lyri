package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.romanize.Romanized
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.emphasis.Emphasis
import com.lechixy.lyri.data.settings.TunnelWords
import com.lechixy.lyri.data.tunnel.TunnelUnit
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.LyricsOrigin
import com.lechixy.lyri.data.playback.NowPlaying

sealed interface LyricsUiState {
    data object Loading : LyricsUiState
    /** [themes] holds the style of every theme named in the rows and in the [tunnel], the same lyrics cut up for the tunnel view. */
    data class Timed(
        val rows: List<LyricRow>,
        val themes: Map<String, ThemeStyle> = emptyMap(),
        val tunnel: List<TunnelUnit> = emptyList(),
        /** The same for [TunnelWords.Lines]. */
        val lineWords: List<TunnelUnit> = emptyList(),
        /** Who wrote the words; null until that is known. */
        val writers: List<String>? = null,
        val origin: LyricsOrigin = LyricsOrigin(),
        /** How lines in other scripts are read, by their text. */
        val romanized: Map<String, Romanized> = emptyMap(),
        /** What lines in another language mean, by their text. */
        val translated: Map<String, String> = emptyMap(),
    ) : LyricsUiState {
        fun tunnel(words: TunnelWords) = if (words == TunnelWords.Lines) lineWords else tunnel
    }
    /** Lyrics without timing; [emphasis] words are shown in their theme's colours, and [effects] in them play when tapped. */
    data class Plain(
        val text: String,
        val emphasis: List<Emphasis> = emptyList(),
        val effects: List<IntRange> = emptyList(),
        val themes: Map<String, ThemeStyle> = emptyMap(),
        val writers: List<String>? = null,
        val origin: LyricsOrigin = LyricsOrigin(),
        val romanized: Map<String, Romanized> = emptyMap(),
        val translated: Map<String, String> = emptyMap(),
    ) : LyricsUiState
    data object Instrumental : LyricsUiState
    data object Missing : LyricsUiState
    data class RateLimited(val retryAt: Long) : LyricsUiState
    data object Error : LyricsUiState
}

sealed interface NowPlayingUiState {
    data object NoPermission : NowPlayingUiState
    data object Idle : NowPlayingUiState
    data class Playing(
        val nowPlaying: NowPlaying,
        val lyrics: LyricsUiState,
        /** How much later than their own timing the lyrics show. */
        val offsetMs: Long = 0,
    ) : NowPlayingUiState
}
