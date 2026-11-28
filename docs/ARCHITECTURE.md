# Architecture

CrossBoard is a bidirectional local-network companion client for Android built with Kotlin, Jetpack Compose, Material 3, OkHttp, and raw POSIX-style JVM sockets (`ServerSocket` and `DatagramSocket`). Unlike one-way remote apps, CrossBoard runs both an **outbound client** (HTTP + WebSocket to the desktop server) and an **embedded inbound bridge** (HTTP server + UDP responder inside an Android Foreground Service) so the desktop can push clipboards, pull clipboards, and discover the phone seamlessly even when the main UI is closed.

## High-Level System Topology

```mermaid
flowchart TB
    subgraph Android["Android Device (CrossBoard App)"]
        direction TB
        UI["Jetpack Compose UI\nMainActivity + 5 Sections + Immersive Trackpad"]
        VM["CrossBoardViewModel\nStateFlow + Coroutine Orchestration"]
        Store["PreferencesManager + SecureTokenStore\nAndroid Keystore AES-256-GCM"]
        Client["CrossBoardClient\nOkHttp3 + Global JWT Interceptor + WebSocket"]
        Scanner["SubnetScanner\nUDP/45454 + Bounded 48-Worker /24 Sweep"]

        subgraph BG["Background Bridge Process"]
            Svc["CrossBoardServerService\nForeground Service (connectedDevice | dataSync)"]
            Bridge["CrossBoardBridgeManager\nLifecycle + Health Monitor + Notifications"]
            HTTP["DeviceHttpServer\nEmbedded ServerSocket (Port 80 / 8081)"]
            UDP["UdpDiscoveryResponder\nUnicast RFC-1918 Responder (UDP 45454)"]
            NotifSvc["CrossBoardNotificationListenerService\nSystem Notification Forwarding"]
            ClipAct["TransparentClipboardReaderActivity\nTranslucent Zero-Disruption Focus Window"]
        end
    end

    subgraph Desktop["Desktop CrossBoard Server (LAN / Tunnel)"]
        API["HTTP & WebSocket API\nPort 8080 (or Cloudflare Tunnel)"]
        PCClip["OS Clipboard + Input Injection\n(Mouse / Keyboard / Hotkeys)"]
        FS["Shared Filesystem"]
        Scrcpy["ADB / scrcpy Casting Controller"]
    end

    UI <--> VM
    VM <--> Store
    VM --> Client
    VM --> Scanner
    VM <--> Bridge

    Bridge --> Svc
    Svc --> HTTP
    Svc --> UDP
    Bridge --> ClipAct
    NotifSvc --> Client

    Client <-->|"HTTP + WS /ws\nAuthorization: Bearer JWT"| API
    Scanner -.->|"UDP 45454 + GET /discover"| API
    API <-->|"POST /postclipboard\nGET /getclipboard\nGET /discover"| HTTP
    API -.->|"UDP 45454 Probe"| UDP

    API --> PCClip
    API --> FS
    API --> Scrcpy
```

## Module Breakdown

| Package | Primary Classes | Responsibility |
| --- | --- | --- |
| `com.example` | `MainActivity` | Edge-to-edge Compose host, runtime permission launchers (`POST_NOTIFICATIONS`, `CAMERA`), adaptive navigation bar, and theme wrapper |
| `com.example.data` | `Models`, `PreferencesManager`, `SecureTokenStore`, `AppRepository` | Immutable UI/network models, SharedPreferences persistence, Keystore AES-256-GCM JWT encryption, installed launcher app discovery |
| `com.example.network` | `CrossBoardClient`, `DeviceHttpServer`, `SubnetScanner`, `UdpDiscoveryResponder`, `NetworkUtils` | Authenticated OkHttp/WebSocket client, lightweight embedded HTTP server, dual-layer LAN discovery, RFC-1918 subnet utilities |
| `com.example.service` | `CrossBoardServerService`, `CrossBoardBridgeManager`, `CrossBoardNotificationListenerService`, `OverlayNotificationManager`, `ClipboardActionReceiver` | Persistent foreground service, background health monitor, notification mirroring, connection state alerts, floating overlay fallback |
| `com.example.camera` | `QrScannerDialog` | CameraX + ZXing QR decoder for one-scan server URL and pairing code setup |
| `com.example.ui` | `CrossBoardViewModel`, `TransparentClipboardReaderActivity` | Centralized reactive state (`StateFlow`), clipboard/file/cast/trackpad actions, Android 10+ background clipboard focus reader |
| `com.example.ui.sections` | `ClipboardSection`, `RemoteControlSection`, `QuickActionsSection`, `FileBrowserSection`, `SettingsSection` | Primary feature tabs with consistent wide-card responsive layout |
| `com.example.ui.trackpad` | `MultiTouchTrackpadView`, `TrackpadSurface`, `ImmersiveTrackpadScreen` | Low-latency multi-touch gesture recognizer (single-finger cursor, tap-to-click, two-finger scroll/right-click, drag) |
| `com.example.ui.cast` | `CastDialog`, `AdbNotConnectedDialog` | Screen and per-app `scrcpy` launch controls with orientation and screen-off options |
| `com.example.ui.theme` | `Color`, `Theme`, `Type` | Material You dynamic color (Android 12+) plus 6 curated static accent palettes (`Chocolate`, `Ocean`, `Forest`, `Amethyst`, `Sunset`, `Slate`) |

## Zero-Interruption Background Clipboard Capture (Android 10+)

Starting with Android 10 (API 29), the operating system blocks background services from reading `ClipboardManager` unless the app currently owns an active input-focused window. Opening the full app UI every time the user presses `Alt+V` on their desktop would disrupt whatever Android app is currently open.

CrossBoard solves this with a dedicated translucent trampoline activity (`TransparentClipboardReaderActivity`) configured with `Theme.Transparent`, `excludeFromRecents="true"`, `noHistory="true"`, and `taskAffinity=""`.

```mermaid
sequenceDiagram
    participant PC as Desktop Server (Alt+V)
    participant HTTP as DeviceHttpServer
    participant Bridge as CrossBoardBridgeManager
    participant Trampoline as TransparentClipboardReaderActivity
    participant Android as Android ClipboardManager

    PC->>HTTP: GET /getclipboard
    HTTP->>Bridge: onGetClipboardRequested(clientIp)
    Bridge->>Bridge: Create CompletableDeferred<String>
    Bridge->>Trampoline: Start translucent window (FLAG_ACTIVITY_NEW_TASK)
    Trampoline-->>Android: Acquires window focus (invisible overlay)
    Trampoline->>Android: clipboardManager.primaryClip
    Android-->>Trampoline: Clipboard text
    Trampoline->>Bridge: Complete deferred with text
    Trampoline->>Trampoline: finish() + overridePendingTransition(0, 0)
    Bridge-->>HTTP: Return clipboard text (up to 15s wait)
    HTTP-->>PC: HTTP 200 text/plain
```

If Android blocks background activity launches (e.g., when "Display over other apps" is not granted), `CrossBoardBridgeManager` gracefully falls back to a high-priority actionable notification (`Allow` / `Deny`) backed by `ClipboardActionReceiver`, preserving the desktop request until the user approves or the timeout expires.

## Foreground Service & Connection Health Monitor

`CrossBoardServerService` runs with `foregroundServiceType="connectedDevice|dataSync"` and `FOREGROUND_SERVICE_IMMEDIATE`:

1. Starts `DeviceHttpServer` (default configured port, falling back automatically to an unprivileged port such as `8081` when binding port `80` is restricted by Android SELinux policy).
2. Starts `UdpDiscoveryResponder` on UDP port `45454` to answer desktop subnet probes.
3. Maintains a persistent status notification displaying:
   - Title: `CrossBoard running in background`
   - Live connection state: `Server connected` or `Server disconnected`
   - Action: `Exit` (cleanly shuts down the HTTP server, UDP responder, WebSocket, and foreground service).
4. Runs a periodic background health check against the configured desktop server (`GET /health`). When connectivity transitions from disconnected to connected, it updates the ongoing foreground notification and emits a non-intrusive `Server connected` alert on a dedicated notification channel.

## File Transfer Architecture

File browsing, downloading, and uploading use a dedicated OkHttp client (`fileTransferClient`) derived from the primary client so it inherits the exact same JWT authentication interceptor while applying extended 180-second read/write timeouts and unbounded call duration:

- **Dual-format listing (`GET /listfiles`)**: Automatically detects and parses both JSON responses (arrays or wrapped objects with `directories`/`folders`/`files`/`items`/`entries`/`data`) and HTML directory listings (preserving percent-encoded segments and literal `+` characters).
- **Scoped public downloads (`GET /getfile/{path}`)**: Encodes each path segment per RFC 3986 (`%20` instead of `+`) and streams directly into `MediaStore.Downloads` under `Downloads/CrossBoard/` on Android 10+ (zero legacy storage permissions required).
- **Background-safe uploads (`POST /uploadfile?folder=...`)**: Uses Android's zero-permission Storage Access Framework (`ActivityResultContracts.OpenDocument`), copies the selected URI to a sanitized temporary file on `Dispatchers.IO`, uploads with `folder` supplied in both the query string and multipart form field for server compatibility, and removes the temporary file in a `finally` block.

## Adaptive Theming System

CrossBoard supports Material You dynamic colors (`dynamicLightColorScheme` / `dynamicDarkColorScheme`) on Android 12+ and allows users to switch between dynamic wallpaper colors and six static Material 3 tonal schemes (`Chocolate`, `Ocean`, `Forest`, `Amethyst`, `Sunset`, `Slate`) directly from **Settings**, persisted via `PreferencesManager`.
