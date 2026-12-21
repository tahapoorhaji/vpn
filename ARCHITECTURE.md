# VEGA VPN — Architecture

**Package ID:** `com.vegavpn.android`  
**License Umbrella:** `GNU GPL v3.0 or later` (`GPL-3.0-or-later`)  
**SDK Targets:** `minSdk = 26` (Android 8.0) · `compileSdk = 36` · `targetSdk = 36` (Android 16)  
**Target ABIs:** `arm64-v8a`, `armeabi-v7a`, `x86_64` (`x86` excluded from release)

## Three Strictly Separated Networking Modes

1. **Device-Wide VPN Tunnel** (`VegaVpnService`, Layer-3 TUN): `sing-box`, `Xray-core` (slim + `hev-socks5-tunnel`), `OpenVPN 3 Core`, `WireGuard`, `AmneziaWG`, `Arman VPN` (Go core + `hev-socks5-tunnel`).
2. **Per-App Split-Tunnel Routing:** Android `VpnService.Builder` allowlist/denylist + LAN bypass (`excludeRoute` on API 33+, CIDR complement on API 26–32) + `sing-box` routing rules.
3. **Application-Specific Proxy:** `MTProto` strictly for Telegram (`tg://proxy` / `https://t.me/proxy`) — never routed through `VpnService` and never scored as a device-wide VPN.

## Single `VpnService` Ownership, On-Demand Engine Isolation & Mutual Exclusion

Android permits only one active `VpnService` per user profile. `VegaVpnService` in `:core:vpn` is the sole `VpnService` declared in the merged manifest. Inactive engines consume **0% CPU, 0 background threads, and 0 resident child processes**:

- **Primary embedded core:** `sing-box` (`libbox.aar`).
- **On-demand isolated child processes (`nativeLibraryDir` -> loopback SOCKS5 -> `hev-socks5-tunnel`):** `Xray-core` (`libxray_bin.so`) and `Arman VPN` Go `core/` (`libarman_bin.so`). Stopping the tunnel terminates the child process (`destroy()` / `destroyForcibly()`) and returns 100% of native RAM immediately.
- **Unified WireGuard + AmneziaWG:** Single `amneziawg-go` binary (`libawg-go.so`) serving both standard WireGuard `.conf` and obfuscated AmneziaWG 1.x/2.x/3.1+ configs (no duplicate `wireguard-go`, no `GoBackend$VpnService`).
- **OpenVPN 3 Core:** `release/3.11.8` (`e54eb66` clean `MPL-2.0` headers) compiled via NDK 28.2 CMake (`libvega_openvpn3.so`).
- **MTProto:** Pure Kotlin (0 native binary), strictly App-Specific for Telegram.

## Scientific Rust Evaluation Decision Record

**Decision: No Rust toolchain added.** Kotlin + Jetpack Compose handles UI/lifecycle, while all packet-processing VPN cores are proven upstream Go/C++ engines (`sing-box`, `Xray-core`, `amneziawg-go`, `arman-vpn-client`, `OpenVPN 3`, `hev-socks5-tunnel`). No profiled CPU/GC bottleneck justifies `cargo-ndk` / `uniffi-rs` FFI complexity or APK size overhead.

## Three-State Verification Model

`UNVERIFIED` -> `NETWORK_REACHABLE` -> `PROTOCOL_VALIDATED` -> `TUNNEL_TRAFFIC_VERIFIED`.

`ConnectionOrchestrator` enforces a mutex-protected state machine:

```text
Idle -> PreparingPermission -> Probing -> Connecting(engineId, serverId)
     -> VerifyingTraffic -> Connected(session)
     -> Reconnecting(attempt, reason) | WaitingForNetwork
     -> Disconnecting -> Error(VegaError)
```

Switching from Engine A to Engine B strictly awaits Engine A teardown, `tunFd` closure, and resource release before Engine B starts.

## Multi-Module Gradle Graph (29 Modules)

- `:app` — `VegaApp` (`StrictMode` in debug, lazy native init, Hilt multibindings for all 7 engines), `MainActivity` (edge-to-edge, adaptive Navigation Bar / Rail, runtime EN/FA locale switching).
- `:core:model` — `@Immutable` domain models, `EngineId`, `CapabilityFlag`, `TrafficSnapshot`, `UserSettings`, `SmartConnectProfileType`.
- `:core:designsystem` — Obsidian & Emerald theme tokens, local bundled `Inter` / `Vazirmatn` / `JetBrains Mono` (`tnum`), draw-phase GPU `SmartConnectOrb`, `TitaniumCard`, `LtrIsolated`.
- `:core:crypto` — Hardware-backed Android Keystore + Google Tink `AES256_GCM` (`TinkKeystoreCipher`), `VaultPayloadCodec` with AAD binding, `VegaBackupCrypto` (PBKDF2-HMAC-SHA256 + AES-GCM for `.vegabak`).
- `:core:database` — Room + SQLCipher 4.22.0 (WAL mode, `secure_delete=ON`), DataStore preferences repository.
- `:core:diagnostics` — Mandatory `SecretRedactor` + bounded `VegaLogBuffer`.
- `:core:network` — `VegaNetworkMonitor`, `VegaHttpClients`, `ConnectivityVerifier` (real HTTPS 204 + IP/DNS/IPv6 leak test).
- `:core:parser` — 10-step `UniversalConfigParser`, `SafeZipExtractor` (Zip-Slip + Zip-Bomb defenses), `ImportAndSubscriptionManager`, WorkManager `SubscriptionScheduler`.
- `:core:smartconnect` — 7-stage prober, 8-profile `SmartConnectScorer`, `HysteresisTracker` (60s dwell, >=20% gain across 2 windows), exponential backoff (`2->4->8->16->30s`).
- `:core:vpn` — `VegaVpnService`, `ConnectionOrchestrator`, `LanRouteCalculator`, `VegaBootReceiver`.
- `:engine:api` — Unified `VpnEngine`, `TunInterfaceProvider`, `SocketProtector`.
- `:engine:tunbridge` — `heiher/hev-socks5-tunnel` 2.21.0 (16 KB aligned `.so`).
- `:engine:singbox`, `:engine:xray`, `:engine:openvpn`, `:engine:wireguard`, `:engine:amneziawg`, `:engine:arman`, `:engine:mtproto`.
- `:feature:dashboard`, `:feature:servers`, `:feature:engines`, `:feature:importer`, `:feature:subscriptions`, `:feature:vault`, `:feature:smartconnect`, `:feature:stats`, `:feature:diagnostics`, `:feature:settings`.
- `:benchmark` — Macrobenchmark cold-startup template.

## Anti-Lag Engineering Guarantees

- **Zero real-time scrolling/animated backdrop blur (`RenderEffect`).**
- **Strict Telemetry Recomposition Isolation:** `DashboardUiState` contains zero live throughput/duration fields. `trafficFlow` is sampled at `1,000 ms` on Dashboard and collected strictly inside the leaf `LiveTelemetryBar` composable (`500 ms` allowed only on Statistics).
- **Draw-Phase GPU Motion:** `SmartConnectOrb` animates inside `Canvas` / `graphicsLayer`, pausing automatically when lifecycle < `RESUMED` or Reduced Motion is enabled.
- **Immutable UI Models & LazyColumn Keys:** `@Immutable` + `ImmutableList`, stable `key` and `contentType` on every server list.
- **Low-RAM Discipline:** `hev-socks5-tunnel` caps stack/buffer/session limits when `ActivityManager.isLowRamDevice == true`; engines initialize lazily on demand.
