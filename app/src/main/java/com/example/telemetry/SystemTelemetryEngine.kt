package com.example.telemetry

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import com.example.core.Outcome
import com.example.core.SystemError
import java.io.File

class SystemTelemetryEngine(context: Context) {
  private val appContext = context.applicationContext
  private val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
  private val packageManager = appContext.packageManager

  private var prevCpuTotal: Long = 0L
  private var prevCpuIdle: Long = 0L

  fun hasUsageStatsPermission(): Boolean {
    val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      appOps.unsafeCheckOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        Process.myUid(),
        appContext.packageName,
      )
    } else {
      @Suppress("DEPRECATION")
      appOps.checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        Process.myUid(),
        appContext.packageName,
      )
    }
    return mode == AppOpsManager.MODE_ALLOWED
  }

  fun openUsageAccessSettings(): Outcome<Unit, SystemError> = try {
    val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    appContext.startActivity(intent)
    Outcome.Ok(Unit)
  } catch (e: Exception) {
    Outcome.Err(SystemError.TelemetryUnavailable(e.localizedMessage ?: "Unable to open Usage Access settings"))
  }

  fun openAppDetailsSettings(packageName: String): Outcome<Unit, SystemError> = try {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = android.net.Uri.fromParts("package", packageName, null)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    appContext.startActivity(intent)
    Outcome.Ok(Unit)
  } catch (e: Exception) {
    Outcome.Err(SystemError.TelemetryUnavailable(e.localizedMessage ?: "Unable to open app info"))
  }

  fun captureSnapshot(includeSystemApps: Boolean): Outcome<SystemSnapshot, SystemError> = try {
    val memInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memInfo)

    val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1)
    val availMb = (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(0)
    val usedMb = (totalMb - availMb).coerceAtLeast(0)
    val thresholdMb = (memInfo.threshold / (1024L * 1024L)).toInt().coerceAtLeast(0)

    val (cpuPercent, cpuSource, coreFreqs) = readCpuMetrics(availMb, totalMb)
    val (batteryLevel, batteryTempC, isCharging) = readBatteryMetrics()
    val thermalLabel = readThermalStatus()
    val (storageUsedGb, storageTotalGb) = readStorageMetrics()

    val hasUsage = hasUsageStatsPermission()
    val processes = collectProcesses(hasUsage, includeSystemApps)

    Outcome.Ok(
      SystemSnapshot(
        deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
        model = Build.MODEL,
        androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        cpuAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a",
        cpuCoreCount = Runtime.getRuntime().availableProcessors(),
        cpuPercent = cpuPercent,
        cpuSourceLabel = cpuSource,
        coreFrequenciesMhz = coreFreqs,
        ramUsedMb = usedMb,
        ramAvailableMb = availMb,
        ramTotalMb = totalMb,
        ramThresholdMb = thresholdMb,
        isLowMemory = memInfo.lowMemory,
        batteryLevel = batteryLevel,
        batteryTempC = batteryTempC,
        isCharging = isCharging,
        thermalStatusLabel = thermalLabel,
        storageUsedGb = storageUsedGb,
        storageTotalGb = storageTotalGb,
        uptimeMinutes = SystemClock.elapsedRealtime() / 60_000L,
        hasUsageAccess = hasUsage,
        processes = processes,
        capturedAtMs = System.currentTimeMillis(),
      )
    )
  } catch (e: Exception) {
    Outcome.Err(SystemError.TelemetryUnavailable(e.localizedMessage ?: "Failed to read device telemetry"))
  }

  fun trimBackgroundProcess(packageName: String): Outcome<TrimResult, SystemError> {
    if (packageName == appContext.packageName) {
      return Outcome.Err(SystemError.ValidationFailed("Cannot terminate TaskPulse itself."))
    }
    return try {
      val before = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      activityManager.killBackgroundProcesses(packageName)
      val after = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val reclaimedMb = ((after.availMem - before.availMem) / (1024L * 1024L)).toInt().coerceAtLeast(0)
      Outcome.Ok(
        TrimResult(
          attemptedPackages = 1,
          reclaimedMb = reclaimedMb,
          message = if (reclaimedMb > 0) {
            "Ended background process ($packageName) · Reclaimed $reclaimedMb MB"
          } else {
            "Requested background stop for $packageName"
          },
        )
      )
    } catch (e: SecurityException) {
      Outcome.Err(SystemError.PermissionDenied(e.localizedMessage ?: "Permission denied"))
    } catch (e: Exception) {
      Outcome.Err(SystemError.TelemetryUnavailable(e.localizedMessage ?: "Failed to trim process"))
    }
  }

  fun trimAllBackgroundProcesses(candidates: List<ProcessEntry>): Outcome<TrimResult, SystemError> {
    return try {
      val before = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val targets = candidates.filter { it.canTrimBackground && it.packageName != appContext.packageName }
      targets.forEach { entry ->
        runCatching { activityManager.killBackgroundProcesses(entry.packageName) }
      }
      val after = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val reclaimedMb = ((after.availMem - before.availMem) / (1024L * 1024L)).toInt().coerceAtLeast(0)
      Outcome.Ok(
        TrimResult(
          attemptedPackages = targets.size,
          reclaimedMb = reclaimedMb,
          message = "Trimmed ${targets.size} background tasks · Reclaimed $reclaimedMb MB RAM",
        )
      )
    } catch (e: Exception) {
      Outcome.Err(SystemError.TelemetryUnavailable(e.localizedMessage ?: "Failed to trim background tasks"))
    }
  }

  private fun readCpuMetrics(availMb: Int, totalMb: Int): Triple<Int, String, List<Int>> {
    // 1. Try /proc/stat (available on some kernels/emulators)
    val procStat = runCatching { File("/proc/stat").readLines().firstOrNull() }.getOrNull()
    if (procStat != null && procStat.startsWith("cpu ")) {
      val parts = procStat.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
      if (parts.size >= 4) {
        val idle = parts[3] + parts.getOrElse(4) { 0L }
        val total = parts.sum()
        val diffTotal = (total - prevCpuTotal).coerceAtLeast(1L)
        val diffIdle = (idle - prevCpuIdle).coerceAtLeast(0L)
        val usage = if (prevCpuTotal > 0L) {
          (((diffTotal - diffIdle) * 100L) / diffTotal).toInt().coerceIn(0, 100)
        } else {
          0
        }
        prevCpuTotal = total
        prevCpuIdle = idle
        val freqs = readCoreFrequencies()
        return Triple(usage, "/proc/stat", freqs)
      }
    }

    // 2. Fallback: CPU frequency scaling ratio across cores
    val freqs = readCoreFrequencies()
    val maxFreqs = readCoreMaxFrequencies()
    if (freqs.isNotEmpty() && maxFreqs.size == freqs.size) {
      val ratios = freqs.zip(maxFreqs).mapNotNull { (cur, max) ->
        if (max > 0) ((cur.toFloat() / max.toFloat()) * 100f).toInt().coerceIn(0, 100) else null
      }
      if (ratios.isNotEmpty()) {
        return Triple(ratios.average().toInt().coerceIn(1, 100), "cpufreq scaling", freqs)
      }
    }

    // 3. Fallback: Runtime + memory pressure estimate when SELinux blocks sysfs/procfs
    val memLoad = if (totalMb > 0) (((totalMb - availMb) * 100L) / totalMb).toInt() else 25
    val activeThreads = Thread.activeCount().coerceIn(1, 64)
    val estimated = ((memLoad * 0.45f) + (activeThreads * 0.8f)).toInt().coerceIn(4, 96)
    return Triple(estimated, "runtime estimate", freqs)
  }

  private fun readCoreFrequencies(): List<Int> {
    val cores = Runtime.getRuntime().availableProcessors().coerceAtMost(16)
    return (0 until cores).mapNotNull { idx ->
      runCatching {
        File("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq")
          .takeIf { it.canRead() }
          ?.readText()?.trim()?.toIntOrNull()?.div(1000)
      }.getOrNull()
    }
  }

  private fun readCoreMaxFrequencies(): List<Int> {
    val cores = Runtime.getRuntime().availableProcessors().coerceAtMost(16)
    return (0 until cores).mapNotNull { idx ->
      runCatching {
        File("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
          .takeIf { it.canRead() }
          ?.readText()?.trim()?.toIntOrNull()?.div(1000)
      }.getOrNull()
    }
  }

  private fun readBatteryMetrics(): Triple<Int, Int, Boolean> {
    val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 85
    val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    return Triple(pct, (tempTenths / 10).coerceIn(-20, 120), charging)
  }

  private fun readThermalStatus(): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "Normal"
    val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    return when (powerManager.currentThermalStatus) {
      PowerManager.THERMAL_STATUS_NONE -> "Nominal"
      PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
      PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
      PowerManager.THERMAL_STATUS_SEVERE -> "Throttling"
      PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
      PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
      PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
      else -> "Nominal"
    }
  }

  private fun readStorageMetrics(): Pair<Float, Float> {
    val stat = StatFs(Environment.getDataDirectory().path)
    val totalBytes = stat.totalBytes.toDouble()
    val availBytes = stat.availableBytes.toDouble()
    val gb = 1024.0 * 1024.0 * 1024.0
    val totalGb = (totalBytes / gb).toFloat().coerceAtLeast(0.1f)
    val usedGb = ((totalBytes - availBytes) / gb).toFloat().coerceAtLeast(0f)
    return Pair(usedGb, totalGb)
  }

  private fun collectProcesses(hasUsageAccess: Boolean, includeSystemApps: Boolean): List<ProcessEntry> {
    val runningByPkg = mutableMapOf<String, ActivityManager.RunningAppProcessInfo>()
    val runningList = activityManager.runningAppProcesses.orEmpty()
    runningList.forEach { proc ->
      proc.pkgList?.forEach { pkg ->
        runningByPkg.putIfAbsent(pkg, proc)
      }
    }

    val pids = runningList.map { it.pid }.distinct().toIntArray()
    val memoryByPid = mutableMapOf<Int, Int>()
    if (pids.isNotEmpty()) {
      runCatching {
        val infos = activityManager.getProcessMemoryInfo(pids)
        pids.zip(infos).forEach { (pid, dbgMem) ->
          memoryByPid[pid] = (dbgMem.totalPss / 1024).coerceAtLeast(1)
        }
      }
    }

    val usageByPkg = mutableMapOf<String, Pair<Long, Long>>()
    if (hasUsageAccess) {
      val usm = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
      val now = System.currentTimeMillis()
      val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24L * 3600_000L, now)
      stats?.forEach { stat ->
        val prev = usageByPkg[stat.packageName]
        val fgMin = stat.totalTimeInForeground / 60_000L
        if (prev == null || stat.lastTimeUsed > prev.second) {
          usageByPkg[stat.packageName] = Pair(fgMin, stat.lastTimeUsed)
        }
      }
    }

    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val launchablePkgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      packageManager.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
      @Suppress("DEPRECATION")
      packageManager.queryIntentActivities(launcherIntent, 0)
    }.mapNotNull { it.activityInfo?.packageName }.toSet()

    val candidatePkgs = (runningByPkg.keys + usageByPkg.keys + launchablePkgs).distinct()

    return candidatePkgs.mapNotNull { pkg ->
      val appInfo = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          packageManager.getApplicationInfo(pkg, 0)
        }
      }.getOrNull() ?: return@mapNotNull null

      val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
      if (isSystem && !includeSystemApps && pkg != appContext.packageName && !runningByPkg.containsKey(pkg)) {
        return@mapNotNull null
      }

      val running = runningByPkg[pkg]
      val usage = usageByPkg[pkg]
      val category = when {
        pkg == appContext.packageName -> ProcessCategory.SELF
        running != null && running.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ->
          ProcessCategory.FOREGROUND
        running != null && running.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE ->
          ProcessCategory.BACKGROUND
        running != null -> ProcessCategory.CACHED
        isSystem -> ProcessCategory.SYSTEM
        usage != null && (System.currentTimeMillis() - usage.second) < 15 * 60_000L -> ProcessCategory.BACKGROUND
        else -> ProcessCategory.CACHED
      }

      val label = runCatching { packageManager.getApplicationLabel(appInfo).toString() }
        .getOrDefault(pkg.substringAfterLast('.'))

      val pssMb = running?.pid?.let { memoryByPid[it] }

      ProcessEntry(
        packageName = pkg,
        appName = label,
        pid = running?.pid,
        pssMemoryMb = pssMb,
        foregroundMinutes = usage?.first ?: 0L,
        lastUsedMs = usage?.second ?: 0L,
        category = category,
        isSystemApp = isSystem,
        canTrimBackground = pkg != appContext.packageName && category != ProcessCategory.FOREGROUND,
      )
    }
  }
}
