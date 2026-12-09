package com.indra.notchisland

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.indra.notchisland.watchers.NotificationWatcher

/**
 * Notification access is what unlocks media sessions, and it is also how the
 * generic "anything with an ongoing notification" pill works.
 */
class IslandListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        var instance: IslandListenerService? = null
            private set

        @Volatile
        var connected: Boolean = false
            private set

        @Volatile
        var watcher: NotificationWatcher? = null

        fun hasAccess(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            return flat.split(":").any { entry ->
                ComponentName.unflattenFromString(entry)?.packageName == context.packageName
            }
        }
    }

    override fun onListenerConnected() {
        connected = true
        instance = this
        watcher?.refresh()
    }

    override fun onListenerDisconnected() {
        connected = false
        instance = null
        watcher?.refresh()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        watcher?.refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        watcher?.refresh()
    }
}
