package com.lechixy.lyri.testing

import com.lechixy.lyri.data.lyrics.CachedLyrics
import com.lechixy.lyri.data.lyrics.LyricsCache
import com.lechixy.lyri.util.TimeSource

class FakeTimeSource(var now: Long = 1_000_000L, var realtime: Long = 0L) : TimeSource {
    override fun elapsedRealtime(): Long = realtime
    override fun currentTimeMillis(): Long = now
}

class FakeLyricsCache : LyricsCache {
    val entries = mutableMapOf<String, CachedLyrics>()
    var puts = 0
    /** Simulates a broken database, such as a full disk. */
    var broken = false
    override suspend fun get(key: String): CachedLyrics? {
        check(!broken) { "database unavailable" }
        return entries[key]
    }
    override suspend fun put(key: String, entry: CachedLyrics) {
        check(!broken) { "database unavailable" }
        puts++
        entries[key] = entry
    }
}
