package com.indra.notchisland.watchers

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import com.indra.notchisland.IslandItem
import com.indra.notchisland.IslandKind
import com.indra.notchisland.IslandListenerService
import com.indra.notchisland.Prefs

/**
 * Turns any *ongoing* notification into a pill: screen recorders, turn-by-turn
 * navigation, downloads, calls, timers posted by other apps. This is the same
 * trick the big island apps use, and it is why they seem to support everything.
 *
 * Deliberately conservative: only ongoing / progress notifications, one at a
 * time, system and charging notifications ignored.
 */
class NotificationWatcher(
    context: Context,
    private val onItem: (IslandItem?) -> Unit
) {
    private val prefs = Prefs(context)
    private val appContext = context.applicationContext

    fun start() {
        IslandListenerService.watcher = this
        refresh()
    }

    fun stop() {
        if (IslandListenerService.watcher === this) {
            IslandListenerService.watcher = null
        }
    }

    fun refresh() {
        if (!prefs.showNotifications) {
            onItem(null)
            return
        }
        val service = IslandListenerService.instance
        if (service == null) {
            onItem(null)
            return
        }
        val list = try {
            service.activeNotifications
        } catch (ignored: Exception) {
            null
        }
        if (list == null) {
            onItem(null)
            return
        }
        val best = list
            .filter { qualifies(it) }
            .sortedByDescending { it.postTime }
            .firstOrNull()

        if (best == null) {
            onItem(null)
            return
        }
        onItem(toItem(best))
    }

    private fun qualifies(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        if (sbn.packageName == appContext.packageName) return false
        if (sbn.packageName == "android") return false
        if (sbn.packageName == "com.android.systemui") return false
        if (n.category == Notification.CATEGORY_TRANSPORT) return false
        if (n.category == Notification.CATEGORY_SYSTEM) return false

        val ongoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val hasProgress = n.extras.containsKey(Notification.EXTRA_PROGRESS_MAX)
        if (!ongoing && !hasProgress) return false

        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        if (title.isEmpty() && text.isEmpty()) return false

        val lower = (title + " " + text).lowercase()
        if (lower.contains("charg")) return false
        // network / connectivity noise is never useful in the island
        val blocked = listOf(
            "network", "speed", "volte", "vpn", "wi-fi", "wifi", "data usage",
            "connected", "connecting", "hotspot", "tether"
        )
        if (blocked.any { lower.contains(it) }) return false
        return true
    }

    private fun toItem(sbn: StatusBarNotification): IslandItem {
        val n = sbn.notification
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
            ?: sbn.packageName
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""

        val max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val value = n.extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val progress = if (max > 0) (value.toFloat() / max).coerceIn(0f, 1f) else -1f

        return IslandItem(
            kind = IslandKind.NOTIFICATION,
            title = title,
            subtitle = text,
            progress = progress,
            accent = 0xFF0A84FF.toInt()
        )
    }
}
