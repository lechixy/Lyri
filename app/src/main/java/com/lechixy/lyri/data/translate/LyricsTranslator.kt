package com.lechixy.lyri.data.translate

import com.lechixy.lyri.data.romanize.hasForeignLetters
import com.lechixy.lyri.data.romanize.WritingSystem
import com.lechixy.lyri.data.romanize.writingSystemOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformLatest

/**
 * The [languages] being downloaded, as two letters. While [waiting] there is no Wi-Fi to do it over; [mobile] says that
 * there is another network, which is used only when the user says so.
 */
data class LanguageDownload(val languages: Set<String>, val waiting: Boolean, val mobile: Boolean = false)

/** Says what lyrics mean in the user's language. */
interface TranslationSource {
    /** The translation of those of a song's [lines] that have one, by their text; anew when the user changes the language. */
    fun of(lines: List<String>): Flow<Map<String, String>>
    /** Null while nothing is downloaded. */
    val downloading: Flow<LanguageDownload?> get() = flowOf(null)
    /** Lets what waits for Wi-Fi now be downloaded over any network. */
    fun downloadOverMobile() = Unit
    /** The languages on the device that can be deleted; anew when that changes. Only for a user who asks for them, as it starts ML Kit. */
    val downloaded: Flow<Set<String>> get() = flowOf(emptySet())
    /** Deletes [language] from the device. It is downloaded again when a song needs it. */
    suspend fun delete(language: String) = Unit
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
    val downloading: Flow<LanguageDownload?> get() = flowOf(null)
    fun downloadOverMobile() = Unit
    val downloaded: Flow<Set<String>> get() = flowOf(emptySet())
    suspend fun delete(language: String) = Unit
}

/** Translates the lyrics of a song into [language], which is null while the user wants none. */
class LyricsTranslator(private val language: Flow<String?>, private val translator: Translator) : TranslationSource {
    /** The songs translated last, so that one played again has its translation at once. */
    private val known = object : LinkedHashMap<Pair<List<String>, String>, Map<String, String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Pair<List<String>, String>, Map<String, String>>) = size > KEPT_SONGS
    }

    // One that was started goes on, but it is of no interest to a user who wants no translation.
    override val downloading: Flow<LanguageDownload?> = combine(language, translator.downloading) { to, download -> download.takeIf { to != null } }.distinctUntilChanged()

    override fun downloadOverMobile() = translator.downloadOverMobile()

    override val downloaded: Flow<Set<String>> get() = translator.downloaded
    override suspend fun delete(language: String) = translator.delete(language)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(lines: List<String>): Flow<Map<String, String>> = language.distinctUntilChanged().transformLatest { to ->
        if (to == null) return@transformLatest emit(emptyMap())
        val key = lines to to
        synchronized(known) { known[key] }?.let { return@transformLatest emit(it) }
        // A song on the page may have been translated into another language.
        emit(emptyMap())
        val languages = orNull { byLanguage(lines.filter { it.any(Char::isLetter) }.distinct(), to) } ?: return@transformLatest
        val found = HashMap<String, String>()
        var whole = true
        // Each language by itself, as one of them may first have to be downloaded.
        languages.map { (from, foreign) -> flow { emit(translate(foreign, from, to)) } }.merge().collect { part ->
            if (part == null) whole = false
            else if (part.isNotEmpty()) {
                found += part
                emit(found.toMap())
            }
        }
        if (whole) synchronized(known) { known[key] = found.toMap() }
    }

    private suspend fun translate(lines: List<String>, from: String, to: String): Map<String, String>? = orNull {
        translator.translate(lines, from, to)?.let { translated ->
            lines.zip(translated).filter { (line, meaning) -> meaning.isNotBlank() && !meaning.trim().equals(line.trim(), ignoreCase = true) }.toMap()
        }
    }

    /** Null when it did not work this time: without its translation the song still has its lyrics. */
    private inline fun <T> orNull(work: () -> T): T? = try {
        work()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    /**
     * The [lines] that are not in the language [to], by their own. A song may mix languages, as many from Japan do with
     * English, and then it has no language as a whole. Lines in Latin letters are told apart from the others first.
     */
    private suspend fun byLanguage(lines: List<String>, to: String): Map<String, List<String>> {
        val result = LinkedHashMap<String, MutableList<String>>()
        for ((foreign, group) in lines.groupBy(::hasForeignLetters)) {
            val script = if (foreign) languageOf(writingSystemOf(lines)) else null
            if (script != null) {
                if (script != to) result.getOrPut(script, ::ArrayList) += group
                continue
            }
            val own = group.associateWith { translator.languageOf(it) }
            val counts = own.values.filterNotNull().groupingBy { it }.eachCount()
            val main = translator.languageOf(group.joinToString("\n")) ?: counts.maxByOrNull { it.value }?.key
            for ((line, language) in own) {
                if (language == to) continue
                // A short line is easily taken for another language, which would be downloaded for nothing.
                val from = language?.takeIf { counts.getValue(it) >= maxOf(MIN_LINES, group.size / 8) } ?: main ?: continue
                if (from != to) result.getOrPut(from, ::ArrayList) += line
            }
        }
        return result
    }

    /** The language of a script that only one is written in. */
    private fun languageOf(system: WritingSystem?) = when (system) {
        WritingSystem.Japanese -> "ja"
        WritingSystem.Korean -> "ko"
        WritingSystem.Greek -> "el"
        else -> null
    }

    private companion object {
        const val KEPT_SONGS = 12
        /** So many lines make a language one of the song's. */
        const val MIN_LINES = 2
    }
}
