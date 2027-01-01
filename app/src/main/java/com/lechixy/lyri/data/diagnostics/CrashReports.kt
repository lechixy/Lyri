package com.lechixy.lyri.data.diagnostics

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import com.lechixy.lyri.BuildConfig
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.android.core.SentryAndroid
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends crashes, freezes and how often the app is opened to Sentry while the setting is on.
 * Only builds with a `SENTRY_DSN` report, which debug builds never have.
 */
@Singleton
class CrashReports @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) {
    /** Follows the setting for as long as the app runs. */
    suspend fun run() {
        if (BuildConfig.SENTRY_DSN.isBlank()) return
        settings.snapshots
            // A choice that can't be read may be a "no".
            .catch { }
            .map(::reportsEnabled)
            .distinctUntilChanged()
            .collect { enabled -> if (enabled) start() else stop() }
    }

    private suspend fun start() {
        val since = settings.editSettings {
            if (this[reportsSince] == TURNED_OFF) this[reportsSince] = System.currentTimeMillis()
        }[reportsSince] ?: 0L
        SentryAndroid.init(context) { options ->
            options.dsn = BuildConfig.SENTRY_DSN
            options.release = "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
            options.environment = BuildConfig.BUILD_TYPE
            options.isSendDefaultPii = false
            // Breadcrumbs would tell what was opened and played.
            options.enableAllAutoBreadcrumbs(false)
            options.maxBreadcrumbs = 0
            options.isCollectAdditionalContext = false
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false
            options.isAttachAnrThreadDump = false
            options.setBeforeSend { event, _ -> cleanEvent(event, since) }
        }
    }

    private suspend fun stop() {
        settings.editSettings { this[reportsSince] = TURNED_OFF }
        Sentry.close()
        // Reports still waiting to be sent, and the random ID this installation was counted with.
        File(context.cacheDir, "sentry").deleteRecursively()
        File(context.filesDir, "INSTALLATION").delete()
    }
}

internal fun reportsEnabled(preferences: Preferences): Boolean =
    preferences[SettingsKeys.CRASH_REPORTS.key] ?: SettingsKeys.CRASH_REPORTS.defaultValue

/** When reporting was turned on again. Android keeps earlier freezes, and those are not to be sent. */
private val reportsSince = longPreferencesKey("crash_reports_since")
private const val TURNED_OFF = -1L

/** Errors whose message comes from the runtime and names only code, never what the app was working with. */
private val SAFE_MESSAGES = setOf(
    "NullPointerException", "ClassCastException", "IndexOutOfBoundsException", "ArrayIndexOutOfBoundsException",
    "ConcurrentModificationException", "OutOfMemoryError", "StackOverflowError", "NoSuchMethodError",
    "NoClassDefFoundError", "UninitializedPropertyAccessException",
)

/**
 * Leaves the kind of error, the code it came from and the device model. Other messages can hold a link, a song
 * or part of a server's answer, so they are dropped. Returns null for what happened before [since].
 */
internal fun cleanEvent(event: SentryEvent, since: Long = 0L): SentryEvent? {
    if ((event.timestamp ?: Date()).time < since) return null
    event.exceptions?.forEach { if (it.type !in SAFE_MESSAGES) it.value = null }
    event.message = null
    event.request = null
    event.transaction = null
    event.serverName = null
    event.breadcrumbs = null
    event.contexts.device?.apply {
        name = null
        timezone = null
        bootTime = null
        locale = null
    }
    event.contexts.operatingSystem?.apply {
        isRooted = null
        kernelVersion = null
    }
    event.contexts.app?.permissions = null
    return event
}
