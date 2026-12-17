package com.example

import com.example.bridge.LocalWifiBridgeServer
import com.example.core.Outcome
import com.example.core.SystemError
import com.example.core.fold
import com.example.core.map
import com.example.rustbridge.RustCompanionGenerator
import com.example.telemetry.ProcessCategory
import com.example.telemetry.ProcessEntry
import com.example.telemetry.ProcessSort
import com.example.telemetry.SystemSnapshot
import com.example.viewmodel.TaskPulseIntent
import com.example.viewmodel.TaskPulseReducer
import com.example.viewmodel.TaskPulseUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun rustCompanionBundle_containsWifiHttpAndAdbWithZeroPython() {
    val bundle = RustCompanionGenerator.generateBundle(
      packageId = "com.aistudio.taskpulse.rxkpvm",
      deviceModel = "Pixel Test",
      bridgeHostPort = "192.168.1.42:8765",
      bridgeToken = "ABCD1234EF",
    )
    assertTrue(bundle.cargoToml.contains("taskpulse-pc-bridge"))
    assertTrue(bundle.mainRs.contains("Command::new(\"adb\")"))
    assertTrue(bundle.mainRs.contains("TcpStream::connect"))
    assertTrue(bundle.mainRs.contains("X-TaskPulse-Token"))
    assertTrue(bundle.readmeMd.contains("192.168.1.42:8765"))
    assertFalse(bundle.mainRs.lowercase().contains("python"))
  }

  @Test
  fun localBridgeToken_generatesUniqueTokens() {
    val t1 = LocalWifiBridgeServer.generateToken()
    val t2 = LocalWifiBridgeServer.generateToken()
    assertEquals(10, t1.length)
    assertEquals(10, t2.length)
    assertNotEquals(t1, t2)
  }

  @Test
  fun reducer_maintainsBoundedHistoryAndSortsByMemory() {
    val procA = ProcessEntry("com.a", "Alpha", 101, 45, 5, 100L, ProcessCategory.BACKGROUND, false, true)
    val procB = ProcessEntry("com.b", "Beta", 102, 180, 12, 200L, ProcessCategory.CACHED, false, true)
    val snap = SystemSnapshot(
      deviceName = "Pixel Test",
      model = "Pixel",
      androidVersion = "15",
      cpuAbi = "arm64-v8a",
      cpuCoreCount = 8,
      cpuPercent = 42,
      cpuSourceLabel = "test",
      coreFrequenciesMhz = listOf(1800),
      ramUsedMb = 4096,
      ramAvailableMb = 4096,
      ramTotalMb = 8192,
      ramThresholdMb = 512,
      isLowMemory = false,
      batteryLevel = 80,
      batteryTempC = 32,
      isCharging = false,
      thermalStatusLabel = "Nominal",
      storageUsedGb = 24f,
      storageTotalGb = 128f,
      uptimeMinutes = 60,
      hasUsageAccess = true,
      processes = listOf(procA, procB),
      capturedAtMs = 1000L,
    )

    var state = TaskPulseUiState()
    repeat(65) { idx ->
      state = TaskPulseReducer.reduce(
        state,
        TaskPulseIntent.TelemetryTick(snap.copy(capturedAtMs = 1000L + idx)),
      )
    }
    state = TaskPulseReducer.reduce(state, TaskPulseIntent.SelectSort(ProcessSort.MEMORY))
    assertEquals(60, state.history.size)
    assertEquals("Beta", state.filteredProcesses.first().appName)
  }

  @Test
  fun outcome_mapsAndFoldsSafely() {
    val ok: Outcome<Int, SystemError> = Outcome.Ok(21)
    val doubled = ok.map { it * 2 }
    assertEquals(42, doubled.getOrNull())

    val err: Outcome<Int, SystemError> = Outcome.Err(SystemError.ValidationFailed("bad input"))
    val label = err.fold(onOk = { "ok" }, onErr = { it.message })
    assertEquals("bad input", label)
  }
}
