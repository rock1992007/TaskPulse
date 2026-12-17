package com.example.controls

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.controls.Control
import android.service.controls.ControlsProviderService
import android.service.controls.DeviceTypes
import android.service.controls.actions.BooleanAction
import android.service.controls.actions.ControlAction
import android.service.controls.templates.ControlButton
import android.service.controls.templates.StatelessTemplate
import android.service.controls.templates.ToggleTemplate
import androidx.annotation.RequiresApi
import com.example.MainActivity
import com.example.core.fold
import com.example.telemetry.SystemTelemetryEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Flow
import java.util.function.Consumer

@RequiresApi(Build.VERSION_CODES.R)
class TaskControlsService : ControlsProviderService() {
  private val serviceJob = SupervisorJob()
  private val scope = CoroutineScope(Dispatchers.IO + serviceJob)
  private val controlFlows = mutableMapOf<String, MutableSharedFlow<Control>>()
  private var trimActive = false

  override fun createPublisherForAllAvailable(): Flow.Publisher<Control> {
    val monitorControl = buildStatelessControl(
      id = CONTROL_MONITOR_ID,
      title = "TaskPulse Monitor",
      subtitle = "Open live processes & performance",
      deviceType = DeviceTypes.TYPE_REMOTE_CONTROL,
    )
    val trimControl = buildStatelessControl(
      id = CONTROL_TRIM_ID,
      title = "Trim Cached RAM",
      subtitle = "Free background process memory",
      deviceType = DeviceTypes.TYPE_SWITCH,
    )
    return Flow.Publisher { subscriber ->
      subscriber.onSubscribe(object : Flow.Subscription {
        private var completed = false
        override fun request(n: Long) {
          if (!completed && n > 0L) {
            completed = true
            subscriber.onNext(monitorControl)
            subscriber.onNext(trimControl)
            subscriber.onComplete()
          }
        }
        override fun cancel() {
          completed = true
        }
      })
    }
  }

  override fun createPublisherFor(controlIds: MutableList<String>): Flow.Publisher<Control> {
    val flow = MutableSharedFlow<Control>(replay = 4, extraBufferCapacity = 8)
    controlIds.forEach { controlFlows[it] = flow }

    scope.launch {
      val engine = SystemTelemetryEngine(applicationContext)
      val snapshot = engine.captureSnapshot(includeSystemApps = false).getOrNull()
      val subtitle = if (snapshot != null) {
        "RAM ${snapshot.ramPercent}% (${snapshot.ramUsedMb} MB) · CPU ${snapshot.cpuPercent}%"
      } else {
        "Tap to launch TaskPulse"
      }
      if (controlIds.contains(CONTROL_MONITOR_ID)) {
        flow.tryEmit(buildMonitorStatefulControl(subtitle))
      }
      if (controlIds.contains(CONTROL_TRIM_ID)) {
        flow.tryEmit(buildTrimStatefulControl(subtitle = "Tap toggle to reclaim cached RAM"))
      }
    }

    return Flow.Publisher { subscriber ->
      val job = scope.launch {
        flow.collect { control ->
          subscriber.onNext(control)
        }
      }
      subscriber.onSubscribe(object : Flow.Subscription {
        override fun request(n: Long) = Unit
        override fun cancel() {
          job.cancel()
        }
      })
    }
  }

  override fun performControlAction(
    controlId: String,
    action: ControlAction,
    consumer: Consumer<Int>,
  ) {
    val flow = controlFlows[controlId]
    if (flow == null) {
      consumer.accept(ControlAction.RESPONSE_FAIL)
      return
    }
    scope.launch {
      val engine = SystemTelemetryEngine(applicationContext)
      when (controlId) {
        CONTROL_MONITOR_ID -> {
          consumer.accept(ControlAction.RESPONSE_OK)
          val intent = Intent(applicationContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
          startActivity(intent)
          val snap = engine.captureSnapshot(false).getOrNull()
          val sub = snap?.let { "RAM ${it.ramPercent}% · CPU ${it.cpuPercent}%" } ?: "Active"
          flow.tryEmit(buildMonitorStatefulControl(sub))
        }
        CONTROL_TRIM_ID -> {
          if (action is BooleanAction) trimActive = action.newState
          val snap = engine.captureSnapshot(false).getOrNull()
          val msg = if (snap != null) {
            engine.trimAllBackgroundProcesses(snap.processes).fold(
              onOk = { it.message },
              onErr = { it.message },
            )
          } else {
            "Trimmed cached background tasks"
          }
          consumer.accept(ControlAction.RESPONSE_OK)
          flow.tryEmit(buildTrimStatefulControl(msg))
        }
        else -> consumer.accept(ControlAction.RESPONSE_FAIL)
      }
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    serviceJob.cancel()
  }

  private fun launchMainPendingIntent(requestCode: Int): PendingIntent {
    val intent = Intent(this, MainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return PendingIntent.getActivity(
      this,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun buildStatelessControl(
    id: String,
    title: String,
    subtitle: String,
    deviceType: Int,
  ): Control {
    return Control.StatelessBuilder(id, launchMainPendingIntent(id.hashCode()))
      .setTitle(title)
      .setSubtitle(subtitle)
      .setZone("System Telemetry")
      .setDeviceType(deviceType)
      .build()
  }

  private fun buildMonitorStatefulControl(subtitle: String): Control {
    return Control.StatefulBuilder(CONTROL_MONITOR_ID, launchMainPendingIntent(101))
      .setTitle("TaskPulse Monitor")
      .setSubtitle(subtitle)
      .setZone("System Telemetry")
      .setDeviceType(DeviceTypes.TYPE_REMOTE_CONTROL)
      .setStatus(Control.STATUS_OK)
      .setControlTemplate(StatelessTemplate(CONTROL_MONITOR_ID))
      .build()
  }

  private fun buildTrimStatefulControl(subtitle: String): Control {
    return Control.StatefulBuilder(CONTROL_TRIM_ID, launchMainPendingIntent(102))
      .setTitle("Trim Cached RAM")
      .setSubtitle(subtitle)
      .setZone("System Telemetry")
      .setDeviceType(DeviceTypes.TYPE_SWITCH)
      .setStatus(Control.STATUS_OK)
      .setControlTemplate(
        ToggleTemplate(
          CONTROL_TRIM_ID,
          ControlButton(trimActive, if (trimActive) "Trimmed" else "Trim"),
        )
      )
      .build()
  }

  private companion object {
    const val CONTROL_MONITOR_ID = "taskpulse_monitor"
    const val CONTROL_TRIM_ID = "taskpulse_trim_ram"
  }
}
