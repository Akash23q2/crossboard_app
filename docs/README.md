# CrossBoard Documentation

This directory contains the architecture notes, wire protocols, API specifications, and release build instructions for the CrossBoard Android client.

## Index

| Document | Scope |
| --- | --- |
| [ARCHITECTURE.md](ARCHITECTURE.md) | System topology, MVVM/Bridge layering, Android 10+ translucent clipboard capture, foreground service lifecycle, and theming engine |
| [PAIRING_JWT_PROTOCOL.md](PAIRING_JWT_PROTOCOL.md) | Versioned JWT pairing handshake (`POST /pair`), Android Keystore AES-256-GCM token storage, global `Authorization: Bearer` middleware, and `401` revocation |
| [SUBNET_DISCOVERY_PROTOCOL.md](SUBNET_DISCOVERY_PROTOCOL.md) | Dual-layer LAN discovery (`UDP/45454` + `/24` HTTP sweep), RFC-1918 confinement, automatic DHCP IP updates, and the KDE Connect-style pairing gate |
| [BRIDGE_AND_API_SPEC.md](BRIDGE_AND_API_SPEC.md) | Complete HTTP and WebSocket endpoint reference for both the embedded Android bridge (`DeviceHttpServer`) and desktop client (`CrossBoardClient`), plus Android permissions |
| [BUILD_AND_RELEASE.md](BUILD_AND_RELEASE.md) | Debug builds, Robolectric unit testing, R8 release optimization, and automated signed AAB/APK generation via `appbuild_script.sh` |

## Quick Navigation

- Implementing or extending a CrossBoard desktop server? Start with [PAIRING_JWT_PROTOCOL.md](PAIRING_JWT_PROTOCOL.md), [SUBNET_DISCOVERY_PROTOCOL.md](SUBNET_DISCOVERY_PROTOCOL.md), and [BRIDGE_AND_API_SPEC.md](BRIDGE_AND_API_SPEC.md).
- Exploring the Android client internals? Start with [ARCHITECTURE.md](ARCHITECTURE.md).
- Cutting a signed production build? See [BUILD_AND_RELEASE.md](BUILD_AND_RELEASE.md).
