<p align="center">
  <img src="app/src/main/res/drawable/crossboard_icon_choc_white_1795864318106.jpg" width="120" height="120" alt="CrossBoard App Icon" />
</p>

<h1 align="center">CrossBoard for Android</h1>

<p align="center">
  <strong>Local-first Android companion app for seamless clipboard sync, multi-touch trackpad, media controls, file transfer, notification mirroring, and scrcpy app casting with your PC.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024--36)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android API 24+" />
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-0F766E?style=flat-square" alt="MIT License" /></a>
</p>

<p align="center">
  <a href="#screenshots">Screenshots</a> &bull;
  <a href="#download-apk">Download APK</a> &bull;
  <a href="#pc-server">PC Server</a> &bull;
  <a href="#features">Features</a> &bull;
  <a href="#quick-start">Quick Start</a> &bull;
  <a href="#build-from-source">Build</a> &bull;
  <a href="#documentation">Docs</a>
</p>

---

CrossBoard connects your Android phone directly to your Windows, Linux, or macOS computer over your local Wi-Fi network (or a self-hosted Cloudflare tunnel) with no cloud accounts, no vendor lock-in, and no telemetry.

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

## Download APK

Download the latest pre-built Android APK directly from this repository:

- **Android APK:** [`app/crossboard.apk`](https://github.com/Akash23q2/crossboard_app/blob/main/app/crossboard.apk) (click **Download raw file** on GitHub)

> **Installation Note (Google Play Protect):** Because this APK is sideloaded directly from GitHub rather than the Google Play Store, Google Play Protect may warn about or block installation. If you have difficulty installing the app, **temporarily disable Google Play Protect** (*Play Store -> Profile icon -> Play Protect -> Settings -> turn off "Scan apps with Play Protect"*), install `crossboard.apk`, and re-enable Play Protect afterward.

---

## PC Server

CrossBoard for Android pairs with the companion desktop server for **Windows, Linux, and macOS**:

- **PC Server Repository:** [https://github.com/Akash23q2/CrossBoard](https://github.com/Akash23q2/CrossBoard)

Run the CrossBoard server on your computer first, then pair your phone via QR code or local network discovery.

---

## Features

- **Bidirectional Clipboard Sync** — Push and pull text between Android and your PC, including background clipboard access on Android 10+ triggered directly from desktop hotkeys.
- **Multi-Touch Trackpad & Live Keyboard** — Control your PC mouse and keyboard over low-latency WebSockets with single-finger movement, tap-to-click, drag, two-finger scroll/right-click, concurrent 3- and 4-finger swipe gestures, live UTF-8 typing, and an immersive fullscreen trackpad mode.
- **Quick Actions & Media Controls** — Adjust desktop volume and screen brightness in real time, control media playback, and trigger OS-aware shortcut macros in one tap.
- **Remote File Browser & Multi-File Uploads** — Browse shared desktop folders and nested subfolders, stream downloads straight to `Downloads/CrossBoard`, and pick one or multiple files at once to upload via Android's built-in file picker (no broad storage permissions required).
- **Screen & Per-App Casting (`scrcpy`)** — Mirror your entire Android display or cast any individual installed app to your desktop in portrait or landscape, with an optional screen-off mode to save phone battery.
- **Notification Mirroring** — Forward Android notifications to your desktop in real time and receive desktop alerts back on your phone.
- **Fast Discovery & Remote Tunneling** — Find your PC automatically on local Wi-Fi using UDP broadcast and subnet scanning, pair via QR code, and connect remotely over HTTPS/WSS Cloudflare tunnels.
- **Persistent Encrypted Sessions** — Stores versioned JWT credentials using Android Keystore AES-256-GCM encryption and preserves your paired session across Wi-Fi/network switches unless explicitly revoked by the server.
- **Material You Theming** — Built with Jetpack Compose and Material 3, supporting Android 12+ dynamic wallpaper colors plus 6 built-in color palettes.

---

## Quick Start

1. **Start the PC Server** — Install and run the desktop server from [Akash23q2/CrossBoard](https://github.com/Akash23q2/CrossBoard).
2. **Install the Android App** — Download [`app/crossboard.apk`](https://github.com/Akash23q2/crossboard_app/blob/main/app/crossboard.apk) on your phone (temporarily disable Google Play Protect if needed during installation).
3. **Pair Your Phone** — Open CrossBoard, tap **Scan** to scan the server's QR code or search your local Wi-Fi network, and approve pairing.
4. **Stay Connected** — Enable the background bridge service and optional notification access in **Settings** for two-way clipboard sync and notification mirroring.

---

## Build from Source

### Requirements

- JDK 17+
- Android SDK (`compileSdk = 36`, `minSdk = 24`, `targetSdk = 36`)
- Gradle (`gradle` in `PATH`)

### Debug Build & Unit Tests

```bash
# Build debug APK
gradle :app:assembleDebug

# Run JVM & Robolectric unit tests
gradle :app:testDebugUnitTest
```

### Signed Release Build (AAB + APK)

```bash
# Build both signed Release AAB and Release APK
bash appbuild_script.sh

# Or build a single target
bash appbuild_script.sh aab
bash appbuild_script.sh apk
```

---

## Documentation

Detailed architecture, protocol, and build guides are available in [docs/](docs/README.md):

| Guide | Description |
| --- | --- |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | App components, background clipboard capture, foreground service, and theming |
| [docs/PAIRING_JWT_PROTOCOL.md](docs/PAIRING_JWT_PROTOCOL.md) | Pairing handshake, QR formats, Keystore encryption, and token revocation |
| [docs/SUBNET_DISCOVERY_PROTOCOL.md](docs/SUBNET_DISCOVERY_PROTOCOL.md) | Local Wi-Fi UDP/HTTP discovery, DHCP IP updates, and pairing gate |
| [docs/BRIDGE_AND_API_SPEC.md](docs/BRIDGE_AND_API_SPEC.md) | HTTP/WebSocket endpoint contracts and Android permissions overview |
| [docs/BUILD_AND_RELEASE.md](docs/BUILD_AND_RELEASE.md) | Build variants, Robolectric test suite, R8 optimization, and signing workflow |

---

## License

Released under the [MIT License](LICENSE).
