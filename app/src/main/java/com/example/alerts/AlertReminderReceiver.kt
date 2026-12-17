package com.example.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlertReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val alertId = intent.getStringExtra(AlertNotificationManager.EXTRA_ALERT_ID) ?: return
    val title = intent.getStringExtra(AlertNotificationManager.EXTRA_TITLE) ?: "Scheduled System Sweep"
    val urgent = intent.getBooleanExtra(AlertNotificationManager.EXTRA_URGENT, true)

    AlertNotificationManager(context).postAlertNotification(
      notificationId = alertId.hashCode(),
      title = title,
      body = "Scheduled TaskPulse maintenance deadline reached. Tap to inspect processes and trim cached memory.",
      urgent = urgent,
    )
  }
}
