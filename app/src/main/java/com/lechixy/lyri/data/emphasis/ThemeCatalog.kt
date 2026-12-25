package com.lechixy.lyri.data.emphasis

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

/** Look of a theme, as in lechixynext `LyricThemeStyle`. */
@Serializable
data class ThemeStyle(
    val colors: List<String>,
    val symbols: List<String>,
    val direction: Int,
    val middle: String? = null,
    val motion: String? = null,
    /** What the word's letters do while it bursts; none when they stay together. */
    val letters: String? = null,
)

/**
 * One lyric theme from `lyric-themes.json`. Classic themes carry [aliases] ("a|b|c"); added themes carry [pairs] and
 * [variants]. [nouns] and [verbs] are space-separated Turkish roots; [nounPhrases] are (prefix, stems) pairs.
 */
@Serializable
data class LyricTheme(
    val id: String,
    val group: String,
    val style: ThemeStyle,
    val particles: Boolean = true,
    val aliases: String? = null,
    val pairs: List<List<String>> = emptyList(),
    val variants: List<String> = emptyList(),
    val nouns: String? = null,
    val verbs: String? = null,
    val nounPhrases: List<List<String>> = emptyList(),
)

/** A built-in (theme, words) row such as `["love", "sev"]`. */
@Serializable(with = ThemeWordsSerializer::class)
data class ThemeWords(val theme: String, val words: String)

/** A built-in (theme, prefix, stems) noun phrase row such as `["breakup", "kırık", "kalp kalb"]`. */
@Serializable(with = NounPhraseSerializer::class)
data class NounPhraseRow(val theme: String, val prefix: String, val stems: String)

/** The exported theme data; list order is the site's insertion order, which decides matching priority. */
@Serializable
data class ThemeCatalog(
    val themes: List<LyricTheme>,
    val turkishNouns: List<ThemeWords>,
    val legacyNounPhrases: List<NounPhraseRow>,
    val turkishVerbs: List<ThemeWords>,
) {
    @kotlinx.serialization.Transient private val byId = themes.associateBy { it.id }

    fun theme(id: String): LyricTheme? = byId[id]

    companion object {
        val EMPTY = ThemeCatalog(emptyList(), emptyList(), emptyList(), emptyList())
        private val json = Json { ignoreUnknownKeys = true }

        /** Parses `lyric-themes.json`; null when it is missing or broken, so lyrics still show without highlights. */
        fun parseOrNull(text: String): ThemeCatalog? = try {
            json.decodeFromString(serializer(), text)
        } catch (_: Exception) {
            // Any malformed data (bad JSON, short rows) leaves the lyrics without highlights rather than crashing.
            null
        }
    }
}

private val stringList = ListSerializer(String.serializer())

internal object ThemeWordsSerializer : KSerializer<ThemeWords> {
    override val descriptor: SerialDescriptor = stringList.descriptor
    override fun deserialize(decoder: Decoder): ThemeWords =
        decoder.decodeSerializableValue(stringList).let { ThemeWords(it[0], it[1]) }
    override fun serialize(encoder: Encoder, value: ThemeWords) =
        encoder.encodeSerializableValue(stringList, listOf(value.theme, value.words))
}

internal object NounPhraseSerializer : KSerializer<NounPhraseRow> {
    override val descriptor: SerialDescriptor = stringList.descriptor
    override fun deserialize(decoder: Decoder): NounPhraseRow =
        decoder.decodeSerializableValue(stringList).let { NounPhraseRow(it[0], it[1], it[2]) }
    override fun serialize(encoder: Encoder, value: NounPhraseRow) =
        encoder.encodeSerializableValue(stringList, listOf(value.theme, value.prefix, value.stems))
}
