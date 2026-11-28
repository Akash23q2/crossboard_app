# Bidirectional Subnet Discovery Protocol

CrossBoard implements a dual-layer local-network discovery protocol that finds servers on the same Wi-Fi subnet without requiring static IP configuration, handles DHCP IP churn automatically for paired devices, and gates unpaired servers behind a KDE Connect-style pairing prompt.

## Design Goals

- **Fast discovery**: Sub-second discovery via UDP broadcast (`45454`) with automatic fallback to a bounded parallel `/24` HTTP sweep when routers isolate UDP broadcast packets.
- **Self-healing DHCP IP updates**: Paired devices attach their existing JWT over unicast HTTP (or unicast UDP reply) so both phone and desktop immediately update their peer IP addresses after a router lease renewal.
- **Private-LAN confinement**: Discovery probes and responses are strictly restricted to RFC-1918 private IPv4 ranges (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`). JWTs are never placed in broadcast UDP packets.

## Discovery & Pairing Gate Flow

```mermaid
%%{init: {'theme': 'base', 'flowchart': {'curve': 'basis'}, 'themeVariables': {'lineColor': '#64748B', 'fontFamily': 'Inter, system-ui, sans-serif'}}}%%
flowchart TD
    Start(["User taps Scan LAN"]):::brand --> UDP("Phase 1: UDP Broadcast Probe\nPort 45454 (~750ms) — No JWT in broadcast"):::skyNode
    UDP --> UDPHit{"Server answered\nUDP probe?"}:::amberNode
    UDPHit -- Yes --> Unicast("Unicast HTTP GET /discover\nwith Authorization: Bearer JWT"):::tealNode
    UDPHit -- No --> Sweep("Phase 2: Bounded /24 HTTP Sweep\n48 concurrent workers — 450ms connect / 650ms read"):::indigoNode
    Unicast --> Sweep
    Sweep --> Parse("Parse JSON announcement\nFilter out role=client / is_app=true"):::violetNode
    Parse --> Gate{"Server verified\nstored JWT?"}:::amberNode
    Gate -- "HTTP 200 & authorized=true" --> Paired("Show as Paired\nTap connects & updates IP"):::pairedNode
    Gate -- "Unpaired or HTTP 401/403" --> Unpaired("Show as Pair / Re-pair required\nTap opens PairDeviceDialog"):::gateNode

    classDef brand fill:#5D3A29,stroke:#3E2519,stroke-width:2px,color:#FFFFFF,font-weight:bold
    classDef skyNode fill:#E0F2FE,stroke:#0284C7,stroke-width:1.5px,color:#0C4A6E
    classDef tealNode fill:#CCFBF1,stroke:#0D9488,stroke-width:1.5px,color:#134E4A
    classDef indigoNode fill:#E0E7FF,stroke:#4F46E5,stroke-width:1.5px,color:#312E81
    classDef violetNode fill:#F3E8FF,stroke:#7C3AED,stroke-width:1.5px,color:#4C1D95
    classDef amberNode fill:#FEF3C7,stroke:#D97706,stroke-width:1.5px,color:#78350F,font-weight:bold
    classDef pairedNode fill:#DCFCE7,stroke:#16A34A,stroke-width:1.5px,color:#14532D
    classDef gateNode fill:#FFEDD5,stroke:#EA580C,stroke-width:1.5px,color:#7C2D12
```

## Direction 1: Android Discovering Desktop Servers

### Phase 1: UDP Broadcast Probe (`UDP/45454`)

`SubnetScanner` broadcasts to `<subnet>.255` and `255.255.255.255` on UDP port `45454` and listens for up to `750ms`:

```json
{
  "type": "crossboard_discover",
  "magic": "CROSSBOARD_DISCOVER_V1",
  "role": "client",
  "platform": "android"
}
```

Expected unicast UDP reply from the desktop server:

```json
{
  "app": "CrossBoard",
  "role": "server",
  "name": "Workstation-PC",
  "platform": "windows",
  "port": 8080
}
```

Whenever a server answers over UDP, `SubnetScanner` immediately performs a unicast `GET http://<server-ip>:<port>/discover` carrying the stored JWT (if present) so the server can authenticate the device and record the phone's updated IP.

### Phase 2: Parallel `/24` HTTP Sweep (`GET /discover`)

For all remaining hosts `x.x.x.1` through `x.x.x.254` (excluding the device's own IP), `SubnetScanner` runs up to `48` concurrent OkHttp probes (`450ms` connect, `650ms` read):

```http
GET /discover HTTP/1.1
Host: 192.168.1.42:8080
is_app: true
X-Is-App: true
X-Device-Port: 8081
X-Device-Name: Pixel 8 Pro
Authorization: Bearer <stored-jwt-if-paired>
```

#### Server Response Contract

- **Valid JWT (paired device)**: Server verifies the JWT, updates its stored client IP/port from the requester IP and `X-Device-Port`, and returns `200 OK`:
  ```json
  {
    "app": "CrossBoard",
    "role": "server",
    "name": "Workstation-PC",
    "platform": "windows",
    "port": 8080,
    "paired": true,
    "authorized": true
  }
  ```
- **Missing, invalid, or revoked JWT**: Server returns `200 OK` (or `401`/`403`) with `"paired": false` / `"authorized": false` / `"pair_required": true`:
  ```json
  {
    "app": "CrossBoard",
    "role": "server",
    "name": "Workstation-PC",
    "platform": "windows",
    "port": 8080,
    "paired": false,
    "authorized": false,
    "pair_required": true
  }
  ```

### KDE Connect-Style Pairing Gate

In `SubnetScanDialog`:
- Servers returning `isPaired == true` display a **Paired** badge; selecting one immediately updates `serverUrl`, checks `/health`, and reconnects WebSocket `/ws` without asking for a pairing code.
- Unpaired servers (or servers returning `401`/`403` / `access_denied`) display **Pair** or **Re-pair required**; selecting one pre-fills the server URL and opens `PairDeviceDialog` to complete `POST /pair`.

## Direction 2: Desktop Server Discovering Android Clients

While `CrossBoardServerService` is running, the Android device exposes two discovery listeners so the desktop server can locate the phone automatically after an IP change:

### Option A: UDP Broadcast (`UDP/45454`)

`UdpDiscoveryResponder` listens on `0.0.0.0:45454`. When a private-LAN desktop broadcasts `CROSSBOARD_DISCOVER_V1` or a JSON probe with `"type": "crossboard_discover"` and `"role" != "client"`, the phone replies **via unicast only** to the sender's IP and port:

```json
{
  "status": "ok",
  "app": "CrossBoard",
  "role": "client",
  "platform": "android",
  "device_name": "Pixel 8 Pro",
  "is_app": true,
  "listening_port": 8081,
  "paired": true,
  "token": "<stored-jwt-or-empty>",
  "token_type": "Bearer"
}
```

### Option B: HTTP Subnet Probe (`GET /discover`)

`DeviceHttpServer` handles `GET /discover` and `POST /discover` on the active bridge port (e.g., `80` or `8081`) and returns the exact same JSON schema. The `token` field is populated **only** when the requester IP is on a private RFC-1918 LAN or loopback address.

The desktop server validates `token` against its signing key and `current_version`:
- **Valid**: Automatically updates its stored Android device IP and `listening_port`.
- **Invalid or empty**: Treats the device as unpaired and ignores or prompts for pairing.
