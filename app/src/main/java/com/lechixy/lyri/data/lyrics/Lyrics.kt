package com.lechixy.lyri.data.lyrics

import kotlinx.serialization.Serializable

@Serializable
data class LyricWord(val text: String, val startMs: Long, val endMs: Long)

/** [second] marks a line that someone else than the first singer sings, which shows at the other side. */
@Serializable
data class LyricLine(val text: String, val startMs: Long, val endMs: Long, val words: List<LyricWord>? = null, val second: Boolean = false)

/** Where lyrics were found, and whom to thank for them. */
@Serializable
data class LyricsOrigin(
    val provider: LyricsProviderId = LyricsProviderId.Lrclib,
    /** Who wrote the words, as far as the provider says. */
    val writers: List<String> = emptyList(),
    /** The provider's page about the song. */
    val page: String? = null,
    /** Who gave the lyrics to the provider, and their page there. */
    val sharedBy: String? = null,
    val sharerPage: String? = null,
    /** The user gave them; no provider has a part in it. */
    val own: Boolean = false,
)

@Serializable
sealed interface Lyrics {
    @Serializable data class Timed(val lines: List<LyricLine>, val origin: LyricsOrigin = LyricsOrigin()) : Lyrics
    @Serializable data class Plain(val text: String, val origin: LyricsOrigin = LyricsOrigin()) : Lyrics
    @Serializable data object Instrumental : Lyrics
    @Serializable data object Missing : Lyrics
}
