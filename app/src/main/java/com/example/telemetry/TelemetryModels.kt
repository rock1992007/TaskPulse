package com.example.telemetry

import androidx.compose.runtime.Immutable

enum class ProcessCategory(val label: String) {
  SELF("TaskPulse"),
  FOREGROUND("Active"),
  BACKGROUND("Background"),
  CACHED("Cached"),
  SYSTEM("System"),
}

enum class ProcessSort(val label: String) {
  MEMORY("Memory"),
  RECENT("Recent"),
  NAME("Name"),
  STATUS("Status"),
}

enum class PerformanceMetric(val label: String) {
  RAM("Memory"),
  CPU("CPU"),
  THERMAL("Thermal"),
  STORAGE("Storage"),
}

@Immutable
data class TelemetrySample(
  val timestampMs: Long,
  val cpuPercent: Int,
  val ramPercent: Int,
  val tempCelsius: Int,
)

@Immutable
data class ProcessEntry(
  val packageName: String,
  val appName: String,
  val pid: Int?,
  val pssMemoryMb: Int?,
  val foregroundMinutes: Long,
  val lastUsedMs: Long,
  val category: ProcessCategory,
  val isSystemApp: Boolean,
  val canTrimBackground: Boolean,
)

@Immutable
data class SystemSnapshot(
  val deviceName: String,
  val model: String,
  val androidVersion: String,
  val cpuAbi: String,
  val cpuCoreCount: Int,
  val cpuPercent: Int,
  val cpuSourceLabel: String,
  val coreFrequenciesMhz: List<Int>,
  val ramUsedMb: Int,
  val ramAvailableMb: Int,
  val ramTotalMb: Int,
  val ramThresholdMb: Int,
  val isLowMemory: Boolean,
  val batteryLevel: Int,
  val batteryTempC: Int,
  val isCharging: Boolean,
  val thermalStatusLabel: String,
  val storageUsedGb: Float,
  val storageTotalGb: Float,
  val uptimeMinutes: Long,
  val hasUsageAccess: Boolean,
  val processes: List<ProcessEntry>,
  val capturedAtMs: Long,
) {
  val ramPercent: Int
    get() = if (ramTotalMb > 0) ((ramUsedMb * 100L) / ramTotalMb).toInt().coerceIn(0, 100) else 0

  val storagePercent: Int
    get() = if (storageTotalGb > 0f) ((storageUsedGb / storageTotalGb) * 100f).toInt().coerceIn(0, 100) else 0
}

@Immutable
data class TrimResult(
  val attemptedPackages: Int,
  val reclaimedMb: Int,
  val message: String,
)
