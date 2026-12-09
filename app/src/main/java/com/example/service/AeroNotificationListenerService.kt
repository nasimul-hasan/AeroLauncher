package com.example.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 100% local, privacy-safe NotificationListenerService for AeroLauncher Notification Dots / Badges.
 *
 * Privacy guarantee:
 * - Tracks ONLY active, non-ongoing notification counts per packageName in an in-memory StateFlow.
 * - NEVER reads, inspects, stores, transmits, or logs notification titles, messages, or extras.
 */
class AeroNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        recountActiveNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _badgeCounts.value = emptyMap()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        recountActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        recountActiveNotifications()
    }

    private fun recountActiveNotifications() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val counts = HashMap<String, Int>()
        for (sbn in active) {
            val pkg = sbn.packageName ?: continue
            if (pkg == packageName) continue
            val notif = sbn.notification ?: continue
            // Skip ongoing notifications (e.g., music players, VPN, foreground services)
            // and group summary wrappers so badge counts stay crisp and accurate.
            val flags = notif.flags
            if (sbn.isOngoing ||
                (flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
                (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
                (flags and Notification.FLAG_GROUP_SUMMARY) != 0
            ) {
                continue
            }
            counts[pkg] = (counts[pkg] ?: 0) + 1
        }
        _badgeCounts.value = counts
    }

    companion object {
        private val _badgeCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
        val badgeCounts: StateFlow<Map<String, Int>> = _badgeCounts.asStateFlow()
    }
}
