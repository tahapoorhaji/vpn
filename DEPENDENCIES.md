# VEGA VPN — وابستگی‌ها (DEPENDENCIES.md)

تمام نسخه‌ها در [`gradle/libs.versions.toml`](gradle/libs.versions.toml) و [`third_party/VERSIONS.toml`](third_party/VERSIONS.toml) تثبیت شده‌اند و سازگاری AndroidX با `compileSdk = 36` و `AGP = 8.13.2` روی JDK 17 تأیید شده است.

- **زنجیره ابزار CI (GitHub Actions `ubuntu-latest`):** Gradle `8.14.9`, AGP `8.13.2`, Kotlin `2.3.21`, KSP `2.3.16`, Hilt `2.57.2`, NDK `28.2.13676358`, CMake `3.31.6`, Go `1.27.5`
- **UI و Motion:** Compose BOM `2026.02.01` (`ui:1.10.4`, `animation:1.10.4`, `material3:1.4.0`), `material-icons-extended:1.7.8`, `vico:compose-m3:3.4.0`, فونت‌های محلی `Inter v4.1`, `Vazirmatn v33.003`, `JetBrains Mono v2.304`
- **AndroidX و داده:** `core-ktx:1.18.0`, `appcompat:1.8.0`, `activity-compose:1.13.1`, `lifecycle:2.10.0`, `navigation-compose:2.9.7`, `splashscreen:1.2.0`, `biometric:1.1.0`, `room:2.8.5` (+ FTS4), `sqlcipher-android:4.22.0`, `tink-android:1.24.0`, `datastore-preferences:1.2.1`, `work-runtime-ktx:2.12.0`
- **پارسر، شبکه و QR آفلاین:** `snakeyaml-engine-kmp:5.0.0`, `kotlinx-serialization-json:1.13.0`, `kotlinx-collections-immutable:0.5.2`, `okhttp:5.5.1`, `camera-*:1.7.0`, `zxing:core:3.6.0`
- **موتورها و تونل:** `sing-box v1.14.10`, `Xray-core v26.11.9` (child process), `OpenVPN 3 release/3.11.8` (`e54eb66`), `amneziawg-go v3.1.20260814` (WG+AWG یکپارچه), `arman-vpn-client v1.0.24` (child process), `hev-socks5-tunnel 2.21.0`, `mtg v2.3.0` (ref)
- **کیفیت، پروفایلینگ و مجوزها:** `detekt:1.23.8`, `roborazzi:1.82.0`, `robolectric:4.18.1`, `turbine:1.2.1`, `mockk:1.14.13`, `aboutlibraries:15.3.0`, `metrics-performance:1.0.0`, `profileinstaller:1.4.1`, `benchmark-macro-junit4:1.4.1`, `leakcanary-android:2.14` (`debugImplementation`)
- **ردشده عمداً:** `EncryptedSharedPreferences` (منسوخ)، `kaml` (آرشیوشده)، `haze` (تأثیر منفی روی اسکرول/داشبورد)، `Firebase` (تلِمتری)، `wireguard-go` تکراری (ادغام در `amneziawg-go`)، زنجیره `Rust` (بدون گلوگاه اندازه‌گیری‌شده).
