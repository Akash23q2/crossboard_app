<p align="center">
  <img src="app/src/main/res/drawable/crossboard_icon_choc_white_1795864318106.jpg" width="120" height="120" alt="CrossBoard App Icon" />
</p>

<h1 align="center">CrossBoard for Android</h1>

<p align="center">
  <strong>Local-first, bidirectional Android-to-desktop bridge built to outperform KDE Connect and Microsoft Phone Link on clipboard sync, casting, remote control, discovery, and security.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024--36)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android API 24+" />
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Auth-Versioned%20JWT%20%2B%20AES--256--GCM-1F2937?style=flat-square" alt="JWT + Keystore" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-0F766E?style=flat-square" alt="MIT License" /></a>
</p>

<p align="center">
  <a href="#screenshots">Screenshots</a> &bull;
  <a href="#feature-map">Feature Map</a> &bull;
  <a href="#crossboard-vs-kde-connect-vs-microsoft-phone-link">Comparison</a> &bull;
  <a href="#architecture">Architecture</a> &bull;
  <a href="#engineering-highlights">Engineering Highlights</a> &bull;
  <a href="#project-structure">Project Structure</a> &bull;
  <a href="#build-and-release">Build &amp; Release</a> &bull;
  <a href="docs/README.md">Docs</a>
</p>

---

CrossBoard turns any Android phone and desktop computer into a unified workspace with zero cloud accounts, zero vendor lock-in, and zero telemetry. By combining an outbound authenticated HTTP/WebSocket client with an embedded background HTTP bridge and UDP discovery responder inside an Android Foreground Service, CrossBoard delivers reliable two-way automation on any Wi-Fi network or remote Cloudflare tunnel.

## Screenshots

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/clipboard_sync.jpg" alt="Bidirectional Clipboard Sync" width="100%" /><br />
      <strong>Clipboard Sync</strong><br />
      <sub>Pull and push clipboards over LAN or tunnel with live server status</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/quick_actions.jpg" alt="Quick Actions and Media Controls" width="100%" /><br />
      <strong>Quick Actions &amp; Media</strong><br />
      <sub>Live desktop volume, brightness, playback, and shortcut macros</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/remote_cast.jpg" alt="Remote Screen and App Casting" width="100%" /><br />
      <strong>Remote Cast (scrcpy)</strong><br />
      <sub>Full-screen or single-app casting with screen-off mode</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/app_cast_picker.jpg" alt="Per-App Casting Picker" width="100%" /><br />
      <strong>Per-App Virtual Display</strong><br />
      <sub>Search and stream any installed Android app to your desktop</sub>
    </td>
  </tr>
</table>

---

## Feature Map

```mermaid
%%{init: {'theme': 'base', 'flowchart': {'curve': 'basis', 'nodeSpacing': 26, 'rankSpacing': 52}, 'themeVariables': {'lineColor': '#94A3B8', 'fontFamily': 'Inter, system-ui, sans-serif'}}}%%
flowchart LR
    CB(["CrossBoard Android"]):::brand

    CB --> Sync("Clipboard & Notifications"):::amberHead
    CB --> Input("Remote Input & Macros"):::indigoHead
    CB --> Files("Files & Casting"):::tealHead
    CB --> Net("Discovery & Security"):::violetHead
    CB --> UX("Background & Design"):::roseHead

    Sync --> S1("Two-Way Pull & Push Clipboard"):::amberLeaf
    Sync --> S2("Android 10+ Silent Background Capture"):::amberLeaf
    Sync --> S3("Real-Time Notification Mirroring"):::amberLeaf

    Input --> I1("Multi-Touch WebSocket Trackpad"):::indigoLeaf
    Input --> I2("Fullscreen Immersive Trackpad Mode"):::indigoLeaf
    Input --> I3("Live UTF-8 Keyboard & OS Quick Actions"):::indigoLeaf

    Files --> F1("Remote Desktop Directory Browser"):::tealLeaf
    Files --> F2("Streaming Downloads via MediaStore"):::tealLeaf
    Files --> F3("Zero-Permission Uploads via SAF"):::tealLeaf
    Files --> F4("Full-Screen & Per-App scrcpy Casting"):::tealLeaf

    Net --> N1("Dual-Layer UDP + /24 HTTP Subnet Scan"):::violetLeaf
    Net --> N2("Auto DHCP IP Self-Healing + QR Pairing"):::violetLeaf
    Net --> N3("Cloudflare HTTPS/WSS Tunnel Support"):::violetLeaf
    Net --> N4("Versioned JWT + Keystore AES-256-GCM"):::violetLeaf

    UX --> U1("Live Connection Status & Reconnect Alerts"):::roseLeaf
    UX --> U2("One-Tap Exit Foreground Service"):::roseLeaf
    UX --> U3("Material You Monet + 6 Custom Palettes"):::roseLeaf

    classDef brand fill:#5D3A29,stroke:#3E2519,stroke-width:2px,color:#FFFFFF,font-weight:bold
    classDef amberHead fill:#FEF3C7,stroke:#D97706,stroke-width:1.5px,color:#78350F,font-weight:bold
    classDef amberLeaf fill:#FFFBEB,stroke:#F59E0B,stroke-width:1px,color:#451A03
    classDef indigoHead fill:#E0E7FF,stroke:#4F46E5,stroke-width:1.5px,color:#312E81,font-weight:bold
    classDef indigoLeaf fill:#EEF2FF,stroke:#818CF8,stroke-width:1px,color:#1E1B4B
    classDef tealHead fill:#CCFBF1,stroke:#0D9488,stroke-width:1.5px,color:#134E4A,font-weight:bold
    classDef tealLeaf fill:#F0FDFA,stroke:#2DD4BF,stroke-width:1px,color:#042F2E
    classDef violetHead fill:#F3E8FF,stroke:#7C3AED,stroke-width:1.5px,color:#4C1D95,font-weight:bold
    classDef violetLeaf fill:#FAF5FF,stroke:#A78BFA,stroke-width:1px,color:#2E1065
    classDef roseHead fill:#FFE4E6,stroke:#E11D48,stroke-width:1.5px,color:#881337,font-weight:bold
    classDef roseLeaf fill:#FFF1F2,stroke:#FB7185,stroke-width:1px,color:#4C0519
```

---

## CrossBoard vs. KDE Connect vs. Microsoft Phone Link

| Capability | CrossBoard | KDE Connect | Microsoft Phone Link |
| --- | --- | --- | --- |
| **Account & Cloud Requirement** | **None.** 100% peer-to-peer LAN or self-hosted tunnel | None (LAN only) | Requires Microsoft account and cloud relay |
| **Desktop OS Support** | **Windows, Linux, macOS** (HTTP/WS bridge) | Linux, Windows, macOS | Windows 10/11 only |
| **Android 10+ Background Clipboard** | **Works out of the box** via translucent focus trampoline + notification fallback | Broken on Android 10+ unless patched via `adb` `READ_LOGS` | OEM-restricted (Samsung / Honor / Surface) with cloud delay |
| **Per-App & Full-Screen Casting** | **Any Android device** via `scrcpy` (portrait/landscape + screen-off mode) | Not built in | Locked to select OEM partnerships (Samsung, Surface, Honor, OnePlus) |
| **Discovery on Restricted Wi-Fi** | **Dual-layer:** UDP/45454 broadcast + 48-worker `/24` HTTP sweep | UDP multicast/broadcast only (frequently fails on office/hotel Wi-Fi) | Cloud-mediated; requires Microsoft sign-in and Bluetooth/Wi-Fi |
| **Remote Access Outside LAN** | **Native HTTPS / WSS Cloudflare Tunnel** support | Not supported natively | Cloud-dependent; no self-hosted tunnel option |
| **DHCP IP Change Recovery** | **Automatic bidirectional IP self-healing** using paired JWT verification | Requires re-broadcast discovery on same subnet | Handled via Microsoft cloud servers |
| **Trackpad & Desktop Macros** | **Dedicated WebSocket (`/ws`)** multi-touch trackpad, immersive fullscreen mode, live keyboard, built-in Quick Action hotkeys | Basic touchpad; custom desktop actions require manual shell commands | No desktop trackpad or remote hotkey macro deck |
| **Remote Desktop File Browser** | **Direct remote filesystem browsing** (JSON + HTML), 180s streaming downloads to `Downloads/CrossBoard`, zero-permission SAF uploads | SFTP mount / push-file plugin (setup-heavy on Windows) | Limited photo/file drag-drop; no full remote directory browser |
| **Auth & Instant Revocation** | **Versioned JWT (`ver`)** + hardware **Android Keystore AES-256-GCM**; bumping server version revokes all old tokens on the very next call | Device-level TLS certs; manual per-device unpairing | Tied to Microsoft account session |
| **Storage Permissions** | **Zero broad storage permissions** (`MediaStore` + `OpenDocument`) | Requests broad file access for filesystem plugins | Requires OEM system-level privileged integration |
| **UI & Footprint** | **100% Jetpack Compose + Material 3**, Material You Monet + 6 custom accent palettes, R8-shrunk release build | Legacy Android Views UI | Heavy background services and Windows shell coupling |

### Why CrossBoard Wins in Daily Use

1. **No OEM Gatekeeping or Cloud Dependency**: Microsoft Phone Link locks its best features (app streaming, instant clipboard) behind Samsung/Surface OEM deals and a mandatory Microsoft account. CrossBoard runs identically on every Android 7.0+ device with zero external accounts.
2. **Solves Android 10+ Clipboard Restrictions Properly**: KDE Connect users have struggled for years with Android 10+ blocking background clipboard reads. CrossBoard handles this natively with a zero-animation translucent focus window and automatic notification fallback—no `adb` permission hacks required.
3. **Discovers Servers Where Multicast Dies**: When a router isolates UDP broadcasts, KDE Connect goes blind. CrossBoard falls back seamlessly to a bounded 48-worker `/24` HTTP `/discover` sweep and also supports HTTPS/WSS Cloudflare tunnels when your phone is on cellular data.
4. **Built-In `scrcpy` App & Screen Casting**: Launch a full display mirror or stream a single Android app in portrait or landscape with the phone screen turned off to save battery—all synced automatically with cached WebP app icons.

---

## Core Capabilities Breakdown

| Feature | Implementation Highlights |
| --- | --- |
| **Bidirectional Clipboard Sync** | Pull/push clipboards from Android, or trigger `Alt+C` / `Alt+V` from desktop directly against the phone's embedded `DeviceHttpServer`. |
| **Multi-Touch Trackpad & Keyboard** | Low-latency WebSocket (`/ws`) input with single-finger cursor movement, tap-to-click, two-finger scroll/right-click, drag, live UTF-8 typing, and immersive fullscreen trackpad mode. |
| **Desktop Quick Actions** | One-tap OS-aware desktop shortcut macros (copy/paste, window switching, desktop show/hide, terminal/lock triggers) sent as WebSocket `hotkey` frames. |
| **Remote File Browser** | Browse desktop directories (dual JSON and HTML parser), stream downloads straight to `Downloads/CrossBoard/` via `MediaStore`, and upload files via zero-permission Storage Access Framework (`OpenDocument`). |
| **Notification Mirroring** | Real-time forwarding of Android notifications to desktop via `NotificationListenerService`, plus inbound desktop-to-phone notification support. |
| **App & Screen Casting (`scrcpy`)** | Full-screen or per-app virtual display casts with portrait/landscape and screen-off controls, automatic installed-app sync, and `adb_not_connected` diagnostics. |
| **Background Status & Alerts** | Persistent foreground notification displaying live `Server connected` / `Server disconnected` status, one-tap `Exit` shutdown, and automatic reconnect notifications. |
| **Material You & Accent Schemes** | Dynamic wallpaper colors (Monet on Android 12+) plus 6 curated Material 3 tonal palettes (`Chocolate`, `Ocean`, `Forest`, `Amethyst`, `Sunset`, `Slate`). |

---

## Architecture

CrossBoard separates reactive UI state (`CrossBoardViewModel`) from dual-direction transport (`CrossBoardClient` outbound, `DeviceHttpServer` + `UdpDiscoveryResponder` inbound inside `CrossBoardServerService`).

```mermaid
%%{init: {'theme': 'base', 'flowchart': {'curve': 'basis'}, 'themeVariables': {'lineColor': '#64748B', 'fontFamily': 'Inter, system-ui, sans-serif'}}}%%
flowchart LR
    subgraph Android["Android Client (CrossBoard)"]
        direction TB
        UI("Jetpack Compose UI\nClipboard | Trackpad | Actions | Files | Settings"):::uiNode
        VM("CrossBoardViewModel\nStateFlow + Coroutines"):::vmNode
        Keystore("SecureTokenStore\nAndroid Keystore AES-256-GCM"):::secNode
        Client("CrossBoardClient\nOkHttp3 + JWT Interceptor + WebSocket"):::netNode
        Scanner("SubnetScanner\nUDP/45454 + 48-Worker /24 Sweep"):::netNode

        subgraph Service["CrossBoardServerService (Foreground)"]
            HTTP("DeviceHttpServer\nPort 80 / 8081"):::bgNode
            UDP("UdpDiscoveryResponder\nUDP 45454 (RFC-1918 only)"):::bgNode
            Monitor("Connection Health Monitor\nLive Notification + Alerts"):::bgNode
            Trampoline("TransparentClipboardReaderActivity\nAndroid 10+ Focus Capture"):::amberNode
        end

        Notif("NotificationListenerService\nSystem Notification Bridge"):::roseNode
    end

    subgraph Desktop["Desktop CrossBoard Server"]
        API("HTTP & WS Server (:8080)"):::pcCore
        OS("OS Clipboard & Input"):::pcLeaf
        FS("Shared Filesystem"):::pcLeaf
        Cast("ADB / scrcpy"):::pcLeaf
    end

    UI <--> VM
    VM <--> Keystore
    VM --> Client
    VM --> Scanner
    VM <--> Service
    Notif --> Client

    Client <-->|"HTTP + WS /ws\nBearer JWT"| API
    Scanner -.->|"UDP 45454 + GET /discover"| API
    API <-->|"POST /postclipboard\nGET /getclipboard"| HTTP
    API -.->|"UDP 45454 Probe"| UDP

    API --> OS
    API --> FS
    API --> Cast

    style Android fill:#FAF7F5,stroke:#8B5A3C,stroke-width:1.5px,color:#3E2519
    style Service fill:#EFF6FF,stroke:#3B82F6,stroke-width:1.5px,color:#1E3A8A
    style Desktop fill:#F0FDF4,stroke:#16A34A,stroke-width:1.5px,color:#14532D

    classDef uiNode fill:#5D3A29,stroke:#3E2519,stroke-width:1.5px,color:#FFFFFF
    classDef vmNode fill:#E0E7FF,stroke:#4F46E5,stroke-width:1.5px,color:#1E1B4B
    classDef secNode fill:#F3E8FF,stroke:#7C3AED,stroke-width:1.5px,color:#3B0764
    classDef netNode fill:#E0F2FE,stroke:#0284C7,stroke-width:1.5px,color:#0C4A6E
    classDef bgNode fill:#DBEAFE,stroke:#2563EB,stroke-width:1px,color:#1E3A8A
    classDef amberNode fill:#FEF3C7,stroke:#D97706,stroke-width:1.5px,color:#78350F
    classDef roseNode fill:#FFE4E6,stroke:#E11D48,stroke-width:1px,color:#881337
    classDef pcCore fill:#15803D,stroke:#14532D,stroke-width:1.5px,color:#FFFFFF
    classDef pcLeaf fill:#DCFCE7,stroke:#22C55E,stroke-width:1px,color:#14532D
```

---

## Engineering Highlights

### 1. Zero-Interruption Background Clipboard Capture (Android 10+)

Instead of dragging the full CrossBoard UI to the foreground whenever you press `Alt+V` on your desktop, CrossBoard launches an invisible, no-history trampoline window (`TransparentClipboardReaderActivity`), reads `ClipboardManager.primaryClip` upon focus acquisition, completes an awaiting `CompletableDeferred`, and closes with zero animation. If overlay focus is unavailable, it automatically falls back to an actionable notification (`Allow` / `Deny`).

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'actorBkg': '#EEF2FF', 'actorBorder': '#4F46E5', 'actorTextColor': '#1E1B4B', 'actorLineColor': '#94A3B8', 'signalColor': '#475569', 'signalTextColor': '#1E293B', 'activationBkgColor': '#FEF3C7', 'activationBorderColor': '#D97706', 'noteBkgColor': '#CCFBF1', 'noteBorderColor': '#0D9488', 'noteTextColor': '#134E4A', 'fontFamily': 'Inter, system-ui, sans-serif'}}}%%
sequenceDiagram
    participant PC as Desktop (Alt+V)
    participant Bridge as DeviceHttpServer
    participant Trampoline as TransparentClipboardReaderActivity
    participant Clip as Android ClipboardManager

    rect rgba(224, 242, 254, 0.35)
        PC->>+Bridge: GET /getclipboard
        Bridge->>+Trampoline: Launch translucent no-history window
    end
    rect rgba(254, 243, 199, 0.4)
        Trampoline->>Clip: Read primaryClip on window focus
        Clip-->>Trampoline: Clipboard text
    end
    rect rgba(220, 252, 231, 0.4)
        Trampoline-->>-Bridge: Complete deferred & finish() silently
        Bridge-->>-PC: HTTP 200 text/plain
    end
```

### 2. Dual-Layer Discovery with Pairing Gate

CrossBoard combines a sub-second UDP broadcast (`45454`) with a bounded 48-worker parallel `/24` HTTP sweep (`GET /discover`), strictly confined to private RFC-1918 subnets (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`). Broadcast datagrams never contain JWTs.

```mermaid
%%{init: {'theme': 'base', 'flowchart': {'curve': 'basis'}, 'themeVariables': {'lineColor': '#64748B', 'fontFamily': 'Inter, system-ui, sans-serif'}}}%%
flowchart TD
    Scan(["Scan Local Network"]):::brand --> Phase1("Phase 1: UDP Broadcast on 45454\n~750ms — never transmits JWT in broadcast"):::skyNode
    Phase1 --> Phase2("Phase 2: Parallel /24 HTTP Sweep\n48 workers — GET /discover with Bearer JWT"):::indigoNode
    Phase2 --> Check{"Server verifies\nstored JWT?"}:::amberNode
    Check -- "Valid (HTTP 200)" --> Auto("Badge: Paired\nServer updates phone IP automatically\nTap to connect immediately"):::pairedNode
    Check -- "Unpaired or 401/403" --> Gate("Badge: Pair / Re-pair required\nTap opens PairDeviceDialog via POST /pair"):::gateNode

    classDef brand fill:#5D3A29,stroke:#3E2519,stroke-width:2px,color:#FFFFFF,font-weight:bold
    classDef skyNode fill:#E0F2FE,stroke:#0284C7,stroke-width:1.5px,color:#0C4A6E
    classDef indigoNode fill:#E0E7FF,stroke:#4F46E5,stroke-width:1.5px,color:#312E81
    classDef amberNode fill:#FEF3C7,stroke:#D97706,stroke-width:1.5px,color:#78350F,font-weight:bold
    classDef pairedNode fill:#DCFCE7,stroke:#16A34A,stroke-width:1.5px,color:#14532D
    classDef gateNode fill:#FFEDD5,stroke:#EA580C,stroke-width:1.5px,color:#7C2D12
```

### 3. Versioned JWT Security & Hardware-Backed Storage

- **Instant server-side revocation**: Every paired client holds a server-signed JWT containing a monotonic `ver` claim. Bumping `current_version` on the desktop invalidates old tokens immediately (`HTTP 401`), clearing the local token, closing `/ws`, and opening the pairing dialog.
- **Encrypted at rest**: `SecureTokenStore` encrypts stored JWTs using an **Android Keystore AES-256-GCM** key (`crossboard_jwt_aes_key`, 128-bit GCM tag, fresh IV per write).

---

## Project Structure

```text
.
├── app/
│   ├── build.gradle.kts                          # Release R8 minification, resource shrinking, signing configs
│   ├── proguard-rules.pro                        # Production keep rules (OkHttp, CameraX, ZXing, Compose)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml               # Services, translucent reader activity, least-privilege permissions
│       │   ├── java/com/example/
│       │   │   ├── MainActivity.kt               # Edge-to-edge Compose host & runtime permission flow
│       │   │   ├── camera/                       # QrScannerDialog (CameraX + ZXing)
│       │   │   ├── data/                         # Models, PreferencesManager, SecureTokenStore, AppRepository
│       │   │   ├── network/                      # CrossBoardClient, DeviceHttpServer, SubnetScanner, UdpDiscoveryResponder
│       │   │   ├── service/                      # Foreground service, BridgeManager, NotificationListener, OverlayManager
│       │   │   └── ui/
│       │   │       ├── CrossBoardViewModel.kt    # Reactive UI state & action orchestration
│       │   │       ├── TransparentClipboardReaderActivity.kt
│       │   │       ├── cast/                     # scrcpy cast controls & ADB diagnostics
│       │   │       ├── components/               # Pairing, Subnet Scan, Bridge Settings, Permissions dialogs
│       │   │       ├── sections/                 # Clipboard, Remote, Quick Actions, Files, Settings tabs
│       │   │       ├── theme/                    # Material You Monet + 6 static accent schemes
│       │   │       └── trackpad/                 # Multi-touch gesture surface & fullscreen trackpad
│       │   └── res/                              # Adaptive launcher icons, monochrome notification icon, strings
│       └── test/java/com/example/                # JVM & Robolectric unit tests (Bridge, JWT, Discovery, File Browser)
├── docs/                                         # Curated architecture, protocol, API, and build documentation
├── appbuild_script.sh                            # Automated signed Release AAB/APK build script
└── LICENSE
```

---

## Build and Release

### Requirements

- JDK 17+
- Android SDK (`compileSdk = 36`, `minSdk = 24`, `targetSdk = 36`)
- Gradle (`gradle` in `PATH` or `./gradlew`)

### Debug Build & Unit Tests

```bash
# Build debug APK
gradle :app:assembleDebug

# Run JVM + Robolectric unit tests
gradle :app:testDebugUnitTest
```

### Signed Production Release Build (AAB + APK)

CrossBoard ships with R8 code shrinking, resource shrinking, and `isDebuggable = false` pre-configured for the `release` build type. Run the included script to auto-generate an upload keystore on first run (or load existing credentials) and build signed production artifacts:

```bash
# Build both signed Release AAB (Play Store) and Release APK
bash appbuild_script.sh

# Or build a single artifact
bash appbuild_script.sh aab
bash appbuild_script.sh apk
```

Outputs:
- `app/build/outputs/bundle/release/app-release.aab`
- `app/build/outputs/apk/release/app-release.apk`

See [docs/BUILD_AND_RELEASE.md](docs/BUILD_AND_RELEASE.md) for CI signing variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) and keystore backup instructions.

---

## Documentation

All technical specifications live in [docs/](docs/README.md):

| Guide | Description |
| --- | --- |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Component topology, background clipboard focus capture, foreground service monitor, and theming |
| [docs/PAIRING_JWT_PROTOCOL.md](docs/PAIRING_JWT_PROTOCOL.md) | `POST /pair` handshake, QR payload formats, Keystore AES-256-GCM storage, and `401` revocation |
| [docs/SUBNET_DISCOVERY_PROTOCOL.md](docs/SUBNET_DISCOVERY_PROTOCOL.md) | Bidirectional UDP/45454 + `/24` HTTP discovery, DHCP IP updates, and pairing gate |
| [docs/BRIDGE_AND_API_SPEC.md](docs/BRIDGE_AND_API_SPEC.md) | Full Android bridge and desktop HTTP/WebSocket endpoint contract plus permissions matrix |
| [docs/BUILD_AND_RELEASE.md](docs/BUILD_AND_RELEASE.md) | Build variants, Robolectric test suite, R8 release optimization, and signing workflow |

---

## License

Released under the [MIT License](LICENSE).
