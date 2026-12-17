package com.example.alerts

import androidx.compose.runtime.Immutable

enum class AlertMetricType(val wire: String, val label: String, val unit: String) {
  RAM_PERCENT("ram_percent", "RAM Usage", "%"),
  CPU_PERCENT("cpu_percent", "CPU Load", "%"),
  TEMP_C("temp_c", "Battery Temp", "°C"),
  SCHEDULED_SWEEP("scheduled_sweep", "Scheduled Sweep", "min");

  companion object {
    fun fromWire(value: String): AlertMetricType =
      entries.firstOrNull { it.wire == value } ?: RAM_PERCENT
  }
}

enum class AlertPriority(val wire: String, val label: String) {
  URGENT("urgent", "Urgent"),
  NORMAL("normal", "Normal");

  companion object {
    fun fromWire(value: String): AlertPriority =
      entries.firstOrNull { it.wire == value } ?: NORMAL
  }
}

@Immutable
data class SystemAlertRule(
  val id: String,
  val title: String,
  val metricType: String = AlertMetricType.RAM_PERCENT.wire,
  val thresholdValue: Int = 85,
  val dueAtMillis: Long = 0L,
  val priority: String = AlertPriority.URGENT.wire,
  val enabled: Boolean = true,
  val triggeredCount: Int = 0,
  val lastMessage: String? = null,
)
