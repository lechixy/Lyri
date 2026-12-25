package com.lechixy.lyri.data.effects

import com.lechixy.lyri.data.emphasis.resource
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LyricEffectsTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val file by lazy { File(folder.root, "effects.json") }

    private fun asset(name: String) = File("src/main/assets/$name").readText()
    private fun load() = LyricEffects.load(file, ::asset)
    private fun updater() = EffectsUpdater(OkHttpClient(), file, server.url("/lyrics/effects.json"))

    /** The site's file, made of what the app carries. */
    private fun site(updated: String = "2999-01-01T00:00:00.000Z", version: Int = 1, change: (JsonObject) -> Map<String, JsonElement> = { it }): String {
        val own = Json.parseToJsonElement(asset("lyric-motions.json")).jsonObject
        return JsonObject(change(JsonObject(own + mapOf(
            "version" to JsonPrimitive(version), "updated" to JsonPrimitive(updated), "themes" to Json.parseToJsonElement(resource("lyric-themes.json")),
        )))).toString()
    }

    @Before fun start() = server.start()
    @After fun stop() = server.close()

    @Test fun ownEffectsWithoutADownload() {
        val effects = load()
        assertEquals(432, effects.catalog.themes.size)
        assertTrue("explode" in effects.sheet.letterNames)
    }

    @Test fun aNewerDownloadIsUsedAndAnOlderOneIsNot() {
        file.writeText(site())
        assertEquals("2999-01-01T00:00:00.000Z", load().updated)
        file.writeText(site("2001-01-01T00:00:00.000Z"))
        assertTrue(load().updated > "2001-01-01")
        assertTrue(load().updated < "2999")
    }

    @Test fun aBrokenDownloadIsIgnored() {
        for (text in listOf("", "{", "{}", site(version = 2), site { it - "themes" })) {
            file.writeText(text)
            assertTrue(load().updated < "2999")
        }
    }

    /** A drawing made of something this version does not know costs only that drawing. */
    @Test fun unknownMotionsAreLeftOut() {
        val text = site { all ->
            val odd = Json.parseToJsonElement("""{"box":{"x":"somewhere"}}""")
            all + mapOf("motions" to JsonObject(all.getValue("motions").jsonObject + ("hologram" to odd)), "letters" to JsonObject(mapOf("warp" to odd)))
        }
        val effects = LyricEffects.check(text)
        assertFalse(effects.sheet.has("hologram"))
        assertTrue(effects.sheet.has("heart"))
        assertNull(effects.sheet.letters("warp"))
    }

    @Test fun downloadsOnceAndAsksForChangesAfterwards() = runTest {
        server.enqueue(MockResponse.Builder().body(site()).setHeader("ETag", "\"one\"").build())
        server.enqueue(MockResponse.Builder().code(304).build())
        assertTrue(updater().refresh())
        assertEquals("2999-01-01T00:00:00.000Z", load().updated)
        assertNull(server.takeRequest().headers["If-None-Match"])
        assertFalse(updater().refresh())
        assertEquals("\"one\"", server.takeRequest().headers["If-None-Match"])
        assertEquals("2999-01-01T00:00:00.000Z", load().updated)
    }

    @Test fun aBadAnswerKeepsTheLastGoodFile() = runTest {
        file.writeText(site())
        val answers = listOf(
            MockResponse.Builder().code(404).build(), MockResponse.Builder().body("<html>Sign in</html>").build(),
            MockResponse.Builder().body(site(version = 2)).build(), MockResponse.Builder().body(" ".repeat(EffectsUpdater.MAX_BYTES.toInt() + 1)).build(),
        )
        for (answer in answers) {
            server.enqueue(answer)
            assertFalse(updater().refresh())
        }
        assertEquals("2999-01-01T00:00:00.000Z", load().updated)
        server.close()
        assertFalse("offline", updater().refresh())
    }
}
