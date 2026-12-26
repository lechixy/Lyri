package com.lechixy.lyri.data.emphasis

import com.lechixy.lyri.data.library.Customization
import com.lechixy.lyri.data.library.WordKind
import com.lechixy.lyri.data.library.customized
import com.lechixy.lyri.data.library.ownWordKey
import com.lechixy.lyri.data.library.phraseKey

/*
 * Port of `matches` and the Turkish matchers in lechixynext `src/utils/lyricEmphasis.ts`.
 * Correctness is defined by the golden file: the same highlights as the site for every sample line.
 */

/** A highlighted range of a line: UTF-16 [start]..[end], its theme, the token range and how far the last word was stretched. */
data class Highlight(val start: Int, val end: Int, val theme: String, val first: Int, val last: Int, val stretch: Int, val own: Boolean = false)

/** A highlighted range without token details, for lyrics shown without timing. */
data class Emphasis(val start: Int, val end: Int, val theme: String)

data class Matches(val highlights: List<Highlight>, val count: Int)

private val callVerb = Regex("^(?:arar(?:im|sin|iz|lar)?|aradi(?:m|n|k|niz|lar)?|aramis(?:im|sin|iz|lar)?|ariyor(?:um|sun|uz|lar)?|aray(?:acak(?:sin|lar)?|acag(?:im|iz)|alim|ayim|in)|arama(?:k|li(?:yim|sin)?|yin)?|aran(?:di|iyor|mis))$")
private val messageVerb = Regex("^(?:at(?:mak|ti(?:m|n|k|niz|lar)?|mis(?:im|sin|iz|lar)?|iyor(?:um|sun|uz|lar)?|acak(?:sin|lar)?|acag(?:im|iz)|ar(?:im|sin|iz|lar)?|ayim|alim|in|ma(?:dim|yin)?)?|gonder(?:mek|di(?:m|n|k|ler)?|mis(?:im|sin|ler)?|iyor(?:um|sun|lar)?|ecek|ecegim|ir(?:im|sin)?|eyim|in)?|yaz(?:mak|di(?:m|n|k|lar)?|mis(?:im|sin|lar)?|iyor(?:um|sun|lar)?|acak|acagim|ar(?:im|sin)?|ayim|in)?)$")
private val sleepVerb = Regex("^uyu(?:du(?:m|n|k|nuz|lar)?|mus(?:um|sun|uz|lar)?|yor(?:du(?:m|n|k|lar)?|um|sun|uz|lar)?|yacak(?:sin|lar)?|yacag(?:im|iz)|yayim|yalim|mak|maliy(?:im|iz))$")
private val actionEnding = Regex("^(?:mak|du(?:m|n|k|lar)?|di(?:m|n|k|ler)?|mis(?:im|sin|lar)?|mus(?:um|sun|lar)?|iyor(?:um|sun|uz|lar)?|uyor(?:um|sun|uz|lar)?|acak(?:sin|lar)?|acag(?:im|iz)|ayim|alim)$")
private val voicelessLetter = Regex("^[fstkçşhp]$")
private val vurPrefix = Regex("^vur(?:ul)?")
private val mekEnding = Regex("^mek$")

private val lineBreak = Regex("[\\r\\n\\u2028\\u2029]")
private val phraseJoin = Regex("^[\\p{Zs}\\t'’ʼ‘\\-‐‑]+$")
private val commaJoin = Regex("^[\\p{Zs}\\t,،，]+$")
private val graveAdjectiveNoun = Regex("^(?:(?:concern|consequence|danger|doubt|error|illness|injustice|matter|mistake|problem|risk|sin|situation|threat|violation|warning)s?|injur(?:y|ies)|responsibilit(?:y|ies)|news)$")
private val repeatedLetters = Regex("(\\p{L})\\1+")
private val runs = Regex("(.)\\1*")

/** Doubles that English does not spell, so two letters are enough to hear them as sung: “yaandım”, “aşkımm”. */
private val sungVowels = setOf("aa", "ıı", "ii", "öö", "uu", "üü")
private val sungEndings = setOf("çç", "hh", "kk", "mm", "şş", "vv", "yy")

/**
 * Whether a letter written more than once is held by the singer. [next] is the letter after it, null at the word's end.
 * “-aat” is how words like “kanaat” are spelled.
 */
private fun isHeld(run: String, next: Char?, atLineEnd: Boolean): Boolean =
    run.length > 2 || (run.length == 2 && ((atLineEnd && vowel.containsMatchIn(run.substring(0, 1))) ||
        (run in sungVowels && !(run == "aa" && next == 't')) || (next == null && run in sungEndings)))
private val questionMark = Regex("^[\\t ]*[?？]")
private val herNext = Regex("^(gece(?:leri|nin)?|gun(?:u|ler)?|an|sey|kez|yer|saat|zaman|defa|sabah|aksam)$")
private val highNext = Regex("^(schools?|streets?|courts?|chairs?|heels?|scores?)$")

private fun startsWithSpelling(word: String, prefix: String) = keywordSpelling(word).startsWith(keywordSpelling(prefix))

private fun hasSuffix(ending: String, options: List<String>) =
    ending in options || options.any { keywordSpelling(it) == keywordSpelling(ending) }

private fun dentalOf(stem: String) = if (voicelessEnd.containsMatchIn(stem)) "t" else "d"

private fun matchesCopula(stem: String, tail: String): Boolean {
    if (tail.isEmpty()) return true
    val (low, high) = harmony(stem)
    val glide = if (endsInVowel(stem)) "y" else ""
    val dental = dentalOf(stem)
    val past = "$glide$dental$high"
    val reported = "${glide}m${high}ş"
    val conditional = "${glide}s$low"
    val afterLow = if (low == "e") "i" else "ı"
    return hasSuffix(tail, listOf("$glide${high}m", "s${high}n", "$glide${high}z", "s${high}n${high}z", "$dental${high}r", "${glide}ken") +
        listOf("", "m", "n", "k", "n${high}z", "l${low}r").map { past + it } +
        listOf("", "${high}m", "s${high}n", "${high}z", "s${high}n${high}z", "l${low}r").map { reported + it } +
        listOf("", "m", "n", "k", "n${afterLow}z", "l${low}r").map { conditional + it })
}

private fun matchesNounCase(stem: String, tail: String, thirdPerson: Boolean, allowRelative: Boolean): Boolean {
    if (matchesCopula(stem, tail)) return true
    val (low, high) = harmony(stem)
    val vowelFinal = endsInVowel(stem)
    val glide = if (vowelFinal) "y" else ""
    val linker = if (thirdPerson) "n" else glide
    val locative = "${if (thirdPerson) "n" else ""}${dentalOf(stem)}$low"
    val genitive = "${if (stem == "su") "y" else if (vowelFinal) "n" else ""}${high}n"
    val instrumental = "${if (stem.isNotEmpty() && voicelessLetter.matches(stem.last().toString())) "ç" else "c"}$low"
    for (ending in listOf("$linker$high", "$linker$low", locative, "${locative}n", genitive, "${glide}l$low", instrumental)) {
        if (!startsWithSpelling(tail, ending)) continue
        val rest = tail.substring(ending.length)
        if (matchesCopula(stem + ending, rest)) return true
        if (allowRelative && (ending == locative || ending == genitive) && rest.startsWith("ki") &&
            matchesNounNumber("$stem${ending}ki", rest.substring(2), false)) return true
    }
    return false
}

private fun matchesNounPossessive(stem: String, tail: String, allowRelative: Boolean): Boolean {
    if (matchesNounCase(stem, tail, false, allowRelative)) return true
    val high = harmony(stem).high
    val vowelFinal = endsInVowel(stem)
    val prefix = if (stem == "su") "y$high" else if (vowelFinal) "" else high
    val third = "${if (stem == "su") "y" else if (vowelFinal) "s" else ""}$high"
    return listOf("${prefix}m", "${prefix}n", "${prefix}m${high}z", "${prefix}n${high}z", third).any { ending ->
        startsWithSpelling(tail, ending) && matchesNounCase(stem + ending, tail.substring(ending.length), ending == third, allowRelative)
    }
}

internal fun matchesNounNumber(stem: String, tail: String, allowRelative: Boolean = true): Boolean {
    val plural = "l${harmony(stem).low}r"
    return matchesNounPossessive(stem, tail, allowRelative) ||
        (tail.startsWith(plural) && matchesNounPossessive(stem + plural, tail.substring(plural.length), allowRelative))
}

private enum class NounKind { Noun, Absence }

private fun nounMatch(word: String, root: String): NounKind? {
    if (word.length <= root.length || !startsWithSpelling(word, root)) return null
    val tail = word.substring(root.length)
    val high = harmony(root).high
    val withSuffix = "l$high"
    if (matchesNounNumber(root, tail) ||
        (startsWithSpelling(tail, withSuffix) && matchesNounNumber(root + withSuffix, tail.substring(withSuffix.length)))) return NounKind.Noun
    val without = "s${high}z"
    if (!startsWithSpelling(tail, without)) return null
    val deprivation = tail.substring(without.length)
    if (matchesNounNumber(root + without, deprivation)) return NounKind.Absence
    for (derivation in listOf("l${high}k", "l${high}ğ")) {
        if (startsWithSpelling(deprivation, derivation) &&
            matchesNounNumber(root + without + derivation, deprivation.substring(derivation.length))) return NounKind.Absence
    }
    return null
}

/** One stretched run of a sung word, like the "ooo" in "loooove". */
private class Run(val value: String, val index: Int)

private fun sungSpellings(word: String, atLineEnd: Boolean): List<String> {
    val stretched = repeatedLetters.findAll(word).map { Run(it.value, it.range.first) }
        .filter { isHeld(it.value, word.getOrNull(it.index + it.value.length), atLineEnd) }.toList()
    if (stretched.isEmpty()) return emptyList()
    // Keep a possible lexical double, as in “saaatler” → “saatler”.
    fun shorten(doubled: Run? = null): String {
        val result = StringBuilder()
        var offset = 0
        for (run in stretched) {
            result.append(word, offset, run.index).append(run.value.substring(0, if (run === doubled) 2 else 1))
            offset = run.index + run.value.length
        }
        return result.append(word.substring(offset)).toString()
    }
    return stretched.filter { it.value.length > 2 }.take(3).map { shorten(it) } + shorten()
}

private fun canStretch(spelling: String, canonical: String, atLineEnd: Boolean): Boolean {
    val sungRuns = runs.findAll(spelling).map { it.value }.toList()
    val letters = runs.findAll(canonical).map { it.value }.toList()
    return sungRuns.size == letters.size && sungRuns.indices.all { index ->
        val run = sungRuns[index]
        val expected = letters[index]
        run == expected || (run.startsWith(expected) && isHeld(run, sungRuns.getOrNull(index + 1)?.first(), atLineEnd))
    }
}

private class LineToken(val token: Token, val atLineEnd: Boolean, val sung: List<String>)

/** Finds the themed words of lyric lines, exactly as the site does. Build once: the tables take a moment. */
class LyricEmphasis(base: ThemeCatalog, custom: Customization = Customization()) {
    val catalog: ThemeCatalog = base.customized(custom)
    private val index = KeywordIndex(catalog)

    /** The user's own words by [ownWordKey], with their themes. */
    private val own: Map<String, String> = custom.keywords.filter { catalog.theme(it.theme) != null }.associate { ownWordKey(it.phrase) to it.theme }
    private val ownPhraseSize = own.keys.maxOfOrNull { key -> key.count { it == ' ' } + 1 } ?: 0

    /** Phrases switched off in a theme. Its word stems could still find them, so they are left out by name. */
    private val blocked: Set<Pair<String, String>> = custom.disabledWords.filter { it.kind == WordKind.Phrase }.mapTo(HashSet()) { it.theme to phraseKey(it.text) }

    private fun allowed(theme: String, phrase: String) = catalog.theme(theme) != null && (theme to phrase) !in blocked

    val colorOnlyThemes: Set<String> get() = index.colorOnlyThemes

    /** Whether the keyword spelled [word] is written with an apostrophe at its end. */
    internal fun endsWithApostrophe(word: String): Boolean = index.keywords[keywordSpelling(word)]?.trailingApostrophe == true

    private fun turkishMatch(words: List<String>): String? {
        val original = words[0]
        val next = words.getOrNull(1)
        val word = normalize(original)
        val nextWord = next?.let(::normalize)
        if (words.size == 2 && (word == "mesaj" || nounMatch(original, "mesaj") != null) && messageVerb.containsMatchIn(nextWord!!)) return "message"
        if (words.size == 2 && word == "beni" && callVerb.containsMatchIn(nextWord!!)) return "call"
        if (words.size > 1) {
            val prefix = words.dropLast(1).joinToString(" ") { keywordSpelling(it) }
            val last = words.last()
            for (phrase in index.nounPhrases[prefix].orEmpty()) {
                if (phrase.stems.any { nounMatch(last, it) == NounKind.Noun }) return phrase.theme
            }
            return null
        }
        index.verbKeywords[keywordSpelling(original)]?.let { return it }
        if (callVerb.containsMatchIn(word)) return "call"
        if (sleepVerb.containsMatchIn(word)) return "sleep"
        if (word.startsWith("saril") && actionEnding.containsMatchIn(word.substring(5))) return "embrace"
        if (original.startsWith("vur") && actionEnding.containsMatchIn(vurPrefix.replaceFirst(word, ""))) return "impact"
        if (original.startsWith("düş") && actionEnding.containsMatchIn(mekEnding.replaceFirst(word.substring(3), "mak"))) return "falling"
        if (original.isNotEmpty()) {
            for (stem in index.nounStems[keywordSpelling(original.substring(0, 1))].orEmpty()) {
                val match = nounMatch(original, stem.root) ?: continue
                return if (match == NounKind.Absence) "absence" else stem.theme
            }
        }
        // Verb-derived nominals still use the same ordered possessive and case endings.
        for (length in minOf(original.length - 1, index.maxVerbNominalLength) downTo 3) {
            val stem = original.substring(0, length)
            val theme = index.verbNominals[stem]
            if (theme != null && matchesNounNumber(stem, original.substring(length))) return theme
        }
        return null
    }

    /** The themed words of [text]; with [ownOnly] just the ones the user added. */
    fun matches(text: String, ownOnly: Boolean = false): Matches {
        val words = wordTokens(text)
        val tokens = words.mapIndexed { i, token ->
            val next = words.getOrNull(i + 1)
            val atLineEnd = next == null || lineBreak.containsMatchIn(text.substring(token.end, next.start))
            LineToken(token, atLineEnd, sungSpellings(token.spelling, atLineEnd))
        }
        val highlights = ArrayList<Highlight>()
        var i = 0
        while (i < tokens.size) {
            for (size in minOf(maxOf(index.maxPhraseSize, ownPhraseSize), tokens.size - i) downTo 1) {
                val last = i + size - 1
                val phraseTokens = tokens.subList(i, i + size)
                val joins = (1 until phraseTokens.size).map { part -> safeSlice(text, phraseTokens[part - 1].token.end, phraseTokens[part].token.start) }
                if (joins.any { !phraseJoin.containsMatchIn(it) && !commaJoin.containsMatchIn(it) }) continue
                val ownTheme = if (own.isEmpty() || joins.any { comma.containsMatchIn(it) }) null else own[phraseTokens.joinToString(" ") { normalize(it.token.spelling) }]
                if (ownTheme != null) {
                    highlights += Highlight(tokens[i].token.start, tokens[last].token.end, ownTheme, i, last, 0, own = true)
                    i = last
                    break
                }
                if (ownOnly) continue
                val literal = phraseTokens.map { keywordSpelling(it.token.spelling) }
                val expanded = phraseTokens.map { it.token.expanded }
                val phrase = literal.joinToString(" ")
                var keyword = index.keywords[phrase] ?: index.keywords[expanded.joinToString(" ") { keywordSpelling(it) }]
                var theme = keyword?.theme ?: turkishMatch(expanded)
                var stretch = 0
                if (theme == null && phraseTokens.any { it.sung.isNotEmpty() }) {
                    val signature = literal.joinToString(" ") { runSignature(it) }
                    val match = index.stretchableKeywords[signature]?.firstOrNull { candidate ->
                        candidate.words.withIndex().all { (part, word) -> canStretch(literal[part], word, phraseTokens[part].atLineEnd) }
                    }
                    if (match != null) {
                        keyword = match.keyword
                        theme = match.keyword.theme
                        stretch = literal.last().length - match.words.last().length
                    } else {
                        val shortened = phraseTokens.map { it.sung.lastOrNull() ?: it.token.spelling }
                        val spellings = mutableListOf(shortened)
                        phraseTokens.forEachIndexed { part, token ->
                            for (alternative in token.sung.dropLast(1)) {
                                spellings += shortened.mapIndexed { offset, word -> if (offset == part) alternative else word }
                            }
                        }
                        for (spelling in spellings) {
                            val full = spelling.map(::expandProgressive)
                            keyword = index.keywords[full.joinToString(" ") { keywordSpelling(it) }]
                            theme = keyword?.theme ?: turkishMatch(full)
                            if (theme == null) continue
                            stretch = literal.last().length - spelling.last().length
                            break
                        }
                    }
                }
                if (theme == null || !allowed(theme, phrase)) continue
                val start = tokens[i].token.start
                var end = tokens[last].token.end
                if (keyword?.allowComma != true && joins.any { comma.containsMatchIn(it) }) continue
                if ((keyword?.trailingApostrophe == true || (stretch > 0 && shortProgressive.containsMatchIn(tokens[last].sung.lastOrNull() ?: ""))) &&
                    closingApostrophe.containsMatchIn(text.substring(end))) end++
                if (keyword?.question == true) {
                    val punctuation = questionMark.find(text.substring(end)) ?: continue
                    end += punctuation.value.length
                }
                if (size == 1 && theme == "us" && text.substring(start, end) == "US") continue
                val next = tokens.getOrNull(i + 1)
                if (next != null && phraseJoin.containsMatchIn(safeSlice(text, end, next.token.start))) {
                    if (phrase == "her" && herNext.containsMatchIn(next.token.word)) break
                    if (phrase == "high" && highNext.containsMatchIn(next.token.word)) break
                    if (size == 1 && theme == "burial" && runSignature(phrase) == "grave" && graveAdjectiveNoun.containsMatchIn(next.token.word)) break
                }
                highlights += Highlight(start, end, theme, i, last, stretch)
                i = last
                break
            }
            i++
        }
        return Matches(highlights, tokens.size)
    }

    fun plain(text: String): List<Emphasis> = matches(text).highlights.map { Emphasis(it.start, it.end, it.theme) }

    fun style(theme: String): ThemeStyle? = catalog.theme(theme)?.style
}

/** `String.prototype.slice`: an empty string when [end] is before [start], where `substring` would swap them. */
internal fun safeSlice(text: String, start: Int, end: Int): String = if (end <= start) "" else text.substring(start, end)
