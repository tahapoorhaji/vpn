# VEGA VPN — Privacy Policy

**Zero-Ad · Zero-Telemetry · Local-First**

1. **No Ads & No Tracking:** VEGA VPN contains zero advertising SDKs, zero analytics/telemetry SDKs, zero Firebase Crashlytics/Analytics, zero fingerprinting, and zero third-party cloud relays.
2. **Local Encrypted Storage:** All imported server configurations, subscription URLs, certificates, private keys, usernames, passwords, and Mozilla/Arman OAuth tokens are stored exclusively on your device inside a SQLCipher-encrypted SQLite database whose passphrase is sealed by hardware-backed Android Keystore + Google Tink `AES256_GCM`.
3. **No Account Required:** VEGA VPN never requires a VEGA account. An account is only needed if you explicitly choose to use the optional Arman VPN engine with your own Mozilla Account.
4. **Network Requests Initiated Only By You:**
   - Connecting to a server sends traffic only through your chosen server/engine.
   - Adding or refreshing a subscription connects directly from your device to your subscription URL.
   - Manual IP/DNS/IPv6 leak tests query `https://www.gstatic.com/generate_204`, `https://api.ipify.org`, `https://api6.ipify.org`, and `https://ipwho.is` only when you tap **Run IP / DNS Leak Test** (plus HTTPS 204 verification on tunnel connect).
5. **Mandatory Log Redaction:** The in-memory diagnostic log buffer strips passwords, UUIDs, private keys, PEM blocks, Bearer tokens, proxy URI credentials, MTProto secrets, and subscription URL tokens before display or export.
6. **Android Backup Disabled:** `android:allowBackup="false"` prevents plaintext or unencrypted cloud extraction of app data. Portable backups use user-supplied passphrases with PBKDF2-HMAC-SHA256 (120,000 iterations) + AES-256-GCM (`.vegabak`).
