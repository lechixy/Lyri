package com.lechixy.lyri.service

import android.service.notification.NotificationListenerService

/**
 * Lyri reads no notifications. Enabling this listener is what lets the app read the
 * active media sessions of other apps through `MediaSessionManager`.
 */
class LyriNotificationListener : NotificationListenerService()
