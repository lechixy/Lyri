package com.lechixy.lyri.data.library

import com.lechixy.lyri.data.emphasis.LyricTheme
import com.lechixy.lyri.data.emphasis.ThemeCatalog
import com.lechixy.lyri.data.emphasis.ThemeStyle
import com.lechixy.lyri.data.emphasis.keywordSpelling
import com.lechixy.lyri.data.emphasis.normalize
import com.lechixy.lyri.data.emphasis.wordTokens
import kotlinx.serialization.Serializable

/** A theme the user made. */
@Serializable
data class UserTheme(val id: String, val name: String, val style: ThemeStyle, val particles: Boolean = true)

/** What the user changed in a theme; null leaves a part as the theme has it. */
@Serializable
data class ThemeChange(val style: ThemeStyle? = null, val particles: Boolean? = null, val disabled: Boolean = false)

/** A word or phrase the user gave to a theme. */
@Serializable
data class UserKeyword(val theme: String, val phrase: String)

/** How a built-in word is found: as it is written, or as a Turkish stem with its endings. */
@Serializable
enum class WordKind { Phrase, Noun, Verb, NounPhrase }

/** A word that comes with a theme. A [WordKind.NounPhrase] has its first words, a "|", and the stems of its last. */
@Serializable
data class BuiltinWord(val theme: String, val kind: WordKind, val text: String) {
    /** As the user reads it; an ellipsis stands for the endings. */
    val label: String get() = when (kind) {
        WordKind.Phrase -> text
        WordKind.Noun, WordKind.Verb -> "$text…"
        WordKind.NounPhrase -> text.substringBefore('|') + " " + text.substringAfter('|').substringBefore(' ') + "…"
    }
}

/** Everything the user changed in the library. */
@Serializable
data class Customization(
    val themes: List<UserTheme> = emptyList(),
    val changes: Map<String, ThemeChange> = emptyMap(),
    val keywords: List<UserKeyword> = emptyList(),
    val disabledWords: Set<BuiltinWord> = emptySet(),
)

const val USER_THEME_PREFIX = "user-"

/** How the user's own words are compared: whole words, without regard to case or accents. Empty when there is no letter. */
fun ownWordKey(phrase: String): String = wordTokens(phrase).joinToString(" ") { normalize(it.spelling) }

/** How the engine looks up a built-in phrase. */
internal fun phraseKey(phrase: String): String = wordTokens(phrase).joinToString(" ") { keywordSpelling(it.spelling) }

private val space = Regex("\\s+")
private fun String.stems() = split(space).filter { it.isNotEmpty() }
private fun nounPhrase(prefix: String, stems: String) = "$prefix|$stems"

/** The words [theme] comes with. */
fun ThemeCatalog.builtinWords(theme: LyricTheme): List<BuiltinWord> {
    val phrases = theme.aliases?.split("|").orEmpty() + theme.pairs.flatten() + theme.variants
    val nouns = turkishNouns.filter { it.theme == theme.id }.flatMap { it.words.stems() } + theme.nouns?.stems().orEmpty()
    val verbs = turkishVerbs.filter { it.theme == theme.id }.flatMap { it.words.stems() } + theme.verbs?.stems().orEmpty()
    val nounPhrases = legacyNounPhrases.filter { it.theme == theme.id }.map { nounPhrase(it.prefix, it.stems) } + theme.nounPhrases.map { nounPhrase(it[0], it[1]) }
    return (phrases.filter { it.isNotBlank() }.map { BuiltinWord(theme.id, WordKind.Phrase, it) } +
        nouns.map { BuiltinWord(theme.id, WordKind.Noun, it) } +
        verbs.map { BuiltinWord(theme.id, WordKind.Verb, it) } +
        nounPhrases.map { BuiltinWord(theme.id, WordKind.NounPhrase, it) }).distinct()
}

/** The themes as the user wants them: without what is switched off, and with their own looks and themes. */
fun ThemeCatalog.customized(custom: Customization): ThemeCatalog {
    if (custom == Customization()) return this
    val off = custom.changes.filterValues { it.disabled }.keys
    fun keeps(theme: String, kind: WordKind, text: String) = BuiltinWord(theme, kind, text) !in custom.disabledWords
    fun kept(theme: String, kind: WordKind, words: String) = words.stems().filter { keeps(theme, kind, it) }.joinToString(" ")
    val own = custom.themes.map { LyricTheme(it.id, "", it.style, it.particles) }
    return ThemeCatalog(
        themes = themes.filter { it.id !in off }.map { theme ->
            val id = theme.id
            val change = custom.changes[id]
            theme.copy(
                style = change?.style ?: theme.style,
                particles = change?.particles ?: theme.particles,
                // Classic themes are told apart by having aliases, so an emptied list stays a list.
                aliases = theme.aliases?.split("|")?.filter { keeps(id, WordKind.Phrase, it) }?.joinToString("|"),
                pairs = theme.pairs.map { pair -> pair.filter { keeps(id, WordKind.Phrase, it) } },
                variants = theme.variants.filter { keeps(id, WordKind.Phrase, it) },
                nouns = theme.nouns?.let { kept(id, WordKind.Noun, it) },
                verbs = theme.verbs?.let { kept(id, WordKind.Verb, it) },
                nounPhrases = theme.nounPhrases.filter { keeps(id, WordKind.NounPhrase, nounPhrase(it[0], it[1])) },
            )
        } + own.filter { it.id !in off },
        turkishNouns = turkishNouns.filter { it.theme !in off }.map { it.copy(words = kept(it.theme, WordKind.Noun, it.words)) },
        legacyNounPhrases = legacyNounPhrases.filter { it.theme !in off && keeps(it.theme, WordKind.NounPhrase, nounPhrase(it.prefix, it.stems)) },
        turkishVerbs = turkishVerbs.filter { it.theme !in off }.map { it.copy(words = kept(it.theme, WordKind.Verb, it.words)) },
    )
}
