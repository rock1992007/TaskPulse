package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.alerts.AlertMetricType
import com.example.alerts.AlertPriority
import com.example.alerts.SystemAlertRule
import com.example.ui.theme.LocalTelemetryColors
import com.example.viewmodel.TaskPulseUiState

@Composable
fun AlertsScreen(
  state: TaskPulseUiState,
  onCreateAlertRule: (String, AlertMetricType, Int, Int, AlertPriority) -> Unit,
  onToggleAlertRule: (SystemAlertRule) -> Unit,
  onDeleteAlertRule: (String) -> Unit,
  onSendTestUrgentAlert: () -> Unit,
) {
  val context = LocalContext.current
  val telemetryColors = LocalTelemetryColors.current
  var showCreateDialog by remember { mutableStateOf(false) }

  var hasNotificationPermission by remember {
    mutableStateOf(
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
          context,
          Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
    )
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
    onResult = { granted -> hasNotificationPermission = granted },
  )

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      item(key = "notif_perm_card") {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.WarningAmber,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Notifications Disabled",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
              Text(
                text = "Allow notifications so urgent RAM, CPU, and scheduled sweep deadlines fire alerts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
            Button(
              onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
              modifier = Modifier.testTag("enable_notifications_button"),
            ) {
              Text("Allow")
            }
          }
        }
      }
    }

    item(key = "alerts_header_actions") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = { showCreateDialog = true },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("new_alert_rule_button"),
        ) {
          Icon(Icons.Filled.AddAlert, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("New Alert / Reminder")
        }
        OutlinedButton(
          onClick = {
            if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
              onSendTestUrgentAlert()
            }
          },
          modifier = Modifier
            .height(48.dp)
            .testTag("test_urgent_alert_button"),
        ) {
          Icon(Icons.Filled.NotificationsActive, contentDescription = "Send test alert", modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Test Alert")
        }
      }
    }

    if (state.alertRules.isEmpty()) {
      item(key = "alerts_empty") {
        Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
        ) {
          Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text("No local alert rules or maintenance reminders yet", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "Create urgent threshold rules (e.g., RAM >= 85%, Temp >= 42°C) or scheduled background sweep deadlines stored locally on this device.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else {
      items(state.alertRules, key = { it.id }) { rule ->
        AlertRuleCard(
          rule = rule,
          onToggle = { onToggleAlertRule(rule) },
          onDelete = { onDeleteAlertRule(rule.id) },
        )
      }
    }
  }

  if (showCreateDialog) {
    CreateAlertDialog(
      onDismiss = { showCreateDialog = false },
      onCreate = { title, metric, threshold, delayMins, priority ->
        onCreateAlertRule(title, metric, threshold, delayMins, priority)
        showCreateDialog = false
      },
    )
  }
}

@Composable
private fun AlertRuleCard(
  rule: SystemAlertRule,
  onToggle: () -> Unit,
  onDelete: () -> Unit,
) {
  val telemetryColors = LocalTelemetryColors.current
  val metric = AlertMetricType.fromWire(rule.metricType)
  val priority = AlertPriority.fromWire(rule.priority)
  val priorityColor = if (priority == AlertPriority.URGENT) telemetryColors.critical else telemetryColors.cpuAccent

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.medium),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(rule.title, style = MaterialTheme.typography.titleSmall)
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = priorityColor.copy(alpha = 0.16f),
          ) {
            Text(
              text = priority.label,
              style = MaterialTheme.typography.labelSmall,
              color = priorityColor,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
        Text(
          text = if (metric == AlertMetricType.SCHEDULED_SWEEP) {
            "Scheduled reminder · ${rule.thresholdValue} min deadline · Fired ${rule.triggeredCount}x"
          } else {
            "${metric.label} >= ${rule.thresholdValue}${metric.unit} · Fired ${rule.triggeredCount}x"
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!rule.lastMessage.isNullOrBlank()) {
          Text(
            text = rule.lastMessage,
            style = MaterialTheme.typography.labelSmall,
            color = telemetryColors.elevated,
          )
        }
      }

      Switch(
        checked = rule.enabled,
        onCheckedChange = { onToggle() },
        modifier = Modifier.testTag("toggle_alert_${rule.id}"),
      )
      IconButton(
        onClick = onDelete,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("delete_alert_${rule.id}"),
      ) {
        Icon(
          imageVector = Icons.Filled.DeleteOutline,
          contentDescription = "Delete alert ${rule.title}",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun CreateAlertDialog(
  onDismiss: () -> Unit,
  onCreate: (String, AlertMetricType, Int, Int, AlertPriority) -> Unit,
) {
  var title by remember { mutableStateOf("High RAM Pressure Alert") }
  var selectedMetric by remember { mutableStateOf(AlertMetricType.RAM_PERCENT) }
  var thresholdText by remember { mutableStateOf("85") }
  var delayMinutesText by remember { mutableStateOf("15") }
  var selectedPriority by remember { mutableStateOf(AlertPriority.URGENT) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New System Alert / Reminder") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it.take(100) },
          label = { Text("Alert Title") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("alert_title_input"),
        )

        Text("Monitor Metric", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AlertMetricType.entries.forEach { metric ->
            FilterChip(
              selected = selectedMetric == metric,
              onClick = {
                selectedMetric = metric
                thresholdText = when (metric) {
                  AlertMetricType.RAM_PERCENT -> "85"
                  AlertMetricType.CPU_PERCENT -> "80"
                  AlertMetricType.TEMP_C -> "42"
                  AlertMetricType.SCHEDULED_SWEEP -> "15"
                }
              },
              label = { Text(metric.label) },
            )
          }
        }

        if (selectedMetric == AlertMetricType.SCHEDULED_SWEEP) {
          OutlinedTextField(
            value = delayMinutesText,
            onValueChange = { delayMinutesText = it.filter { ch -> ch.isDigit() }.take(3) },
            label = { Text("Remind In (minutes, 1-200)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        } else {
          OutlinedTextField(
            value = thresholdText,
            onValueChange = { thresholdText = it.filter { ch -> ch.isDigit() }.take(3) },
            label = { Text("Threshold (${selectedMetric.unit})") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          AlertPriority.entries.forEach { priority ->
            FilterChip(
              selected = selectedPriority == priority,
              onClick = { selectedPriority = priority },
              label = { Text(priority.label) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val threshold = (thresholdText.toIntOrNull() ?: 85).coerceIn(1, 200)
          val delayMins = (delayMinutesText.toIntOrNull() ?: 15).coerceIn(1, 200)
          onCreate(title, selectedMetric, threshold, delayMins, selectedPriority)
        },
        enabled = title.isNotBlank(),
        modifier = Modifier.testTag("confirm_create_alert_button"),
      ) {
        Text("Save Alert")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
