# Versioned JWT Pairing & Authentication Protocol

CrossBoard authenticates all phone-to-desktop HTTP and WebSocket communication using **versioned JSON Web Tokens (JWT)** issued by the desktop server during an explicit pairing handshake. Legacy device-UUID authentication and `X-CrossBoard-Pairing-Code` headers are deprecated and unused.

## Security Properties

- **Single source of truth**: Only the desktop server signs, verifies, and revokes tokens. The Android client treats the JWT as an opaque bearer credential (reading `ver` and `pair_id` claims strictly for UI display).
- **Encrypted at rest**: `SecureTokenStore` encrypts the stored JWT using an **Android Keystore AES-256-GCM** key (`crossboard_jwt_aes_key`, 128-bit authentication tag, random IV per write) before persisting to app-private `SharedPreferences`.
- **Global authentication middleware**: Every `CrossBoardClient` HTTP request and WebSocket upgrade automatically injects `Authorization: Bearer <jwt>`, `is_app: true`, and `X-Is-App: true` (except `POST /pair`, which is explicitly tagged `SkipAuthTag`).
- **Instant versioned revocation**: Incrementing `current_version` on the server immediately invalidates older tokens with `HTTP 401`, which clears the local token, disconnects the WebSocket, and prompts the user to re-pair.

## Pairing & Revocation Lifecycle

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'actorBkg': '#F3E8FF', 'actorBorder': '#7C3AED', 'actorTextColor': '#2E1065', 'actorLineColor': '#94A3B8', 'signalColor': '#475569', 'signalTextColor': '#1E293B', 'noteBkgColor': '#FEF3C7', 'noteBorderColor': '#D97706', 'noteTextColor': '#78350F', 'fontFamily': 'Inter, system-ui, sans-serif'}}}%%
sequenceDiagram
    actor User
    participant App as CrossBoard Android
    participant Keystore as Android Keystore (AES-256-GCM)
    participant Server as CrossBoard Desktop Server

    rect rgba(220, 252, 231, 0.35)
        Note over User,Server: 1. Pairing Handshake
        User->>Server: Opens Pair UI / displays 6-digit code or QR
        User->>App: Enters code or scans QR
        App->>Server: POST /pair {"code", "device_name", "platform": "android"}
        Server->>Server: Validate code, mint JWT with {ver, pair_id}
        Server-->>App: HTTP 200 {"token": "<jwt>", "ver": 2, "pair_id": "..."}
        App->>Keystore: Encrypt and store JWT
        App->>Server: GET /health (Authorization: Bearer <jwt>)
        Server-->>App: HTTP 200 OK
        App->>Server: WS /ws (Authorization: Bearer <jwt>)
        Server-->>App: HTTP 101 Switching Protocols
    end

    rect rgba(255, 228, 230, 0.35)
        Note over User,Server: 2. Server-Side Revocation
        User->>Server: Revoke devices (bumps current_version -> 3)
        App->>Server: Any API call (Authorization: Bearer <v2 jwt>)
        Server-->>App: HTTP 401 {"error": "token revoked"}
        App->>Keystore: Clear stored JWT
        App->>App: Close WebSocket & open Pair Dialog
    end
```

## 1. Pairing Endpoint

### Request

```http
POST /pair HTTP/1.1
Host: <server-ip>:8080
Content-Type: application/json; charset=utf-8
is_app: true
X-Is-App: true

{
  "code": "123456",
  "device_name": "Pixel 8 Pro",
  "platform": "android"
}
```

### Success Response (`200 OK`)

The Android client accepts top-level fields or a nested `"data"` object. Any of `"token"`, `"jwt"`, or `"access_token"` is recognized as the JWT field.

```json
{
  "status": "ok",
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "ver": 2,
  "pair_id": "cb_pair_9f2a4c",
  "message": "Paired successfully"
}
```

### Error Responses

| Status | Meaning | Example Body |
| --- | --- | --- |
| `400 Bad Request` | Missing or malformed pairing code | `{"error": "Invalid pairing code"}` |
| `401` / `403` | Incorrect or expired pairing code | `{"error": "Pairing code expired"}` |
| `429 Too Many Requests` | Rate limit exceeded | `{"error": "Too many attempts"}` |

## 2. QR Code Formats Supported by the Scanner

`QrScannerDialog` parses the following QR payload formats automatically:

1. **JSON payload** (auto-fills server URL and pairing code, then triggers pairing immediately):
   ```json
   {
     "url": "http://192.168.1.42:8080",
     "code": "123456"
   }
   ```
   Alternative keys accepted: `server` or `server_url` for the URL; `pairing_code` or `pin` for the code.
2. **URL with query parameter**:
   `http://192.168.1.42:8080?code=123456` (also supports `pair_code`, `pairing_code`, `pin`, or `token`).
3. **Plain URL**:
   `http://192.168.1.42:8080` or `https://example.trycloudflare.com` (sets server URL and opens the Pair dialog if unpaired).

## 3. Authenticated Requests & WebSocket

All subsequent outbound calls include:

```http
Authorization: Bearer <jwt>
is_app: true
X-Is-App: true
```

This applies uniformly to:
- Health & info: `GET /health`, `GET /platform`
- Clipboard: `GET /clipboard`, `GET /clipboard/send?content=...`
- File browser: `GET /listfiles?folder=...`, `GET /getfile/{path}`, `POST /uploadfile?folder=...`
- Casting & app sync: `POST /device-apps`, `POST /cast/apps-info`, `POST /cast/screen`, `POST /cast/{pkg}`, `POST /cast/stop`
- Notification push: `POST /pushnotification`
- Real-time input WebSocket: `GET /ws` (upgraded to `ws://` or `wss://`)

## 4. Handling `401 Unauthorized`

When any authenticated HTTP request or WebSocket upgrade receives `HTTP 401`:

1. `CrossBoardClient` extracts the server error message (`error`, `message`, or `detail`) and invokes `onUnauthorized(reason)`.
2. `CrossBoardViewModel` deletes the stored JWT from `SecureTokenStore`, sets `isPaired = false`, and disconnects the active WebSocket.
3. The UI surfaces the server reason and opens `PairDeviceDialog` so the user can re-pair immediately.

## 5. Server Implementation Requirements

To remain fully compatible with the CrossBoard Android client, a desktop server should:

1. Maintain a persistent integer `current_version` (starting at `1`) and a server-side signing secret.
2. Issue HS256/RS256/EdDSA JWTs containing at minimum `ver` (matching `current_version`) and optionally `pair_id` / `device_name`.
3. Validate both the JWT signature and `claims.ver == current_version` on every protected HTTP endpoint and on the `/ws` upgrade request, returning `HTTP 401` on failure.
4. Keep `POST /pair` and `GET /discover` accessible without an `Authorization` header (with `GET /discover` returning paired vs. unpaired metadata as defined in [SUBNET_DISCOVERY_PROTOCOL.md](SUBNET_DISCOVERY_PROTOCOL.md)).
