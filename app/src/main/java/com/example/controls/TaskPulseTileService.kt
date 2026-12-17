package com.example.controls

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.example.MainActivity
import com.example.telemetry.SystemTelemetryEngine

@RequiresApi(Build.VERSION_CODES.N)
class TaskPulseTileService : TileService() {
  override fun onStartListening() {
    super.onStartListening()
    val tile = qsTile ?: return
    val snapshot = SystemTelemetryEngine(applicationContext).captureSnapshot(false).getOrNull()
    tile.state = Tile.STATE_ACTIVE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && snapshot != null) {
      tile.subtitle = "RAM ${snapshot.ramPercent}% · CPU ${snapshot.cpuPercent}%"
    }
    tile.updateTile()
  }

  override fun onClick() {
    super.onClick()
    val intent = Intent(this, MainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val pendingIntent = PendingIntent.getActivity(
        this,
        201,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      startActivityAndCollapse(pendingIntent)
    } else {
      @Suppress("DEPRECATION")
      startActivityAndCollapse(intent)
    }
  }
}
