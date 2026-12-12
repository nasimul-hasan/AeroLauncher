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
        if (shouldIgnoreNotification(sbn)) return
        recountActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (shouldIgnoreNotification(sbn)) return
        recountActiveNotifications()
    }

    private fun shouldIgnoreNotification(sbn: StatusBarNotification?): Boolean {
        if (sbn == null) return true
        val pkg = sbn.packageName ?: return true
        if (pkg == packageName) return true
        val notif = sbn.notification ?: return true
        val flags = notif.flags
        return sbn.isOngoing ||
            (flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
            (flags and Notification.FLAG_GROUP_SUMMARY) != 0
    }

    private fun recountActiveNotifications() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val counts = HashMap<String, Int>()
        for (sbn in active) {
            if (shouldIgnoreNotification(sbn)) continue
            val pkg = sbn.packageName ?: continue
            counts[pkg] = (counts[pkg] ?: 0) + 1
        }
        if (_badgeCounts.value != counts) {
            _badgeCounts.value = counts
        }
    }

    companion object {
        private val _badgeCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
        val badgeCounts: StateFlow<Map<String, Int>> = _badgeCounts.asStateFlow()
    }
}
