# TaskPulse — Local-Only Refactor & Wi-Fi HTTP + Rust ADB Bridge

TaskPulse will be converted into a 100% offline-capable, device-local Android System Process & Performance Manager by completely removing Firebase, Firestore, and Google Sign-In. Cloud device sync will be replaced with an on-device local Wi-Fi HTTP bridge paired with an upgraded pure Rust PC companion (supporting both live Wi-Fi HTTP control and USB/Wi-Fi ADB recovery, with zero Python).

### User Review & Critical Decisions

> [!IMPORTANT] All core architectural choices below were confirmed during clarification and govern this refactor.

-   **Confirmed Decision 1 (Zero-Auth Launch)**: TaskPulse opens directly into the live **Processes** dashboard with no sign-in gate, account switcher, or sign-out button.
-   **Confirmed Decision 2 (DataStore-Only Local Storage)**: All user preferences, alert threshold rules, scheduled sweep reminders, and Wi-Fi bridge settings live exclusively in Jetpack **DataStore**—no Room SQLite database and no persistent action history logs.
-   **Confirmed Decision 3 (Local Wi-Fi HTTP + Pure Rust ADB Bridge)**: Real-time PC interaction replaces Firebase sync with a toggleable on-device **Local Wi-Fi HTTP Server** plus an exportable dependency-free **Pure Rust PC CLI** supporting both Wi-Fi HTTP telemetry/control and ADB launch/force-stop recovery.

### 1. Overview & Core Concept

-   **What It Does**: Provides instant, real-time Windows Task Manager-style inspection of running Android apps, RAM/CPU/thermal/storage telemetry, urgent threshold notifications, Android Device Controls power-menu integration, and real-time PC desktop control over local Wi-Fi or USB ADB—with zero external cloud servers or accounts.
-   **Target Audience / Persona**: Android power users and developers who want fast, private, zero-login system monitoring on their phone and live terminal control from their PC.
-   **Key Value**: Eliminates cloud latency, Google Play/Firebase auth failures, and internet dependency while keeping real-time PC-to-phone interactivity over the local network.

### 2. User Experience & Visual Design

-   **Key User Flows**:
    1.  **Instant Launch**: Opening TaskPulse lands immediately on the **Processes** tab with live memory, process category badges, search/sort controls, and one-tap **Trim Cached** actions.
    2.  **Performance & Alerts**: Switching to **Performance** reveals live sparklines and hardware cards; **Alerts** manages DataStore-backed threshold rules (RAM, CPU, Temp) and scheduled sweep deadlines using `AlarmManager` + local notifications.
    3.  **Local PC Bridge**: On the **PC Bridge** tab, users toggle **Local Wi-Fi HTTP Bridge** on/off, view their local Wi-Fi IP (`http://<device-ip>:8765`), copy the per-session security token, inspect live connected bridge status, or export the updated **Pure Rust PC Crate** (`Cargo.toml`, `src/main.rs`, `README.md`).
-   **Visual Identity & Theme**:
    -   *Aesthetic Direction*: Precision dark/light system telemetry cockpit inspired by Windows Task Manager and industrial hardware monitors.
    -   *Color Palette & Mood*: Deep slate-obsidian surfaces (`#0B0F14`, `#121821`) paired with electric cyan (`#38BDF8`) and semantic telemetry indicators (nominal green, elevated amber, critical crimson), with full light-mode parity (`#F4F6FA` / `#FFFFFF`) via the top-bar theme toggle.
    -   *Typography & Hierarchy*: **Space Grotesk** display/titles, **Inter** UI labels, and **JetBrains Mono** tabular metrics (`sp`-scaled).
    -   *Component Styling & Layout*: Hairline-bordered `Surface` panels, interactive `FilterChip` selectors, `ModalBottomSheet` process inspector, adaptive `NavigationBar` / `NavigationRail`, and `48.dp` minimum touch targets across all controls.
-   **Interactive Feedback & Motion**: Smooth snackbar confirmations for background trims, Wi-Fi bridge start/stop, token regeneration, and immediate UI refreshes whenever the PC triggers a remote HTTP action.

### 3. Key Product Decisions & Trade-Offs

-   **Decision 1: Removing All Cloud & Auth Infrastructure**
    -   *Chosen Approach*: Strip Firebase Auth, Firestore, Credential Manager, Google Services plugin, and the login screen entirely.
    -   *Why*: Makes the APK lighter, faster to launch, completely private, and immune to network or credential errors.
    -   *Alternatives Considered*: Keeping an offline-cached Firestore mode—rejected because the user explicitly requested removing Firebase/cloud features.
-   **Decision 2: DataStore-Backed Rules Without Room**
    -   *Chosen Approach*: Store alert rules, reminder metadata, theme, sampling interval, and bridge port in `PreferencesStore` (DataStore) using deterministic serialization.
    -   *Why*: Matches the user's choice for lightweight settings storage with zero SQLite/KSP overhead or history log bloat.
    -   *Alternatives Considered*: Room SQLite database—unnecessary when no historical logs or relational queries are needed.
-   **Decision 3: Token-Protected Local Wi-Fi HTTP Bridge + Pure Rust `std` Client**
    -   *Chosen Approach*: Run an in-process Kotlin `ServerSocket` HTTP/1.1 listener on a configurable port (`8765` default) when toggled on by the user, protected by a randomly generated per-session `X-TaskPulse-Token` header. Upgrade the exported pure Rust PC companion to communicate directly over `std::net::TcpStream` for Wi-Fi HTTP commands alongside `std::process::Command("adb")` for app launch recovery and `am force-stop`.
    -   *Why*: Delivers true real-time PC-to-Android telemetry and control without Firebase or third-party Rust Cargo dependencies, while ensuring other devices on public/shared Wi-Fi cannot execute commands without the displayed session token.
    -   *Alternatives Considered*: Unauthenticated HTTP listener—unsafe on shared networks; WebSockets—adds protocol complexity without meaningful benefit over fast polling + direct HTTP POST actions.

### 4. Technical Architecture & Data Strategy *(Technical Reference)*

-   **Architecture & Component Diagram**:

```
┌─────────────────────────────────────────────────────────────────────────┐
│                    TaskPulse Android App (100% Local)                   │
│                                                                         │
│  ┌──────────────┐   ┌────────────────┐   ┌───────────────────────────┐  │
│  │  Compose UI  │──▶│ TaskPulse      │──▶│ SystemTelemetryEngine     │  │
│  │  (4 Tabs)    │◀──│ ViewModel      │   │ (RAM/CPU/Temp/Apps/Trim)  │  │
│  └──────────────┘   │ + Pure Reducer │   └────────────▲──────────────┘  │
│                     └───┬────────┬───┘                │                 │
│                         │        │                    │                 │
│          ┌──────────────▼─┐   ┌──▼────────────────────┴──────────────┐  │
│          │ PreferencesStore│   │ LocalWifiBridgeServer (ServerSocket) │  │
│          │ (DataStore)     │   │ GET /api/telemetry, /api/processes   │  │
│          │ • Theme & Rate  │   │ POST /api/trim, /api/refresh         │  │
│          │ • Alert Rules   │   └──────────────────────▲──────────────┘  │
│          │ • Bridge Port   │                          │ Token Auth      │
│          └────────────────┘                          │                 │
└───────────────────────────────────────────────────────┼─────────────────┘
                                                        │ Local Wi-Fi LAN
┌───────────────────────────────────────────────────────▼─────────────────┐
│              Pure Rust PC Companion (std only, Zero Python)             │
│  • Wi-Fi HTTP mode: live `watch`, `status`, `trim`, `refresh`           │
│  • USB/Wi-Fi ADB mode: `launch` recovery, `kill <pkg>` force-stop       │
└─────────────────────────────────────────────────────────────────────────┘
```

-   **Data Model & State**:
    -   **Rust-Inspired Core**: Algebraic `Outcome<T, SystemError>` result handling and immutable `TaskPulseUiState` mutated deterministically via `TaskPulseReducer`.
    -   **Local Models**: `SystemAlertRule` (id, title, metric type, threshold, due timestamp, priority, enabled flag, trigger count, last triggered message) and `LocalBridgeStatus` (running state, LAN IPv4 address, port, session token, last PC request timestamp/action) replace all cloud models.
-   **Interactive Component & State Mapping**:
    -   **Processes Tab**: Search, sort, category chips, system-process toggle, `Trim Cached` action, and process bottom-sheet (`End Background`, `Open App Info`, `Copy Rust ADB Command`).
    -   **Performance Tab**: Live 60-sample canvas sparklines and hardware summary tiles driven by the ViewModel polling loop.
    -   **Alerts Tab**: Notification runtime permission prompt, create/toggle/delete DataStore-backed rules, `Test Alert` button, and `AlarmManager` deadline scheduling.
    -   **PC Bridge Tab**: Start/Stop **Local Wi-Fi HTTP Bridge** switch, port selector (`8765` / `9090`), LAN endpoint + token copy & regenerate controls, theme & sampling chips, and **Export Rust PC Crate** share sheet.
-   **Key Sequences & Integrations**:
    -   **Quick Launch**: Android Device Controls (`ControlsProviderService`) and Quick Settings `TileService` remain wired locally to `SystemTelemetryEngine` and `MainActivity`.
    -   **Local Network Permissions**: `ACCESS_WIFI_STATE` (install-time normal permission) added alongside `INTERNET` and `ACCESS_NETWORK_STATE` to read the active Wi-Fi IPv4 address cleanly on-device.
