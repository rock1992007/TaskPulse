package com.example.bridge

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.telemetry.SystemSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference

@Immutable
data class WifiBridgeStatus(
  val isRunning: Boolean = false,
  val port: Int = 8765,
  val ipAddress: String = "127.0.0.1",
  val token: String = "",
  val requestCount: Int = 0,
  val lastRequestSummary: String? = null,
  val errorMessage: String? = null,
) {
  val endpointUrl: String get() = "http://$ipAddress:$port"
}

interface WifiBridgeDelegate {
  fun latestSnapshot(): SystemSnapshot?
  suspend fun refreshTelemetry(): SystemSnapshot?
  suspend fun trimBackgroundProcesses(): String
  fun openAppInfo(packageName: String): Boolean
}

class LocalWifiBridgeServer(
  private val context: Context,
  private val delegate: WifiBridgeDelegate,
) {
  private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
  private val serverSocketRef = AtomicReference<ServerSocket?>(null)
  private var acceptJob: Job? = null

  private val _status = MutableStateFlow(
    WifiBridgeStatus(
      ipAddress = resolveLocalIpv4Address(),
      token = generateToken(),
    )
  )
  val status: StateFlow<WifiBridgeStatus> = _status.asStateFlow()

  fun start(port: Int) {
    val safePort = port.coerceIn(1024, 65535)
    stopInternal(clearError = true)
    val ip = resolveLocalIpv4Address()
    acceptJob = scope.launch {
      try {
        val socket = ServerSocket(safePort)
        socket.reuseAddress = true
        serverSocketRef.set(socket)
        _status.update {
          it.copy(
            isRunning = true,
            port = safePort,
            ipAddress = ip,
            errorMessage = null,
          )
        }
        while (isActive && !socket.isClosed) {
          val client = try {
            socket.accept()
          } catch (_: Exception) {
            break
          }
          launch {
            handleClient(client)
          }
        }
      } catch (e: Exception) {
        _status.update {
          it.copy(
            isRunning = false,
            port = safePort,
            ipAddress = ip,
            errorMessage = e.localizedMessage ?: "Failed to bind port $safePort",
          )
        }
      }
    }
  }

  fun stop() {
    stopInternal(clearError = true)
  }

  fun regenerateToken() {
    _status.update { it.copy(token = generateToken()) }
  }

  fun refreshNetworkAddress() {
    val ip = resolveLocalIpv4Address()
    _status.update { it.copy(ipAddress = ip) }
  }

  private fun stopInternal(clearError: Boolean) {
    acceptJob?.cancel()
    acceptJob = null
    try {
      serverSocketRef.getAndSet(null)?.close()
    } catch (_: Exception) {
    }
    _status.update {
      it.copy(
        isRunning = false,
        errorMessage = if (clearError) null else it.errorMessage,
      )
    }
  }

  fun shutdown() {
    stopInternal(clearError = true)
    acceptJob?.cancel()
  }

  private suspend fun handleClient(client: Socket) {
    client.soTimeout = 5000
    client.use { sock ->
      val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
      val requestLine = reader.readLine() ?: return
      val parts = requestLine.split(" ")
      if (parts.size < 2) {
        writeJson(sock.getOutputStream(), 400, "Bad Request", errorJson("Malformed HTTP request"))
        return
      }
      val method = parts[0].uppercase()
      val rawTarget = parts[1]
      val headers = mutableMapOf<String, String>()
      while (true) {
        val line = reader.readLine() ?: break
        if (line.isBlank()) break
        val idx = line.indexOf(':')
        if (idx > 0) {
          headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
      }

      val (path, queryParams) = parseTarget(rawTarget)
      if (path == "/api/health" && method == "GET") {
        val health = JSONObject().apply {
          put("ok", true)
          put("app", "TaskPulse")
          put("device", android.os.Build.MODEL)
        }
        recordRequest("GET /api/health")
        writeJson(sock.getOutputStream(), 200, "OK", health.toString())
        return
      }

      val expectedToken = _status.value.token
      val headerToken = headers["x-taskpulse-token"]
        ?: headers["authorization"]?.removePrefix("Bearer ")?.trim()
        ?: queryParams["token"]

      if (expectedToken.isNotBlank() && headerToken != expectedToken) {
        writeJson(
          sock.getOutputStream(),
          401,
          "Unauthorized",
          errorJson("Missing or invalid X-TaskPulse-Token"),
        )
        return
      }

      when {
        method == "GET" && path == "/api/telemetry" -> {
          val snap = delegate.latestSnapshot() ?: delegate.refreshTelemetry()
          if (snap == null) {
            writeJson(sock.getOutputStream(), 503, "Service Unavailable", errorJson("Telemetry unavailable"))
          } else {
            recordRequest("GET /api/telemetry")
            writeJson(sock.getOutputStream(), 200, "OK", snapshotToJson(snap).toString())
          }
        }
        method == "GET" && path == "/api/processes" -> {
          val snap = delegate.latestSnapshot() ?: delegate.refreshTelemetry()
          val arr = JSONArray()
          snap?.processes?.take(50)?.forEach { proc ->
            arr.put(
              JSONObject().apply {
                put("appName", proc.appName)
                put("packageName", proc.packageName)
                put("pid", proc.pid ?: JSONObject.NULL)
                put("pssMemoryMb", proc.pssMemoryMb ?: JSONObject.NULL)
                put("category", proc.category.label)
                put("foregroundMinutes", proc.foregroundMinutes)
                put("canTrimBackground", proc.canTrimBackground)
              }
            )
          }
          val root = JSONObject().apply {
            put("count", arr.length())
            put("processes", arr)
          }
          recordRequest("GET /api/processes (${arr.length()})")
          writeJson(sock.getOutputStream(), 200, "OK", root.toString())
        }
        method == "POST" && path == "/api/trim" -> {
          val message = delegate.trimBackgroundProcesses()
          val snap = delegate.refreshTelemetry()
          val payload = JSONObject().apply {
            put("ok", true)
            put("message", message)
            if (snap != null) {
              put("ramPercent", snap.ramPercent)
              put("ramUsedMb", snap.ramUsedMb)
              put("ramTotalMb", snap.ramTotalMb)
            }
          }
          recordRequest("POST /api/trim")
          writeJson(sock.getOutputStream(), 200, "OK", payload.toString())
        }
        method == "POST" && path == "/api/refresh" -> {
          val snap = delegate.refreshTelemetry()
          if (snap == null) {
            writeJson(sock.getOutputStream(), 503, "Service Unavailable", errorJson("Refresh failed"))
          } else {
            recordRequest("POST /api/refresh")
            writeJson(sock.getOutputStream(), 200, "OK", snapshotToJson(snap).toString())
          }
        }
        method == "POST" && path == "/api/open-app-info" -> {
          val pkg = queryParams["pkg"].orEmpty().trim()
          if (pkg.isBlank()) {
            writeJson(sock.getOutputStream(), 400, "Bad Request", errorJson("Missing pkg query parameter"))
          } else {
            val opened = delegate.openAppInfo(pkg)
            recordRequest("POST /api/open-app-info ($pkg)")
            val payload = JSONObject().apply {
              put("ok", opened)
              put("packageName", pkg)
            }
            writeJson(sock.getOutputStream(), if (opened) 200 else 404, if (opened) "OK" else "Not Found", payload.toString())
          }
        }
        else -> {
          writeJson(sock.getOutputStream(), 404, "Not Found", errorJson("Unknown route: $method $path"))
        }
      }
    }
  }

  private fun recordRequest(summary: String) {
    _status.update {
      it.copy(
        requestCount = it.requestCount + 1,
        lastRequestSummary = summary,
      )
    }
  }

  private fun parseTarget(rawTarget: String): Pair<String, Map<String, String>> {
    val qIdx = rawTarget.indexOf('?')
    if (qIdx < 0) return rawTarget to emptyMap()
    val path = rawTarget.substring(0, qIdx)
    val query = rawTarget.substring(qIdx + 1)
    val map = mutableMapOf<String, String>()
    for (pair in query.split('&')) {
      val eq = pair.indexOf('=')
      if (eq > 0) {
        val k = URLDecoder.decode(pair.substring(0, eq), "UTF-8")
        val v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
        map[k] = v
      }
    }
    return path to map
  }

  private fun snapshotToJson(snap: SystemSnapshot): JSONObject = JSONObject().apply {
    put("deviceName", snap.deviceName)
    put("model", snap.model)
    put("androidVersion", snap.androidVersion)
    put("cpuPercent", snap.cpuPercent)
    put("cpuSource", snap.cpuSourceLabel)
    put("ramPercent", snap.ramPercent)
    put("ramUsedMb", snap.ramUsedMb)
    put("ramAvailableMb", snap.ramAvailableMb)
    put("ramTotalMb", snap.ramTotalMb)
    put("batteryLevel", snap.batteryLevel)
    put("batteryTempC", snap.batteryTempC)
    put("isCharging", snap.isCharging)
    put("thermalStatus", snap.thermalStatusLabel)
    put("storageUsedGb", snap.storageUsedGb.toDouble())
    put("storageTotalGb", snap.storageTotalGb.toDouble())
    put("processCount", snap.processes.size)
    put("capturedAtMs", snap.capturedAtMs)
  }

  private fun errorJson(message: String): String =
    JSONObject().apply { put("ok", false); put("error", message) }.toString()

  private fun writeJson(out: OutputStream, code: Int, reason: String, json: String) {
    val bodyBytes = json.toByteArray(Charsets.UTF_8)
    val header = buildString {
      append("HTTP/1.1 $code $reason\r\n")
      append("Content-Type: application/json; charset=utf-8\r\n")
      append("Content-Length: ${bodyBytes.size}\r\n")
      append("Connection: close\r\n")
      append("Cache-Control: no-store\r\n")
      append("\r\n")
    }
    out.write(header.toByteArray(Charsets.US_ASCII))
    out.write(bodyBytes)
    out.flush()
  }

  private fun resolveLocalIpv4Address(): String {
    return try {
      val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
      val prioritized = interfaces.sortedBy { iface ->
        val name = iface.name.lowercase()
        when {
          name.startsWith("wlan") -> 0
          name.startsWith("ap") -> 1
          name.startsWith("eth") -> 2
          else -> 3
        }
      }
      for (iface in prioritized) {
        if (!iface.isUp || iface.isLoopback) continue
        val ipv4 = iface.inetAddresses.toList()
          .filterIsInstance<Inet4Address>()
          .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
        if (ipv4?.hostAddress != null) {
          return ipv4.hostAddress!!
        }
      }
      "127.0.0.1"
    } catch (_: Exception) {
      val _unused = context.packageName
      "127.0.0.1"
    }
  }

  companion object {
    private const val TOKEN_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    fun generateToken(length: Int = 10): String {
      val sb = StringBuilder(length)
      repeat(length) {
        sb.append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)])
      }
      return sb.toString()
    }
  }
}
