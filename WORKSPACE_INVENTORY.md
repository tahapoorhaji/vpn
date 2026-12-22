# موجودی فضای کاری و تصمیم معماری (WORKSPACE_INVENTORY.md)

**تاریخ بازبینی:** 2026-12-21  
**نام محصول:** `VEGA VPN` (`com.vegavpn.android`)

## ۱. وضعیت کدهای سالم حفظ‌شده

- **لایه هسته (`core/`):**
  - `:core:model` — مدل‌های `@Immutable`، `EngineId`، `CapabilityFlag`، `TrafficSnapshot`، `SmartConnectProfileType`، `UserSettings`. (ارتقا: افزودن `ServerVerificationState` سه‌وضعیتی و `OfflineCrashRecord`!)
  - `:core:designsystem` — تم Obsidian & Emerald + Light Mode، فونت‌های محلی `Inter`/`Vazirmatn`/`JetBrains Mono` (`tnum`)، گوی انیمیشنی GPU `SmartConnectOrb`، `TitaniumCard`، `LtrIsolated`، رشته‌های EN/FA. (ارتقا: افزودن اجزای کامل Skeleton/Empty/Error/Success و Ring-Buffer Canvas Sparkline!)
  - `:core:crypto` — `TinkKeystoreCipher` (Android Keystore + Google Tink `AES256_GCM`)، `VaultPayloadCodec`، `VegaBackupCrypto` (PBKDF2-HMAC-SHA256 + AES-GCM برای `.vegabak`). حفظ‌شده کامل!
  - `:core:database` — Room + SQLCipher `4.22.0` + DataStore. (ارتقا: افزودن **Room FTS4** برای جست‌وجوی آنی روی ۱,۵۰۰+ سرور!)
  - `:core:diagnostics` — `SecretRedactor` + `VegaLogBuffer`. (ارتقا: افزودن **OfflineCrashRecorder** محلی بدون Firebase!)
  - `:core:network` — `VegaNetworkMonitor`, `VegaHttpClients`, `ConnectivityVerifier` (تأیید واقعی HTTPS 204 + IP/DNS/IPv6 leak test). حفظ‌شده کامل!
  - `:core:parser` — `SafeZipExtractor` (Zip-Slip + Zip-Bomb)، `UniversalConfigParser`، `ImportAndSubscriptionManager`، `SubscriptionScheduler` (WorkManager). (ارتقا: جایگزینی پارسر YAML ساده Clash با `snakeyaml-engine-kmp` + پشتیبانی واردسازی پوشه `DocumentTree`!)
  - `:core:smartconnect` — `SmartConnectScorer` (۸ پروفایل + هیسترزیس ۶۰s/۲۰% + backoff `2->4->8->16->30s`) + `SmartConnectEngine` ۷ مرحله‌ای. (ارتقا: پشتیبانی دقیق از مدل سه‌وضعیتی `NETWORK_REACHABLE` / `PROTOCOL_VALIDATED` / `TUNNEL_TRAFFIC_VERIFIED`!)
  - `:core:vpn` — تک‌سرویس `VegaVpnService`، `ConnectionOrchestrator` با Mutex، `LanRouteCalculator` (API 26–32 + `excludeRoute` API 33+)، `VegaBootReceiver`. حفظ‌شده کامل!

- **لایه موتورها (`engine/`):**
  - `:engine:api` — قرارداد یکپارچه `VpnEngine`، `TunInterfaceProvider`، `SocketProtector`.
  - `:engine:tunbridge` — `hev-socks5-tunnel` `2.21.0` (16 KB aligned). (ارتقا: فعال‌سازی صریح `mapdns` و پشتیبانی TCP-DNS fallback برای موتورهای محدود به UDP!)
  - `:engine:singbox` — موتور اصلی یکپارچه (`libbox.aar`).
  - `:engine:xray` — **ارتقا به فرآیند فرزند ایزوله on-demand (`libxray_bin.so` در `nativeLibraryDir`)** متصل به `hev-socks5-tunnel` به‌جای AAR سنگین `gomobile`.
  - `:engine:openvpn` — OpenVPN 3 Core (`release/3.11.8` با کامیت `e54eb66` — هدرهای `MPL-2.0` پاک‌شده) + NDK 28.2 CMake C++17 (`libvega_openvpn3.so`).
  - `:engine:amneziawg` — **موتور یکپارچه WG + AWG** مبتنی بر `amneziawg-go` (`libawg-go.so`). پشتیبانی هم از `.conf` استاندارد WireGuard و هم از AmneziaWG 1.x/2.x/3.1+ بدون تکراری‌سازی `wireguard-go` و بدون `GoBackend$VpnService`!
  - `:engine:arman` — **موتور اجباری و مستقل Arman VPN** مبتنی بر فرآیند فرزند ایزوله Go `core/` (`libarman_bin.so` در `nativeLibraryDir`) متصل به `hev-socks5-tunnel` + محدودیت `RESTRICTED_PORTS`.
  - **حذف‌شده در V2.1:** `:engine:mtproto` (حذف کامل پروکسی اختصاصی تلگرام و تمرکز انحصاری روی VPN سراسری دستگاه با Room `MIGRATION_3_4`).
  - **حذف‌شده برای حذف افزونگی:** `:engine:wireguard` (ادغام تمیز در موتور یکپارچه `amneziawg-go`؛ با حفظ برچسب جداگانه `EngineId.WIREGUARD` و `EngineId.AMNEZIAWG` در UI و اسمارت‌کانکت).

- **لایه رابط کاربری (`feature/` و `app/`):**
  - تمام ۱۰ ماژول قبلی حفظ می‌شوند و ۴ صفحه گمشده اضافه/جدا می‌شوند تا هر **۱۵ صفحه درخواستی** کامل باشند:
    1. `Onboarding` · 2. `Dashboard` (با `LiveTelemetryBar` ایزوله) · 3. `Smart Connect` · 4. `Server List` (FTS4) · 5. `Server Details` · 6. `Import` (شامل پوشه `DocumentTree` و QR Export) · 7. `Subscription Manager` · 8. `Credential Vault` (`BiometricPrompt`) · 9. `Arman VPN Login & Account` · 10. `Statistics` (`Vico` + Sparkline) · 11. `Connection History` · 12. `Engine Library` · 13. `Diagnostics` (شامل Offline Crash Viewer) · 14. `Settings` · 15. `About & Open Source Licenses` (`AboutLibraries`).

## ۲. تصمیم بهینه‌سازی ساختار ماژول‌ها (Module Ergonomics)

به‌جای ادغام عجولانه و مخرب ۲۹ ماژول در یک ماژول تک‌تکه، مرزهای معماری تمیز (`core/*`, `engine/*`, `feature/*`) **حفظ می‌شوند** و صرفاً ماژول افزونه `:engine:wireguard` حذف می‌شود (جمعاً **۲۸ ماژول** تمیز با جداسازی کامل کتابخانه‌های بومی و وابستگی‌ها). روی GitHub Actions (با کش `gradle/actions/setup-gradle`) سرعت پیکربندی ۲۸ ماژول کاملاً سریع است و ایزوله‌بودن R8 و تست‌های واحد هر ماژول کاملاً حفظ می‌شود.

## ۳. تصمیم ارزیابی Rust (Benchmark-Gated Decision Record)

**تصمیم: بدون افزودن زنجیره ابزار Rust (`cargo-ndk`/`uniffi-rs`).**  
دلایل فنی:
- رابط کاربری و چرخه عمر اندروید با Kotlin + Jetpack Compose + `@Immutable` بهینه است.
- موتورهای شبکه همگی از هسته‌های رسمی Go/C++ (`sing-box`, `Xray-core`, `amneziawg-go`, `arman-vpn-client`, `OpenVPN 3`, `hev-socks5-tunnel`) استفاده می‌کنند.
- هیچ گلوگاه اندازه‌گیری‌شده‌ای در پارسر یا بافرینگ Kotlin وجود ندارد که سربار FFI و پیچیدگی زنجیره Rust را توجیه کند.
