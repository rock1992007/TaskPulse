package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalTelemetryColors
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.TaskPulseTab
import com.example.viewmodel.TaskPulseViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskPulseShell(
  viewModel: TaskPulseViewModel,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val prefs by viewModel.userPreferences.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val clipboardManager = LocalClipboardManager.current
  val telemetryColors = LocalTelemetryColors.current

  DisposableEffect(viewModel) {
    viewModel.setUiActive(true)
    onDispose {
      viewModel.setUiActive(false)
    }
  }

  LaunchedEffect(uiState.statusBanner) {
    val message = uiState.statusBanner
    if (message != null) {
      snackbarHostState.showSnackbar(message)
      viewModel.clearBanner()
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavigationRail = maxWidth >= 700.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        Column {
          TopAppBar(
            title = {
              Column {
                Text(
                  text = stringResource(R.string.app_name),
                  style = MaterialTheme.typography.titleLarge,
                )
                val snap = uiState.snapshot
                if (snap != null) {
                  Text(
                    text = "${snap.deviceName} · ${snap.ramUsedMb}/${snap.ramTotalMb} MB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            },
            actions = {
              IconButton(
                onClick = { viewModel.refreshTelemetryNow() },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("refresh_telemetry_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Refresh,
                  contentDescription = "Refresh telemetry",
                )
              }
              IconButton(
                onClick = {
                  val nextMode = when (prefs.themeMode) {
                    ThemeMode.DARK -> ThemeMode.LIGHT
                    ThemeMode.LIGHT -> ThemeMode.DARK
                    ThemeMode.SYSTEM -> ThemeMode.DARK
                  }
                  viewModel.setThemeMode(nextMode)
                },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("toggle_theme_button"),
              ) {
                Icon(
                  imageVector = if (prefs.themeMode == ThemeMode.LIGHT) Icons.Filled.DarkMode else Icons.Filled.LightMode,
                  contentDescription = "Toggle dark or light mode",
                )
              }
            },
            colors = TopAppBarDefaults.topAppBarColors(
              containerColor = MaterialTheme.colorScheme.surface,
              titleContentColor = MaterialTheme.colorScheme.onSurface,
            ),
          )
          HorizontalDivider(color = telemetryColors.hairline)
        }
      },
      bottomBar = {
        if (!useNavigationRail) {
          NavigationBar(
            windowInsets = WindowInsets.navigationBars,
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            TaskPulseTab.entries.forEach { tab ->
              NavigationBarItem(
                selected = uiState.selectedTab == tab,
                onClick = { viewModel.selectTab(tab) },
                icon = {
                  Icon(
                    imageVector = tabIcon(tab),
                    contentDescription = tab.label,
                    modifier = Modifier.size(22.dp),
                  )
                },
                label = { Text(tab.label, maxLines = 1) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useNavigationRail) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxHeight(),
          ) {
            TaskPulseTab.entries.forEach { tab ->
              NavigationRailItem(
                selected = uiState.selectedTab == tab,
                onClick = { viewModel.selectTab(tab) },
                icon = {
                  Icon(
                    imageVector = tabIcon(tab),
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}"),
              )
            }
          }
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight(),
          contentAlignment = Alignment.TopCenter,
        ) {
          Box(
            modifier = Modifier
              .widthIn(max = 960.dp)
              .fillMaxSize(),
          ) {
            when (uiState.selectedTab) {
              TaskPulseTab.PROCESSES -> ProcessesScreen(
                state = uiState,
                preferences = prefs,
                onSearchChanged = viewModel::updateSearch,
                onSortSelected = viewModel::selectSort,
                onCategoryFilterSelected = viewModel::selectCategoryFilter,
                onToggleSystemApps = viewModel::setShowSystemProcesses,
                onInspectProcess = viewModel::inspectProcess,
                onEndBackgroundProcess = viewModel::endBackgroundProcess,
                onTrimAllBackground = viewModel::trimAllBackgroundProcesses,
                onOpenAppInfo = viewModel::openAppInfo,
                onCopyAdbKillCommand = { pkg ->
                  clipboardManager.setText(AnnotatedString("cargo run -- kill $pkg"))
                  viewModel.inspectProcess(null)
                  viewModel.notifyStatus("Copied: cargo run -- kill $pkg")
                },
                onGrantUsageAccess = viewModel::openUsageAccessSettings,
              )
              TaskPulseTab.PERFORMANCE -> PerformanceScreen(
                state = uiState,
                onSelectMetric = viewModel::selectMetric,
              )
              TaskPulseTab.ALERTS -> AlertsScreen(
                state = uiState,
                onCreateAlertRule = viewModel::createAlertRule,
                onToggleAlertRule = viewModel::toggleAlertRule,
                onDeleteAlertRule = viewModel::deleteAlertRule,
                onSendTestUrgentAlert = viewModel::sendTestUrgentAlert,
              )
              TaskPulseTab.PC_BRIDGE -> PcBridgeScreen(
                state = uiState,
                preferences = prefs,
                onToggleWifiBridge = viewModel::toggleWifiBridge,
                onSelectBridgePort = viewModel::setWifiBridgePort,
                onRegenerateToken = viewModel::regenerateBridgeToken,
                onRefreshBridgeIp = viewModel::refreshBridgeIp,
                onThemeModeSelected = viewModel::setThemeMode,
                onSamplingIntervalSelected = viewModel::setSamplingIntervalMs,
                onExportRustCompanion = viewModel::exportRustCompanion,
                onNotifyCopied = viewModel::notifyStatus,
              )
            }
          }
        }
      }
    }
  }
}

private fun tabIcon(tab: TaskPulseTab) = when (tab) {
  TaskPulseTab.PROCESSES -> Icons.Filled.Memory
  TaskPulseTab.PERFORMANCE -> Icons.Filled.ShowChart
  TaskPulseTab.ALERTS -> Icons.Filled.NotificationsActive
  TaskPulseTab.PC_BRIDGE -> Icons.Filled.Terminal
}
