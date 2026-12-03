package com.amssignal.app

import android.app.Notification
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class TelegramNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg != "org.telegram.messenger" && pkg != "org.telegram.messenger.web") return

        val prefs = getSharedPreferences("ams_settings", MODE_PRIVATE)
        val needle = (prefs.getString("channel_keyword", "ZahidPros123") ?: "ZahidPros123").trim()
        if (needle.isBlank()) return

        val extras = sbn.notification.extras
        val parts = mutableListOf<String>()
        listOf(
            Notification.EXTRA_TITLE,
            Notification.EXTRA_TEXT,
            Notification.EXTRA_BIG_TEXT,
            Notification.EXTRA_SUB_TEXT,
            Notification.EXTRA_SUMMARY_TEXT
        ).forEach { key -> extras.getCharSequence(key)?.let { parts.add(it.toString()) } }
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { parts.add(it.toString()) }

        if (parts.none { it.contains(needle, ignoreCase = true) }) return

        val seen = getSharedPreferences("ams_seen", MODE_PRIVATE)
        val eventKey = sbn.key ?: "${sbn.id}:${sbn.postTime}"
        if (seen.getString("last_event", "") == eventKey) return
        seen.edit().putString("last_event", eventKey).apply()

        val intent = Intent(this, AlarmService::class.java).apply {
            action = AlarmService.ACTION_START
            putExtra(AlarmService.EXTRA_EVENT_KEY, eventKey)
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        } catch (_: Exception) {
            // Android may restrict background service starts; user can reopen AMS Signal and enable access.
        }
    }
}
