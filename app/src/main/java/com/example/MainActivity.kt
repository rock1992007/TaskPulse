package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.alerts.AlertNotificationManager
import com.example.core.PreferencesStore
import com.example.core.UserPreferences
import com.example.telemetry.SystemTelemetryEngine
import com.example.ui.screens.TaskPulseShell
import com.example.ui.theme.TaskPulseTheme
import com.example.viewmodel.TaskPulseViewModel

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      TaskPulseApp()
    }
  }
}

@Composable
fun TaskPulseApp() {
  val context = LocalContext.current
  val preferencesStore = remember(context) { PreferencesStore(context) }
  val prefs by preferencesStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())

  TaskPulseTheme(themeMode = prefs.themeMode) {
    val viewModel: TaskPulseViewModel = viewModel(
      factory = viewModelFactory {
        initializer {
          val app = checkNotNull(this[APPLICATION_KEY]) {
            "APPLICATION_KEY missing from CreationExtras"
          }
          TaskPulseViewModel(
            appContext = app.applicationContext,
            telemetryEngine = SystemTelemetryEngine(app.applicationContext),
            alertManager = AlertNotificationManager(app.applicationContext),
            preferencesStore = preferencesStore,
          )
        }
      },
    )
    TaskPulseShell(viewModel = viewModel)
  }
}
