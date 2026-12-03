package com.studynotes.app.media

import android.service.notification.NotificationListenerService

/**
 * Does nothing by itself. Android only lets an app look at the other apps' playing media (Telegram's
 * voice and audio player, a file player, ...) when the app has "notification access", and that
 * permission belongs to a NotificationListenerService. [AudioSessionMonitor] uses this component as
 * the key to ask for the active media sessions. Notifications are never read or stored.
 */
class MediaListenerService : NotificationListenerService()
