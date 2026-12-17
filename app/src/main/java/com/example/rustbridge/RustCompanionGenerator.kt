package com.example.rustbridge

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.core.Outcome
import com.example.core.SystemError
import java.io.File

data class RustCrateBundle(
  val cargoToml: String,
  val mainRs: String,
  val readmeMd: String,
)

object RustCompanionGenerator {
  fun generateBundle(
    packageId: String = BuildConfig.APPLICATION_ID,
    deviceModel: String = android.os.Build.MODEL,
    bridgeHostPort: String = "192.168.1.50:8765",
    bridgeToken: String = "<TOKEN>",
  ): RustCrateBundle {
    val cargoToml = """
      [package]
      name = "taskpulse-pc-bridge"
      version = "0.2.0"
      edition = "2021"
      description = "Zero-dependency pure Rust PC Wi-Fi HTTP + ADB bridge for TaskPulse ($deviceModel)"

      [[bin]]
      name = "taskpulse-bridge"
      path = "src/main.rs"
    """.trimIndent()

    val mainRs = """
      use std::env;
      use std::io::{self, Read, Write};
      use std::net::TcpStream;
      use std::process::{Command, Stdio};
      use std::thread;
      use std::time::Duration;

      const APP_PACKAGE: &str = "$packageId";
      const MAIN_ACTIVITY: &str = "$packageId/com.example.MainActivity";

      #[derive(Debug)]
      enum BridgeError {
          AdbMissing(String),
          NetworkFailed(String),
          CommandFailed(String),
      }

      fn run_adb(args: &[&str]) -> Result<String, BridgeError> {
          let output = Command::new("adb")
              .args(args)
              .stdout(Stdio::piped())
              .stderr(Stdio::piped())
              .output()
              .map_err(|e| BridgeError::AdbMissing(format!("Failed to invoke adb: {e}")))?;

          if output.status.success() {
              Ok(String::from_utf8_lossy(&output.stdout).to_string())
          } else {
              let stderr = String::from_utf8_lossy(&output.stderr);
              Err(BridgeError::CommandFailed(stderr.trim().to_string()))
          }
      }

      fn http_request(
          host_port: &str,
          method: &str,
          path: &str,
          token: &str,
      ) -> Result<String, BridgeError> {
          let mut stream = TcpStream::connect(host_port)
              .map_err(|e| BridgeError::NetworkFailed(format!("TCP connect {host_port} failed: {e}")))?;
          let _ = stream.set_read_timeout(Some(Duration::from_secs(5)));
          let _ = stream.set_write_timeout(Some(Duration::from_secs(5)));

          let req = format!(
              "{method} {path} HTTP/1.1\r\n\
               Host: {host_port}\r\n\
               X-TaskPulse-Token: {token}\r\n\
               Content-Length: 0\r\n\
               Connection: close\r\n\r\n"
          );
          stream
              .write_all(req.as_bytes())
              .map_err(|e| BridgeError::NetworkFailed(format!("Write failed: {e}")))?;

          let mut raw = String::new();
          stream
              .read_to_string(&mut raw)
              .map_err(|e| BridgeError::NetworkFailed(format!("Read failed: {e}")))?;

          if let Some((_, body)) = raw.split_once("\r\n\r\n") {
              Ok(body.to_string())
          } else {
              Ok(raw)
          }
      }

      fn check_devices() -> Result<(), BridgeError> {
          let out = run_adb(&["devices"])?;
          println!("[ADB Devices]\n{out}");
          Ok(())
      }

      fn launch_or_recover_app() -> Result<(), BridgeError> {
          println!("Launching TaskPulse ({MAIN_ACTIVITY})...");
          let out = run_adb(&["shell", "am", "start", "-n", MAIN_ACTIVITY])?;
          println!("{out}");
          Ok(())
      }

      fn show_memory_summary() -> Result<(), BridgeError> {
          let out = run_adb(&["shell", "dumpsys", "meminfo"])?;
          for line in out.lines() {
              if line.contains("Total RAM:")
                  || line.contains("Free RAM:")
                  || line.contains("Used RAM:")
                  || line.contains("Lost RAM:")
                  || line.contains("ZRAM:")
              {
                  println!("  {line}");
              }
          }
          Ok(())
      }

      fn show_top_processes() -> Result<(), BridgeError> {
          let out = run_adb(&["shell", "top", "-b", "-n", "1", "-m", "15"])?;
          println!("{out}");
          Ok(())
      }

      fn force_stop_package(pkg: &str) -> Result<(), BridgeError> {
          if pkg.trim().is_empty() {
              return Err(BridgeError::CommandFailed("Package name cannot be empty".into()));
          }
          run_adb(&["shell", "am", "force-stop", pkg.trim()])?;
          println!("Force-stopped package: {}", pkg.trim());
          Ok(())
      }

      fn trim_all_cached() -> Result<(), BridgeError> {
          run_adb(&["shell", "am", "kill-all"])?;
          println!("Executed `am kill-all` across background cached processes.");
          Ok(())
      }

      fn watch_adb_live() -> Result<(), BridgeError> {
          println!("Streaming ADB live telemetry every 2s (Ctrl+C to stop)...");
          loop {
              print!("\x1B[2J\x1B[1;1H");
              let _ = io::stdout().flush();
              println!("=== TaskPulse Pure Rust ADB Monitor ===");
              if let Err(err) = show_memory_summary() {
                  eprintln!("Telemetry error: {err:?}");
              }
              println!("\n--- Top Processes ---");
              if let Err(err) = show_top_processes() {
                  eprintln!("Process error: {err:?}");
              }
              thread::sleep(Duration::from_secs(2));
          }
      }

      fn run_wifi_command(host_port: &str, token: &str, cmd: &str) -> Result<(), BridgeError> {
          match cmd {
              "health" => {
                  let body = http_request(host_port, "GET", "/api/health", token)?;
                  println!("{body}");
              }
              "status" => {
                  let body = http_request(host_port, "GET", "/api/telemetry", token)?;
                  println!("{body}");
              }
              "procs" => {
                  let body = http_request(host_port, "GET", "/api/processes", token)?;
                  println!("{body}");
              }
              "trim" => {
                  let body = http_request(host_port, "POST", "/api/trim", token)?;
                  println!("{body}");
              }
              "refresh" => {
                  let body = http_request(host_port, "POST", "/api/refresh", token)?;
                  println!("{body}");
              }
              "watch" => {
                  println!("Streaming Wi-Fi HTTP telemetry from {host_port} every 2s...");
                  loop {
                      print!("\x1B[2J\x1B[1;1H");
                      let _ = io::stdout().flush();
                      println!("=== TaskPulse Wi-Fi HTTP Bridge ({host_port}) ===");
                      match http_request(host_port, "GET", "/api/telemetry", token) {
                          Ok(body) => println!("Telemetry: {body}"),
                          Err(e) => eprintln!("Error: {e:?}"),
                      }
                      match http_request(host_port, "GET", "/api/processes", token) {
                          Ok(procs) => println!("\nProcesses: {procs}"),
                          Err(e) => eprintln!("Process error: {e:?}"),
                      }
                      thread::sleep(Duration::from_secs(2));
                  }
              }
              other => return Err(BridgeError::CommandFailed(format!("Unknown wifi command: {other}"))),
          }
          Ok(())
      }

      fn print_help() {
          println!(
              "TaskPulse Pure Rust PC Bridge (std only)\n\
               Wi-Fi HTTP Mode (real-time over LAN):\n\
                 cargo run -- wifi <ip:port> <token> status    Fetch live device telemetry JSON\n\
                 cargo run -- wifi <ip:port> <token> procs     List top running processes JSON\n\
                 cargo run -- wifi <ip:port> <token> trim      Trim cached background RAM\n\
                 cargo run -- wifi <ip:port> <token> refresh   Force immediate telemetry refresh\n\
                 cargo run -- wifi <ip:port> <token> watch     Live 2s terminal monitor\n\n\
               ADB Mode (USB / recovery / force-stop):\n\
                 cargo run -- devices                          List connected Android devices\n\
                 cargo run -- launch                           Launch or recover TaskPulse\n\
                 cargo run -- mem                              Print live RAM & ZRAM telemetry\n\
                 cargo run -- top                              Print top 15 running processes\n\
                 cargo run -- kill <pkg>                       Force-stop an unresponsive package\n\
                 cargo run -- trim                             Reclaim all background cached tasks\n\
                 cargo run -- watch                            Live ADB terminal monitor\n\
               Run with no arguments for interactive shell mode."
          );
      }

      fn interactive_shell() {
          println!("=== TaskPulse Pure Rust PC Bridge ({APP_PACKAGE}) ===");
          println!("ADB: devices | launch | mem | top | kill <pkg> | trim | watch");
          println!("Wi-Fi: wifi <ip:port> <token> <status|procs|trim|refresh|watch>");
          let stdin = io::stdin();
          loop {
              print!("taskpulse> ");
              let _ = io::stdout().flush();
              let mut input = String::new();
              if stdin.read_line(&mut input).is_err() {
                  break;
              }
              let parts: Vec<&str> = input.split_whitespace().collect();
              if parts.is_empty() {
                  continue;
              }
              let result = match parts[0] {
                  "devices" => check_devices(),
                  "launch" => launch_or_recover_app(),
                  "mem" => show_memory_summary(),
                  "top" => show_top_processes(),
                  "trim" => trim_all_cached(),
                  "watch" => watch_adb_live(),
                  "kill" if parts.len() >= 2 => force_stop_package(parts[1]),
                  "wifi" if parts.len() >= 4 => run_wifi_command(parts[1], parts[2], parts[3]),
                  "help" => {
                      print_help();
                      Ok(())
                  }
                  "quit" | "exit" => break,
                  other => Err(BridgeError::CommandFailed(format!("Unknown command: {other}"))),
              };
              if let Err(err) = result {
                  eprintln!("Error: {err:?}");
              }
          }
      }

      fn main() {
          let args: Vec<String> = env::args().collect();
          if args.len() <= 1 {
              interactive_shell();
              return;
          }
          let res = match args[1].as_str() {
              "devices" => check_devices(),
              "launch" => launch_or_recover_app(),
              "mem" => show_memory_summary(),
              "top" => show_top_processes(),
              "trim" => trim_all_cached(),
              "watch" => watch_adb_live(),
              "kill" if args.len() >= 3 => force_stop_package(&args[2]),
              "wifi" if args.len() >= 5 => run_wifi_command(&args[2], &args[3], &args[4]),
              _ => {
                  print_help();
                  Ok(())
              }
          };
          if let Err(err) = res {
              eprintln!("Bridge error: {err:?}");
              std::process::exit(1);
          }
      }
    """.trimIndent()

    val readmeMd = """
      # TaskPulse Pure Rust PC Bridge

      Zero-Python, dependency-free (`std`-only) Rust CLI for controlling and monitoring TaskPulse on `$deviceModel` over **local Wi-Fi HTTP** or **USB/Wi-Fi ADB**.

      ## Real-Time Wi-Fi HTTP Mode
      Enable **Local Wi-Fi HTTP Bridge** inside TaskPulse -> **PC Bridge** tab, then run:
      ```sh
      cargo run -- wifi $bridgeHostPort $bridgeToken watch
      cargo run -- wifi $bridgeHostPort $bridgeToken trim
      ```

      ## ADB Recovery & Force-Stop Mode
      ```sh
      cargo run -- launch
      cargo run -- kill <package.name>
      ```
    """.trimIndent()

    return RustCrateBundle(cargoToml = cargoToml, mainRs = mainRs, readmeMd = readmeMd)
  }

  fun exportAndShareBundle(
    context: Context,
    bridgeHostPort: String = "192.168.1.50:8765",
    bridgeToken: String = "<TOKEN>",
  ): Outcome<Unit, SystemError> {
    return try {
      val bundle = generateBundle(
        bridgeHostPort = bridgeHostPort,
        bridgeToken = bridgeToken,
      )
      val exportDir = File(context.cacheDir, "rust_bridge").apply { mkdirs() }
      val cargoFile = File(exportDir, "Cargo.toml").apply { writeText(bundle.cargoToml) }
      val mainRsFile = File(exportDir, "main.rs").apply { writeText(bundle.mainRs) }
      val readmeFile = File(exportDir, "README.md").apply { writeText(bundle.readmeMd) }

      val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
      val uris = arrayListOf<Uri>(
        FileProvider.getUriForFile(context, authority, cargoFile),
        FileProvider.getUriForFile(context, authority, mainRsFile),
        FileProvider.getUriForFile(context, authority, readmeFile),
      )

      val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "text/plain"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        putExtra(Intent.EXTRA_SUBJECT, "TaskPulse Pure Rust PC Bridge")
        putExtra(
          Intent.EXTRA_TEXT,
          "Pure Rust Cargo crate for TaskPulse Wi-Fi HTTP + ADB control (place main.rs in src/main.rs).",
        )
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val chooser = Intent.createChooser(shareIntent, "Export Pure Rust PC Bridge Crate").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(chooser)
      Outcome.Ok(Unit)
    } catch (e: Exception) {
      Outcome.Err(SystemError.IoFailed(e.localizedMessage ?: "Failed to export Rust crate"))
    }
  }
}
