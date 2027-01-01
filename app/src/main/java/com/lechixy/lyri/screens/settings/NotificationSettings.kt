package com.lechixy.lyri.screens.settings

import android.Manifest
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.lechixy.lyri.PassengerActivity
import com.lechixy.lyri.R
import com.lechixy.lyri.components.settings.SettingAction
import com.lechixy.lyri.components.settings.SettingDropdown
import com.lechixy.lyri.components.settings.SettingSwitch
import com.lechixy.lyri.data.reminder.ReminderMode
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.util.openOwnNotifications

/** Whether Lyri may send notifications, and what asks the user for it. */
internal class NotificationSwitch(val allowed: Boolean, val ask: () -> Unit)

/** An answer faster than any finger: the system no longer asks and has said no by itself. */
private const val UNASKED_MS = 350L

@Composable
internal fun rememberNotificationSwitch(): NotificationSwitch {
    val context = LocalContext.current
    fun allowed() = NotificationManagerCompat.from(context).areNotificationsEnabled()
    var now by remember { mutableStateOf(allowed()) }
    LifecycleResumeEffect(context) {
        now = allowed()
        onPauseOrDispose { }
    }
    val askedAt = remember { longArrayOf(0) }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        now = allowed()
        if (!granted && SystemClock.elapsedRealtime() - askedAt[0] < UNASKED_MS) context.openOwnNotifications()
    }
    return NotificationSwitch(now) {
        askedAt[0] = SystemClock.elapsedRealtime()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) question.launch(Manifest.permission.POST_NOTIFICATIONS) else context.openOwnNotifications()
    }
}

internal val ReminderMode.label: Int get() = when (this) {
    ReminderMode.Off -> R.string.option_off
    ReminderMode.Moments -> R.string.reminder_moments
    ReminderMode.Session -> R.string.reminder_session
    ReminderMode.Daily -> R.string.reminder_daily
}

/** When a playing song is offered with its lyrics. Without the permission it says so, and asks for it. */
@Composable
internal fun ReminderSetting(notifications: NotificationSwitch = rememberNotificationSwitch()) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SettingDropdown(
        SettingsKeys.SONG_REMINDER, stringResource(R.string.settings_reminder), description = stringResource(R.string.settings_reminder_summary),
        options = ReminderMode.entries.map { it.name to stringResource(it.label) }, icon = R.drawable.ic_notifications,
        onValueChanged = { if (it != ReminderMode.Off.name && !notifications.allowed) notifications.ask() },
    )
    AllowNotifications(notifications)
}

/** The offer to the passenger, and the view it opens, which can be opened from here at any time. */
@Composable
internal fun PassengerSetting(notifications: NotificationSwitch = rememberNotificationSwitch()) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val context = LocalContext.current
    SettingSwitch(
        SettingsKeys.PASSENGER, stringResource(R.string.passenger),
        description = stringResource(R.string.settings_passenger_summary), icon = R.drawable.ic_car,
    )
    SettingAction(
        stringResource(R.string.settings_passenger_open), { context.startActivity(PassengerActivity.intent(context)) },
        description = stringResource(R.string.settings_passenger_open_summary), icon = R.drawable.ic_stage,
    )
    AllowNotifications(notifications)
}

@Composable
private fun AllowNotifications(notifications: NotificationSwitch) {
    if (!notifications.allowed) SettingAction(
        stringResource(R.string.settings_notifications_allow), notifications.ask,
        description = stringResource(R.string.settings_notifications_allow_summary), icon = R.drawable.ic_info,
    )
}
