<div align="center">

<img src="app/src/main/res/drawable/crossboard_icon_choc_white_1795864318106.jpg" width="112" height="112" alt="CrossBoard App Icon" />

# CrossBoard for Android

**Local-first Android-to-PC bridge aiming to outperform KDE Connect and Microsoft Phone Link on clipboard sharing, file transfer, remote control, and screen casting.**

<p>
  <a href="https://github.com/Akash23q2/crossboard_app/releases/tag/android">
    <img src="https://img.shields.io/badge/Download_APK-GitHub_Releases-2EA043?style=for-the-badge&logo=android&logoColor=white" alt="Download CrossBoard APK" />
  </a>
  <a href="https://github.com/Akash23q2/CrossBoard">
    <img src="https://img.shields.io/badge/PC_Server-Windows_%7C_Linux_%7C_macOS-2563EB?style=for-the-badge&logo=github&logoColor=white" alt="CrossBoard PC Server" />
  </a>
</p>

<p>
  <img src="https://img.shields.io/badge/Android-7.0%2B_(API_24--36)-18181B?style=flat-square&logo=android&logoColor=3DDC84" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack_Compose-18181B?style=flat-square&logo=kotlin&logoColor=7F52FF" alt="Kotlin & Jetpack Compose" />
  <img src="https://img.shields.io/badge/Material_3-Dynamic_You-18181B?style=flat-square&logo=materialdesign&logoColor=60A5FA" alt="Material 3" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-18181B?style=flat-square" alt="MIT License" /></a>
</p>

<p>
  <a href="#preview">Preview</a> &nbsp;&bull;&nbsp;
  <a href="#download-apk">Download</a> &nbsp;&bull;&nbsp;
  <a href="#pc-server">PC Server</a> &nbsp;&bull;&nbsp;
  <a href="#features">Features</a> &nbsp;&bull;&nbsp;
  <a href="#quick-start">Quick Start</a> &nbsp;&bull;&nbsp;
  <a href="#documentation">Docs</a>
</p>

</div>

---

## Preview

<p align="center">
  <a href="docs/assets/screenshots/clipboard_sync.jpg"><img src="docs/assets/screenshots/clipboard_sync.jpg" width="155" alt="Bidirectional Clipboard Sync" /></a>
  <a href="docs/assets/screenshots/trackpad_control.jpg"><img src="docs/assets/screenshots/trackpad_control.jpg" width="155" alt="Multi-Touch Trackpad and Gestures" /></a>
  <a href="docs/assets/screenshots/quick_actions.jpg"><img src="docs/assets/screenshots/quick_actions.jpg" width="155" alt="Volume, Brightness, Media Controls and Quick Actions" /></a>
  <a href="docs/assets/screenshots/file_browser.jpg"><img src="docs/assets/screenshots/file_browser.jpg" width="155" alt="Remote File Browser and Multi-File Upload" /></a>
  <a href="docs/assets/screenshots/settings_appearance.jpg"><img src="docs/assets/screenshots/settings_appearance.jpg" width="155" alt="Material You Themes, Permissions and Setup Guide" /></a>
</p>

<p align="center">
  <sub><strong>Clipboard Sync</strong> &nbsp;&middot;&nbsp; <strong>Trackpad &amp; Gestures</strong> &nbsp;&middot;&nbsp; <strong>Actions &amp; Media</strong> &nbsp;&middot;&nbsp; <strong>File Browser</strong> &nbsp;&middot;&nbsp; <strong>Themes &amp; Setup</strong></sub><br />
  <sub><em>Tap any screenshot to view full resolution.</em></sub>
</p>

---

## Download APK

Get the latest pre-built Android APK from GitHub Releases — no account, no cloud relay, no telemetry:

<p>
  <a href="https://github.com/Akash23q2/crossboard_app/releases/tag/android">
    <img src="https://img.shields.io/badge/Download_APK-Latest_Android_Release-16A34A?style=for-the-badge&logo=android&logoColor=white" alt="Download CrossBoard Android Release" />
  </a>
</p>

Release page: **[`crossboard_app/releases/tag/android`](https://github.com/Akash23q2/crossboard_app/releases/tag/android)** *(download the `.apk` asset under **Assets**)*.

> [!IMPORTANT]
> **Having trouble installing the APK?**
> Because CrossBoard is sideloaded directly from GitHub rather than the Google Play Store, Google Play Protect may warn about or block the install.
> **Temporarily disable Google Play Protect** (*Play Store → Profile icon → Play Protect → Settings → turn off "Scan apps with Play Protect"*), install `crossboard.apk`, and turn Play Protect right back on afterward.

---

## PC Server

CrossBoard Android pairs with the lightweight desktop server for **Windows, Linux, and macOS**:

<p>
  <a href="https://github.com/Akash23q2/CrossBoard">
    <img src="https://img.shields.io/badge/Akash23q2%2FCrossBoard-Open_PC_Server_Repo-1D4ED8?style=for-the-badge&logo=github&logoColor=white" alt="Open CrossBoard PC Server Repository" />
  </a>
</p>

Repository: **[https://github.com/Akash23q2/CrossBoard](https://github.com/Akash23q2/CrossBoard)**

Start the server on your PC first, then connect over your local Wi-Fi or a self-hosted Cloudflare tunnel in seconds.

---

## Why CrossBoard?

- **Zero accounts, zero cloud lock-in** — 100% peer-to-peer over your local Wi-Fi or your own HTTPS/WSS Cloudflare tunnel.
- **No OEM gatekeeping** — Full-screen and per-app casting plus background clipboard sync work on any Android 7.0+ phone, not just Samsung or Surface devices.
- **Built for real-world networks** — Finds your PC even on restricted Wi-Fi via dual-layer UDP + subnet scanning and keeps your paired session alive across network switches until explicitly revoked by the server.

---

## Features

### Clipboard & Notifications
- **Bidirectional Clipboard Sync** — Push and pull text instantly between phone and PC, including Android 10+ background clipboard capture triggered straight from desktop hotkeys.
- **Real-Time Notification Mirroring** — Forward phone notifications to your desktop and receive desktop alerts back on your phone.

### Remote Input & Media
- **Multi-Touch WebSocket Trackpad** — Low-latency cursor control with single-finger move, tap-to-click, drag, two-finger scroll/right-click, concurrent 3- and 4-finger swipe gestures, live UTF-8 keyboard, and immersive fullscreen mode.
- **Live Media & Quick Actions** — Real-time desktop volume and brightness sliders, playback controls, and one-tap OS-aware shortcut macros.

### Files & Casting
- **Remote File Browser & Multi-File Upload** — Browse shared desktop folders and nested subfolders, stream downloads directly to `Downloads/CrossBoard`, and select multiple files at once to upload via Android's built-in picker with zero broad storage permissions.
- **Full-Screen & Per-App Casting (`scrcpy`)** — Mirror your entire phone display or launch any individual Android app in a virtual desktop window in portrait or landscape, with screen-off mode to save battery.

### Security & Polish
- **Hardware-Encrypted Sessions** — Versioned JWT credentials stored with Android Keystore AES-256-GCM encryption; sessions persist across Wi-Fi/network changes until the server rejects or revokes the token.
- **Material You Design** — 100% Jetpack Compose with Material 3, Android 12+ dynamic wallpaper theming, and 6 hand-tuned color palettes.

---

## Quick Start

1. **Run the PC Server** — Set up the desktop companion from [Akash23q2/CrossBoard](https://github.com/Akash23q2/CrossBoard).
2. **Install the APK** — Download the APK from [GitHub Releases](https://github.com/Akash23q2/crossboard_app/releases/tag/android) on your Android device *(temporarily disable Play Protect if blocked)*.
3. **Pair in One Scan** — Open CrossBoard, tap **Scan** to read the desktop QR code or auto-discover your PC on Wi-Fi, and approve pairing.
4. **Enable Background Sync** — Keep the foreground bridge active (and optionally grant notification access in **Settings**) for effortless two-way clipboard and notification sync.

---

## Build from Source

<details>
<summary><strong>Click to expand Gradle &amp; Release Build Instructions</strong></summary>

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

# Or build a single artifact
bash appbuild_script.sh aab
bash appbuild_script.sh apk
```

</details>

---

## Documentation

Deep-dive protocol specs and architecture guides live in **[docs/](docs/README.md)**:

- **[Architecture](docs/ARCHITECTURE.md)** — App topology, background clipboard capture, foreground service, and theming
- **[Pairing & JWT Protocol](docs/PAIRING_JWT_PROTOCOL.md)** — Pairing handshake, QR formats, Keystore encryption, and token revocation
- **[Subnet Discovery Protocol](docs/SUBNET_DISCOVERY_PROTOCOL.md)** — Dual-layer UDP/HTTP discovery, DHCP IP self-healing, and pairing gate
- **[Bridge & API Spec](docs/BRIDGE_AND_API_SPEC.md)** — HTTP/WebSocket endpoint contracts and least-privilege permissions overview
- **[Build & Release](docs/BUILD_AND_RELEASE.md)** — Build variants, Robolectric test suite, R8 optimization, and signing workflow

---

<div align="center">
  <sub>Released under the <a href="LICENSE">MIT License</a> &nbsp;&middot;&nbsp; Companion PC Server: <a href="https://github.com/Akash23q2/CrossBoard">Akash23q2/CrossBoard</a></sub>
</div>
