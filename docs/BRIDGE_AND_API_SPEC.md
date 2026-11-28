# Bridge & API Specification

CrossBoard communicates over two complementary HTTP surfaces plus a full-duplex WebSocket channel:

1. **Android Embedded Bridge (`DeviceHttpServer`)**: Listens on the Android device inside `CrossBoardServerService` so the desktop server can push/pull clipboards, inspect device apps, and discover the phone.
2. **Desktop Server Client (`CrossBoardClient`)**: Calls the desktop CrossBoard server for clipboard operations, file transfers, remote input, notification mirroring, and `scrcpy` casting.

---

## 1. Android Embedded Bridge (`DeviceHttpServer`)

Bound to `0.0.0.0:<listening_port>` (configurable in Bridge Settings; falls back to an unprivileged port such as `8081` if port `80` cannot be bound). Supports CORS preflight (`OPTIONS`) on all routes.

| Method | Path | Content-Type | Description |
| --- | --- | --- | --- |
| `GET` | `/health`, `/`, `/device/info` | `application/json` | Bridge status, `device_name`, `device_ip`, and `listening_port` |
| `GET` / `POST` | `/discover` | `application/json` | LAN discovery announcement including `listening_port` and stored JWT (private RFC-1918 LAN callers only) |
| `POST` | `/postclipboard` | `text/plain; charset=utf-8` | Writes request body to the Android system clipboard (`Alt+C` on desktop) |
| `GET` | `/getclipboard` | `text/plain; charset=utf-8` | Reads Android system clipboard via `TransparentClipboardReaderActivity` or notification prompt (`Alt+V` on desktop) |
| `GET` | `/device-apps` | `application/json` | Returns JSON array of launchable installed Android apps |
| `POST` | `/device-apps` | `application/json` | Acknowledges desktop app list payload or returns device apps if body is empty |
| `POST` | `/pushnotification` | `application/json` | Receives inbound desktop-to-phone notification payload |
| `GET` | `/pushnotification` | `application/json` | Returns JSON history of mirrored notifications |

### Example: `GET /health` Response

```json
{
  "status": "ok",
  "app": "CrossBoard",
  "role": "client",
  "platform": "android",
  "device_name": "Pixel 8 Pro",
  "is_app": true,
  "device_ip": "192.168.1.105",
  "listening_port": 8081
}
```

---

## 2. Outbound Desktop Client (`CrossBoardClient`)

All routes below (except `POST /pair`) automatically send:
- `Authorization: Bearer <jwt>`
- `is_app: true`
- `X-Is-App: true`

### Pairing, Health & Clipboard

| Method | Path | Parameters / Body | Response |
| --- | --- | --- | --- |
| `POST` | `/pair` | `{"code", "device_name", "platform"}` | JSON containing `token` (JWT), `ver`, `pair_id` |
| `GET` | `/health` | None | `200 OK` |
| `GET` | `/platform` | None | Desktop OS identifier (`windows`, `linux`, `macos`) |
| `GET` | `/clipboard` | None | Current desktop clipboard text |
| `GET` | `/clipboard/send` | Query: `content=<url-encoded>` | Updates desktop clipboard |

### File Browser & Transfer

File downloads and uploads use `fileTransferClient` (`180s` read/write timeout, streaming I/O).

| Method | Path | Request Format | Notes |
| --- | --- | --- | --- |
| `GET` | `/listfiles` | Query: `folder=<path>` | Accepts both JSON (`[...]`, `{"files": [...], "directories": [...]}`) and HTML anchor directory listings |
| `GET` | `/getfile/{path}` | RFC-3986 `%20`-encoded path segments | Streams directly to `MediaStore.Downloads/CrossBoard/` with progress callback |
| `POST` | `/uploadfile` | Query: `folder=<path>` + `multipart/form-data` (`file`, `folder`) | Sends `folder` in both query string and form field for cross-version server compatibility |

### Screen & App Casting (`scrcpy`)

| Method | Path | Request Body / Query | Notes |
| --- | --- | --- | --- |
| `POST` | `/device-apps` | JSON array of installed apps (`[{"name", "package", "icon"}]`, 96x96 Base64 WebP) | Automatically falls back to `POST /cast/apps-info` on `404` |
| `POST` | `/cast/screen` | Query & JSON: `screen_off` | Mirrors full Android display; detects `adb_not_connected` |
| `POST` | `/cast/{package}` | Query & JSON: `package`, `screen_off`, `is_potrait` | Launches single-app virtual display cast; detects `adb_not_connected` |
| `POST` | `/cast/stop` | `{"action": "stop", "signal": "SIGINT", "key": "ctrl+c"}` | Stops active `scrcpy` session and sends `Ctrl+C` hotkey fallback |

### Notification Mirroring

`CrossBoardNotificationListenerService` forwards eligible Android notifications to `POST /pushnotification`:

```json
{
  "id": "0|com.example.chat|42|null|10234",
  "package": "com.example.chat",
  "package_name": "com.example.chat",
  "packageName": "com.example.chat",
  "app_name": "Messages",
  "appName": "Messages",
  "title": "Alex",
  "text": "Deployment finished.",
  "message": "Deployment finished.",
  "sub_text": "",
  "timestamp": 1732800000000,
  "icon": "<optional-base64-png>"
}
```

### Real-Time Input WebSocket (`GET /ws`)

Connects to `ws://<host>/ws` (or `wss://<host>/ws` for HTTPS/Cloudflare tunnels) with the `Authorization: Bearer <jwt>` header. Supported JSON frames:

| Frame `type` | Payload Fields | Purpose |
| --- | --- | --- |
| `mouse` | `x`, `y`, `scale`, `click`, `button` (`left`/`right`) | Relative cursor movement and mouse clicks |
| `scroll` | `deltaX`, `deltaY` | Two-finger horizontal and vertical scrolling |
| `key` | `value` | Single special key press (`enter`, `backspace`, `tab`, arrows, media keys) |
| `type` | `value` | Live UTF-8 text injection from mobile keyboard |
| `hotkey` | `keys` (`string[]`) | Multi-key desktop shortcuts (e.g., `["ctrl", "c"]`, `["win", "d"]`, `["alt", "tab"]`) |

---

## 3. Android Permissions Matrix

| Permission | Type | Why It Is Needed |
| --- | --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_NETWORK_STATE` | Install-time | LAN HTTP/WebSocket client, embedded HTTP server, subnet prefix detection |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `WAKE_LOCK` | Install-time | Keeps the embedded bridge alive in the background with an active status notification |
| `POST_NOTIFICATIONS` | Runtime (Android 13+) | Displays the background bridge status notification, `Server connected` alerts, and clipboard fallback prompts |
| `CAMERA` | Runtime (on-demand) | Optional QR code scanning for instant pairing (`android.hardware.camera` is `required="false"`) |
| `SYSTEM_ALERT_WINDOW` | Special access (optional) | Enables zero-interruption background clipboard reads on Android 10+ via `TransparentClipboardReaderActivity` |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Special access (optional) | Enables real-time Android-to-desktop notification forwarding |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Special access (optional) | Prevents aggressive Doze throttling of the embedded background HTTP bridge |
| `VIBRATE` | Install-time | Subtle haptic feedback on trackpad gestures and quick actions |

No broad external storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_*`) are requested. File downloads use `MediaStore.Downloads` and file uploads use the Android Storage Access Framework (`OpenDocument`).
