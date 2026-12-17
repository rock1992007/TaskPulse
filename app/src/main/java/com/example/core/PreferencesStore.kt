package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.alerts.AlertMetricType
import com.example.alerts.AlertPriority
import com.example.alerts.SystemAlertRule
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.taskPulsePrefs: DataStore<Preferences> by preferencesDataStore(name = "taskpulse_prefs")

data class UserPreferences(
  val themeMode: ThemeMode = ThemeMode.DARK,
  val samplingIntervalMs: Long = 1000L,
  val showSystemProcesses: Boolean = false,
  val wifiBridgeEnabled: Boolean = false,
  val wifiBridgePort: Int = 8765,
)

class PreferencesStore(context: Context) {
  private val dataStore = context.applicationContext.taskPulsePrefs

  val preferencesFlow: Flow<UserPreferences> = dataStore.data
    .catch { exception ->
      if (exception is IOException) {
        emit(emptyPreferences())
      } else {
        throw exception
      }
    }
    .map { prefs ->
      val modeName = prefs[KEY_THEME_MODE] ?: ThemeMode.DARK.name
      val themeMode = enumValues<ThemeMode>().firstOrNull { it.name == modeName } ?: ThemeMode.DARK
      val interval = (prefs[KEY_SAMPLING_INTERVAL_MS] ?: 1000L).coerceIn(1000L, 5000L)
      val showSys = prefs[KEY_SHOW_SYSTEM_PROCESSES] ?: false
      val bridgeEnabled = prefs[KEY_WIFI_BRIDGE_ENABLED] ?: false
      val bridgePort = (prefs[KEY_WIFI_BRIDGE_PORT] ?: 8765).coerceIn(1024, 65535)
      UserPreferences(
        themeMode = themeMode,
        samplingIntervalMs = interval,
        showSystemProcesses = showSys,
        wifiBridgeEnabled = bridgeEnabled,
        wifiBridgePort = bridgePort,
      )
    }

  val alertRulesFlow: Flow<List<SystemAlertRule>> = dataStore.data
    .catch { exception ->
      if (exception is IOException) {
        emit(emptyPreferences())
      } else {
        throw exception
      }
    }
    .map { prefs ->
      decodeAlertRules(prefs[KEY_ALERT_RULES_JSON])
    }

  suspend fun setThemeMode(mode: ThemeMode) {
    dataStore.edit { it[KEY_THEME_MODE] = mode.name }
  }

  suspend fun setSamplingIntervalMs(intervalMs: Long) {
    dataStore.edit { it[KEY_SAMPLING_INTERVAL_MS] = intervalMs.coerceIn(1000L, 5000L) }
  }

  suspend fun setShowSystemProcesses(show: Boolean) {
    dataStore.edit { it[KEY_SHOW_SYSTEM_PROCESSES] = show }
  }

  suspend fun setWifiBridgeEnabled(enabled: Boolean) {
    dataStore.edit { it[KEY_WIFI_BRIDGE_ENABLED] = enabled }
  }

  suspend fun setWifiBridgePort(port: Int) {
    dataStore.edit { it[KEY_WIFI_BRIDGE_PORT] = port.coerceIn(1024, 65535) }
  }

  suspend fun addAlertRule(rule: SystemAlertRule) {
    dataStore.edit { prefs ->
      val current = decodeAlertRules(prefs[KEY_ALERT_RULES_JSON]).toMutableList()
      current.add(0, rule)
      prefs[KEY_ALERT_RULES_JSON] = encodeAlertRules(current)
    }
  }

  suspend fun toggleAlertRule(alertId: String, enabled: Boolean) {
    dataStore.edit { prefs ->
      val updated = decodeAlertRules(prefs[KEY_ALERT_RULES_JSON]).map { rule ->
        if (rule.id == alertId) rule.copy(enabled = enabled) else rule
      }
      prefs[KEY_ALERT_RULES_JSON] = encodeAlertRules(updated)
    }
  }

  suspend fun deleteAlertRule(alertId: String) {
    dataStore.edit { prefs ->
      val updated = decodeAlertRules(prefs[KEY_ALERT_RULES_JSON]).filterNot { it.id == alertId }
      prefs[KEY_ALERT_RULES_JSON] = encodeAlertRules(updated)
    }
  }

  suspend fun recordAlertTriggered(alertId: String, message: String) {
    dataStore.edit { prefs ->
      val updated = decodeAlertRules(prefs[KEY_ALERT_RULES_JSON]).map { rule ->
        if (rule.id == alertId) {
          rule.copy(triggeredCount = rule.triggeredCount + 1, lastMessage = message)
        } else {
          rule
        }
      }
      prefs[KEY_ALERT_RULES_JSON] = encodeAlertRules(updated)
    }
  }

  companion object {
    private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
    private val KEY_SAMPLING_INTERVAL_MS = longPreferencesKey("sampling_interval_ms")
    private val KEY_SHOW_SYSTEM_PROCESSES = booleanPreferencesKey("show_system_processes")
    private val KEY_WIFI_BRIDGE_ENABLED = booleanPreferencesKey("wifi_bridge_enabled")
    private val KEY_WIFI_BRIDGE_PORT = intPreferencesKey("wifi_bridge_port")
    private val KEY_ALERT_RULES_JSON = stringPreferencesKey("alert_rules_json")

    internal fun encodeAlertRules(rules: List<SystemAlertRule>): String {
      val array = JSONArray()
      for (rule in rules) {
        val obj = JSONObject().apply {
          put("id", rule.id)
          put("title", rule.title)
          put("metricType", rule.metricType)
          put("thresholdValue", rule.thresholdValue)
          put("dueAtMillis", rule.dueAtMillis)
          put("priority", rule.priority)
          put("enabled", rule.enabled)
          put("triggeredCount", rule.triggeredCount)
          if (rule.lastMessage != null) put("lastMessage", rule.lastMessage)
        }
        array.put(obj)
      }
      return array.toString()
    }

    internal fun decodeAlertRules(raw: String?): List<SystemAlertRule> {
      if (raw.isNullOrBlank()) return emptyList()
      return try {
        val array = JSONArray(raw)
        buildList(array.length()) {
          for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            val title = obj.optString("title")
            if (id.isBlank() || title.isBlank()) continue
            add(
              SystemAlertRule(
                id = id,
                title = title,
                metricType = AlertMetricType.fromWire(obj.optString("metricType")).wire,
                thresholdValue = obj.optInt("thresholdValue", 85).coerceIn(1, 200),
                dueAtMillis = obj.optLong("dueAtMillis", 0L),
                priority = AlertPriority.fromWire(obj.optString("priority")).wire,
                enabled = obj.optBoolean("enabled", true),
                triggeredCount = obj.optInt("triggeredCount", 0),
                lastMessage = if (obj.has("lastMessage") && !obj.isNull("lastMessage")) {
                  obj.optString("lastMessage")
                } else {
                  null
                },
              )
            )
          }
        }
      } catch (_: Exception) {
        emptyList()
      }
    }
  }
}
