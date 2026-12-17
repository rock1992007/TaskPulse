package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UserPreferences
import com.example.rustbridge.RustCompanionGenerator
import com.example.ui.theme.LocalTelemetryColors
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.TaskPulseUiState

@Composable
fun PcBridgeScreen(
  state: TaskPulseUiState,
  preferences: UserPreferences,
  onToggleWifiBridge: (Boolean) -> Unit,
  onSelectBridgePort: (Int) -> Unit,
  onRegenerateToken: () -> Unit,
  onRefreshBridgeIp: () -> Unit,
  onThemeModeSelected: (ThemeMode) -> Unit,
  onSamplingIntervalSelected: (Long) -> Unit,
  onExportRustCompanion: () -> Unit,
  onNotifyCopied: (String) -> Unit,
) {
  val telemetryColors = LocalTelemetryColors.current
  val clipboardManager = LocalClipboardManager.current
  val bridge = state.bridgeStatus
  val rustBundle = remember(bridge.ipAddress, bridge.port, bridge.token) {
    RustCompanionGenerator.generateBundle(
      bridgeHostPort = "${bridge.ipAddress}:${bridge.port}",
      bridgeToken = bridge.token.ifBlank { "<TOKEN>" },
    )
  }
  var showRustPreview by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item(key = "local_wifi_http_bridge_card") {
      val statusColor = if (bridge.isRunning) telemetryColors.nominal else MaterialTheme.colorScheme.onSurfaceVariant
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Wifi,
              contentDescription = null,
              tint = if (bridge.isRunning) telemetryColors.nominal else MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text("Local Wi-Fi HTTP Bridge", style = MaterialTheme.typography.titleMedium)
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = statusColor.copy(alpha = 0.16f),
                ) {
                  Text(
                    text = if (bridge.isRunning) "ONLINE" else "OFFLINE",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                  )
                }
              }
              Text(
                text = "Stream live telemetry and trim tasks from your PC over local Wi-Fi without cloud sync.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = preferences.wifiBridgeEnabled,
              onCheckedChange = onToggleWifiBridge,
              modifier = Modifier.testTag("wifi_bridge_switch"),
            )
          }

          if (!bridge.errorMessage.isNullOrBlank()) {
            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.errorContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = bridge.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(10.dp),
              )
            }
          }

          Surface(
            shape = MaterialTheme.shapes.small,
            color = telemetryColors.chartWell,
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.small),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("LAN Endpoint", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(bridge.endpointUrl, style = MaterialTheme.typography.titleSmall)
                }
                IconButton(
                  onClick = onRefreshBridgeIp,
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("refresh_bridge_ip_button"),
                ) {
                  Icon(Icons.Filled.Refresh, contentDescription = "Refresh LAN IP address")
                }
                IconButton(
                  onClick = {
                    clipboardManager.setText(AnnotatedString(bridge.endpointUrl))
                    onNotifyCopied("Copied ${bridge.endpointUrl}")
                  },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("copy_bridge_url_button"),
                ) {
                  Icon(Icons.Filled.ContentCopy, contentDescription = "Copy LAN endpoint URL")
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Session Token (X-TaskPulse-Token)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(bridge.token, style = MaterialTheme.typography.titleSmall)
                }
                IconButton(
                  onClick = onRegenerateToken,
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("regen_bridge_token_button"),
                ) {
                  Icon(Icons.Filled.Refresh, contentDescription = "Regenerate session token")
                }
                IconButton(
                  onClick = {
                    clipboardManager.setText(AnnotatedString(bridge.token))
                    onNotifyCopied("Copied session token")
                  },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("copy_bridge_token_button"),
                ) {
                  Icon(Icons.Filled.ContentCopy, contentDescription = "Copy session token")
                }
              }

              val watchCommand = "cargo run -- wifi ${bridge.ipAddress}:${bridge.port} ${bridge.token} watch"
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = watchCommand,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                )
                IconButton(
                  onClick = {
                    clipboardManager.setText(AnnotatedString(watchCommand))
                    onNotifyCopied("Copied Rust Wi-Fi watch command")
                  },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("copy_wifi_cmd_button"),
                ) {
                  Icon(Icons.Filled.ContentCopy, contentDescription = "Copy Rust Wi-Fi watch command")
                }
              }

              if (bridge.requestCount > 0) {
                Text(
                  text = "Requests served: ${bridge.requestCount} · Last: ${bridge.lastRequestSummary ?: "-"}",
                  style = MaterialTheme.typography.labelSmall,
                  color = telemetryColors.nominal,
                )
              }
            }
          }

          Text("Bridge Port", style = MaterialTheme.typography.labelMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(8765, 9090, 8080).forEach { port ->
              FilterChip(
                selected = preferences.wifiBridgePort == port,
                onClick = { onSelectBridgePort(port) },
                label = { Text(":$port") },
                modifier = Modifier.testTag("port_chip_$port"),
              )
            }
          }
        }
      }
    }

    item(key = "rust_pc_bridge_card") {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Terminal,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text("Pure Rust PC Bridge (Zero Python)", style = MaterialTheme.typography.titleMedium)
              Text(
                text = "Dependency-free Rust std CLI supporting real-time Wi-Fi HTTP monitoring and ADB launch/force-stop recovery.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Surface(
            shape = MaterialTheme.shapes.small,
            color = telemetryColors.chartWell,
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.small),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("cargo run -- wifi ${bridge.ipAddress}:${bridge.port} <TOKEN> watch", style = MaterialTheme.typography.labelMedium)
              Text("cargo run -- launch          # Launch or recover via ADB", style = MaterialTheme.typography.labelMedium)
              Text("cargo run -- kill <pkg>      # Force-stop app via ADB", style = MaterialTheme.typography.labelMedium)
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = onExportRustCompanion,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("export_rust_crate_button"),
            ) {
              Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.export_rust_bridge))
            }
            OutlinedButton(
              onClick = { showRustPreview = !showRustPreview },
              modifier = Modifier
                .height(48.dp)
                .testTag("toggle_rust_preview_button"),
            ) {
              Text(if (showRustPreview) "Hide Rust" else "View main.rs")
            }
          }

          if (showRustPreview) {
            Surface(
              shape = MaterialTheme.shapes.small,
              color = telemetryColors.chartWell,
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.small),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text("src/main.rs (Pure Rust std)", style = MaterialTheme.typography.labelMedium)
                  IconButton(
                    onClick = {
                      clipboardManager.setText(AnnotatedString(rustBundle.mainRs))
                      onNotifyCopied("Copied src/main.rs")
                    },
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .testTag("copy_rust_code_button"),
                  ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy Rust source")
                  }
                }
                Text(
                  text = rustBundle.mainRs.lines().take(36).joinToString("\n") + "\n// ... export full crate above",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.horizontalScroll(rememberScrollState()),
                )
              }
            }
          }
        }
      }
    }

    item(key = "device_controls_card") {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.PowerSettingsNew,
              contentDescription = null,
              tint = telemetryColors.nominal,
            )
            Text("Power Menu Device Controls & Tile", style = MaterialTheme.typography.titleMedium)
          }
          Text(
            text = "Open Android System Device Controls (Power Menu / Quick Settings -> Device Controls -> Add Controls -> TaskPulse Controls) to pin \"TaskPulse Monitor\" and \"Trim Cached RAM\". You can also add the TaskPulse Quick Settings Tile.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    item(key = "appearance_and_sampling") {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, telemetryColors.hairline, MaterialTheme.shapes.large),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Appearance & Sampling Rate", style = MaterialTheme.typography.titleMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
              FilterChip(
                selected = preferences.themeMode == mode,
                onClick = { onThemeModeSelected(mode) },
                label = { Text(mode.label) },
                modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
              )
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1000L to "1s Live", 2000L to "2s Balanced", 5000L to "5s Eco").forEach { (ms, label) ->
              FilterChip(
                selected = preferences.samplingIntervalMs == ms,
                onClick = { onSamplingIntervalSelected(ms) },
                label = { Text(label) },
              )
            }
          }
        }
      }
    }
  }
}
