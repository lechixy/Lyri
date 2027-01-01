package com.lechixy.lyri.data.diagnostics

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import com.lechixy.lyri.data.settings.SettingsKeys
import io.sentry.Breadcrumb
import io.sentry.SentryEvent
import io.sentry.protocol.Device
import io.sentry.protocol.Message
import io.sentry.protocol.Request
import io.sentry.protocol.SentryException
import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class CrashReportsTest {
    private fun error(type: String, value: String) = SentryException().also { it.type = type; it.value = value }

    @Test fun reportsAreOnUntilTurnedOff() {
        assertTrue(reportsEnabled(emptyPreferences()))
        assertFalse(reportsEnabled(preferencesOf(SettingsKeys.CRASH_REPORTS.key to false)))
    }

    @Test fun onlyRuntimeMessagesAreKept() {
        val event = SentryEvent().apply {
            exceptions = listOf(
                error("IllegalArgumentException", "https://lrclib.net/api/get?track_name=Some+song"),
                error("JsonDecodingException", "JSON input: {\"trackName\":\"Some song\"}"),
                error("NullPointerException", "Attempt to invoke virtual method on a null object reference"),
            )
        }
        val sent = cleanEvent(event)!!.exceptions!!
        assertEquals(listOf("IllegalArgumentException", "JsonDecodingException", "NullPointerException"), sent.map { it.type })
        assertEquals(listOf(null, null, "Attempt to invoke virtual method on a null object reference"), sent.map { it.value })
    }

    @Test fun nothingPersonalIsLeft() {
        val event = SentryEvent().apply {
            message = Message().apply { formatted = "Some song" }
            request = Request().apply { url = "https://lrclib.net/api/get?track_name=Some+song" }
            transaction = "Some song"
            serverName = "Someone's phone"
            breadcrumbs = listOf(Breadcrumb("Some song"))
            contexts.setDevice(Device().apply { name = "Someone's phone"; model = "Pixel 10" })
        }
        val sent = cleanEvent(event)!!
        assertNull(sent.message)
        assertNull(sent.request)
        assertNull(sent.transaction)
        assertNull(sent.serverName)
        assertTrue(sent.breadcrumbs.isNullOrEmpty())
        assertNull(sent.contexts.device!!.name)
        assertEquals("Pixel 10", sent.contexts.device!!.model)
    }

    @Test fun whatHappenedWhileTurnedOffIsNotSent() {
        assertNull(cleanEvent(SentryEvent(Date(1_000)), since = 2_000))
        assertNotNull(cleanEvent(SentryEvent(Date(3_000)), since = 2_000))
    }
}
