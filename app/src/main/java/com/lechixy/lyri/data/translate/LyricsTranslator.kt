package com.lechixy.lyri.data.translate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest

/** Says what lyrics mean in the user's language. */
interface TranslationSource {
    /** The translation of those of a song's [lines] that have one, by their text; anew when the user changes the language. */
    fun of(lines: List<String>): Flow<Map<String, String>>
}

object NoTranslation : TranslationSource {
    override fun of(lines: List<String>) = flowOf(emptyMap<String, String>())
}

/** What does the translating. Languages are two letters, as in "tr". */
interface Translator {
    /** Null when it cannot tell. */
    suspend fun languageOf(text: String): String?
    /** Each of [lines] in the language [to], in their order; null when it cannot translate between the two. */
    suspend fun translate(lines: List<String>, from: String, to: String): List<String>?
}

/** Translates the lyrics of a song into [language], which is null while the user wants none. */
class LyricsTranslator(private val language: Flow<String?>, private val translator: Translator) : TranslationSource {
    /** The songs translated last, so that one played again has its translation at once. */
    private val known = object : LinkedHashMap<Pair<List<String>, String>, Map<String, String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Pair<List<String>, String>, Map<String, String>>) = size > KEPT_SONGS
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(lines: List<String>): Flow<Map<String, String>> = language.distinctUntilChanged().transformLatest { to ->
        if (to == null) return@transformLatest emit(emptyMap())
        val key = lines to to
        synchronized(known) { known[key] }?.let { return@transformLatest emit(it) }
        // A song on the page may have been translated into another language.
        emit(emptyMap())
        try {
            val found = translate(lines, to) ?: return@transformLatest
            synchronized(known) { known[key] = found }
            emit(found)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Without its translation the song still has its lyrics.
        }
    }

    private suspend fun translate(lines: List<String>, to: String): Map<String, String>? {
        val words = lines.filter { it.any(Char::isLetter) }.distinct()
        if (words.isEmpty()) return emptyMap()
        val from = translator.languageOf(words.joinToString("\n")) ?: return emptyMap()
        if (from == to) return emptyMap()
        // A song in two languages may have lines that need none.
        val foreign = words.filter { translator.languageOf(it) != to }
        val translated = translator.translate(foreign, from, to) ?: return null
        return foreign.zip(translated).filter { (line, meaning) -> meaning.isNotBlank() && !meaning.trim().equals(line.trim(), ignoreCase = true) }.toMap()
    }

    private companion object {
        const val KEPT_SONGS = 12
    }
}
