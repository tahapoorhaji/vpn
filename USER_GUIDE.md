# VEGA VPN — User Guide (English & فارسی)

## English

### 1. Importing Servers
Open **Hub -> Universal Import** (or tap **+** in Servers):
- **Clipboard / Text:** Paste `vless://`, `vmess://`, `trojan://`, `ss://`, `hy2://`, `tuic://`, `anytls://`, `socks5://`, `http(s)://`, `.ovpn`, WireGuard `.conf`, AmneziaWG `.conf`, Clash YAML, or Base64 bundles.
- **Files / ZIP:** Pick single/multi files or `.zip` archives (protected against Zip-Slip and Zip-Bomb).
- **Offline QR:** Scan with CameraX + ZXing or pick a QR image from Gallery (no Google Play Services).
- **Subscriptions:** Add HTTPS subscription URLs in **Hub -> Subscriptions** for encrypted local storage, quota display, and periodic Wi-Fi refresh.

### 2. Smart Connect Profiles
Select **Auto**, **Gaming**, **Streaming**, **Browsing**, **Download**, **Privacy**, or **Custom** on the Dashboard or Smart Connect tab, then tap the central Orb.
- **Gaming** requires full UDP and automatically excludes Arman VPN (restricted ports).
- **Privacy** requires verified TLS/AEAD encryption and excludes plain-text proxies.

### 3. Security & Backups
- **Credential Vault:** Store reusable OpenVPN usernames/passwords or account tokens (strictly opt-in assignment).
- **Kill Switch & Always-On:** Toggle Kill Switch blackhole protection in **Settings**, or jump straight to Android System **Always-On / Lockdown**.
- **Encrypted Backup (`.vegabak`):** Export/restore all servers, subscriptions, and Vault credentials with a passphrase (`>= 8` chars, PBKDF2-HMAC-SHA256 + AES-256-GCM).
- **Language:** Switch seamlessly between English and Persian (RTL) inside **Settings**.

### 4. Important Notice About Arman VPN
**Mozilla VPN** (paid Mullvad WireGuard service), **Firefox's built-in browser proxy**, and **Arman VPN** (`armanlife/arman-vpn-client`) are three distinct services. Arman VPN uses your own Mozilla Account over Mozilla Fastly CDN (HTTP/1.1, H2, H3, 50 GB/month quota, restricted ports — no SSH 22 or SMTP/IMAP).

---

## فارسی (راهنمای کاربری)

### ۱. افزودن سرورها
به **مرکز ابزار ← افزودن کانفیگ** بروید (یا دکمه **+** در بخش سرورها را لمس کنید):
- **کلیپ‌بورد / متن:** لینک‌های `vless://`، `vmess://`، `trojan://`، `ss://`، `hy2://`، `tuic://`، `anytls://`، `socks5://`، فایل‌های `.ovpn`، WireGuard، AmneziaWG، Clash YAML یا بسته‌های Base64 را وارد کنید.
- **فایل / ZIP:** فایل‌های تکی یا آرشیو ZIP را انتخاب کنید (محافظت‌شده در برابر Zip-Slip و Zip-Bomb).
- **اسکن QR آفلاین:** با دوربین یا گالری بدون نیاز به سرویس‌های گوگل.
- **اشتراک‌ها:** در بخش **اشتراک‌ها** لینک HTTPS را به‌صورت رمزنگاری‌شده ذخیره کرده و به‌روزرسانی خودکار روی Wi-Fi و نمایش سهمیه مصرفی را فعال کنید.

### ۲. پروفایل‌های اتصال هوشمند
پروفایل‌های **Auto**، **Gaming**، **Streaming**، **Browsing**، **Download**، **Privacy** یا **Custom** را انتخاب کرده و گوی مرکزی داشبورد را لمس کنید.
- پروفایل **Gaming** نیازمند UDP کامل است و Arman VPN را به‌صورت خودکار حذف می‌کند.

### ۳. امنیت و پشتیبان‌گیری
- **گاوصندوق اعتبارنامه‌ها:** ذخیره رمزنگاری‌شده نام کاربری/رمز عبور OpenVPN و توکن‌ها با Android Keystore و Google Tink (`AES256_GCM`).
- **کیل‌سوئیچ و Always-On:** فعال‌سازی مسدودسازی ترافیک در زمان جابه‌جایی سرور و دسترسی سریع به تنظیمات سیستمی اندروید.
- **پشتیبان رمزنگاری‌شده (`.vegabak`):** خروجی و بازیابی امن با گذرواژه حداقل ۸ کاراکتری.

### ۴. توضیح مهم درباره Arman VPN
**Mozilla VPN** (سرویس پولی Mullvad WireGuard)، **پروکسی داخلی مرورگر فایرفاکس** و **Arman VPN** سه سرویس کاملاً مجزا هستند. Arman VPN یک کلاینت غیررسمی متن‌باز است که از حساب موزیلای خود کاربر روی CDN موزیلا/Fastly (سهمیه ۵۰ گیگابایت ماهانه و پورت‌های محدود) استفاده می‌کند.
