package com.lechixy.lyri.data.emphasis

/*
 * Port of the keyword tables in lechixynext `src/utils/lyricEmphasis.ts`: phrases, Turkish noun stems, noun
 * phrases and verb forms. Insertion order follows the site, because a later theme overwrites an earlier one's phrase.
 */

/** Vowels a suffix takes after [stem]: low (a/e) and high (ı/i/u/ü). */
data class Harmony(val low: String, val high: String)

private val frontHarmony = setOf("alkol", "haps", "hayal", "hayâl", "helal", "helâl", "ihtimal", "kabr", "kalp", "kalb", "kristal", "saat", "vakt", "yar", "yâr")
private val lastVowel = Regex("[aeıioöuüâîû](?=[^aeıioöuüâîû]*$)")
private val frontVowel = Regex("[eiöüî]")
private val roundVowel = Regex("[oöuüû]")
private val anyVowel = Regex("[aeıioöuüâîû]")
internal val voicelessEnd = Regex("[fstkçşhp]$")
private val narrowAorist = setOf("al", "bil", "bul", "dur", "gel", "gör", "kal", "ol", "öl", "san", "var", "ver", "vur")
private val ambiguousVerbForms = setOf("kaç", "yan", "yanin")
private val lowVowelEnd = Regex("[ae]$")

fun harmony(stem: String): Harmony {
    val last = lastVowel.find(stem)?.value ?: "a"
    val front = frontVowel.containsMatchIn(last) || stem in frontHarmony
    val round = roundVowel.containsMatchIn(last)
    return Harmony(if (front) "e" else "a", if (front) (if (round) "ü" else "i") else (if (round) "u" else "ı"))
}

internal fun endsInVowel(stem: String) = stem.isNotEmpty() && vowel.containsMatchIn(stem.last().toString())

/** Conjugated forms and verbal nouns of a Turkish verb root, in the site's order. */
class VerbForms(val forms: LinkedHashSet<String>, val nominals: LinkedHashSet<String>)

fun verbForms(root: String): VerbForms {
    val forms = LinkedHashSet<String>()
    val nominals = LinkedHashSet<String>()
    fun add(stem: String, endings: List<String>) {
        for (ending in endings) forms += keywordSpelling(stem + ending)
    }
    fun agreement(stem: String, past: Boolean): List<String> {
        val (low, high) = harmony(stem)
        val glide = if (endsInVowel(stem)) "y" else ""
        return if (past) listOf("", "m", "n", "k", "n${high}z", "l${low}r")
        else listOf("", "$glide${high}m", "s${high}n", "$glide${high}z", "s${high}n${high}z", "l${low}r")
    }
    fun addFinite(stem: String) {
        val (low, high) = harmony(stem)
        val glide = if (endsInVowel(stem)) "y" else ""
        add(stem, agreement(stem, false))
        add(stem, listOf("${glide}ken"))
        for ((ending, past) in listOf("d$high" to true, "s$low" to true, "m${high}ş" to false)) {
            val compound = stem + glide + ending
            add(compound, agreement(compound, past))
        }
    }
    val rootGlide = if (endsInVowel(root)) "y" else ""
    val rootHarmony = harmony(root)
    for (stem in listOf(root, "${root}m${rootHarmony.low}", "$root$rootGlide${rootHarmony.low}m${rootHarmony.low}")) {
        val (low, high) = harmony(stem)
        val vowelFinal = endsInVowel(stem)
        val glide = if (vowelFinal) "y" else ""
        val dental = if (voicelessEnd.containsMatchIn(stem)) "t" else "d"
        val vowelStem = if (stem == "kaybet") "kaybed" else stem
        val progressiveStem = when {
            lowVowelEnd.containsMatchIn(stem) -> stem.dropLast(1) + harmony(stem.dropLast(1)).high
            vowelFinal -> stem
            else -> vowelStem + high
        }
        val future = "$vowelStem$glide${low}c$low"
        val futurePersonVowel = harmony(future).high
        val past = "$stem$dental$high"
        val reported = "${stem}m${high}ş"
        val reportedPast = "${reported}t$high"
        for (nominal in listOf("m$low", "m${low}k")) nominals += stem + nominal
        nominals += "$vowelStem$glide${high}ş"
        nominals += "$vowelStem$glide${low}n"
        for (ending in listOf("k", "ğ")) {
            nominals += past + ending
            nominals += future + ending
        }

        add(stem, listOf("", "m${low}k", "s${high}n", "s${high}nl${low}r"))
        add(vowelStem, listOf("$glide${high}n", "$glide${high}n${high}z", "$glide${low}n", "$glide${high}p", "$glide${low}r${low}k", "$glide${high}nc$low"))
        add(past, agreement(past, true))
        add(reported, agreement(reported, false))
        add(reportedPast, agreement(reportedPast, true))
        add("${stem}s$low", agreement("${stem}s$low", true))
        add("$vowelStem$glide$low", listOf("y${futurePersonVowel}m", "l${futurePersonVowel}m"))
        addFinite("${progressiveStem}yor")
        addFinite("${stem}m${low}l${if (low == "e") "i" else "ı"}")
        add("${future}k", listOf("", "s${futurePersonVowel}n", "s${futurePersonVowel}n${futurePersonVowel}z", "l${low}r", "ken", "m${futurePersonVowel}ş"))
        add("${future}ğ", listOf("${futurePersonVowel}m", "${futurePersonVowel}z"))
        val futurePast = "${future}kt$futurePersonVowel"
        add(futurePast, agreement(futurePast, true))
        if (stem == root) {
            val wideAorist = root !in narrowAorist && anyVowel.findAll(root).count() == 1
            addFinite("$vowelStem${if (vowelFinal) "" else if (wideAorist) low else high}r")
        } else {
            val afterLow = if (low == "e") "i" else "ı"
            add(stem, listOf("m", "y${afterLow}z", "z", "zs${afterLow}n", "zs${afterLow}n${afterLow}z", "zl${low}r", "zken", "dan", "den"))
        }
    }
    return VerbForms(forms, nominals)
}

/** A phrase keyword: its theme and the punctuation it tolerates. */
data class Keyword(val theme: String, val question: Boolean, val allowComma: Boolean, val trailingApostrophe: Boolean)

data class StretchableKeyword(val words: List<String>, val keyword: Keyword)
data class NounStem(val root: String, val theme: String)
data class NounPhrase(val theme: String, val stems: List<String>)

private val whitespace = Regex("\\s+")
private val trailingApostropheMark = Regex("['’ʼ]$")

/** Every lookup table the matcher reads, built once from a [ThemeCatalog]. */
class KeywordIndex(catalog: ThemeCatalog) {
    val keywords = LinkedHashMap<String, Keyword>()
    val stretchableKeywords = LinkedHashMap<String, MutableList<StretchableKeyword>>()
    val nounStems = LinkedHashMap<String, MutableList<NounStem>>()
    val nounPhrases = LinkedHashMap<String, MutableList<NounPhrase>>()
    val verbKeywords = LinkedHashMap<String, String>()
    val verbNominals = LinkedHashMap<String, String>()
    val colorOnlyThemes: Set<String> = catalog.themes.filter { !it.particles }.map { it.id }.toSet()
    var maxPhraseSize = 1
        private set
    var maxVerbNominalLength = 0
        private set

    private fun addKeyword(phrase: String, theme: String) {
        val words = wordTokens(phrase).map { keywordSpelling(it.spelling) }
        if (words.isEmpty()) return
        keywords[words.joinToString(" ")] = Keyword(theme, phrase.endsWith("?"), comma.containsMatchIn(phrase), trailingApostropheMark.containsMatchIn(phrase))
        maxPhraseSize = maxOf(maxPhraseSize, words.size)
    }

    private fun addNounPhrase(theme: String, prefix: String, stems: String) {
        val words = wordTokens(prefix).map { keywordSpelling(it.spelling) }
        nounPhrases.getOrPut(words.joinToString(" ")) { ArrayList() } += NounPhrase(theme, stems.split(whitespace).filter { it.isNotEmpty() })
        maxPhraseSize = maxOf(maxPhraseSize, words.size + 1)
    }

    init {
        val classic = catalog.themes.filter { it.aliases != null }
        val added = catalog.themes.filter { it.aliases == null }
        for (theme in classic) for (phrase in theme.aliases!!.split("|")) addKeyword(phrase, theme.id)
        for (theme in added) {
            for (pair in theme.pairs) for (phrase in pair) addKeyword(phrase, theme.id)
            for (phrase in theme.variants) addKeyword(phrase, theme.id)
        }
        for ((key, keyword) in keywords) {
            val words = key.split(" ")
            val signature = words.joinToString(" ") { runSignature(it) }
            stretchableKeywords.getOrPut(signature) { ArrayList() } += StretchableKeyword(words, keyword)
        }

        val turkishNouns = catalog.turkishNouns + added.mapNotNull { theme -> theme.nouns?.let { ThemeWords(theme.id, it) } }
        for ((theme, roots) in turkishNouns) {
            for (root in roots.split(whitespace)) {
                if (root.isEmpty()) continue
                nounStems.getOrPut(keywordSpelling(root.substring(0, 1))) { ArrayList() } += NounStem(root, theme)
            }
        }
        // Stable sort, longest root first, like Array.prototype.sort in the site's engine.
        for (entries in nounStems.values) entries.sortByDescending { it.root.length }

        for (row in catalog.legacyNounPhrases) addNounPhrase(row.theme, row.prefix, row.stems)
        for (theme in added) for (phrase in theme.nounPhrases) addNounPhrase(theme.id, phrase[0], phrase[1])

        val turkishVerbs = catalog.turkishVerbs + added.mapNotNull { theme -> theme.verbs?.let { ThemeWords(theme.id, it) } }
        for ((theme, roots) in turkishVerbs) {
            for (root in roots.split(whitespace)) {
                if (root.isEmpty()) continue
                val forms = verbForms(root)
                for (form in forms.forms) if (form !in ambiguousVerbForms) verbKeywords[form] = theme
                for (nominal in forms.nominals) {
                    verbNominals[nominal] = theme
                    maxVerbNominalLength = maxOf(maxVerbNominalLength, nominal.length)
                }
            }
        }
    }
}
