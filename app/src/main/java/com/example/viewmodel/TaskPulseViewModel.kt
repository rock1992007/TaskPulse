package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.alerts.AlertMetricType
import com.example.alerts.AlertNotificationManager
import com.example.alerts.AlertPriority
import com.example.alerts.SystemAlertRule
import com.example.bridge.LocalWifiBridgeServer
import com.example.bridge.WifiBridgeDelegate
import com.example.core.PreferencesStore
import com.example.core.UserPreferences
import com.example.core.fold
import com.example.rustbridge.RustCompanionGenerator
import com.example.telemetry.PerformanceMetric
import com.example.telemetry.ProcessCategory
import com.example.telemetry.ProcessEntry
import com.example.telemetry.ProcessSort
import com.example.telemetry.SystemSnapshot
import com.example.telemetry.SystemTelemetryEngine
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class TaskPulseViewModel(
  private val appContext: Context,
  private val telemetryEngine: SystemTelemetryEngine,
  private val alertManager: AlertNotificationManager,
  private val preferencesStore: PreferencesStore,
) : ViewModel() {

  private val localState = MutableStateFlow(TaskPulseUiState())
  private val lastTriggeredAtMap = mutableMapOf<String, Long>()
  private var telemetryJob: Job? = null

  private val wifiBridgeServer = LocalWifiBridgeServer(
    context = appContext,
    delegate = object : WifiBridgeDelegate {
      override fun latestSnapshot(): SystemSnapshot? = localState.value.snapshot

      override suspend fun refreshTelemetry(): SystemSnapshot? {
        val result = withContext(Dispatchers.IO) {
          telemetryEngine.captureSnapshot(userPreferences.value.showSystemProcesses)
        }
        return result.getOrNull()?.also { snapshot ->
          dispatch(TaskPulseIntent.TelemetryTick(snapshot))
          evaluateThresholdAlerts(snapshot)
        }
      }

      override suspend fun trimBackgroundProcesses(): String {
        val currentProcesses = localState.value.snapshot?.processes
          ?: telemetryEngine.captureSnapshot(userPreferences.value.showSystemProcesses)
            .getOrNull()
            ?.processes
            .orEmpty()
        val outcome = withContext(Dispatchers.IO) {
          telemetryEngine.trimAllBackgroundProcesses(currentProcesses)
        }
        val msg = outcome.fold(onOk = { it.message }, onErr = { it.message })
        dispatch(TaskPulseIntent.SetStatusBanner("PC Bridge: $msg"))
        return msg
      }

      override fun openAppInfo(packageName: String): Boolean {
        return telemetryEngine.openAppDetailsSettings(packageName).fold(
          onOk = { true },
          onErr = { false },
        )
      }
    },
  )

  val userPreferences: StateFlow<UserPreferences> = preferencesStore.preferencesFlow
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000L),
      initialValue = UserPreferences(),
    )

  private val alertRulesFlow: StateFlow<List<SystemAlertRule>> = preferencesStore.alertRulesFlow
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000L),
      initialValue = emptyList(),
    )

  val uiState: StateFlow<TaskPulseUiState> = combine(
    localState,
    alertRulesFlow,
    wifiBridgeServer.status,
  ) { base, alerts, bridge ->
    base.copy(
      alertRules = alerts,
      bridgeStatus = bridge,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000L),
    initialValue = TaskPulseUiState(),
  )

  init {
    viewModelScope.launch {
      preferencesStore.preferencesFlow
        .map { it.wifiBridgeEnabled to it.wifiBridgePort }
        .distinctUntilChanged()
        .collect { (enabled, port) ->
          if (enabled) {
            wifiBridgeServer.start(port)
          } else {
            wifiBridgeServer.stop()
          }
        }
    }
  }

  fun setUiActive(active: Boolean) {
    if (active) {
      if (telemetryJob?.isActive != true) {
        startTelemetryPollingLoop()
      }
    } else {
      telemetryJob?.cancel()
      telemetryJob = null
    }
  }

  override fun onCleared() {
    super.onCleared()
    telemetryJob?.cancel()
    telemetryJob = null
    wifiBridgeServer.shutdown()
  }

  private fun dispatch(intent: TaskPulseIntent) {
    localState.update { TaskPulseReducer.reduce(it, intent) }
  }

  private fun startTelemetryPollingLoop() {
    telemetryJob?.cancel()
    telemetryJob = viewModelScope.launch {
      while (isActive) {
        val prefs = userPreferences.value
        val result = withContext(Dispatchers.IO) {
          telemetryEngine.captureSnapshot(includeSystemApps = prefs.showSystemProcesses)
        }
        if (!isActive) break
        result.fold(
          onOk = { snapshot ->
            dispatch(TaskPulseIntent.TelemetryTick(snapshot))
            evaluateThresholdAlerts(snapshot)
          },
          onErr = { err ->
            dispatch(TaskPulseIntent.SetStatusBanner(err.message))
          },
        )
        delay(prefs.samplingIntervalMs)
      }
    }
  }

  private fun evaluateThresholdAlerts(snapshot: SystemSnapshot) {
    val alerts = alertRulesFlow.value
    val now = System.currentTimeMillis()
    for (rule in alerts) {
      if (!rule.enabled) continue
      val metric = AlertMetricType.fromWire(rule.metricType)
      val currentValue = when (metric) {
        AlertMetricType.RAM_PERCENT -> snapshot.ramPercent
        AlertMetricType.CPU_PERCENT -> snapshot.cpuPercent
        AlertMetricType.TEMP_C -> snapshot.batteryTempC
        AlertMetricType.SCHEDULED_SWEEP -> continue
      }
      if (currentValue >= rule.thresholdValue) {
        val lastFired = lastTriggeredAtMap[rule.id] ?: 0L
        if (now - lastFired >= ALERT_COOLDOWN_MS) {
          lastTriggeredAtMap[rule.id] = now
          val body = "${metric.label} reached $currentValue${metric.unit} (limit ${rule.thresholdValue}${metric.unit})"
          val urgent = AlertPriority.fromWire(rule.priority) == AlertPriority.URGENT
          alertManager.postAlertNotification(rule.id.hashCode(), rule.title, body, urgent)
          viewModelScope.launch {
            preferencesStore.recordAlertTriggered(rule.id, body)
          }
        }
      }
    }
  }

  fun selectTab(tab: TaskPulseTab) = dispatch(TaskPulseIntent.SelectTab(tab))
  fun updateSearch(query: String) = dispatch(TaskPulseIntent.UpdateSearch(query))
  fun selectSort(sort: ProcessSort) = dispatch(TaskPulseIntent.SelectSort(sort))
  fun selectCategoryFilter(category: ProcessCategory?) = dispatch(TaskPulseIntent.SelectCategoryFilter(category))
  fun selectMetric(metric: PerformanceMetric) = dispatch(TaskPulseIntent.SelectMetric(metric))
  fun inspectProcess(process: ProcessEntry?) = dispatch(TaskPulseIntent.InspectProcess(process))
  fun clearBanner() = dispatch(TaskPulseIntent.SetStatusBanner(null))

  fun refreshTelemetryNow() {
    viewModelScope.launch {
      dispatch(TaskPulseIntent.SetRefreshing(true))
      val outcome = withContext(Dispatchers.IO) {
        telemetryEngine.captureSnapshot(userPreferences.value.showSystemProcesses)
      }
      outcome.fold(
        onOk = { snapshot ->
          dispatch(TaskPulseIntent.TelemetryTick(snapshot))
          evaluateThresholdAlerts(snapshot)
        },
        onErr = { err ->
          dispatch(TaskPulseIntent.SetStatusBanner(err.message))
        },
      )
      dispatch(TaskPulseIntent.SetRefreshing(false))
    }
  }

  fun endBackgroundProcess(packageName: String) {
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) {
        telemetryEngine.trimBackgroundProcess(packageName)
      }
      res.fold(
        onOk = { trim ->
          dispatch(TaskPulseIntent.InspectProcess(null))
          dispatch(TaskPulseIntent.SetStatusBanner(trim.message))
          refreshTelemetryNow()
        },
        onErr = { err -> dispatch(TaskPulseIntent.SetStatusBanner(err.message)) },
      )
    }
  }

  fun trimAllBackgroundProcesses() {
    val processes = localState.value.snapshot?.processes.orEmpty()
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) {
        telemetryEngine.trimAllBackgroundProcesses(processes)
      }
      res.fold(
        onOk = { trim ->
          dispatch(TaskPulseIntent.SetStatusBanner(trim.message))
          refreshTelemetryNow()
        },
        onErr = { err -> dispatch(TaskPulseIntent.SetStatusBanner(err.message)) },
      )
    }
  }

  fun openAppInfo(packageName: String) {
    telemetryEngine.openAppDetailsSettings(packageName).fold(
      onOk = {},
      onErr = { dispatch(TaskPulseIntent.SetStatusBanner(it.message)) },
    )
  }

  fun openUsageAccessSettings() {
    telemetryEngine.openUsageAccessSettings().fold(
      onOk = {},
      onErr = { dispatch(TaskPulseIntent.SetStatusBanner(it.message)) },
    )
  }

  fun notifyStatus(message: String) {
    dispatch(TaskPulseIntent.SetStatusBanner(message))
  }

  fun createAlertRule(
    title: String,
    metricType: AlertMetricType,
    thresholdValue: Int,
    delayMinutes: Int,
    priority: AlertPriority,
  ) {
    val cleanTitle = title.trim().take(100)
    if (cleanTitle.isEmpty()) {
      dispatch(TaskPulseIntent.SetStatusBanner("Alert title cannot be empty"))
      return
    }
    viewModelScope.launch {
      val alertId = UUID.randomUUID().toString()
      val dueAtMillis = if (metricType == AlertMetricType.SCHEDULED_SWEEP && delayMinutes > 0) {
        System.currentTimeMillis() + (delayMinutes * 60_000L)
      } else {
        0L
      }
      val rule = SystemAlertRule(
        id = alertId,
        title = cleanTitle,
        metricType = metricType.wire,
        thresholdValue = if (metricType == AlertMetricType.SCHEDULED_SWEEP) {
          delayMinutes.coerceIn(1, 200)
        } else {
          thresholdValue.coerceIn(1, 200)
        },
        dueAtMillis = dueAtMillis,
        priority = priority.wire,
        enabled = true,
      )
      preferencesStore.addAlertRule(rule)
      if (dueAtMillis > 0L) {
        alertManager.scheduleMaintenanceReminder(
          alertId = alertId,
          title = cleanTitle,
          dueAtMillis = dueAtMillis,
          urgent = priority == AlertPriority.URGENT,
        )
      }
      dispatch(TaskPulseIntent.SetStatusBanner("Alert rule saved locally"))
    }
  }

  fun toggleAlertRule(rule: SystemAlertRule) {
    viewModelScope.launch {
      val nextEnabled = !rule.enabled
      preferencesStore.toggleAlertRule(rule.id, nextEnabled)
      if (!nextEnabled) {
        alertManager.cancelScheduledReminder(rule.id)
      } else if (rule.dueAtMillis > System.currentTimeMillis()) {
        alertManager.scheduleMaintenanceReminder(
          alertId = rule.id,
          title = rule.title,
          dueAtMillis = rule.dueAtMillis,
          urgent = AlertPriority.fromWire(rule.priority) == AlertPriority.URGENT,
        )
      }
    }
  }

  fun deleteAlertRule(alertId: String) {
    viewModelScope.launch {
      alertManager.cancelScheduledReminder(alertId)
      preferencesStore.deleteAlertRule(alertId)
      dispatch(TaskPulseIntent.SetStatusBanner("Alert deleted"))
    }
  }

  fun sendTestUrgentAlert() {
    val snap = localState.value.snapshot
    val body = if (snap != null) {
      "RAM ${snap.ramPercent}% (${snap.ramUsedMb}/${snap.ramTotalMb} MB) · CPU ${snap.cpuPercent}% · ${snap.batteryTempC}°C"
    } else {
      "TaskPulse urgent telemetry alert check"
    }
    val posted = alertManager.postAlertNotification(
      notificationId = 9001,
      title = "TaskPulse Urgent Threshold Alert",
      body = body,
      urgent = true,
    )
    dispatch(
      TaskPulseIntent.SetStatusBanner(
        if (posted) "Urgent notification dispatched" else "Enable notification permission to receive urgent alerts"
      )
    )
  }

  fun toggleWifiBridge(enabled: Boolean) {
    viewModelScope.launch {
      preferencesStore.setWifiBridgeEnabled(enabled)
      dispatch(
        TaskPulseIntent.SetStatusBanner(
          if (enabled) "Starting local Wi-Fi HTTP bridge..." else "Stopped local Wi-Fi HTTP bridge"
        )
      )
    }
  }

  fun setWifiBridgePort(port: Int) {
    viewModelScope.launch {
      preferencesStore.setWifiBridgePort(port)
      dispatch(TaskPulseIntent.SetStatusBanner("Wi-Fi bridge port set to $port"))
    }
  }

  fun regenerateBridgeToken() {
    wifiBridgeServer.regenerateToken()
    dispatch(TaskPulseIntent.SetStatusBanner("Generated new local bridge token"))
  }

  fun refreshBridgeIp() {
    wifiBridgeServer.refreshNetworkAddress()
    dispatch(TaskPulseIntent.SetStatusBanner("Refreshed device LAN IP"))
  }

  fun exportRustCompanion() {
    val bridge = uiState.value.bridgeStatus
    RustCompanionGenerator.exportAndShareBundle(
      context = appContext,
      bridgeHostPort = "${bridge.ipAddress}:${bridge.port}",
      bridgeToken = bridge.token,
    ).fold(
      onOk = { dispatch(TaskPulseIntent.SetStatusBanner("Prepared pure Rust PC Bridge crate for export")) },
      onErr = { dispatch(TaskPulseIntent.SetStatusBanner(it.message)) },
    )
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { preferencesStore.setThemeMode(mode) }
  }

  fun setSamplingIntervalMs(intervalMs: Long) {
    viewModelScope.launch { preferencesStore.setSamplingIntervalMs(intervalMs) }
  }

  fun setShowSystemProcesses(show: Boolean) {
    viewModelScope.launch {
      preferencesStore.setShowSystemProcesses(show)
      refreshTelemetryNow()
    }
  }

  private companion object {
    const val ALERT_COOLDOWN_MS = 120_000L
  }
}
