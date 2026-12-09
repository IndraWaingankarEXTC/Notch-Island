package com.indra.notchisland

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * We do not read notification content. The listener exists only because
 * MediaSessionManager refuses to hand out media controllers unless the app
 * holds notification access. It also tells us when access is granted.
 */
class IslandListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        var connected: Boolean = false
            private set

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
    }

    override fun onListenerDisconnected() {
        connected = false
    }
}
