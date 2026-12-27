package com.lechixy.lyri.data.romanize

import android.icu.text.Transliterator
import com.lechixy.lyri.data.settings.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi

/** Says how lyrics in other scripts are read. */
interface RomanizationSource {
    /** The romanization of those of a song's [lines] that have one, by their text; anew when the user changes the scripts. */
    fun of(lines: List<String>): Flow<Map<String, Romanized>>
}

object NoRomanization : RomanizationSource {
    override fun of(lines: List<String>) = flowOf(emptyMap<String, Romanized>())
}

/** Writes scripts other than Latin in Latin letters. [transliterate] applies an ICU transform by its id. */
internal class Romanizer(private val transliterate: (id: String, text: String) -> String, private val japanese: (String) -> List<JapaneseWord>) {
    private val syllables = HashMap<Int, String>()

    /** Null for a line that needs none. [system] is that of its whole song. */
    fun line(written: String, system: WritingSystem): Romanized? {
        val text = plainLetters(written)
        if (!hasForeignLetters(text)) return null
        val (raw, marks) = when (system) {
            WritingSystem.Japanese -> Romaji.read(japanese(text))
            WritingSystem.Chinese -> chinese(text)
            WritingSystem.Cyrillic -> other(Cyrillic.latin(text)).let { it to wordMarks(it, text) }
            else -> other(text).let { it to wordMarks(it, text) }
        }
        val latin = when {
            !hasForeignLetters(raw) -> raw
            system == WritingSystem.Japanese -> other(raw)
            system == WritingSystem.Chinese -> transliterate("Any-Latin", raw)
            else -> raw
        }
        val tidied = tidy(latin)
        if (tidied.isEmpty() || tidied == tidy(text)) return null
        return romanized(tidied, marks, letterCount(raw), letterCount(text))
    }

    /** These scripts are read word by word, so each word ends where its romanization does. */
    private fun wordMarks(latin: String, text: String): List<ReadMark> {
        fun ends(line: String): List<Int> = line.trim().split(spaces).runningFold(0) { sum, word -> sum + word.length }.drop(1)
        val read = ends(latin)
        val written = ends(text)
        return if (read.size == written.size) read.zip(written, ::ReadMark) else emptyList()
    }

    private fun other(text: String) = transliterate(
        "Any-Latin; NFD; [:Nonspacing Mark:] Remove; NFC; Latin-ASCII",
        // The alif that carries Arabic's "-an" is not said.
        text.replace("\u064B\u0627", "\u064B").replace("\u0627\u064B", "\u064B"),
    ).replace('ⁿ', 'n')

    /** Pinyin with its tones, a syllable for each character. */
    private fun chinese(text: String): Pair<String, List<ReadMark>> {
        val out = StringBuilder()
        val marks = ArrayList<ReadMark>()
        var read = 0
        var written = 0
        var afterHan = false
        for (letter in text.codePoints()) {
            val han = Character.UnicodeScript.of(letter) == Character.UnicodeScript.HAN && Character.isLetter(letter)
            val shown = if (han) syllables.getOrPut(letter) { transliterate("Han-Latin", String(Character.toChars(letter))).trim() } else String(Character.toChars(letter))
            // Syllables stand apart from each other and from Latin words beside them.
            val last = out.lastOrNull()
            if (last != null && !last.isWhitespace() && last !in OPENING && (han || (afterHan && Character.isLetterOrDigit(letter)))) out.append(' ')
            out.append(shown)
            read += letterCount(shown)
            written += letterCount(String(Character.toChars(letter)))
            marks += ReadMark(read, written)
            afterHan = han
        }
        return out.toString() to marks
    }

    private fun tidy(text: String) = transliterate("Fullwidth-Halfwidth", text)
        .replace('。', '.').replace('、', ',').replace('｡', '.').replace('､', ',')
        .replace(spaces, " ").replace(beforeMark, "").trim()

    private companion object {
        val spaces = Regex("\\s+")
        val beforeMark = Regex(" (?=[,.!?;:)])")
        const val OPENING = "([{\"'“‘（「《"
    }
}

@Singleton
class LyricsRomanizer @Inject constructor(private val settings: SettingsRepository) : RomanizationSource {
    private val transforms = HashMap<String, Transliterator>()
    private val reader = JapaneseReader()
    private val romanizer = Romanizer({ id, text -> transforms.getOrPut(id) { Transliterator.getInstance(id) }.transliterate(text) }, reader::words)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(lines: List<String>): Flow<Map<String, Romanized>> = settings.romanizedScripts.mapLatest { scripts ->
        val system = writingSystemOf(lines)?.takeIf { it in scripts } ?: return@mapLatest emptyMap()
        val context = currentCoroutineContext()
        // One song at a time: the transforms and the dictionary are shared.
        synchronized(this) {
            buildMap {
                for (line in lines.distinct()) {
                    context.ensureActive()
                    // A line that cannot be read costs only itself.
                    runCatching { romanizer.line(line, system) }.getOrNull()?.let { put(line, it) }
                }
            }
        }
    }.flowOn(Dispatchers.Default)
}
