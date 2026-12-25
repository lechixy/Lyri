package com.lechixy.lyri.screens.settings

import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val turkish = Locale.forLanguageTag("tr")

    private fun finds(query: String, title: String, description: String = "", category: String = "", locale: Locale = turkish) =
        matchesSettingsQuery(query, title, description, category, locale)

    @Test fun looksInTitleDescriptionAndCategory() {
        assertTrue(finds("tema", "Tema", "Koyu", "Görünüm"))
        assertTrue(finds("koyu", "Tema", "Koyu", "Görünüm"))
        assertTrue(finds("görünüm", "Tema", "Koyu", "Görünüm"))
        assertFalse(finds("dil", "Tema", "Koyu", "Görünüm"))
    }

    @Test fun everyWordHasToMatchInAnyOrder() {
        assertTrue(finds("koyu tema", "Tema", "Koyu"))
        assertFalse(finds("koyu dil", "Tema", "Koyu"))
    }

    @Test fun ignoresCaseAccentsAndTheTurkishI() {
        listOf(turkish, Locale.ENGLISH).forEach { locale ->
            assertTrue("$locale", finds("DİNAMİK", "Dinamik renk", locale = locale))
            assertTrue("$locale", finds("muzik", "Müzik uygulamaları", locale = locale))
            assertTrue("$locale", finds("iletısim", "İletişim", locale = locale))
        }
    }
}
