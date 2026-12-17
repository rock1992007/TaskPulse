package com.example.alerts

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class AlertNotificationManager(context: Context) {
  private val appContext = context.applicationContext
  @Volatile
  private var channelsCreated = false

  fun hasNotificationPermission(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(
        appContext,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  fun postAlertNotification(
    notificationId: Int,
    title: String,
    body: String,
    urgent: Boolean,
  ): Boolean {
    if (!hasNotificationPermission()) return false
    ensureChannels()
    val channelId = if (urgent) CHANNEL_URGENT else CHANNEL_MAINTENANCE
    val openIntent = Intent(appContext, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      appContext,
      notificationId,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(appContext, channelId)
      .setSmallIcon(R.drawable.ic_tile_pulse)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
      .setCategory(if (urgent) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
      .setAutoCancel(true)
      .setContentIntent(pendingIntent)
      .build()

    return try {
      NotificationManagerCompat.from(appContext).notify(notificationId, notification)
      true
    } catch (_: SecurityException) {
      false
    }
  }

  fun scheduleMaintenanceReminder(
    alertId: String,
    title: String,
    dueAtMillis: Long,
    urgent: Boolean,
  ) {
    if (dueAtMillis <= System.currentTimeMillis()) return
    ensureChannels()
    val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(appContext, AlertReminderReceiver::class.java).apply {
      putExtra(EXTRA_ALERT_ID, alertId)
      putExtra(EXTRA_TITLE, title)
      putExtra(EXTRA_URGENT, urgent)
    }
    val pendingIntent = PendingIntent.getBroadcast(
      appContext,
      alertId.hashCode(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAtMillis, pendingIntent)
  }

  fun cancelScheduledReminder(alertId: String) {
    val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(appContext, AlertReminderReceiver::class.java)
    val pendingIntent = PendingIntent.getBroadcast(
      appContext,
      alertId.hashCode(),
      intent,
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )
    if (pendingIntent != null) {
      alarmManager.cancel(pendingIntent)
    }
  }

  private fun ensureChannels() {
    if (channelsCreated) return
    synchronized(this) {
      if (channelsCreated) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val urgentChannel = NotificationChannel(
          CHANNEL_URGENT,
          appContext.getString(R.string.notification_channel_urgent_name),
          NotificationManager.IMPORTANCE_HIGH,
        ).apply {
          description = appContext.getString(R.string.notification_channel_urgent_desc)
        }
        val maintenanceChannel = NotificationChannel(
          CHANNEL_MAINTENANCE,
          appContext.getString(R.string.notification_channel_maintenance_name),
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = appContext.getString(R.string.notification_channel_maintenance_desc)
        }
        manager.createNotificationChannel(urgentChannel)
        manager.createNotificationChannel(maintenanceChannel)
      }
      channelsCreated = true
    }
  }

  companion object {
    const val CHANNEL_URGENT = "taskpulse_urgent_alerts"
    const val CHANNEL_MAINTENANCE = "taskpulse_maintenance"
    const val EXTRA_ALERT_ID = "extra_alert_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_URGENT = "extra_urgent"
  }
}
