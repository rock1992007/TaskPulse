package com.example.viewmodel

import androidx.compose.runtime.Immutable
import com.example.alerts.SystemAlertRule
import com.example.bridge.WifiBridgeStatus
import com.example.telemetry.PerformanceMetric
import com.example.telemetry.ProcessCategory
import com.example.telemetry.ProcessEntry
import com.example.telemetry.ProcessSort
import com.example.telemetry.SystemSnapshot
import com.example.telemetry.TelemetrySample

enum class TaskPulseTab(val label: String) {
  PROCESSES("Processes"),
  PERFORMANCE("Performance"),
  ALERTS("Alerts"),
  PC_BRIDGE("PC Bridge"),
}

@Immutable
data class TaskPulseUiState(
  val selectedTab: TaskPulseTab = TaskPulseTab.PROCESSES,
  val snapshot: SystemSnapshot? = null,
  val history: List<TelemetrySample> = emptyList(),
  val searchQuery: String = "",
  val processSort: ProcessSort = ProcessSort.MEMORY,
  val categoryFilter: ProcessCategory? = null,
  val selectedMetric: PerformanceMetric = PerformanceMetric.RAM,
  val selectedProcess: ProcessEntry? = null,
  val alertRules: List<SystemAlertRule> = emptyList(),
  val bridgeStatus: WifiBridgeStatus = WifiBridgeStatus(),
  val statusBanner: String? = null,
  val isRefreshing: Boolean = false,
) {
  val filteredProcesses: List<ProcessEntry>
    get() {
      val list = snapshot?.processes.orEmpty()
      val query = searchQuery.trim().lowercase()
      val filtered = list.filter { proc ->
        val matchesQuery = query.isEmpty() ||
          proc.appName.lowercase().contains(query) ||
          proc.packageName.lowercase().contains(query)
        val matchesCat = categoryFilter == null || proc.category == categoryFilter
        matchesQuery && matchesCat
      }
      return when (processSort) {
        ProcessSort.MEMORY -> filtered.sortedWith(
          compareByDescending<ProcessEntry> { it.pssMemoryMb ?: -1 }
            .thenByDescending { it.foregroundMinutes }
            .thenBy { it.appName.lowercase() }
        )
        ProcessSort.RECENT -> filtered.sortedWith(
          compareByDescending<ProcessEntry> { it.lastUsedMs }
            .thenByDescending { it.pssMemoryMb ?: -1 }
        )
        ProcessSort.NAME -> filtered.sortedBy { it.appName.lowercase() }
        ProcessSort.STATUS -> filtered.sortedWith(
          compareBy<ProcessEntry> { it.category.ordinal }
            .thenByDescending { it.pssMemoryMb ?: -1 }
        )
      }
    }
}

/**
 * Rust-inspired pure deterministic reducer transitions for local TaskPulse UI state.
 */
sealed interface TaskPulseIntent {
  data class SelectTab(val tab: TaskPulseTab) : TaskPulseIntent
  data class UpdateSearch(val query: String) : TaskPulseIntent
  data class SelectSort(val sort: ProcessSort) : TaskPulseIntent
  data class SelectCategoryFilter(val category: ProcessCategory?) : TaskPulseIntent
  data class SelectMetric(val metric: PerformanceMetric) : TaskPulseIntent
  data class InspectProcess(val process: ProcessEntry?) : TaskPulseIntent
  data class TelemetryTick(val snapshot: SystemSnapshot) : TaskPulseIntent
  data class SetStatusBanner(val message: String?) : TaskPulseIntent
  data class SetRefreshing(val refreshing: Boolean) : TaskPulseIntent
}

object TaskPulseReducer {
  private const val MAX_HISTORY_SAMPLES = 60

  fun reduce(state: TaskPulseUiState, intent: TaskPulseIntent): TaskPulseUiState = when (intent) {
    is TaskPulseIntent.SelectTab -> state.copy(selectedTab = intent.tab)
    is TaskPulseIntent.UpdateSearch -> state.copy(searchQuery = intent.query)
    is TaskPulseIntent.SelectSort -> state.copy(processSort = intent.sort)
    is TaskPulseIntent.SelectCategoryFilter -> state.copy(categoryFilter = intent.category)
    is TaskPulseIntent.SelectMetric -> state.copy(selectedMetric = intent.metric)
    is TaskPulseIntent.InspectProcess -> state.copy(selectedProcess = intent.process)
    is TaskPulseIntent.SetStatusBanner -> state.copy(statusBanner = intent.message)
    is TaskPulseIntent.SetRefreshing -> state.copy(isRefreshing = intent.refreshing)
    is TaskPulseIntent.TelemetryTick -> {
      val sample = TelemetrySample(
        timestampMs = intent.snapshot.capturedAtMs,
        cpuPercent = intent.snapshot.cpuPercent,
        ramPercent = intent.snapshot.ramPercent,
        tempCelsius = intent.snapshot.batteryTempC,
      )
      val nextHistory = (state.history + sample).takeLast(MAX_HISTORY_SAMPLES)
      val updatedSelection = state.selectedProcess?.let { current ->
        intent.snapshot.processes.firstOrNull { it.packageName == current.packageName } ?: current
      }
      state.copy(
        snapshot = intent.snapshot,
        history = nextHistory,
        selectedProcess = updatedSelection,
      )
    }
  }
}
