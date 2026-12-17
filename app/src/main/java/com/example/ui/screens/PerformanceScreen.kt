package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.telemetry.PerformanceMetric
import com.example.telemetry.SystemSnapshot
import com.example.telemetry.TelemetrySample
import com.example.ui.theme.LocalTelemetryColors
import com.example.ui.theme.TelemetryNumberStyle
import com.example.viewmodel.TaskPulseUiState
import java.util.Locale

@Composable
fun PerformanceScreen(
  state: TaskPulseUiState,
  onSelectMetric: (PerformanceMetric) -> Unit,
) {
  val snapshot = state.snapshot
  val telemetryColors = LocalTelemetryColors.current

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item(key = "metric_selector") {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PerformanceMetric.entries.forEach { metric ->
          FilterChip(
            selected = state.selectedMetric == metric,
            onClick = { onSelectMetric(metric) },
            label = { Text(metric.label) },
            modifier = Modifier.testTag("perf_tab_${metric.name.lowercase()}"),
          )
        }
      }
    }

    if (snapshot == null) {
      item(key = "perf_loading") {
        Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
        ) {
          Column(modifier = Modifier.padding(24.dp)) {
            Text("Collecting initial system telemetry...", style = MaterialTheme.typography.titleMedium)
          }
        }
      }
      return@LazyColumn
    }

    item(key = "live_chart") {
      val (title, subtitle, heroValue, lineColor, series) = when (state.selectedMetric) {
        PerformanceMetric.RAM -> ChartDescriptor(
          title = "Memory Usage",
          subtitle = "${snapshot.ramUsedMb} / ${snapshot.ramTotalMb} MB physical RAM",
          heroValue = "${snapshot.ramPercent}%",
          color = telemetryColors.nominal,
          values = state.history.map { it.ramPercent.toFloat() },
        )
        PerformanceMetric.CPU -> ChartDescriptor(
          title = "CPU Utilization",
          subtitle = "${snapshot.cpuCoreCount} cores · ${snapshot.cpuAbi} (${snapshot.cpuSourceLabel})",
          heroValue = "${snapshot.cpuPercent}%",
          color = telemetryColors.cpuAccent,
          values = state.history.map { it.cpuPercent.toFloat() },
        )
        PerformanceMetric.THERMAL -> ChartDescriptor(
          title = "Thermal & Battery",
          subtitle = "Status: ${snapshot.thermalStatusLabel} · Battery ${snapshot.batteryLevel}%",
          heroValue = "${snapshot.batteryTempC}°C",
          color = if (snapshot.batteryTempC >= 42) telemetryColors.critical else telemetryColors.elevated,
          values = state.history.map { it.tempCelsius.toFloat().coerceIn(0f, 100f) },
        )
        PerformanceMetric.STORAGE -> ChartDescriptor(
          title = "Internal Storage",
          subtitle = String.format(
            Locale.US,
            "%.1f / %.1f GB allocated",
            snapshot.storageUsedGb,
            snapshot.storageTotalGb,
          ),
          heroValue = "${snapshot.storagePercent}%",
          color = MaterialTheme.colorScheme.tertiary,
          values = List(state.history.size.coerceAtLeast(2)) { snapshot.storagePercent.toFloat() },
        )
      }

      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(title, style = MaterialTheme.typography.titleLarge)
              Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = heroValue,
              style = TelemetryNumberStyle.copy(fontSize = MaterialTheme.typography.headlineMedium.fontSize),
              fontWeight = FontWeight.Bold,
              color = lineColor,
            )
          }

          TelemetryAreaChart(
            values = series,
            lineColor = lineColor,
            wellColor = telemetryColors.chartWell,
            gridColor = telemetryColors.hairline,
            modifier = Modifier
              .fillMaxWidth()
              .height(180.dp)
              .testTag("telemetry_canvas_chart"),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "60s rolling window",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "${state.history.size} samples",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (state.selectedMetric == PerformanceMetric.CPU && snapshot.coreFrequenciesMhz.isNotEmpty()) {
      item(key = "cpu_cores") {
        Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Per-Core Frequencies", style = MaterialTheme.typography.titleMedium)
            snapshot.coreFrequenciesMhz.forEachIndexed { idx, mhz ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = "CPU $idx",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(
                  progress = { (mhz / 3200f).coerceIn(0.05f, 1f) },
                  modifier = Modifier.weight(1f),
                  color = telemetryColors.cpuAccent,
                  trackColor = telemetryColors.chartWell,
                )
                Text(
                  text = "$mhz MHz",
                  style = MaterialTheme.typography.labelMedium,
                )
              }
            }
          }
        }
      }
    }

    item(key = "hardware_specs") {
      HardwareSpecGrid(snapshot = snapshot)
    }
  }
}

private data class ChartDescriptor(
  val title: String,
  val subtitle: String,
  val heroValue: String,
  val color: Color,
  val values: List<Float>,
)

@Composable
private fun TelemetryAreaChart(
  values: List<Float>,
  lineColor: Color,
  wellColor: Color,
  gridColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = wellColor,
    modifier = modifier.border(1.dp, gridColor, MaterialTheme.shapes.medium),
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Windows Task Manager style 4x6 grid
        for (i in 1..3) {
          val y = h * (i / 4f)
          drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        for (i in 1..5) {
          val x = w * (i / 6f)
          drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
        }

        val pts = if (values.size >= 2) values else listOf(values.firstOrNull() ?: 0f, values.firstOrNull() ?: 0f)
        val stepX = w / (pts.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()
        pts.forEachIndexed { index, raw ->
          val x = index * stepX
          val norm = (raw / 100f).coerceIn(0f, 1f)
          val y = h - (norm * h)
          if (index == 0) {
            linePath.moveTo(x, y)
            fillPath.moveTo(x, h)
            fillPath.lineTo(x, y)
          } else {
            linePath.lineTo(x, y)
            fillPath.lineTo(x, y)
          }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
          path = fillPath,
          brush = Brush.verticalGradient(
            colors = listOf(lineColor.copy(alpha = 0.32f), lineColor.copy(alpha = 0.02f)),
            startY = 0f,
            endY = h,
          ),
        )
        drawPath(
          path = linePath,
          color = lineColor,
          style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
      }
    }
  }
}

@Composable
private fun HardwareSpecGrid(snapshot: SystemSnapshot) {
  val telemetryColors = LocalTelemetryColors.current
  val specs = listOf(
    "Device" to snapshot.deviceName,
    "OS Build" to snapshot.androidVersion,
    "Available RAM" to "${snapshot.ramAvailableMb} MB",
    "Low-Mem Threshold" to "${snapshot.ramThresholdMb} MB (${if (snapshot.isLowMemory) "LOW" else "OK"})",
    "Battery" to "${snapshot.batteryLevel}% (${if (snapshot.isCharging) "Charging" else "Discharging"})",
    "System Uptime" to "${snapshot.uptimeMinutes / 60}h ${snapshot.uptimeMinutes % 60}m",
    "Observed Processes" to "${snapshot.processes.size} packages",
    "Storage Free" to String.format(Locale.US, "%.1f GB", (snapshot.storageTotalGb - snapshot.storageUsedGb).coerceAtLeast(0f)),
  )

  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("System Hardware & Kernel Summary", style = MaterialTheme.typography.titleMedium)
      specs.chunked(2).forEach { pair ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          pair.forEach { (label, value) ->
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      }
    }
  }
}
