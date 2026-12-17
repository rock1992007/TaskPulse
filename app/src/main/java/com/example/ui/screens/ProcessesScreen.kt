package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UserPreferences
import com.example.telemetry.ProcessCategory
import com.example.telemetry.ProcessEntry
import com.example.telemetry.ProcessSort
import com.example.telemetry.SystemSnapshot
import com.example.ui.theme.LocalTelemetryColors
import com.example.ui.theme.TelemetryNumberStyle
import com.example.viewmodel.TaskPulseUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProcessesScreen(
  state: TaskPulseUiState,
  preferences: UserPreferences,
  onSearchChanged: (String) -> Unit,
  onSortSelected: (ProcessSort) -> Unit,
  onCategoryFilterSelected: (ProcessCategory?) -> Unit,
  onToggleSystemApps: (Boolean) -> Unit,
  onInspectProcess: (ProcessEntry?) -> Unit,
  onEndBackgroundProcess: (String) -> Unit,
  onTrimAllBackground: () -> Unit,
  onOpenAppInfo: (String) -> Unit,
  onCopyAdbKillCommand: (String) -> Unit,
  onGrantUsageAccess: () -> Unit,
) {
  val snapshot = state.snapshot
  val processes = state.filteredProcesses
  val telemetryColors = LocalTelemetryColors.current

  Column(modifier = Modifier.fillMaxSize()) {
    if (snapshot != null) {
      TelemetrySummaryStrip(
        snapshot = snapshot,
        onTrimAll = onTrimAllBackground,
      )
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (snapshot != null && !snapshot.hasUsageAccess) {
        item(key = "usage_access_banner") {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), MaterialTheme.shapes.medium),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.usage_access_title),
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                  text = stringResource(R.string.usage_access_subtitle),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
              }
              Button(
                onClick = onGrantUsageAccess,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("grant_usage_access_button"),
              ) {
                Text(stringResource(R.string.grant_access))
              }
            }
          }
        }
      }

      item(key = "search_and_filters") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChanged,
            singleLine = true,
            placeholder = { Text("Search process or package name...") },
            leadingIcon = {
              Icon(Icons.Filled.Search, contentDescription = "Search processes")
            },
            trailingIcon = {
              AnimatedVisibility(visible = state.searchQuery.isNotEmpty()) {
                IconButton(onClick = { onSearchChanged("") }) {
                  Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
              }
            },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("process_search_input"),
          )

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            ProcessSort.entries.forEach { sort ->
              FilterChip(
                selected = state.processSort == sort,
                onClick = { onSortSelected(sort) },
                label = { Text("Sort: ${sort.label}") },
                modifier = Modifier.testTag("sort_chip_${sort.name.lowercase()}"),
              )
            }
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilterChip(
              selected = state.categoryFilter == null,
              onClick = { onCategoryFilterSelected(null) },
              label = { Text("All (${snapshot?.processes?.size ?: 0})") },
            )
            ProcessCategory.entries.filter { it != ProcessCategory.SELF }.forEach { cat ->
              FilterChip(
                selected = state.categoryFilter == cat,
                onClick = {
                  onCategoryFilterSelected(if (state.categoryFilter == cat) null else cat)
                },
                label = { Text(cat.label) },
              )
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(start = 4.dp),
            ) {
              Text(
                text = "System",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Switch(
                checked = preferences.showSystemProcesses,
                onCheckedChange = onToggleSystemApps,
                modifier = Modifier.testTag("toggle_system_processes"),
              )
            }
          }
        }
      }

      if (processes.isEmpty()) {
        item(key = "empty_processes") {
          Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
          ) {
            Column(
              modifier = Modifier.padding(28.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Memory,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
              )
              Text(
                text = "No matching processes",
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = "Adjust your search filter or grant Usage Access to inspect recent background apps.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        items(processes, key = { it.packageName }) { process ->
          ProcessRowCard(
            process = process,
            onClick = { onInspectProcess(process) },
            onQuickEnd = { onEndBackgroundProcess(process.packageName) },
          )
        }
      }
    }
  }

  val inspected = state.selectedProcess
  if (inspected != null) {
    ModalBottomSheet(
      onDismissRequest = { onInspectProcess(null) },
      containerColor = MaterialTheme.colorScheme.surface,
    ) {
      ProcessInspectorSheet(
        process = inspected,
        onEndBackground = { onEndBackgroundProcess(inspected.packageName) },
        onOpenAppInfo = { onOpenAppInfo(inspected.packageName) },
        onCopyAdbKillCommand = { onCopyAdbKillCommand(inspected.packageName) },
        onDismiss = { onInspectProcess(null) },
      )
    }
  }
}

@Composable
private fun TelemetrySummaryStrip(
  snapshot: SystemSnapshot,
  onTrimAll: () -> Unit,
) {
  val telemetryColors = LocalTelemetryColors.current
  val ramColor = when {
    snapshot.ramPercent >= 85 -> telemetryColors.critical
    snapshot.ramPercent >= 70 -> telemetryColors.elevated
    else -> telemetryColors.nominal
  }
  val cpuColor = when {
    snapshot.cpuPercent >= 85 -> telemetryColors.critical
    snapshot.cpuPercent >= 65 -> telemetryColors.elevated
    else -> telemetryColors.cpuAccent
  }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MetricPill(
          label = "CPU",
          value = "${snapshot.cpuPercent}%",
          accent = cpuColor,
          modifier = Modifier.weight(1f),
        )
        MetricPill(
          label = "RAM",
          value = "${snapshot.ramPercent}%",
          accent = ramColor,
          modifier = Modifier.weight(1f),
        )
        MetricPill(
          label = "TEMP",
          value = "${snapshot.batteryTempC}°C",
          accent = if (snapshot.batteryTempC >= 42) telemetryColors.critical else telemetryColors.nominal,
          modifier = Modifier.weight(1f),
        )
        Button(
          onClick = onTrimAll,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          shape = MaterialTheme.shapes.small,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("trim_all_ram_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.CleaningServices,
            contentDescription = "Trim background RAM",
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Trim", style = MaterialTheme.typography.labelLarge)
        }
      }
      HorizontalDivider(color = telemetryColors.hairline)
    }
  }
}

@Composable
private fun MetricPill(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  val telemetryColors = LocalTelemetryColors.current
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surface,
    modifier = modifier.border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.small),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = value,
        style = TelemetryNumberStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
        fontWeight = FontWeight.Bold,
        color = accent,
      )
    }
  }
}

@Composable
private fun ProcessRowCard(
  process: ProcessEntry,
  onClick: () -> Unit,
  onQuickEnd: () -> Unit,
) {
  val telemetryColors = LocalTelemetryColors.current
  val categoryColor = when (process.category) {
    ProcessCategory.SELF -> telemetryColors.cpuAccent
    ProcessCategory.FOREGROUND -> telemetryColors.nominal
    ProcessCategory.BACKGROUND -> telemetryColors.elevated
    ProcessCategory.CACHED -> MaterialTheme.colorScheme.onSurfaceVariant
    ProcessCategory.SYSTEM -> MaterialTheme.colorScheme.tertiary
  }

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    modifier = Modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.medium)
      .clickable(onClick = onClick)
      .testTag("process_card_${process.packageName}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier
          .size(38.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(categoryColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = process.appName.take(2).uppercase(),
          style = MaterialTheme.typography.labelLarge,
          color = categoryColor,
        )
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = process.appName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = categoryColor.copy(alpha = 0.14f),
          ) {
            Text(
              text = process.category.label,
              style = MaterialTheme.typography.labelSmall,
              color = categoryColor,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
        Text(
          text = process.packageName,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Column(horizontalAlignment = Alignment.End) {
        Text(
          text = when {
            process.pssMemoryMb != null -> "${process.pssMemoryMb} MB"
            process.foregroundMinutes > 0L -> "${process.foregroundMinutes}m fg"
            else -> "Standby"
          },
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        if (process.pid != null) {
          Text(
            text = "PID ${process.pid}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (process.canTrimBackground) {
        IconButton(
          onClick = onQuickEnd,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("end_task_${process.packageName}"),
        ) {
          Icon(
            imageVector = Icons.Filled.StopCircle,
            contentDescription = "End background process ${process.appName}",
            tint = telemetryColors.critical,
          )
        }
      }
    }
  }
}

@Composable
private fun ProcessInspectorSheet(
  process: ProcessEntry,
  onEndBackground: () -> Unit,
  onOpenAppInfo: () -> Unit,
  onCopyAdbKillCommand: () -> Unit,
  onDismiss: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp)
      .padding(bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(process.appName, style = MaterialTheme.typography.headlineSmall)
        Text(
          text = process.packageName,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TextButton(onClick = onDismiss) { Text("Close") }
    }

    HorizontalDivider(color = LocalTelemetryColors.current.hairline)

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      InspectorStat(
        label = "State",
        value = process.category.label,
        modifier = Modifier.weight(1f),
      )
      InspectorStat(
        label = "Memory PSS",
        value = process.pssMemoryMb?.let { "$it MB" } ?: "OS Protected",
        modifier = Modifier.weight(1f),
      )
      InspectorStat(
        label = "24h Active",
        value = "${process.foregroundMinutes} min",
        modifier = Modifier.weight(1f),
      )
    }

    if (process.canTrimBackground) {
      Button(
        onClick = onEndBackground,
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.error,
          contentColor = MaterialTheme.colorScheme.onError,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .testTag("sheet_end_background_button"),
      ) {
        Icon(Icons.Filled.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("End Background Process")
      }
    }

    OutlinedButton(
      onClick = onOpenAppInfo,
      modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)
        .testTag("sheet_app_info_button"),
    ) {
      Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text("System App Info (Force Stop)")
    }

    OutlinedButton(
      onClick = onCopyAdbKillCommand,
      modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)
        .testTag("sheet_copy_adb_button"),
    ) {
      Icon(Icons.Filled.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text("Copy Rust PC Force-Stop Command")
    }
  }
}

@Composable
private fun InspectorStat(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(10.dp)) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Spacer(modifier = Modifier.height(2.dp))
      Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
  }
}
