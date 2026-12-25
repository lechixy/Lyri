package com.lechixy.lyri.data.lyrics

import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/** The words of a TTML file, and who wrote them. */
class TtmlSheet(val lines: List<LyricLine>, val plain: String, val writers: List<String>)

/**
 * Reads lyrics in TTML, the format of Apple Music, Unison and lrc.red. It says who sings a line, which plain LRC does not:
 * a `ttm:agent` on each line, and `x-bg` around backing vocals, which come out in brackets as other lyrics write them.
 */
object TtmlParser {
    private const val METADATA = "http://www.w3.org/ns/ttml#metadata"
    private const val XML = "http://www.w3.org/XML/1998/namespace"
    private val spaces = Regex("\\s+")

    /** Null when [source] is no TTML. [durationMs] ends a last line that has no end of its own. */
    fun parse(source: String, durationMs: Long): TtmlSheet? {
        // Lyrics need no document type, and one could make a small file grow without end.
        if (source.contains("<!DOCTYPE", ignoreCase = true)) return null
        val root = try {
            DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(InputSource(StringReader(source))).documentElement
        } catch (_: Exception) {
            return null
        }
        if (root.name != "tt") return null
        val elements = root.descendants()
        val people = elements.filter { it.name == "agent" && it.getAttribute("type") == "person" }.map { it.getAttributeNS(XML, "id") }.toSet()
        val paragraphs = elements.filter { it.name == "p" }
        // A line of a group belongs to everybody, so only another person than the first one is the second singer.
        val first = paragraphs.map { it.getAttributeNS(METADATA, "agent") }.firstOrNull { it in people }
        val found = paragraphs.mapNotNull { paragraph -> line(paragraph, second = paragraph.getAttributeNS(METADATA, "agent").let { it in people && it != first }) }
        val timed = found.filter { it.startMs != null }.sortedBy { it.startMs }
        val lines = timed.mapIndexed { index, line ->
            val start = line.startMs!!
            val end = maxOf(start, line.endMs ?: timed.getOrNull(index + 1)?.startMs ?: durationMs)
            LyricLine(line.text, start, end, line.words, line.second)
        }
        val writers = elements.filter { it.name == "songwriter" }.map { it.textContent.trim() }.filter { it.isNotEmpty() }.distinct()
        return TtmlSheet(lines, found.joinToString("\n") { it.text }, writers)
    }

    private class Found(val text: String, val startMs: Long?, val endMs: Long?, val words: List<LyricWord>?, val second: Boolean)

    /** One timed span; [text] keeps the space after it. */
    private class Span(var text: String, val startMs: Long, val endMs: Long)

    private fun line(paragraph: Element, second: Boolean): Found? {
        val lead = ArrayList<Span>()
        val backing = ArrayList<Span>()
        collect(paragraph, lead, backing)
        val sung = joined(lead).trimmed()
        val echoed = joined(backing).trimmed().bracketed()
        // Backing vocals follow the lead's words with a space between.
        val spaced = if (sung.isEmpty() || echoed.isEmpty()) sung + echoed else sung.dropLast(1) + sung.last().let { it.copy(text = it.text + " ") } + echoed
        val text = if (spaced.isEmpty()) untimedText(paragraph) else spaced.joinToString("") { it.text }
        if (text.isBlank()) return null
        val start = listOfNotNull(paragraph.time("begin"), spaced.minOfOrNull { it.startMs }).minOrNull()
        val end = listOfNotNull(paragraph.time("end"), spaced.maxOfOrNull { it.endMs }).maxOrNull()
        return Found(text, start, end, spaced.ifEmpty { null }, second)
    }

    private fun collect(parent: Element, words: ArrayList<Span>, backing: ArrayList<Span>) {
        for (node in parent.nodes()) {
            if (node.nodeType == Node.TEXT_NODE) {
                words.lastOrNull()?.let { it.text += node.nodeValue }
                continue
            }
            val element = node as? Element ?: continue
            when (element.getAttributeNS(METADATA, "role")) {
                "x-bg" -> collect(element, backing, backing)
                // The sheet's own translations and transliterations.
                "x-translation", "x-roman" -> Unit
                else -> {
                    val start = element.time("begin")
                    if (start == null || element.nodes().any { it is Element }) collect(element, words, backing)
                    else if (element.textContent.isBlank()) words.lastOrNull()?.let { it.text += element.textContent }
                    else words += Span(element.textContent, start, maxOf(start, element.time("end") ?: start))
                }
            }
        }
    }

    /** The syllables of a word as one word, as a word's effects need all of its letters. Scripts without spaces keep their spans. */
    private fun joined(spans: List<Span>): List<LyricWord> {
        val words = ArrayList<LyricWord>()
        for (span in spans) {
            val text = span.text.replace(spaces, " ")
            val before = words.lastOrNull()
            if (before != null && before.text.last() != ' ' && text.first() != ' ' && !spaceless(before.text.last()) && !spaceless(text.first())) {
                words[words.lastIndex] = LyricWord(before.text + text, before.startMs, maxOf(before.endMs, span.endMs))
            } else words += LyricWord(text, span.startMs, span.endMs)
        }
        return words
    }

    private fun spaceless(letter: Char): Boolean = letter == 'ー' || when (Character.UnicodeScript.of(letter.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.THAI,
        Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR -> true
        else -> letter in '\u3000'..'\u303F' || letter in '\uFF00'..'\uFFEF'
    }

    private fun List<LyricWord>.trimmed() = mapIndexed { index, word ->
        var text = word.text
        if (index == 0) text = text.trimStart()
        if (index == lastIndex) text = text.trimEnd()
        word.copy(text = text)
    }

    private fun List<LyricWord>.bracketed() = if (isEmpty() || any { '(' in it.text || '[' in it.text }) this else mapIndexed { index, word ->
        word.copy(text = (if (index == 0) "(" else "") + word.text + if (index == lastIndex) ")" else "")
    }

    private fun untimedText(element: Element): String {
        fun read(parent: Element): String = parent.nodes().joinToString("") { node ->
            when {
                node.nodeType == Node.TEXT_NODE -> node.nodeValue
                node !is Element -> ""
                node.name == "br" -> " "
                else -> when (node.getAttributeNS(METADATA, "role")) {
                    "x-translation", "x-roman" -> ""
                    "x-bg" -> read(node).trim().let { if (it.isEmpty() || it.startsWith("(")) " $it" else " ($it)" }
                    else -> read(node)
                }
            }
        }
        return read(element).replace(spaces, " ").trim()
    }

    /** `1:02.345`, `62.345` or `62.345s`, in milliseconds. */
    private fun Element.time(name: String): Long? {
        val parts = getAttribute(name).trim().removeSuffix("s").split(':')
        var seconds = 0.0
        for (part in parts) seconds = seconds * 60 + (part.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return null)
        return Math.round(seconds * 1000).takeIf { it < MAX_MS }
    }

    private const val MAX_MS = 24L * 60 * 60 * 1000
    private val Element.name: String get() = localName ?: tagName
    private fun Node.nodes(): List<Node> = childNodes.let { list -> List(list.length) { list.item(it) } }
    private fun Element.descendants(): List<Element> = getElementsByTagName("*").let { list -> List(list.length) { list.item(it) as Element } }
}
