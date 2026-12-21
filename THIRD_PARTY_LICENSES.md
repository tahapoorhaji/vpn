# VEGA VPN — Third-Party Licenses & Audit

**Application License Umbrella:** `GNU GPL v3.0 or later` (`GPL-3.0-or-later`)

## Embedded & Integrated VPN / Proxy Engines

| Engine / Component | Repository | Pinned Version | License (SPDX) |
|---|---|---|---|
| `sing-box` (`libbox`) | https://github.com/SagerNet/sing-box | `v1.14.10` | `GPL-3.0-or-later` |
| `Xray-core` | https://github.com/XTLS/Xray-core | `v26.11.9` | `MPL-2.0` |
| `AndroidLibXrayLite` | https://github.com/2dust/AndroidLibXrayLite | `v26.12.11` | `LGPL-3.0` |
| `OpenVPN 3 Core` | https://github.com/OpenVPN/openvpn3 | `release/3.11.8` | `MPL-2.0 OR AGPL-3.0-only WITH openvpn3-openssl-exception` |
| `Mbed TLS` | https://github.com/Mbed-TLS/mbedtls | `v3.6.8` | `Apache-2.0 OR GPL-2.0-or-later` |
| `LZ4` | https://github.com/lz4/lz4 | `v1.11.1` | `BSD-2-Clause` |
| `Asio` | https://github.com/chriskohlhoff/asio | `asio-1-34-2` | `BSL-1.0` |
| `WireGuard Android` | https://github.com/WireGuard/wireguard-android | `1.0.20260102` | `Apache-2.0` |
| `AmneziaWG Android` | https://github.com/amnezia-vpn/amneziawg-android | `v3.1.20260814` | `Apache-2.0` |
| `AmneziaWG Go` | https://github.com/amnezia-vpn/amneziawg-go | `v3.1.20260814` | `MIT` |
| `Arman VPN` (Go core) | https://github.com/armanlife/arman-vpn-client | `v1.0.24` | `GPL-3.0` |
| `hev-socks5-tunnel` | https://github.com/heiher/hev-socks5-tunnel | `2.21.0` | `MIT` |
| `mtg` (protocol ref) | https://github.com/9seconds/mtg | `v2.3.0` | `MIT` |

### OpenVPN 3 Issue #445 License Header Audit (Completed 2026-12-21)

Inspected directly in `OpenVPN/openvpn3` at tag `release/3.11.8` (incorporating commit `e54eb66`, 2026-10-22, by Frank Lichtenheld closing issue #445):

- `openvpn/crypto/tls_crypt_v2.hpp` -> `SPDX-License-Identifier: MPL-2.0 OR AGPL-3.0-only WITH openvpn3-openssl-exception`
- `openvpn/mbedtls/util/pem.hpp` -> `SPDX-License-Identifier: MPL-2.0 OR AGPL-3.0-only WITH openvpn3-openssl-exception`
- `LICENSE.md` -> dual `AGPL-3.0` OR `MPL-2.0` with OpenSSL linking exception.

**Result:** Cleanly dual-licensed under `MPL-2.0 OR AGPL-3.0-only`; compatible within VEGA VPN's `GPL-3.0-or-later` umbrella when elected under `MPL-2.0` (GPL-3.0 compatible per FSF).

## Core Libraries & Bundled Fonts

| Library / Font | License |
|---|---|
| Kotlin, Coroutines, Serialization, Immutable Collections | Apache-2.0 |
| Jetpack Compose, Material 3, Room, DataStore, WorkManager, CameraX, Benchmark, ProfileInstaller | Apache-2.0 |
| Dagger Hilt, KSP | Apache-2.0 |
| SQLCipher for Android (`net.zetetic:sqlcipher-android:4.22.0`) | BSD-style |
| Google Tink (`com.google.crypto.tink:tink-android:1.24.0`) | Apache-2.0 |
| OkHttp (`com.squareup.okhttp3:okhttp:5.5.1`) | Apache-2.0 |
| ZXing Core (`com.google.zxing:core:3.6.0`) | Apache-2.0 |
| LeakCanary (`debugImplementation` only) | Apache-2.0 |
| Inter (`rsms/inter` `v4.1`) | OFL-1.1 |
| Vazirmatn (`rastikerdar/vazirmatn` `v33.003`) | OFL-1.1 |
| JetBrains Mono (`JetBrains/JetBrainsMono` `v2.304`) | OFL-1.1 |

## Arman VPN Service Distinction Notice

**Mozilla VPN** (paid Mullvad WireGuard service), **Firefox's built-in browser proxy**, and **Arman VPN** (`armanlife/arman-vpn-client`) are three distinct services. Arman VPN is an unofficial open-source client routing HTTP/1.1, HTTP/2, and HTTP/3 traffic via Mozilla's Fastly CDN using a user's own Mozilla Account (subject to Mozilla Terms of Service, regional availability, 50 GB/month quota, and restricted ports). VEGA VPN is not affiliated with or endorsed by Mozilla Corporation.
