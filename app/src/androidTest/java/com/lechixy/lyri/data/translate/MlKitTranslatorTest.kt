package com.lechixy.lyri.data.translate

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The first run downloads the languages, so it needs Wi-Fi. */
@RunWith(AndroidJUnit4::class)
class MlKitTranslatorTest {
    @Test fun tellsLanguagesAndTranslates() = runBlocking {
        val translator = MlKitTranslator(InstrumentationRegistry.getInstrumentation().targetContext)
        assertEquals("en", translator.languageOf("The night is long and the road is dark"))
        assertEquals("tr", translator.languageOf("Geceler uzun, yollar karanlık"))
        val lines = withTimeout(90_000) { translator.translate(listOf("The night is long", "I love you"), "en", "tr") }.orEmpty()
        assertEquals(2, lines.size)
        assertTrue(lines.toString(), "gece" in lines[0].lowercase() && "sev" in lines[1].lowercase())
        assertEquals(null, translator.translate(listOf("x"), "xx", "tr"))
    }
}
