package com.lechixy.lyri.util

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri
import com.lechixy.lyri.service.LyriNotificationListener

/** Opens the first of [pages] that this device has. */
private fun Context.openFirst(vararg pages: Intent) {
    for (page in pages) try {
        return startActivity(page)
    } catch (_: ActivityNotFoundException) {
    } catch (_: SecurityException) {
    }
}

private val Context.appUri get() = "package:$packageName".toUri()

/** The system's switch for Lyri's notification access; where it has no page of its own, the list of all apps. */
fun Context.openNotificationAccess() = openFirst(
    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, LyriNotificationListener::class.java).flattenToString()),
    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
    Intent(Settings.ACTION_SETTINGS),
)

/** The system's switch that lets Lyri show over other apps. */
fun Context.openOverlayAccess() = openFirst(overlayAccessPage(), Intent(Settings.ACTION_SETTINGS))

internal fun Context.overlayAccessPage() = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri)

/** The system's page where a screen saver is chosen. */
fun Context.openScreenSaver() = openFirst(Intent(Settings.ACTION_DREAM_SETTINGS), Intent(Settings.ACTION_DISPLAY_SETTINGS), Intent(Settings.ACTION_SETTINGS))

/** The system's page about Lyri's own notifications. */
fun Context.openOwnNotifications() = openFirst(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName), Intent(Settings.ACTION_SETTINGS))

/** The system's page about Lyri. */
fun Context.openAppInfo() = openFirst(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri), Intent(Settings.ACTION_SETTINGS))
