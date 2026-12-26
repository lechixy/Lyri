package com.lechixy.lyri.data.emphasis

import com.lechixy.lyri.data.lyrics.LyricLine
import com.lechixy.lyri.data.lyrics.LyricRow
import com.lechixy.lyri.data.lyrics.VocalLayer
import com.lechixy.lyri.data.lyrics.splitBackingVocals
import com.lechixy.lyri.data.tunnel.TunnelUnit
import com.lechixy.lyri.data.tunnel.lineUnits
import com.lechixy.lyri.data.tunnel.tunnelUnits
import com.lechixy.lyri.data.library.Customization
import com.lechixy.lyri.data.library.LibraryRepository
import com.lechixy.lyri.module.ApplicationScope
import dagger.Lazy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lyrics without timing, with their themed words and the ones of those that replay when tapped. */
data class PlainEmphasis(val highlights: List<Emphasis>, val effects: List<IntRange>)

/** Finds the themed words of lyrics off the main thread; the keyword tables are built on first use. */
interface EmphasisSource {
    /** Emits when it is ready, and again each time the user's library changed what it finds. */
    val changes: Flow<Unit> get() = flowOf(Unit)

    /** [row] split into lead and backing vocals, each with its themed words. */
    suspend fun row(row: LyricRow.Line): LyricRow.Line
    suspend fun plain(text: String): PlainEmphasis
    /** What flies through the tunnel view for a song's [lines]. */
    suspend fun tunnel(lines: List<LyricLine>): List<TunnelUnit>
    /** The words that build up the same [lines], one line after the other. */
    suspend fun lineWords(lines: List<LyricLine>): List<TunnelUnit> = emptyList()
    suspend fun styles(themes: Set<String>): Map<String, ThemeStyle>
}

/** The tappable words inside each highlighted range of [text], as ranges of [text]. */
private fun LyricEmphasis.effectsIn(text: String, ranges: List<IntRange>): List<IntRange> = ranges.flatMap { range ->
    effectWords(text.substring(range)).map { it.first + range.first..it.last + range.first }
}

fun LyricEmphasis.layer(line: LyricLine): VocalLayer {
    val cues = prepare(line)
    return VocalLayer(line, cues, effectsIn(line.text, cues.map { it.start until it.end }))
}

fun LyricEmphasis.layered(row: LyricRow.Line): LyricRow.Line {
    val layers = splitBackingVocals(row.line)
    return row.copy(lead = layers.lead?.let(::layer), backing = layers.backing?.let(::layer))
}

fun LyricEmphasis.plainEmphasis(text: String): PlainEmphasis {
    val found = plain(text)
    return PlainEmphasis(found, effectsIn(text, found.map { it.start until it.end }))
}

@Singleton
class DefaultEmphasisSource @Inject constructor(
    catalog: Lazy<ThemeCatalog>,
    library: LibraryRepository,
    @ApplicationScope scope: CoroutineScope,
) : EmphasisSource {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val engine: StateFlow<LyricEmphasis?> = library.customization
        // A broken database costs only the user's own words and themes.
        .catch { emit(Customization()) }
        .mapLatest { LyricEmphasis(catalog.get(), it) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Lazily, null)

    override val changes: Flow<Unit> = engine.filterNotNull().map { }

    private suspend fun engine() = engine.filterNotNull().first()

    override suspend fun row(row: LyricRow.Line) = withContext(Dispatchers.Default) { engine().layered(row) }
    override suspend fun plain(text: String) = withContext(Dispatchers.Default) { engine().plainEmphasis(text) }
    override suspend fun tunnel(lines: List<LyricLine>) = withContext(Dispatchers.Default) { engine().tunnelUnits(lines) }
    override suspend fun lineWords(lines: List<LyricLine>) = withContext(Dispatchers.Default) { engine().lineUnits(lines) }
    override suspend fun styles(themes: Set<String>) = withContext(Dispatchers.Default) {
        themes.mapNotNull { id -> engine().style(id)?.let { id to it } }.toMap()
    }
}
