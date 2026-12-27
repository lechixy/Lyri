package com.lechixy.lyri.data.romanize

/** A word of a Japanese line: as written, how it is read in kana, and whether it belongs to the word before it. */
internal class JapaneseWord(val text: String, val reading: String, val attached: Boolean)

/** Japanese in Latin letters after Hepburn, as karaoke writes it: は as a particle is "wa", and long vowels keep their kana. */
internal object Romaji {
    private val vowels = "aiueo"

    /** Each row of the syllabary by its consonant; "-" stands for a sound that does not exist. */
    private val syllables: Map<String, String> = buildMap {
        fun row(kana: String, sounds: String) = kana.toList().zip(sounds.split(' ')).forEach { (letter, sound) -> put(letter.toString(), sound) }
        row("あいうえお", "a i u e o"); row("ぁぃぅぇぉ", "a i u e o")
        row("かきくけこ", "ka ki ku ke ko"); row("がぎぐげご", "ga gi gu ge go")
        row("さしすせそ", "sa shi su se so"); row("ざじずぜぞ", "za ji zu ze zo")
        row("たちつてと", "ta chi tsu te to"); row("だぢづでど", "da ji zu de do")
        row("なにぬねの", "na ni nu ne no"); row("はひふへほ", "ha hi fu he ho")
        row("ばびぶべぼ", "ba bi bu be bo"); row("ぱぴぷぺぽ", "pa pi pu pe po")
        row("まみむめも", "ma mi mu me mo"); row("やゆよゃゅょ", "ya yu yo ya yu yo")
        row("らりるれろ", "ra ri ru re ro"); row("わゐゑをゎ", "wa i e o wa"); row("ゔゕゖ", "vu ka ke")
        // A small ya, yu or yo melts into the sound before it.
        for ((kana, sound) in listOf("き" to "ky", "ぎ" to "gy", "し" to "sh", "じ" to "j", "ち" to "ch", "ぢ" to "j", "に" to "ny", "ひ" to "hy", "び" to "by", "ぴ" to "py", "み" to "my", "り" to "ry")) {
            put(kana + "ゃ", sound + "a"); put(kana + "ゅ", sound + "u"); put(kana + "ょ", sound + "o")
        }
        // Sounds of words from other languages.
        for ((kana, sound) in listOf("ふ" to "f", "ゔ" to "v", "つ" to "ts", "う" to "w")) {
            put(kana + "ぁ", sound + "a"); put(kana + "ぃ", sound + "i"); put(kana + "ぇ", sound + "e"); put(kana + "ぉ", sound + "o")
        }
        remove("うぁ")
        put("しぇ", "she"); put("じぇ", "je"); put("ちぇ", "che"); put("てぃ", "ti"); put("でぃ", "di"); put("とぅ", "tu"); put("どぅ", "du"); put("ふゅ", "fyu"); put("でゅ", "dyu")
    }

    private val marks = mapOf('、' to ",", '。' to ".", '，' to ",", '．' to ".", '！' to "!", '？' to "?", '：' to ":", '；' to ";", '（' to "(", '）' to ")",
        '「' to "\"", '」' to "\"", '『' to "\"", '』' to "\"", '・' to " ", '～' to "~", '〜' to "~", '…' to "...", '\u3000' to " ")
    private const val OPENING = "「『（([［"

    private fun hiragana(letter: Char) = if (letter in 'ァ'..'ヶ') letter - 0x60 else letter

    /** The sound at [index] and how many letters it takes; null for anything that is no syllable. */
    private fun sound(kana: String, index: Int): Pair<String, Int>? {
        if (index >= kana.length) return null
        if (index + 1 < kana.length) syllables[kana.substring(index, index + 2)]?.let { return it to 2 }
        return syllables[kana.substring(index, index + 1)]?.let { it to 1 }
    }

    fun ofKana(text: String): String {
        val kana = String(CharArray(text.length) { hiragana(text[it]) })
        val out = StringBuilder()
        var index = 0
        while (index < kana.length) {
            val next = sound(kana, index + 1)?.first
            when (kana[index]) {
                // A small tsu doubles the consonant after it.
                'っ' -> if (next != null && next[0] !in vowels) out.append(if (next.startsWith("ch")) 't' else next[0])
                'ん' -> out.append(if (next != null && (next[0] in vowels || next[0] == 'y')) "n'" else "n")
                'ー' -> out.lastOrNull()?.takeIf { it in vowels }?.let(out::append)
                else -> {
                    val (sound, length) = sound(kana, index) ?: ((marks[text[index]] ?: text[index].toString()) to 1)
                    out.append(sound)
                    index += length - 1
                }
            }
            index++
        }
        return out.toString()
    }

    fun of(words: List<JapaneseWord>): String = read(words).first

    /** The romanization with a mark after each word. */
    fun read(words: List<JapaneseWord>): Pair<String, List<ReadMark>> {
        val out = StringBuilder()
        val marks = ArrayList<ReadMark>()
        var kana = StringBuilder()
        var written = 0
        // How much of the kana was there after each word, and how much of the line.
        val ends = ArrayList<Pair<Int, Int>>()
        // Kana of one word are read together, as a small tsu at its end belongs to what follows.
        fun flush() {
            val before = letterCount(out)
            for ((end, letters) in ends) marks += ReadMark(before + letterCount(ofKana(kana.substring(0, end))), letters)
            ends.clear()
            out.append(ofKana(kana.toString()))
            kana = StringBuilder()
        }
        var opened = false
        for (word in words) {
            val isMark = word.text.none(Char::isLetterOrDigit)
            if (!word.attached && !isMark || word.text.first() in OPENING) {
                flush()
                if (!opened) out.append(' ')
            }
            kana.append(word.reading)
            written += letterCount(word.text)
            ends += kana.length to written
            opened = word.text.last() in OPENING
        }
        flush()
        return out.toString() to marks
    }
}
