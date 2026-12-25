package com.lechixy.lyri.data.lyrics

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlList
import com.charleskorn.kaml.YamlMap
import com.charleskorn.kaml.YamlNode
import com.charleskorn.kaml.YamlNull
import com.charleskorn.kaml.YamlScalar
import com.charleskorn.kaml.YamlTaggedNode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Port of lechixynext `src/utils/lyrics.ts` (`parseLyrics` and helpers): turns an lrclib `/api/get`
 * payload into [Lyrics]. Pass [Long.MAX_VALUE] as the duration when the track length is unknown.
 */
object LyricsParser {
    private data class Timed(val text: String, val startMs: Long, val endMs: Long?, val rawWords: JsonElement? = null)

    private val offsetPattern = Regex("""^\s*\[offset:\s*([+-]?\d+)\s*]""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val prefixPattern = Regex("""^(?:\[\d+:\d{2}(?:[.:]\d{1,3})?])+""")
    private val stampPattern = Regex("""\[(\d+):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val integerPattern = Regex("""^[-+]?(0|[1-9][0-9]*)$""")
    private val floatPattern = Regex("""^-?(0|[1-9][0-9]*)(\.[0-9]*)?([eE][-+]?[0-9]+)?$""")

    fun parse(payload: JsonObject, durationMs: Long): Lyrics {
        if ((payload["instrumental"] as? JsonPrimitive)?.booleanOrNull == true) return Lyrics.Instrumental
        val lyricsfile = (payload["lyricsfile"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::loadYaml)

        (lyricsfile?.get("lines") as? JsonArray)?.let { array ->
            val entries = array.mapNotNull { value -> timedText(value)?.copy(rawWords = (value as? JsonObject)?.get("words")) }
            val lines = withEndTimes(entries, durationMs)
                .filter { (entry) -> entry.text.isNotBlank() }
                .map { (entry, endMs) ->
                    val line = LyricLine(entry.text, entry.startMs, endMs)
                    line.copy(words = parseWords(entry.rawWords, line))
                }
            if (lines.isNotEmpty()) return Lyrics.Timed(lines)
        }
        (payload["syncedLyrics"] as? JsonPrimitive)?.takeIf { it.isString }?.let {
            val lines = lrcLines(it.content, durationMs)
            if (lines.isNotEmpty()) return Lyrics.Timed(lines)
        }
        val plain = listOf(payload["plainLyrics"], lyricsfile?.get("plain"))
            .map { (it as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.content }
            .firstOrNull { !it.isNullOrBlank() }
        return if (plain != null) Lyrics.Plain(plain.trim()) else Lyrics.Missing
    }

    fun lrcLines(source: String, durationMs: Long): List<LyricLine> {
        // Values too large for a Long are dropped, like the site's Number.isSafeInteger check.
        val offset = offsetPattern.find(source)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val entries = source.lines().flatMap { raw ->
            val line = raw.trim()
            val prefix = prefixPattern.find(line)?.value ?: return@flatMap emptyList()
            val text = line.substring(prefix.length).trim()
            stampPattern.findAll(prefix).mapNotNull { match ->
                val (min, sec, fraction) = match.destructured
                val minutes = min.toLongOrNull()?.takeIf { it <= MAX_MINUTES } ?: return@mapNotNull null
                val ms = (minutes * 60 + sec.toLong()) * 1000 + fraction.padEnd(3, '0').toLong() - offset
                Timed(text, maxOf(0L, ms), null)
            }.toList()
        }
        return withEndTimes(entries, durationMs)
            .filter { (entry) -> entry.text.isNotEmpty() }
            .map { (entry, endMs) -> LyricLine(entry.text, entry.startMs, endMs) }
    }

    private fun parseWords(value: JsonElement?, line: LyricLine): List<LyricWord>? {
        val array = value as? JsonArray ?: return null
        if (array.isEmpty()) return null
        val words = array.map { timedText(it) ?: return null }
        if (words.joinToString("") { it.text } != line.text) return null
        val timed = withEndTimes(words, line.endMs).map { (word, endMs) -> LyricWord(word.text, word.startMs, endMs) }
        return timed.takeIf { all -> all.all { it.startMs >= line.startMs && it.endMs <= line.endMs } }
    }

    private fun timedText(value: JsonElement): Timed? {
        val item = value as? JsonObject ?: return null
        val text = (item["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val startMs = milliseconds(item["start_ms"]) ?: return null
        val rawEnd = item["end_ms"]
        val endMs = milliseconds(rawEnd)
        if (rawEnd != null && (endMs == null || endMs < startMs)) return null
        return Timed(text, startMs, endMs)
    }

    private fun milliseconds(value: JsonElement?): Long? {
        val primitive = value as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        primitive.longOrNull?.let { return it.takeIf { ms -> ms >= 0 } }
        val number = primitive.doubleOrNull ?: return null
        return number.toLong().takeIf { it >= 0 && it.toDouble() == number && number <= MAX_SAFE_INTEGER }
    }

    /** Sorts by start and fills missing end times from the next start, like `withEndTimes` in lyrics.ts. */
    private fun withEndTimes(entries: List<Timed>, endMs: Long): List<Pair<Timed, Long>> {
        val sorted = entries.sortedBy { it.startMs }
        return sorted.mapIndexed { index, entry ->
            entry to (entry.endMs ?: sorted.getOrNull(index + 1)?.startMs ?: maxOf(endMs, entry.startMs))
        }
    }

    private fun loadYaml(source: String): JsonObject? = try {
        toJson(Yaml.default.parseToYamlNode(source)) as? JsonObject
    } catch (_: Exception) {
        null // The legacy fields stay usable when the YAML is invalid.
    }

    private fun toJson(node: YamlNode): JsonElement = when (node) {
        is YamlMap -> JsonObject(node.entries.entries.associate { (key, value) ->
            // kaml drops quoting, so a quoted "true" or "22" lyric would read as a bool or number; text keys stay strings.
            key.content to if (key.content in TEXT_KEYS && value is YamlScalar) JsonPrimitive(value.content) else toJson(value)
        })
        is YamlList -> JsonArray(node.items.map(::toJson))
        is YamlNull -> JsonNull
        is YamlTaggedNode -> toJson(node.innerNode)
        is YamlScalar -> scalar(node.content)
    }

    /** Mirrors js-yaml's JSON_SCHEMA, which the site uses to read `lyricsfile`. */
    private fun scalar(content: String): JsonElement = when {
        content == "null" -> JsonNull
        content == "true" -> JsonPrimitive(true)
        content == "false" -> JsonPrimitive(false)
        integerPattern.matches(content) -> content.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(content.toDouble())
        floatPattern.matches(content) -> JsonPrimitive(content.toDouble())
        else -> JsonPrimitive(content)
    }

    /** Keeps minute arithmetic far from Long overflow. */
    private const val MAX_MINUTES = 1_000_000_000L
    private val TEXT_KEYS = setOf("text", "plain")
    private const val MAX_SAFE_INTEGER = 9_007_199_254_740_991.0
}
