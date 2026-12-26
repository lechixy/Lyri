package com.lechixy.lyri.screens.nowplaying

import com.lechixy.lyri.data.lyrics.LyricsSearchResult
import com.lechixy.lyri.data.playback.NowPlaying

/** The open search for other lyrics of [song]. [result] is null while it runs. [loadingId] is the pick whose lyrics are on their way, [failedId] one whose did not come. */
data class LyricsSearchState(val song: NowPlaying, val query: String, val chosenId: Long?, val result: LyricsSearchResult? = null, val loadingId: Long? = null, val failedId: Long? = null)
