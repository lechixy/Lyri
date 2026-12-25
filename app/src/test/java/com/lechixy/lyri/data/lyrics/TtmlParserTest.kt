package com.lechixy.lyri.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun ttml(body: String, agents: String = """<ttm:agent type="person" xml:id="v1"/><ttm:agent type="person" xml:id="v2"/><ttm:agent type="group" xml:id="v1000"/>""") =
    """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><head><metadata>$agents
       <x xmlns="urn:x"><songwriters><songwriter>Ann</songwriter><songwriter>Bo</songwriter></songwriters></x></metadata></head><body><div>$body</div></body></tt>"""

class TtmlParserTest {
    private fun lines(body: String) = TtmlParser.parse(ttml(body), 60_000)!!.lines

    @Test fun wordsKeepTheirTimesAndSpaces() {
        val line = lines("""<p begin="1.0" end="3.5" ttm:agent="v1"><span begin="1.0" end="1.4">Hey</span> <span begin="1:02.5" end="1:03">you</span></p>""").single()
        assertEquals("Hey you", line.text)
        assertEquals(listOf(LyricWord("Hey ", 1_000, 1_400), LyricWord("you", 62_500, 63_000)), line.words)
        assertEquals(line.text, line.words!!.joinToString("") { it.text })
        assertEquals(63_000, line.endMs)
    }

    @Test fun anotherPersonIsTheSecondSinger() {
        val sung = lines(listOf("v1000", "v2", "v1", "v1000", "v2").mapIndexed { i, who -> """<p begin="$i" end="${i + 1}" ttm:agent="$who">$who</p>""" }.joinToString(""))
        // v2 sings first here, so v1 is the other one; the group belongs to both.
        assertEquals(listOf(false, false, true, false, false), sung.map { it.second })
    }

    @Test fun linesWithoutSingersAreTheLeads() =
        assertFalse(lines("""<p begin="1" end="2">a</p>""").single().second)

    @Test fun syllablesBecomeOneWordButKanjiDoNot() {
        fun spans(vararg texts: String) = texts.mapIndexed { i, text -> """<span begin="$i" end="${i + 1}">$text</span>""" }.joinToString("")
        assertEquals(listOf(LyricWord("goosebumps", 0, 2_000)), lines("<p begin=\"0\" end=\"2\">${spans("goose", "bumps")}</p>").single().words)
        assertEquals(listOf("夜", "に", "咲く"), lines("<p begin=\"0\" end=\"3\">${spans("夜", "に", "咲く")}</p>").single().words!!.map { it.text })
    }

    @Test fun backingVocalsComeInBracketsAsTheirOwnLayer() {
        val line = lines("""<p begin="1" end="4"><span begin="1" end="2">Run</span><span ttm:role="x-bg"><span begin="2" end="3">oh</span> <span begin="3" end="4">yeah</span></span></p>""").single()
        assertEquals("Run (oh yeah)", line.text)
        val layers = splitBackingVocals(line)
        assertEquals("Run", layers.lead!!.text)
        assertEquals("oh yeah", layers.backing!!.text)
        assertEquals(2_000, layers.backing!!.startMs)
    }

    @Test fun translationsAreLeftOut() =
        assertEquals("Hola", lines("""<p begin="1" end="2"><span begin="1" end="2">Hola</span><span ttm:role="x-translation">Hello</span></p>""").single().text)

    @Test fun prettyPrintedFilesHaveNoExtraSpaces() =
        assertEquals("a b", lines("<p begin=\"1\" end=\"2\">\n   <span begin=\"1\" end=\"1.5\">a</span>\n   <span begin=\"1.5\" end=\"2\">b</span>\n  </p>").single().text)

    @Test fun textWithoutTimesIsPlain() {
        val sheet = TtmlParser.parse(ttml("<p>one</p><p>two</p>"), 60_000)!!
        assertTrue(sheet.lines.isEmpty())
        assertEquals("one\ntwo", sheet.plain)
        assertEquals(listOf("Ann", "Bo"), sheet.writers)
    }

    @Test fun somethingElseIsNoSheet() {
        assertNull(TtmlParser.parse("not xml", 0))
        assertNull(TtmlParser.parse("<html/>", 0))
        assertNull(TtmlParser.parse("<!DOCTYPE tt [<!ENTITY a \"b\">]>" + ttml("<p>&a;</p>"), 0))
    }
}
